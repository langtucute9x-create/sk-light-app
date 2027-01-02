package vn.sklight.driver

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * 0.9.0: chạy mô hình nhận làn ở một luồng riêng, ưu tiên thấp hơn nhận xe, chỉ khi có màn đang xem. Lỗi gì ở đây cũng chỉ mất vạch làn, nhận xe và cảnh báo không bị ảnh hưởng.
 */
object LanMay {
    private const val TEP = "lan32.onnx"; private const val BAN = 1          // đổi mô hình thì tăng BAN
    @Volatile var ket: KetLan? = null; private set
    @Volatile var cam = CamLan(0.5f, 0.5f, 0.6f); private set
    /** Dòng trạng thái ở Cài đặt; số lần nhìn làn mỗi giây. */
    @Volatile var tinh = "Đang chờ hình camera"; private set
    @Volatile var fps = 0f; private set
    /** 0.9.1: kết quả tự căn dùng cho khoảng cách và chọn xe, null = chưa căn xong hoặc phần nhận làn đang tắt. */
    @Volatile var tuCan: TuCan? = null; private set
    /** Hai hình vừa so cách nhau bao nhiêu mili giây. */
    @Volatile var cach = 0L; private set
    private val cao = CaoCam()
    /** Vừa thấy một ô tô con từ phía sau: đáy khung thấp hơn chân trời [duoi], khung rộng [rong] (điểm ảnh, hình rộng 1280). */
    fun thayXe(duoi: Float, rong: Float) = synchronized(cao) { cao.them(duoi, rong) }
    fun tinhCan(): String {
        fun s(x: Float) = "%.1f".format(x).replace('.', ',')
        val t = tuCan
        return if (!Engine.cfg.autoH) "Tự căn đang tắt" else if (t != null) "Đã tự căn: chân trời ${Math.round(t.cam.cy * 100)}%, hướng ${s((t.cam.cx - 0.5f) * 100)}%" + (if (t.cao > 0f) ", camera cao ${s(t.cao)} m" else "") + (if (t.thuoc < 0f) ". Chưa có tốc độ xe nên chưa chỉnh được thước đo mét" else "")
            else if (hien || nhip.tam) "Đang tự căn: chạy thẳng trên 20 km/h ở đường có vạch làn, khoảng một phút" else "Chưa tự căn được vì phần nhận làn không chạy. App vẫn tự chỉnh chân trời theo ô tô"
    }
    @Volatile var hien = false; private set
    private lateinit var app: Context
    private var luong: Thread? = null
    @Volatile private var nhip = NhipLan(2, -1)
    @Volatile private var doi = 0          // tăng lên thì luồng làn bắt đầu lại từ đầu (đổi camera, đổi cài đặt)
    private val sp by lazy { app.getSharedPreferences("skdriver", Context.MODE_PRIVATE) }

    fun khoi(c: Context) { app = c }          // gọi trước mọi hàm khác, lúc Engine khởi động
    /** Gọi mỗi khi có hình camera; lần đầu thì dựng luồng. */
    fun coHinh() { if (luong == null) { dat(); luong = thread(isDaemon = true, name = "nhan-lan") { android.os.Process.setThreadPriority(8); while (true) try { vong() } catch (e: Throwable) { ket = null; hien = false; tinh = "Không chạy được trên máy này (${e.javaClass.simpleName})"; val d = doi; while (d == doi) Thread.sleep(500) } } } }
    /** Vừa nhận xe xong một hình: để biết nhận xe có bị chậm đi không. */
    fun xongXe(luc: Long) = nhip.xe(luc)
    /** Nguồn hình vừa chạy lại từ đầu. */
    fun lamLai() { ket = null; doi++ }
    /** Người dùng vừa đổi Tự động / Bật / Tắt. */
    fun doiCheDo() { sp.edit().remove("lanDo").putInt("lanDang", 0).apply(); if (luong != null) dat(); ket = null; doi++ }
    private fun khoaDo() = "$BAN ${BuildConfig.VERSION_CODE}"
    private fun dat() {
        val nho = (sp.getString("lanDo", "") ?: "").split('|').let { if (it.size == 2 && it[0] == khoaDo()) it[1].toInt() else -1 }
        nhip = NhipLan(Engine.cfg.lan, nho, Engine.cfg.autoH && !daCan())
    }
    /** Lần trước đã căn xong cả hướng lẫn thước với đúng camera và số căn tay này. */
    private fun daCan(): Boolean { val s = (sp.getString("lanCam${Engine.cfg.src}", "") ?: "").split('|'); return s.size == 7 && s[0] == khoaCam() && s[4] == "1" && (s[5].toFloatOrNull() ?: -1f) > 0f }
    private fun tat(s: String) { nghi(s); tuCan = null }          // không chạy nữa thì không biết camera có bị xê dịch không: về cách đo cũ
    private fun nghi(s: String) { hien = false; ket = null; fps = 0f; tinh = s }

