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
import kotlin.concurrent.thread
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
    /** Hình camera mới nhất, hiện ngay không chờ nhận diện (0.8.3). Các khung nhận diện vẽ đè lên theo [Frame] gần nhất. */
    private val khung = KhungHinh<Bitmap>(6)
    val hinh: Bitmap? get() = khung.dangHien
    /** Có hình camera mới để vẽ lại: màn đang mở, và màn chiếu sang SK Light. */
    @Volatile var hinhMoi: (() -> Unit)? = null
    @Volatile var hinhMoiGuong: (() -> Unit)? = null
    /** Số hình camera mỗi giây và cách lấy hình, để xem ở Cài đặt. */
    @Volatile var camFps = 0f
    @Volatile var kieu = ""
    @Volatile private var camAt = 0L
    private var nhin: Thread? = null
    /** Khung trống để nguồn ghi hình vào, dùng xoay vòng. */
    fun khungTrong(w: Int, h: Int): Bitmap = khung.lay({ it.width == w && it.height == h }) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }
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
    /** Kết quả gần nhất của từng kiểu nhìn; vật mờ của mấy lần nhìn gần đây. */
    private class LanNhin(val kieu: Int, val luot: Int, val ds: List<Raw>)
    private val nho = ArrayList<LanNhin>(); private val moGan = ArrayList<List<Raw>>()
    private var teleRect: RectF? = null
    private val lechLan = LechLan()
    private var theo = TheoXe(); private var xeSat = false
    /** Bản thử: xem từng lần nhận diện, và ép tốc độ khi phát lại video. */
    @Volatile var soi: ((String) -> Unit)? = null
    @Volatile var soiLech: ((String) -> Unit)? = null
    @Volatile var epTocDo = -1
    /** Số mét tới xe gần nhất trước mũi, 99 = trống. */
    @Volatile var xeGan = 99f; private set
    private var soDang: SoCan? = null
    private val canLai = CanLai(); private var canKhoa = ""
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
        cfg = Cfg(app); LanMay.khoi(app)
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
            lechLan.xoa(); theo = TheoXe(); xeSat = false; smooth = -1f; lastT = 0L; fps = 0f; lastLevel = 0; calibN = 0; calibLog = 0f; calibHy = -1f; calibCh = -1f; hzs.clear(); autoN = 0; autoEst = -1f
            nho.clear(); moGan.clear(); teleRect = null; frames = 0L; srcW = 0; srcH = 0; lastFrameAt = 0L; khung.xoa(); camFps = 0f; kieu = ""; srcName = name; status = "Đang kết nối…"
        }
        LanMay.lamLai()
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
        khung.xoa()
        synchronized(lock) { try { detector?.close() } catch (_: Throwable) {}; detector = null }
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
                .setRunningMode(RunningMode.IMAGE).setMaxResults(20).setScoreThreshold(DIEM_MO)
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
     * Hình hiện ngay; bộ nhận diện chạy ở luồng riêng, rảnh thì lấy hình mới nhất nên độ trễ không dồn lại.
     */
    fun feed(bmp: Bitmap, camAt: Long) {
        val now = SystemClock.elapsedRealtime()
        if (lastFrameAt != 0L) { val f = 1000f / (now - lastFrameAt).coerceAtLeast(1); camFps = if (camFps == 0f) f else camFps * 0.9f + f * 0.1f }
        frames++; srcW = bmp.width; srcH = bmp.height; lastFrameAt = now; this.camAt = camAt
        khung.dua(bmp, camAt)
        hinhMoi?.invoke(); hinhMoiGuong?.invoke()
        LanMay.coHinh()
        if (nhin == null) nhin = thread(isDaemon = true, name = "nhan-dien") { android.os.Process.setThreadPriority(5); nhanDien() }          // nhường máy cho việc hiện hình
    }

    /** 0.9.0, cho phần nhận làn: mượn hình đang hiện, tốc độ thật lúc này (-1 chưa có), máy có đang nóng không. */
    fun muonHinh() = khung.muon()
    fun traHinh() = khung.traLai()
    fun tocDoThat(): Float { val now = SystemClock.elapsedRealtime(); return Rules.pickSpeed(xeKmh(now), if (now - speedAt < 4000) speedKmh else -1f) }
    val nong get() = hot
    /** Bản thử: xem từng lần nhìn làn. */
    @Volatile var soiLan: ((FloatArray, Float) -> Unit)? = null

    private fun xeKmh(ms: Long) = if (epTocDo >= 0) epTocDo else Link.carSpeed(ms)
    private fun nhanDien() {
        while (true) {
            val b = khung.nhan(1000) ?: continue
            val t0 = SystemClock.elapsedRealtime(); hot = cfg.thermal && (pm?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE
            synchronized(lock) { try { analyze(b, camAt) } catch (_: Throwable) {} }
            khung.xong(b)
            if (hot) Thread.sleep((SystemClock.elapsedRealtime() - t0).coerceIn(20, 1000)) // máy nóng: nghỉ bằng thời gian vừa làm
        }
    }
    @Volatile private var hot = false

    private fun analyze(bmp: Bitmap, camAt: Long) {
        frameNo++
        if (!status.startsWith("Không nạp")) status = "Đã nhận hình ${bmp.width}x${bmp.height}"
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
        val net = (w / 1280f).coerceAtLeast(1f)          // hình nét hơn 1280 thì sai số tính bằng điểm ảnh cũng to theo
        val tu = if (cfg.autoH) LanMay.tuCan else null
        val sc = soCan(cfg.horizon, cfg.vx, cfg.laneK, cfg.camH, cfg.vfov, if (cfg.autoH && canLai.hz > 0f) canLai.hz * h else -1f, tu, w, h)
        val hy = sc.hy; val vpx = sc.vpx
        soDang?.let { if (abs(it.hf / sc.hf - 1f) > 0.03f || abs(it.hoc - sc.hoc) > 0.006f * h && it.hoc >= 0f || (it.fXa / sc.fXa - 1f).let { x -> abs(x) > 0.03f }) { theo = TheoXe(); soDang = sc } } ?: run { soDang = sc }          // thước vừa đổi: số mét nhảy một nấc, không được hiểu là xe trước đang lao lại
        // Ba kiểu nhìn, chạy xen kẽ từng khung hình (0.9.4: giữa, toàn cảnh, giữa, nhìn xa). Mô hình ép mọi hình về ô vuông 320 x 320, nên ô nhìn càng nhỏ và càng vuông thì xe càng rõ:
        //  - giữa: ô vuông quanh tim đường, rộng nửa hình, xe không bị bóp méo. Trên video đêm nhận được 79% ô tô, trước đây (chỉ toàn cảnh và nhìn xa) 52%.
        //  - toàn cảnh: dải ngang quanh chân trời (cao bằng nửa bề ngang hình: 40% trên, 60% dưới chân trời), lo hai bên và xe to ở sát.
        //  - nhìn xa ("ống nhòm"): ô nhỏ quanh điểm cuối đường, giữ gần nguyên độ nét cho xe ở xa.
        val kieuN = kieuNhin(frameNo, cfg.tele, xeSat); val tele = kieuN == NHIN_XA
        var left = 0; var top = 0
        var src = bmp
        val bandH = (bmp.width / 2).coerceAtMost(bmp.height); val bandT = (hy - bandH * 0.4f).toInt().coerceIn(0, bmp.height - bandH)
        if (tele) {
            val cw = (bmp.width / 3).coerceAtLeast(320).coerceAtMost(bmp.width)
            val ch = (cw / 2).coerceAtMost(bmp.height)
            left = (vpx - cw / 2f).toInt().coerceIn(0, bmp.width - cw)
            top = (hy - ch * 0.4f).toInt().coerceIn(0, bmp.height - ch)
            src = Bitmap.createBitmap(bmp, left, top, cw, ch)
            teleRect = RectF(left.toFloat(), top.toFloat(), (left + cw).toFloat(), (top + ch).toFloat())
        } else if (kieuN == NHIN_GIUA) {
            left = (vpx - bandH / 2f).toInt().coerceIn(0, bmp.width - bandH); top = bandT
            src = Bitmap.createBitmap(bmp, left, top, bandH, bandH)
        } else if (cfg.roi) {
            top = bandT
            if (bandH < bmp.height) src = Bitmap.createBitmap(bmp, 0, top, bmp.width, bandH)
        }
        if (!cfg.tele) teleRect = null
        val t0 = SystemClock.elapsedRealtime()
        val res = try { det.detect(BitmapImageBuilder(src).build()) } catch (e: Throwable) {
            // GPU chạy lỗi giữa chừng: chuyển về CPU
            if (detGpu) { cfg.gpu = false; rebuild = true }
            return
        }
        val ms = (SystemClock.elapsedRealtime() - t0).toFloat()
        LanMay.xongXe(t0 + ms.toLong())
        inferMs = if (inferMs == 0f) ms else inferMs * 0.8f + ms * 0.2f
        val laneK = sc.laneK
        val fpx = sc.fXa
        val hf = sc.hf
        val lk = if (tu == null) null else LanMay.ket?.takeIf { t0 - it.luc < 1900 }?.let { it.dich((t0 - it.luc) / 1000f) }          // vạch làn còn mới, dời theo quãng xe đã đi từ lúc chụp
        val kinds = cfg.kinds or 1
        val tocDo = Rules.pickSpeed(xeKmh(t0), if (t0 - speedAt < 4000) speedKmh else -1f)
        val spd0 = tocDo
        val khoaCan = "${cfg.src} ${cfg.horizon} ${cfg.camH} ${cfg.vfov}"          // người dùng vừa căn lại hoặc đổi camera: học lại từ đầu
        LanMay.kiemCan()
        if (khoaCan != canKhoa) { if (canKhoa.isEmpty()) canLai.nho(cfg.hoc) else { canLai.xoa(); cfg.luuHoc(-1f) }; canKhoa = khoaCan }
        // 1) gom vật mô hình thấy ở lần nhìn này (toạ độ đưa về hình đầy đủ)
        val found = ArrayList<Raw>(); val mo = ArrayList<Raw>(); val vuaThay = moGan.flatten() + nho.flatMap { it.ds }
        for (d in res.detections()) {
            val c = d.categories().firstOrNull() ?: continue
            val kind = Kind.of(c.categoryName())
            if (kind < 0) continue
            val bb = RectF(d.boundingBox())
            val cutB = bb.bottom > src.height - 3f
            // ô nhìn xa: vật bị mép ô cắt ngang (vật to, ở gần) thì bỏ, đã có lần nhìn toàn cảnh lo
            if (tele && biCat(bb.left, bb.right, bb.bottom, src.width.toFloat(), src.height.toFloat())) continue
            // ô giữa: vật bị mép trái / phải của ô cắt thì bỏ, lần nhìn toàn cảnh thấy trọn (mép ô trùng mép hình thì giữ)
            if (kieuN == NHIN_GIUA && (left > 0 && bb.left < 0.02f * src.width || left + src.width < bmp.width && bb.right > 0.98f * src.width)) continue
            bb.offset(left.toFloat(), top.toFloat())
            if (kind == 0 && khungMa(bb.left, bb.top, bb.right, bb.bottom, hy, w, h, tocDo, sc.camH)) continue
            // vật mờ (hay gặp ban đêm): chỉ nhận khi mấy lần nhìn vừa rồi cũng thấy ở đúng chỗ đó
            if (c.score() < DIEM_CHAC && vuaThay.none { (it.kind == 0) == (kind == 0) && iou(it.r, bb) > 0.3f }) { mo.add(Raw(bb, c.categoryName(), kind, c.score(), cutB)); continue }
            found.add(Raw(bb, c.categoryName(), kind, c.score(), cutB))
        }
        moGan.add(mo); while (moGan.size > 3) moGan.removeAt(0)
        // ghép với các lần nhìn vừa rồi của hai kiểu kia: cùng một vật thì lấy khung mới nhất, riêng toàn cảnh nhường ô giữa và ô nhìn xa vì hai ô đó rõ hơn
        nho.removeAll { it.kieu == kieuN || frameNo - it.luot > 3 }
        val nay = if (kieuN == NHIN_TOAN) found.filter { q -> nho.none { n -> n.ds.any { iou(it.r, q.r) > 0.3f } } } else found
        val cu = nho.map { n -> LanNhin(n.kieu, n.luot, n.ds.filter { q -> nay.none { iou(it.r, q.r) > 0.3f } }) }
        nho.clear(); nho.addAll(cu); nho.add(LanNhin(kieuN, frameNo, nay))
        val raws = ArrayList<Raw>()
        for (n in nho) for (q in n.ds) raws.add(Raw(RectF(q.r), q.name, q.kind, q.score, q.cut, n.luot == frameNo))
        // một xe bị nhận thành hai (ô tô và xe tải, cả xe và nửa trên): giữ một, ưu tiên khung có đáy thấp hơn (gần hơn) trừ khi quá mờ
        raws.sortByDescending { it.score }
        var a = 0
        while (a < raws.size) { var b = a + 1; while (b < raws.size) { val m = raws[a]; val n = raws[b]
            if (m.kind == 0 && n.kind == 0 && cungXe(m.r.left, m.r.top, m.r.right, m.r.bottom, n.r.left, n.r.top, n.r.right, n.r.bottom)) {
                if (n.r.bottom > m.r.bottom && n.score > 0.6f * m.score) raws[a] = Raw(n.r, m.name, 0, m.score, n.cut, n.moi)
                raws.removeAt(b)
            } else b++ }; a++ }
        // một xe vừa bị gọi là ô tô vừa bị gọi là xe máy (khung gần như trùng): giữ tên chắc hơn
        a = 0
        while (a < raws.size) { val m = raws[a]; raws.subList(a + 1, raws.size).removeAll { n -> (m.kind == 0) != (n.kind == 0) && m.kind < 3 && n.kind < 3 && iou(m.r, n.r) > 0.65f }; a++ }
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
            // ô tô con nhìn từ sau / trước (khung gần vuông), không chạm mép hình: bề ngang thật khoảng 1,8 m
            val asp = bb.width() / bb.height().coerceAtLeast(1f)
            val nhinSau = bb.width() > 22f * net && asp > 0.9f && asp < 1.5f && bb.left > 3f && bb.right < w - 3f && !q.cut
            val sau = nhinSau && q.name == "car" && q.score > 0.5f
            val hoc = sc.hoc
            // ở xa ô tô con hay bị gọi nhầm là xe tải: chưa học được chân trời thì vẫn đo theo bề ngang, lấy 2,2 m là giữa ô tô con và xe tải
            val tenDung = suaTen(q.name, bb.width(), bb.height(), Rules.distance(sc.caoXa, fpx, bb.bottom - (if (hoc >= 0f) hoc else hy)), abs(bb.centerX() - vpx) < 0.12f * w, q.cut || bb.left < 3f || bb.right > w - 3f, fpx)
            val rongDo = if (sau) bb.width() else if (nhinSau && q.kind == 0 && hoc < 0f) bb.width() * 1.8f / (if (tenDung == "car") 1.8f else 2.2f) else -1f
            val dist0 = metXa(bb.bottom, sc.goc, hoc, rongDo, sc.camH, sc.f, sc.caoXa, sc.fXa)
            val dist = if (tenDung == "car" && dist0 > 0f) metCham(dist0, bb.width(), asp, (bb.centerX() - vpx) / fpx * dist0, spd0, fpx) else if (q.kind == 0 && dist0 > 0f && !q.cut && bb.left > 3f && bb.right < w - 3f) metRong(dist0, bb.width(), tenDung, abs(bb.centerX() - vpx) < 0.12f * w, fpx) else dist0
            val duoi = if (dist > 0f) hf / dist else below          // số điểm ảnh dưới chân trời ứng với khoảng cách này, để tính lệch làn
            val bx = Box(bb, tenDung, q.kind, q.score, Rules.fromBumper(dist, cfg.front))
            boxes.add(bx)
            if (dist > 0f && dist < 150f) {
                // lệch tim làn mình bao nhiêu mét, theo hai mép đã căn (nửa làn 1,75 m); TheoXe chọn xe phía trước ở dưới
                // 0.9.1: vạch làn chắc thì tính theo vạch thật, đường cong cũng đúng
                val lt = (bb.centerX() - vpx) / (laneK * duoi) * 1.75f; val lv = if (lk == null) null else lechLan(lk, tu!!.cam, bb.centerX(), bb.bottom, w, h)
                val lech = if (lv == null) lt else lt + (lv - lt) * ((minOf(lk!!.pTrai, lk.pPhai) - 0.5f) / 0.2f).coerceIn(0f, 1f)
                val vt = Vat(bb.left, bb.top, bb.right, bb.bottom, q.kind, dist, lech, q.moi, tenDung, q.score, bb.left < 0.01f * w || bb.right > 0.99f * w, bb.width() * dist / fpx, (bb.left < 0.03f * w) != (bb.right > 0.97f * w))
                vats.add(vt); cua[vt] = bx
            }
            if (sau && q.moi) {
                if (tocDo > 15f && tu != null) LanMay.thayXe((bb.bottom - tu.cam.cy * h) / net, bb.width() / net)
                if (tocDo > 15f) canLai.them(Rules.horizonFromCar(bb.bottom, bb.width(), cfg.camH) / h, bb.width() / w, cfg.horizon, t0)
                if (canLai.hz > 0f) LanMay.soChanTroi(canLai.hz)
                // chân trời suy từ chính xe này (không phụ thuộc tiêu cự; làm cả khi chân trời hiện tại sai hẳn); giữ 60 mẫu gần nhất, lấy trung vị
                hzs.add(Rules.horizonFromCar(bb.bottom, bb.width(), cfg.camH) / h); if (hzs.size > 60) hzs.removeAt(0)
                if (canLai.hz < 0f && tu == null && below > 2f && dist < 150f) cw = cfg.camH * bb.width() / (1.8f * below)
            }
        }
        xeGan = vats.filter { abs(it.x) < 1.8f }.minOfOrNull { it.dist } ?: 99f
        if (tu != null) calibN = 0          // đã tự căn xong thì không nhắc căn lại
        if (cw > 0f) { val lg = ln(cw); calibLog = if (calibN == 0) lg else calibLog * 0.9f + lg * 0.1f; if (calibN < 1000) calibN++ }
        if (cfg.camH != calibCh) hzs.clear()   // mẫu chân trời chỉ phụ thuộc độ cao camera
        if (cfg.horizon != calibHy || cfg.camH != calibCh) { calibHy = cfg.horizon; calibCh = cfg.camH; calibN = 0; calibLog = 0f } // vừa cân chỉnh lại: đo lại từ đầu
        // lệch quá 40% sau ít nhất 20 lần thấy ô tô thì nhắc cân chỉnh lại
        autoN = hzs.size
        autoEst = if (hzs.size >= 20) hzs.sorted()[hzs.size / 2] else -1f
        if (canLai.hz > 0f && abs(canLai.hz - cfg.hoc) > 0.003f) cfg.luuHoc(canLai.hz)
        val calibFlag = if (calibN < 20) 0 else if (calibLog > 0.34f) 1 else if (calibLog < -0.34f) 2 else 0
        val now = SystemClock.elapsedRealtime()
        if (lastT != 0L) { val f = 1000f / (now - lastT).coerceAtLeast(1); fps = if (fps == 0f) f else fps * 0.8f + f * 0.2f }
        lastT = now
        val carKmh = xeKmh(now)
        val spd = Rules.pickSpeed(carKmh, if (now - speedAt < 4000) speedKmh else -1f)   // 0.7.4: tốc độ xe từ SK Light (hộp CAN) trước, GPS sau
        theo.nhin(vats, spd, now); val dau = theo.chon(vats); soi?.invoke("km $spd " + arrayOf("GIUA", "TOAN", "XA")[kieuN] + " chon ${dau?.ma} ${dau?.loc} | " + vats.joinToString(" ; ") { "${it.ma}${if (it.moi) "*" else ""}${if (it.du) "" else "?"}${if (it.nguoc) "N" else ""} ${it.ten}>${it.tenChac} ${"%.2f".format(it.diem)} d${"%.1f".format(it.dist)} x${"%.1f".format(it.x)} [${it.l.toInt()},${it.t.toInt()},${it.r.toInt()},${it.b.toInt()}]" })          // 0.8.2: theo từng xe qua nhiều hình, bỏ xe ngược chiều sắp lướt qua bên trái
        val l = dau?.let { d -> val met = Rules.fromBumper(d.loc, cfg.front); val r = RectF(d.l, d.t, d.r, d.b)
            Box(r, d.tenChac, d.loai, cua[d]?.score ?: d.diem, met).also { n -> val i = boxes.indexOf(cua[d]); if (i >= 0) boxes[i] = n else boxes.add(n) } }
        smooth = l?.dist ?: -1f          // đã lọc trong TheoXe
        xeSat = l != null && l.r.bottom > hy + 0.8f * 0.6f * (w / 3f).coerceAtLeast(320f) / 2f
        // sai số ước lượng: đáy khung lệch khoảng 2 điểm ảnh thì khoảng cách lệch bấy nhiêu
        val err = if (l == null) 0f else (smooth * 2f * net / (l.r.bottom - hy).coerceAtLeast(2f)).coerceAtLeast(1f)
        val rev = Link.reverse(now)
        val start = cfg.startKmh
        val minD = cfg.minDist(spd)
        // vàng: gần hơn mức tối thiểu; đỏ: dưới 1,2 giây hoặc đang áp sát nhanh (xem Rules.level)
        val sens = cfg.sens
        val mucCach = Rules.levelDrive(if (l == null) -1f else smooth, minD, sens, rev, spd, lastLevel)
        val level = mucRoLan(gopMuc(mucCach, dau?.apSat ?: 0), tu != null || !cfg.autoH || cfg.lan == 2, dau?.apSat ?: 0, l?.kind ?: 0, dau?.x ?: 0f)          // 0.8.5: đang áp sát nhanh thì báo sớm hơn
        val (lim, limSrc) = synchronized(limits) { limits.pick(Link.limit(now), Link.limitSure) }
        val over = spd > 0f && baoQuaTocDo(spd, lim, limSrc)
        // Lệch làn (0.9.5): cần camera đã tự căn xong thì số mét tới vạch mới đúng
        val lech = lechLan.nhin(if (LanMay.tuCan == null || rev) null else LanMay.ket, spd, cfg.lech, Link.turn(now), now)
        soiLech?.invoke("lech $lech vua ${lechLan.vua} trai ${lechLan.con[0]} phai ${lechLan.con[1]} can ${LanMay.tuCan != null} p ${LanMay.ket?.pTrai} ${LanMay.ket?.pPhai}")
        // Giọng đọc (0.7.0): đọc khi trạng thái xấu đi. Không đọc được (tắt, máy không có giọng Việt) thì giữ tiếng bíp như cũ khi quá gần.
        val said = if (cfg.voice) {
            Speak.phrase(lastLevel, level, l?.kind ?: 0, wasOver, over, lim)?.let { Voice.say(it, now) } ?: false
        } else false
        val voiceOn = cfg.voice && Voice.ok
        if (level == 3 && cfg.beep && !said && !voiceOn && (lastLevel != 3 || now - lastBeep > 2000)) { lastBeep = now; try { tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220) } catch (_: Throwable) {} }
        // có giọng đọc: vẫn nhắc bằng tiếng bíp nếu xe phía trước quá gần kéo dài (mỗi 2 giây, sau câu đọc đầu)
        if (level == 3 && cfg.beep && voiceOn && !said && lastLevel == 3 && now - lastBeep > 2500) { lastBeep = now; try { tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 160) } catch (_: Throwable) {} }
        if (said) lastBeep = now
        // xe phía trước quá gần quan trọng hơn: lúc đó không nói thêm về làn
        if (lechLan.vua && level != 3 && !said) {
            val doc = cfg.voice && Voice.say(if (lech == 1) "Lệch làn trái" else "Lệch làn phải", now)
            if (!doc && cfg.beep && !voiceOn) try { tone?.startTone(ToneGenerator.TONE_PROP_ACK, 250) } catch (_: Throwable) {}
        }
        lastLevel = level; wasOver = over
        Trip.feed(spd, level, if (l == null) -1f else smooth, if (limSrc == 3) 0 else lim)
        Link.send(app, cfg.link, level, smooth, camAt, minD, lech)
        val fr = Frame(bmp, boxes, l, smooth, err, spd, minD, level, fps, inferMs, if (sc.hoc >= 0f) sc.hoc else hy, vpx, laneK, hf, detGpu, hot, start, calibFlag, teleRect, lim, limSrc, over, sens, spdCar = carKmh >= 0, rev = rev, turn = Link.turn(now), toi = if (rev) Float.NaN else dau?.toi ?: Float.NaN, som = level != mucCach, lech = lech)
        ui?.invoke(fr)
        mirror?.invoke(fr)
    }
}
