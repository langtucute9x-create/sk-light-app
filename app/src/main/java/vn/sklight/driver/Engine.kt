package vn.sklight.driver

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.RectF
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.tan

/**
 * Bộ xử lý dùng chung: nhận từng khung hình từ BẤT KỲ nguồn hình nào (camera điện thoại, Wi-Fi MJPEG / RTSP, USB), nhận diện, ước lượng
 * khoảng cách, tính mức cảnh báo và gửi sang SK Light. Chạy trong [DriverService] nên vẫn chạy khi app khác (SK Light, bản đồ) ở phía trước.
 * Màn hình của SK Driver chỉ là nơi xem: đặt [ui] khi màn đang mở.
 */
object Engine {
    lateinit var cfg: Cfg
    private lateinit var app: Context
    private var inited = false

    /** Màn hình đang mở nhận khung hình (gọi trên luồng xử lý). Null khi app không ở phía trước. */
    @Volatile var ui: ((Frame) -> Unit)? = null
    /** Màn Lái xe đang được chiếu sang SK Light (xem ShareService). */
    @Volatile var mirror: ((Frame) -> Unit)? = null
    @Volatile var noteCb: ((String) -> Unit)? = null
    @Volatile var roll = 0f // độ nghiêng trái/phải của máy (độ), do màn hình cân chỉnh đo bằng cảm biến

    /** Trạng thái nguồn hình, để hiện ở Cài đặt (nút Thử kết nối) và ở màn Lái xe. */
    @Volatile var status = ""
    @Volatile var frames = 0L
    @Volatile var srcW = 0
    @Volatile var srcH = 0
    @Volatile var lastFrameAt = 0L
    @Volatile var srcName = ""

    private var detector: ObjectDetector? = null
    private var detGpu = false
    private var detFailed = false
    @Volatile private var rebuild = false
    private var lm: LocationManager? = null
    private var pm: PowerManager? = null
    private var tone: ToneGenerator? = null
    @Volatile private var speedKmh = -1f
    @Volatile private var speedAt = 0L
    private var smooth = -1f
    private var lastT = 0L
    private var fps = 0f
    private var inferMs = 0f
    private var lastLevel = 0
    private var lastBeep = 0L
    private var frameNo = 0
    private var calibLog = 0f
    private var calibN = 0
    private var calibHy = -1f
    private var calibCh = -1f
    private val hzs = ArrayList<Float>()   // ước lượng chân trời (0..1 theo chiều cao hình) từ từng ô tô thấy, để tự căn
    @Volatile var autoN = 0              // số mẫu đang có
    @Volatile var autoEst = -1f          // chân trời ước lượng (trung vị), -1 chưa đủ mẫu
    private val lock = Any()

    private class Raw(val r: RectF, val name: String, val kind: Int, val score: Float, val cut: Boolean, val moi: Boolean = false)
    private var lastWide: List<Raw> = emptyList()
    private var lastTele: List<Raw> = emptyList()
    private var teleRect: RectF? = null
    private var theo = TheoXe(); private var leadMa = -1
    private fun iou(a: RectF, b: RectF): Float {
        val iw = minOf(a.right, b.right) - maxOf(a.left, b.left); val ih = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (iw <= 0f || ih <= 0f) return 0f
        val i = iw * ih
        return i / (a.width() * a.height() + b.width() * b.height() - i)
    }