    private fun vong() {
        val d = doi; val cfg = Engine.cfg; val nh = nhip
        if (cfg.lan == 2) { tat("Đang tắt"); while (d == doi) Thread.sleep(500); return }
        if (sp.getInt("lanDangBan", 0) != BuildConfig.VERSION_CODE) sp.edit().putInt("lanDangBan", BuildConfig.VERSION_CODE).putInt("lanDang", 0).commit()
        if (sp.getInt("lanDang", 0) >= 2) { tat("Đã tắt vì app từng dừng đột ngột ở phần này. Cập nhật bản mới thì app thử lại"); while (d == doi) Thread.sleep(500); return }
        val am = app.getSystemService(ActivityManager::class.java); val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        if (mi.totalMem < 2_500_000_000L) { tat("Máy ít RAM nên tự tắt để dành sức cho nhận xe"); while (d == doi) Thread.sleep(500); return }
        var daNap = false
        while (!nh.chay && d == doi) {
            if (!nh.yeu) tinh = "Đang đo sức máy"
            else if (!daNap && Engine.srcW > 0) { daNap = true; nghi("Máy yếu nên tự tắt để dành sức cho nhận xe"); if (cfg.autoH) napCam() else tuCan = null }          // 0.9.6: số đã căn vẫn dùng; camera bị xê dịch thì [soChanTroi] phát hiện
            Thread.sleep(300)
        }
        if (d != doi) return
        val tep = chep() ?: run { tat("Bản này không kèm mô hình nhận làn"); while (d == doi) Thread.sleep(500); return }
        tinh = "Đang mở mô hình"
        sp.edit().putInt("lanDang", sp.getInt("lanDang", 0) + 1).commit()          // thư viện lỗi nặng thì app tắt hẳn: đếm lại để lần sau không vào nữa
        var chayRoi = 0; var lanTam = 0
        Phien(tep).use { m ->
            val can = napCam(); val ls = LichSu(); val dac = FloatArray(128 * 512); val anh = Anh(); var cu = ByteArray(2 * LanMau.ANH); var cuLuc = 0L; var moi = ByteArray(2 * LanMau.ANH); var cuoi = 0L
            var thuoc = ThuocDuong(goc(can.cam)); var thuocGoc = goc(can.cam); if (thuocNho > 0f) thuoc.nho(thuocNho); var dich = can.xeDich; var doLuc = 0L; var tocCu = -1f; var tocLuc = 0L
            while (d == doi && nh.chay) {
                if (Engine.ui == null && Engine.mirror == null && !(cfg.lech > 0 && Engine.tocDoThat() >= cfg.lech - 10)) { ket = null; hien = false; Thread.sleep(300); continue }          // không ai xem: để dành máy
                if (Engine.nong) { nghi("Máy đang nóng, tạm nghỉ"); Thread.sleep(1000); continue }
                if (nh.tam && Engine.tocDoThat() < 20f) { tinh = "Chờ xe chạy trên 20 km/h để tự căn camera"; ket = null; hien = false; Thread.sleep(500); continue }
                val now = SystemClock.elapsedRealtime(); val hen = cuoi + nh.ky; if (now < hen) { Thread.sleep(minOf(hen - now, 100)); continue }
                if (now - Engine.lastFrameAt > 1500) { ket = null; hien = false; Thread.sleep(100); continue }
                // mô hình so hai hình cách nhau 0,2 giây: hình lần trước vừa đúng thì dùng lại, không thì chụp một hình rồi chờ
                if (now - cuLuc !in 150..270) { cuLuc = anh.lay(can.cam, cu); if (cuLuc == 0L) { Thread.sleep(50); continue }; Thread.sleep((cuLuc + 200 - SystemClock.elapsedRealtime()).coerceIn(0, 200)) }
                val luc = anh.lay(can.cam, moi); if (luc == 0L || luc <= cuLuc) { Thread.sleep(30); continue }
                val t0 = SystemClock.elapsedRealtime(); ls.dien(luc, dac); cach = luc - cuLuc
                val ra = m.chay(moi, cu, dac, ls, luc); if (BuildConfig.DEBUG && thuCham > 0) Thread.sleep(thuCham); val xong = SystemClock.elapsedRealtime(); val ms = (xong - t0).toFloat()
                if (cuoi != 0L) { val f = 1000f / (t0 - cuoi).coerceAtLeast(1); fps = if (fps == 0f) f else fps * 0.8f + f * 0.2f }
                cuoi = if (nh.ky < ms * 1.5f) t0 + (ms * 1.5f).toLong() - nh.ky else t0
                val k = LanMau.doc(ra, luc)
                if (d != doi) return
                ket = if (nh.tam) null else k; hien = k != null && !nh.tam; Engine.soiLan?.invoke(ra, ms)
                if (k != null && can.them(k, Engine.tocDoThat(), Engine.srcW.toFloat() / Engine.srcH.coerceAtLeast(1), cach)) {
                    cam = can.cam
                    if (can.xeDich != dich || abs(goc(can.cam) / thuocGoc - 1f) > 0.12f) {          // hướng vừa đổi nhiều: thước và độ cao đo theo hướng cũ không dùng được nữa
                        if (can.xeDich != dich) synchronized(cao) { cao.lamLai() }; dich = can.xeDich; thuocGoc = goc(can.cam); thuoc = ThuocDuong(thuocGoc) }
                    datTuCan(can, thuoc)
                }
                // đo thước theo mặt đường: tốc độ đang đều, đường thẳng. Đo thưa để nhẹ máy, đã có số thì thưa hơn nữa
                val kmh = Engine.tocDoThat(); val gio = SystemClock.elapsedRealtime()
                if (k != null && can.chac && kmh > 22f && abs(kmh - tocCu) < 2f && abs(k.yaw) < 0.03f && gio - doLuc > (if (thuoc.so > 0f) 4000 else 1200)) {
                    doLuc = gio; val a = anh.duong(can.cam)
                    if (a != null) { var b = anh.duong(can.cam); var lan = 0; while (lan++ < 12 && b != null && b.second - a.second < 95) { Thread.sleep(15); b = anh.duong(can.cam) }          // chờ hình mới cách đủ xa, gần quá thì đường trôi ít, khó đo
                        val dt = if (b == null) 0f else (b.second - a.second) / 1000f
                        if (b != null && dt in 0.05f..0.25f) { val cu0 = thuoc.so; thuoc.them(a.first, b.first, kmh / 3.6f * dt, can.cam.f * 1280f, Engine.xeGan); if (BuildConfig.DEBUG) android.util.Log.i("THUTHUOC", "${thuoc.soLan} lần, $dt giây, xe ${Engine.xeGan}, gốc ${thuocGoc.toInt()}, ra ${thuoc.so.toInt()}: ${thuoc.soi()}"); if (thuoc.so != cu0) datTuCan(can, thuoc) } }
                }
                if (gio - tocLuc > 1000) { tocLuc = gio; tocCu = kmh }
                val g = cu; cu = moi; moi = g; cuLuc = luc
                nh.lan(ms, xong); if (nh.tam && (can.chac && thuoc.so > 0f || ++lanTam > 900)) { nh.nghiTam(); if (!can.chac) tuCan = null }          // căn xong thì nghỉ; 15 phút chạy đường mà không xong thì thôi lần này
                tinh = if (nh.tam) "Đang chạy tạm để tự căn camera" else "Đang chạy ${"%.1f".format(fps).replace('.', ',')} lần mỗi giây, mỗi lần ${ms.toInt()} ms"
                if (++chayRoi == 10) sp.edit().putInt("lanDang", 0).apply()
                if (nh.xong && chayRoi % 50 == 0 && !nh.yeu) sp.edit().putString("lanDo", "${khoaDo()}|${nh.ky}").apply()
            }
        }
        if (chayRoi < 10) sp.edit().putInt("lanDang", 0).commit()          // dừng bình thường
        if (nh.yeu) sp.edit().putString("lanDo", "${khoaDo()}|0").apply()
        ket = null; hien = false
    }