    private val gpsL = object : LocationListener {
        override fun onLocationChanged(l: Location) { speedKmh = if (l.hasSpeed()) l.speed * 3.6f else -1f; speedAt = SystemClock.elapsedRealtime(); Trip.onLocation(l) }
        @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    fun init(c: Context) {
        if (inited) return
        app = c.applicationContext
        cfg = Cfg(app)
        pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
        try { tone = ToneGenerator(AudioManager.STREAM_MUSIC, 90) } catch (_: Throwable) {}
        Trip.init(app)
        if (cfg.voice) Voice.init(app)
        inited = true
    }

    fun ready() = inited

    /** 0.7.0: giới hạn tốc độ (SK Light hoặc chọn tay). */
    private val limits = LimitPick()
    private var wasOver = false
    /** Chạm một số giới hạn trên màn Lái xe (chạm lại số đang chọn tay thì về số của SK Light). */
    fun tapLimit(v: Int) { synchronized(limits) { limits.tap(v) } }
    /** Đổi mức báo "Gần" (0 sớm, 1 tiêu chuẩn, 2 muộn). */
    fun setSens(s: Int) { cfg.sens = s.coerceIn(0, 2); cfg.save() }

    fun note(s: String) { status = s; noteCb?.invoke(s) }

    /** Đổi CPU/GPU: dựng lại bộ nhận diện ở khung hình kế tiếp. */
    fun requestRebuild() { detFailed = false; rebuild = true }

    /** Bắt đầu một lần chạy nguồn mới: xóa số liệu làm mượt của nguồn cũ. */
    fun reset(name: String) {
        synchronized(lock) {
            theo = TheoXe(); leadMa = -1; smooth = -1f; lastT = 0L; fps = 0f; lastLevel = 0; calibN = 0; calibLog = 0f; calibHy = -1f; calibCh = -1f; hzs.clear(); autoN = 0; autoEst = -1f
            lastWide = emptyList(); lastTele = emptyList(); teleRect = null; frames = 0L; srcW = 0; srcH = 0; lastFrameAt = 0L; srcName = name; status = "Đang kết nối…"
        }
    }

    @SuppressLint("MissingPermission")
    fun startGps() {
        if (ContextCompat.checkSelfPermission(app, android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            lm?.removeUpdates(gpsL)
            lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, gpsL, android.os.Looper.getMainLooper())
        } catch (_: Exception) {}
    }

    fun stopGps() { try { lm?.removeUpdates(gpsL) } catch (_: Exception) {}; speedKmh = -1f }

    fun shutdown() {
        stopGps()
        try { detector?.close() } catch (_: Throwable) {}
        detector = null
    }

    /** Dựng bộ nhận diện ngay trên luồng xử lý (GPU cần tạo và chạy cùng một luồng). GPU lỗi thì lùi về CPU. */
    private fun ensureDetector(): ObjectDetector? {
        if (rebuild) { rebuild = false; try { detector?.close() } catch (_: Throwable) {}; detector = null }
        detector?.let { return it }
        if (detFailed) return null
        fun make(gpu: Boolean): ObjectDetector {
            val base = BaseOptions.builder().setModelAssetPath("det.tflite")
            if (gpu) base.setDelegate(Delegate.GPU)
            val opt = ObjectDetector.ObjectDetectorOptions.builder().setBaseOptions(base.build())
                .setRunningMode(RunningMode.IMAGE).setMaxResults(12).setScoreThreshold(0.35f)
                .setCategoryAllowlist(Kind.ALLOW).build()
            return ObjectDetector.createFromOptions(app, opt)
        }
        if (cfg.gpu) {
            try { detector = make(true); detGpu = true; return detector } catch (_: Throwable) { cfg.gpu = false }
        }
        try { detector = make(false); detGpu = false } catch (e: Throwable) { detFailed = true; note("Không nạp được mô hình nhận diện trên máy này: ${e.javaClass.simpleName}") }
        return detector
    }

    /**
     * Một khung hình ĐÃ ĐỨNG THẲNG (nguồn tự xoay). [camAt] = lúc khung hình về tới app (SystemClock.elapsedRealtime), dùng đo độ trễ.
     * Nguồn phải bỏ bớt khung khi còn đang xử lý khung trước (chỉ giữ khung mới nhất), để độ trễ không dồn lại.
     */
    fun feed(bmp: Bitmap, camAt: Long) {
        synchronized(lock) {
            try { analyze(bmp, camAt) } catch (_: Throwable) {}
        }
    }

    private fun analyze(bmp: Bitmap, camAt: Long) {
        frameNo++
        frames++
        srcW = bmp.width; srcH = bmp.height; lastFrameAt = SystemClock.elapsedRealtime()
        if (!status.startsWith("Không nạp")) status = "Đã nhận hình ${bmp.width}x${bmp.height}"
        val hot = cfg.thermal && (pm?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE
        if (hot && frameNo % 2 == 0) return // máy nóng: chỉ xử lý một nửa số khung hình
        val det = ensureDetector()
        if (det == null) {
            // Không nạp được mô hình nhận diện (máy không hỗ trợ): vẫn hiện hình camera và báo rõ, không để màn hình đen.
            val w0 = bmp.width.toFloat(); val h0 = bmp.height.toFloat()
            val now0 = SystemClock.elapsedRealtime()
            val car0 = Link.carSpeed(now0)
            val spd0 = Rules.pickSpeed(car0, if (now0 - speedAt < 4000) speedKmh else -1f)
            Link.send(app, cfg.link, 0, -1f, camAt, -1f)
            val fr0 = Frame(bmp, emptyList(), null, -1f, 0f, spd0, cfg.minDist(spd0), 0, 0f, 0f, cfg.horizon * h0, w0 / 2f + cfg.vx * w0, cfg.laneK,
                cfg.camH * Rules.focalPx(h0, cfg.vfov), false, hot, cfg.startKmh, 3, null, spdCar = car0 >= 0, rev = Link.reverse(now0), turn = Link.turn(now0))
            ui?.invoke(fr0); mirror?.invoke(fr0)
            return
        }
        val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
        val hy = cfg.horizon * h
        val vpx = w / 2f + cfg.vx * w
        // Hai kiểu nhìn, chạy xen kẽ từng khung hình khi bật "Nhìn xa":
        //  - toàn cảnh: dải ngang quanh chân trời (cao bằng nửa bề ngang hình: 40% trên, 60% dưới chân trời); vật gần hơn chừng 3 m bị cắt đáy.
        //  - nhìn xa ("ống nhòm"): ô nhỏ quanh điểm cuối đường, giữ gần nguyên độ nét. Mô hình thu mọi hình về 320 x 320 nên ô càng nhỏ thì
        //    vật ở xa càng to: ô rộng 1/3 hình (không dưới 320 điểm ảnh) cho vật xa to gấp 2 đến 3 lần so với toàn cảnh.
        val tele = cfg.tele && frameNo % 2 == 1
        var left = 0; var top = 0
        var src = bmp
        if (tele) {
            val cw = (bmp.width / 3).coerceAtLeast(320).coerceAtMost(bmp.width)
            val ch = (cw / 2).coerceAtMost(bmp.height)
            left = (vpx - cw / 2f).toInt().coerceIn(0, bmp.width - cw)
            top = (hy - ch * 0.4f).toInt().coerceIn(0, bmp.height - ch)
            src = Bitmap.createBitmap(bmp, left, top, cw, ch)
            teleRect = RectF(left.toFloat(), top.toFloat(), (left + cw).toFloat(), (top + ch).toFloat())
        } else if (cfg.roi) {
            val bandH = (bmp.width / 2).coerceAtMost(bmp.height)
            top = (cfg.horizon * bmp.height - bandH * 0.4f).toInt().coerceIn(0, bmp.height - bandH)
            if (bandH < bmp.height) src = Bitmap.createBitmap(bmp, 0, top, bmp.width, bandH)
        }
        if (!cfg.tele) { teleRect = null; lastTele = emptyList() }
        val t0 = SystemClock.elapsedRealtime()
        val res = try { det.detect(BitmapImageBuilder(src).build()) } catch (e: Throwable) {
            // GPU chạy lỗi giữa chừng: chuyển về CPU
            if (detGpu) { cfg.gpu = false; rebuild = true }
            return
        }
        val ms = (SystemClock.elapsedRealtime() - t0).toFloat()
        inferMs = if (inferMs == 0f) ms else inferMs * 0.8f + ms * 0.2f
        val laneK = cfg.laneK
        val fpx = Rules.focalPx(h, cfg.vfov)
        val hf = cfg.camH * fpx
        val kinds = cfg.kinds or 1
        // 1) gom vật mô hình thấy ở lần nhìn này (toạ độ đưa về hình đầy đủ)
        val found = ArrayList<Raw>()
        for (d in res.detections()) {
            val c = d.categories().firstOrNull() ?: continue
            val kind = Kind.of(c.categoryName())
            if (kind < 0) continue
            val bb = RectF(d.boundingBox())
            val cutB = bb.bottom > src.height - 3f
            // ô nhìn xa: vật bị mép ô cắt ngang (vật to, ở gần) thì bỏ, đã có lần nhìn toàn cảnh lo
            if (tele && (cutB || bb.left < 2f || bb.right > src.width - 2f)) continue
            bb.offset(left.toFloat(), top.toFloat())
            found.add(Raw(bb, c.categoryName(), kind, c.score(), cutB))
        }
        if (tele) lastTele = found else lastWide = found
        // ghép hai lần nhìn gần nhất: cùng một vật (khung chồng nhau nhiều) thì lấy khung của ô nhìn xa vì mép đáy chính xác hơn
        val raws = ArrayList<Raw>()
        for (t in lastTele) raws.add(Raw(RectF(t.r), t.name, t.kind, t.score, t.cut, tele))
        for (q in lastWide) if (lastTele.none { iou(it.r, q.r) > 0.3f }) raws.add(Raw(RectF(q.r), q.name, q.kind, q.score, q.cut, !tele))
        // 2) người ngồi trên xe máy / xe đạp: gộp vào xe thành một vật, đáy khung lấy ở bánh xe
        val gone = HashSet<Raw>()
        for (b in raws) if (b.kind == 1 || b.kind == 2) for (q in raws) if (q.kind == 3 && q !in gone) {
            val pad = b.r.width() * 0.3f
            if (q.r.centerX() > b.r.left - pad && q.r.centerX() < b.r.right + pad && q.r.bottom > b.r.top && q.r.top < b.r.bottom) { b.r.union(q.r); gone.add(q) }
        }
        // 3) lọc theo nhóm đang bật, tính khoảng cách, chọn vật dẫn đầu
        val boxes = ArrayList<Box>(); val vats = ArrayList<Vat>(); val cua = HashMap<Vat, Box>()
        var cw = 0f // tự kiểm tra cân chỉnh: tỉ số (mét theo chân trời) / (mét theo bề ngang ô tô 1,8 m) của ô tô nhìn từ sau rõ nhất
        for (q in raws) {
            if (q in gone || (kinds shr q.kind) and 1 == 0) continue
            val bb = q.r
            val below = bb.bottom - hy
            val dist = Rules.distance(cfg.camH, fpx, below)
            val bx = Box(bb, q.name, q.kind, q.score, Rules.fromBumper(dist, cfg.front))
            boxes.add(bx)
            if (dist > 0f && dist < 150f) {
                // lệch tim làn mình bao nhiêu mét, theo hai mép đã căn (nửa làn 1,75 m); TheoXe chọn xe phía trước ở dưới
                val vt = Vat(bb.left, bb.top, bb.right, bb.bottom, q.kind, dist, (bb.centerX() - vpx) / (laneK * below) * 1.75f, q.moi)
                vats.add(vt); cua[vt] = bx
            }
            // ô tô con nhìn từ sau / trước (khung gần vuông), không chạm mép hình, đủ to: bề ngang thật khoảng 1,8 m
            val asp = bb.width() / bb.height().coerceAtLeast(1f)
            if (q.name == "car" && q.score > 0.5f && bb.width() > 28f && asp > 0.9f && asp < 1.5f && bb.left > 3f && bb.right < w - 3f && !q.cut) {
                // chân trời suy từ chính xe này (không phụ thuộc tiêu cự; làm cả khi chân trời hiện tại sai hẳn); giữ 60 mẫu gần nhất, lấy trung vị
                hzs.add(Rules.horizonFromCar(bb.bottom, bb.width(), cfg.camH) / h); if (hzs.size > 60) hzs.removeAt(0)
                if (below > 2f && dist < 150f) cw = cfg.camH * bb.width() / (1.8f * below)
            }
        }
        if (cw > 0f) { val lg = ln(cw); calibLog = if (calibN == 0) lg else calibLog * 0.9f + lg * 0.1f; if (calibN < 1000) calibN++ }
        if (cfg.camH != calibCh) hzs.clear()   // mẫu chân trời chỉ phụ thuộc độ cao camera
        if (cfg.horizon != calibHy || cfg.camH != calibCh) { calibHy = cfg.horizon; calibCh = cfg.camH; calibN = 0; calibLog = 0f } // vừa cân chỉnh lại: đo lại từ đầu
        // lệch quá 40% sau ít nhất 20 lần thấy ô tô thì nhắc cân chỉnh lại
        autoN = hzs.size
        autoEst = if (hzs.size >= 20) hzs.sorted()[hzs.size / 2] else -1f
        if (cfg.autoH && autoEst in 0.2f..0.8f && abs(autoEst - cfg.horizon) > 0.012f) { cfg.horizon = autoEst; hzs.clear(); autoN = 0 }   // tự căn: lệch hơn 1,2% chiều cao hình thì đặt lại, rồi thu mẫu mới
        val calibFlag = if (calibN < 20) 0 else if (calibLog > 0.34f) 1 else if (calibLog < -0.34f) 2 else 0
        val now = SystemClock.elapsedRealtime()
        if (lastT != 0L) { val f = 1000f / (now - lastT).coerceAtLeast(1); fps = if (fps == 0f) f else fps * 0.8f + f * 0.2f }
        lastT = now
        val carKmh = Link.carSpeed(now)
        val spd = Rules.pickSpeed(carKmh, if (now - speedAt < 4000) speedKmh else -1f)   // 0.7.4: tốc độ xe từ SK Light (hộp CAN) trước, GPS sau
        theo.nhin(vats, spd, now); val dau = theo.chon(vats)          // 0.8.2: theo từng xe qua nhiều hình, bỏ xe ngược chiều sắp lướt qua bên trái
        val l = dau?.let { cua[it] }; val ma = dau?.ma ?: -1
        val doiXe = ma != leadMa; leadMa = ma          // đổi sang xe khác thì không trộn số mét của xe cũ
        smooth = if (l == null) -1f else if (smooth < 0f || doiXe) l.dist else smooth * 0.6f + l.dist * 0.4f
        // sai số ước lượng: đáy khung lệch khoảng 2 điểm ảnh thì khoảng cách lệch bấy nhiêu
        val err = if (l == null) 0f else (smooth * 2f / (l.r.bottom - hy).coerceAtLeast(2f)).coerceAtLeast(1f)
        val rev = Link.reverse(now)
        val start = cfg.startKmh
        val minD = cfg.minDist(spd)
        // "Gần": còn cách mức tối thiểu chưa tới 15% (ít nhất 5 m); mức báo sớm / muộn đổi phần cộng thêm này
        val sens = cfg.sens
        val level = Rules.levelDrive(if (l == null) -1f else smooth, minD, sens, rev)
        val (lim, limSrc) = synchronized(limits) { limits.pick(Link.limit(now), Link.limitSure) }
        val over = spd > 0f && baoQuaTocDo(spd, lim, limSrc)
        // Giọng đọc (0.7.0): đọc khi trạng thái xấu đi. Không đọc được (tắt, máy không có giọng Việt) thì giữ tiếng bíp như cũ khi quá gần.
        val said = if (cfg.voice) {
            Speak.phrase(lastLevel, level, l?.kind ?: 0, wasOver, over, lim)?.let { Voice.say(it, now) } ?: false
        } else false
        val voiceOn = cfg.voice && Voice.ok
        if (level == 3 && cfg.beep && !said && !voiceOn && (lastLevel != 3 || now - lastBeep > 2000)) { lastBeep = now; try { tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220) } catch (_: Throwable) {} }
        // có giọng đọc: vẫn nhắc bằng tiếng bíp nếu xe phía trước quá gần kéo dài (mỗi 2 giây, sau câu đọc đầu)
        if (level == 3 && cfg.beep && voiceOn && !said && lastLevel == 3 && now - lastBeep > 2500) { lastBeep = now; try { tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 160) } catch (_: Throwable) {} }
        if (said) lastBeep = now
        lastLevel = level; wasOver = over
        Trip.feed(spd, level, if (l == null) -1f else smooth, if (limSrc == 3) 0 else lim)
        Link.send(app, cfg.link, level, smooth, camAt, minD)
        val fr = Frame(bmp, boxes, l, smooth, err, spd, minD, level, fps, inferMs, hy, vpx, laneK, hf, detGpu, hot, start, calibFlag, teleRect, lim, limSrc, over, sens, spdCar = carKmh >= 0, rev = rev, turn = Link.turn(now))
        ui?.invoke(fr)
        mirror?.invoke(fr)
    }
}