    // ---- hướng camera cho phần làn: bắt đầu từ số đã căn, tự chỉnh dần, nhớ riêng từng nguồn hình; người dùng căn lại thì học lại
    private fun khoaCam() = Engine.cfg.let { "${it.horizon} ${it.vx} ${it.vfov} ${Engine.srcW}x${Engine.srcH}" }
    private var khoaDang = ""; private var thuocNho = -1f
    /** Thước ước lượng từ tiêu cự: mô hình luôn thấy camera cao chừng 1,3 m. */
    private fun goc(c: CamLan) = 1.3f * c.f * 1280f
    private fun datTuCan(c: CanCam, t: ThuocDuong) {
        val h = synchronized(cao) { cao.so }; tuCan = if (!c.chac) null else TuCan(c.cam, if (t.so > 0f) t.so / 1280f else if (c.coToc) 1.3f * c.cam.f else -1f, h)
        sp.edit().putString("lanCam${Engine.cfg.src}", "${khoaCam()}|${c.cam.cx}|${c.cam.cy}|${c.cam.f}|${if (c.chac) 1 else 0}|${t.so}|$h").apply()
    }
    private fun napCam(): CanCam {
        val c = Engine.cfg; val w = Engine.srcW.coerceAtLeast(1).toFloat(); val h = Engine.srcH.coerceAtLeast(1).toFloat(); khoaDang = "${c.src}|" + khoaCam()
        val goc = CamLan(0.5f + c.vx, if (c.autoH && c.hoc > 0f) c.hoc else c.horizon, Rules.focalPx(h, c.vfov) / w)
        val s = (sp.getString("lanCam${c.src}", "") ?: "").split('|'); val dau = try { if (s.size in 4..7 && s[0] == khoaCam()) CamLan(s[1].toFloat(), s[2].toFloat(), s[3].toFloat()) else goc } catch (_: Throwable) { goc }
        val nho = dau !== goc && s.size == 7; val chac = nho && s[4] == "1"; thuocNho = if (chac) s[5].toFloatOrNull() ?: -1f else -1f
        synchronized(cao) { cao.lamLai(); if (chac) s[6].toFloatOrNull()?.let { if (it > 0f) cao.nho(it) } }
        val c0 = CanCam(goc, dau, chac); cam = dau
        tuCan = if (!chac) null else TuCan(dau, if (thuocNho > 0f) thuocNho / 1280f else if (c0.coToc) 1.3f * dau.f else -1f, synchronized(cao) { cao.so })
        return c0
    }
    /** Người dùng vừa căn lại hoặc đổi cỡ hình thì làm lại từ đầu. */
    fun kiemCan() { val k = "${Engine.cfg.src}|" + khoaCam(); if (khoaDang.isNotEmpty() && khoaDang != k) { khoaDang = k; tuCan = null; lechN = 0; if (nhip.yeu) dat(); lamLai() } }
    /** Chỉ bản thử: giả màn xe yếu, mỗi lần nhìn làn lâu thêm chừng này mili giây. */
    @Volatile var thuCham = 0L
    private var lechN = 0; private var canLuc = 0L
    /** 0.9.6: phần nhận làn đang nghỉ vì máy yếu nên không tự biết camera bị xê dịch. Chân trời học từ ô tô ([hz], 0..1) lệch hẳn số đã căn nhiều lần liền thì bỏ số cũ, căn lại. */
    fun soChanTroi(hz: Float) {
        val t = tuCan ?: return; val nay = SystemClock.elapsedRealtime()
        if (!nhip.yeu || nhip.tam || abs(hz - t.cam.cy) < 0.04f) { lechN = 0; return }
        if (++lechN < 100 || canLuc != 0L && nay - canLuc < 600_000) return
        lechN = 0; canLuc = nay; sp.edit().remove("lanCam${Engine.cfg.src}").apply(); tuCan = null; dat(); lamLai()
    }

    /** Chép mô hình ra bộ nhớ trong (trong APK nó được nén). Chép xong mới đổi tên để không dùng nhầm tệp dở. */
    private fun chep(): String? {
        val f = File(app.filesDir, "lan-$BAN.onnx"); if (f.exists()) return f.path
        val vao = try { app.assets.open(TEP) } catch (_: java.io.FileNotFoundException) { return null }
        tinh = "Đang chuẩn bị mô hình (một lần)"; app.filesDir.listFiles { x -> x.name.startsWith("lan-") }?.forEach { it.delete() }
        val tam = File(app.filesDir, "lan-tam")
        try { vao.use { i -> tam.outputStream().use { i.copyTo(it, 1 shl 20) } } } catch (e: Throwable) { tam.delete(); throw e }
        return if (tam.renameTo(f)) f.path else null
    }

    /** Lấy hình camera đang hiện, cắt thành hai ô nhìn (hẹp cho xa, rộng cho gần) như mô hình cần. */
    private class Anh {
        private val b = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888); private val cv = Canvas(b); private val m = Matrix(); private val p = Paint(Paint.FILTER_BITMAP_FLAG); private val px = IntArray(512 * 256)
        private val O = arrayOf(floatArrayOf(910f, 256f, 47.6f), floatArrayOf(455f, 256f, 151.8f))
        private val bd = Bitmap.createBitmap(AnhDuong.W, AnhDuong.H, Bitmap.Config.ARGB_8888); private val cd = Canvas(bd); private val pd = IntArray(AnhDuong.W * AnhDuong.H)
        /** Mảnh mặt đường trước xe và lúc hình về. */
        fun duong(c: CamLan): Pair<AnhDuong, Long>? {
            val (h, luc) = Engine.muonHinh() ?: return null
            try { val k = h.width / 1280f; bd.eraseColor(0xFF000000.toInt()); m.reset(); m.postTranslate(-(c.cx * h.width - AnhDuong.W / 2 * k), -(c.cy * h.height + AnhDuong.TREN * k)); m.postScale(1f / k, 1f / k); cd.drawBitmap(h, m, p) } finally { Engine.traHinh() }
            bd.getPixels(pd, 0, AnhDuong.W, 0, 0, AnhDuong.W, AnhDuong.H)
            return AnhDuong(FloatArray(pd.size) { val x = pd[it]; ((x shr 16 and 255) + 2 * (x shr 8 and 255) + (x and 255)) / 4f }) to luc
        }
        /** Trả về lúc hình về tới app, 0 = chưa có hình. */
        fun lay(c: CamLan, ra: ByteArray): Long {
            val (h, luc) = Engine.muonHinh() ?: return 0L
            try {
                for ((i, o) in O.withIndex()) {
                    val k = c.f * h.width / o[0]; b.eraseColor(0xFF000000.toInt()); m.reset(); m.postTranslate(-(c.cx * h.width - o[1] * k), -(c.cy * h.height - o[2] * k)); m.postScale(1f / k, 1f / k)
                    cv.drawBitmap(h, m, p); b.getPixels(px, 0, 512, 0, 0, 512, 256); LanMau.goi(px, ra, i * LanMau.ANH)
                }
            } finally { Engine.traHinh() }
            return luc
        }
    }

    private class Phien(tep: String) : AutoCloseable {
        private val env = OrtEnvironment.getEnvironment(); private val s: OrtSession
        private fun bb(n: Int) = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
        private val moi = bb(2 * LanMau.ANH); private val truoc = bb(2 * 5 * LanMau.ANH); private val dac: FloatBuffer = bb(4 * 128 * 512).asFloatBuffer()
        private val vao = HashMap<String, OnnxTensor>(); private val ra = FloatArray(2580)
        init {
            val n = Runtime.getRuntime().availableProcessors()
            OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(if (n >= 8) 4 else (n / 2).coerceAtLeast(1)); o.addConfigEntry("session.intra_op.allow_spinning", "0"); s = env.createSession(tep, o) }          // không giữ nhân chip trong lúc chờ
            fun f(v: FloatArray, vararg h: Long) = OnnxTensor.createTensor(env, bb(4 * v.size).asFloatBuffer().apply { put(v); rewind() }, h)
            vao["new_img"] = OnnxTensor.createTensor(env, moi, longArrayOf(2, 6, 128, 256), OnnxJavaType.UINT8); vao["state_img_q"] = OnnxTensor.createTensor(env, truoc, longArrayOf(2, 5, 6, 128, 256), OnnxJavaType.UINT8)
            vao["state_feat_q"] = OnnxTensor.createTensor(env, dac, longArrayOf(128, 1, 512)); vao["state_desire_q"] = f(FloatArray(132 * 8), 132, 1, 8); vao["desire"] = f(FloatArray(8), 8)
            vao["traffic_convention"] = f(floatArrayOf(1f, 0f), 1, 2); vao["action_t"] = f(floatArrayOf(0.2f, 0.3f), 1, 2)          // 1, 0 = đi bên phải
        }
        fun chay(m: ByteArray, cu: ByteArray, d: FloatArray, ls: LichSu, luc: Long): FloatArray {
            moi.clear(); moi.put(m); moi.rewind()
            for (i in 0..1) { truoc.position((i * 5 + 1) * LanMau.ANH); truoc.put(cu, i * LanMau.ANH, LanMau.ANH) }; truoc.rewind()          // ô 1 = hình 0,2 giây trước, các ô khác mô hình không đọc
            dac.rewind(); dac.put(d); dac.rewind()
            s.run(vao, setOf("outputs", "next_state_feat_q")).use { r ->
                (r.get("outputs").get() as OnnxTensor).floatBuffer.get(ra)
                val f = FloatArray(512); (r.get("next_state_feat_q").get() as OnnxTensor).floatBuffer.apply { position(127 * 512) }.get(f); ls.them(luc, f)
            }
            return ra
        }
        override fun close() { vao.values.forEach { it.close() }; s.close() }
    }
}
