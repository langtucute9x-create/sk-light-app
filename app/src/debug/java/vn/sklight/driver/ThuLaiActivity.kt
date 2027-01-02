package vn.sklight.driver

import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import java.io.File
import kotlin.concurrent.thread

/** Chỉ có trong bản thử: chiếu cảnh và góc lái ghi từ log xe thật (thư mục files/lai) qua đúng màn Lái xe. */
class ThuLaiActivity : Activity() {
    @Volatile private var chay = true
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Engine.cfg = Cfg(this); val v = DriveView(this, {}, {}); setContentView(v); val tu = intent.getFloatExtra("tu", 0f)
        val gh = intent.getIntExtra("gh", 0); val ngu = intent.getIntExtra("nguon", 0); val can = intent.getIntExtra("can", 0); val xe = intent.getFloatExtra("xe", -1f); val toi = intent.getFloatExtra("toi", Float.NaN); val ap = intent.getIntExtra("ap", 0)
        window.decorView.systemUiVisibility = 0x1706; if (intent.getBooleanExtra("doc", false)) requestedOrientation = 1
        if (intent.getBooleanExtra("that", false)) { chayThat(v); return }
        val d = File(filesDir, "lai"); val ds = File(d, "lai.csv").readLines().map { it.split(',') }.filter { it[0].toFloat() >= tu }
        // góc lái như hộp thật: 10 số mỗi giây, tách khỏi khung hình
        val d0 = SystemClock.elapsedRealtime() - (tu * 1000).toLong()
        v.layLai = { val g = (SystemClock.elapsedRealtime() - d0) / 100 * 0.1f; val x = ds.binarySearchBy(g) { it[0].toFloat() }.let { if (it < 0) -it - 2 else it }.coerceIn(0, ds.size - 1); ds[x][2].toFloat() }
        thread { val t0 = SystemClock.elapsedRealtime() - (tu * 1000).toLong(); var i = 0
            while (chay && i < ds.size) {
                val r = ds[i]; val bmp = BitmapFactory.decodeFile(File(d, r[1]).path)
                val cho = t0 + (r[0].toFloat() * 1000).toLong() - SystemClock.elapsedRealtime(); if (cho > 0) Thread.sleep(cho)
                val kmh = r[3].toFloat(); val hy = r[4].toFloat(); val f = r[5].toFloat()
                Engine.frames++; Engine.lastFrameAt = SystemClock.elapsedRealtime()
                runOnUiThread { v.show(Frame(bmp, if (xe > 0f) listOf(vat(bmp, hy, 1.3f * f, xe)) else emptyList(), if (xe > 0f) vat(bmp, hy, 1.3f * f, xe) else null, xe, 1f, kmh, Engine.cfg.minDist(kmh), if (xe > 0f) gopMuc(Rules.levelDrive(xe, Engine.cfg.minDist(kmh), 1, false), ap) else 0, 12f, 0f, hy, bmp.width / 2f, 1.75f / 1.3f, 1.3f * f, false, false, 40, calib = can, limit = gh, limSrc = ngu, over = baoQuaTocDo(kmh, gh, ngu), spdCar = true, rev = r[6] == "1", toi = toi, som = xe > 0f && Rules.levelDrive(xe, Engine.cfg.minDist(kmh), 1, false).let { gopMuc(it, ap) != it })) }
                i++
                while (i < ds.size - 1 && SystemClock.elapsedRealtime() - t0 > ds[i + 1][0].toFloat() * 1000) i++          // máy chậm: bỏ bớt khung cho kịp giờ thật
            }
        }
    }
    /** Đưa hình 1920x1080, 30 hình mỗi giây, qua đúng đường của camera thật kèm nhận diện; in ra số hình hiện và số lần nhận diện mỗi giây. */
    private fun chayThat(v: DriveView) {
        Engine.init(applicationContext); Engine.reset("thử"); var nd = 0; val goc = intent.getFloatExtra("goc", Float.NaN); v.layLai = { goc }
        val vid = File(filesDir, "vid").listFiles()?.sorted()?.takeIf { intent.getBooleanExtra("vid", false) }
        if (vid != null) { Engine.cfg.horizon = intent.getFloatExtra("hz", 0.43f); Engine.cfg.vfov = intent.getFloatExtra("vfov", 50f); Engine.cfg.lan = intent.getIntExtra("lan", 1); Engine.cfg.lech = intent.getIntExtra("lech", 50); if (intent.getBooleanExtra("moi", false)) { getSharedPreferences("skdriver", 0).edit().remove("lanCam${Engine.cfg.src}").commit(); Engine.cfg.luuHoc(-1f) }; LanMay.doiCheDo(); var nl = 0; Engine.soiLan = { o, ms -> if (nl++ % 2 == 0) LanMau.doc(o, 0)?.let { k -> val c = LanMay.cam; android.util.Log.i("THULAN", "%.2f %.2f chac %.2f %.2f v %.1f | %.0f ms cach ${LanMay.cach} toc ${Engine.epTocDo} yaw ${"%.3f".format(k.yaw)} | cam %.3f %.3f %.3f | %s".format(k.trai[16], k.phai[16], k.pTrai, k.pPhai, k.v, ms, c.cx, c.cy, c.f, LanMay.tinh)) } }; Engine.cfg.tele = true; Engine.cfg.autoH = intent.getBooleanExtra("tucan", false); Engine.cfg.vx = 0f }
        Engine.epTocDo = intent.getIntExtra("kmh", -1); if (vid != null) Engine.soi = { android.util.Log.i("THUSOI", it) }; if (vid != null) Engine.soiLech = { android.util.Log.i("THULECH", it) }
        val toc = intent.getStringExtra("toc")?.split(',')?.map { it.toInt() }          // tốc độ thật từng giây của video
        LanMay.thuCham = intent.getIntExtra("chamlan", 0).toLong(); val nghi = intent.getIntExtra("cham", 0).toLong()          // giả máy nhận diện chậm
        Engine.ui = { nd++; v.show(it); if (vid != null) android.util.Log.i("THUXE", "${it.lead?.name ?: "-"} ${"%.1f".format(it.dist)} khung ${it.boxes.size} mức ${it.level} đo ${it.hy.toInt()} ${it.vpx.toInt()} ${it.hf.toInt()} l ${it.lead?.r?.let { r -> "${r.left.toInt()} ${r.right.toInt()} ${r.bottom.toInt()}" }}"); if (nghi > 0) Thread.sleep(nghi) }; Engine.hinhMoi = { v.postInvalidateOnAnimation() }
        val nen = BitmapFactory.decodeFile(File(filesDir, "canh.jpg").path); var ve = 0; var truoc: Any? = null; var n0 = 0
        v.viewTreeObserver.addOnDrawListener { val h = Engine.hinh; if (h !== truoc) { truoc = h; ve++ } }
        thread { val t0 = SystemClock.elapsedRealtime(); var i = 0; var moc = t0; val p = android.graphics.Paint(3)
            while (chay) {
                if (vid != null && i % 2 == 1) { i++; val cho = t0 + i * 33L - SystemClock.elapsedRealtime(); if (cho > 0) Thread.sleep(cho); continue }          // video 15 hình mỗi giây: không đưa một hình hai lần
                val b = Engine.khungTrong(1920, 1080); val c = android.graphics.Canvas(b); val x = 60f * kotlin.math.sin(i / 20f)
                c.drawBitmap(nen, null, android.graphics.RectF(-60f + x, -40f, 1980f + x, 1120f), p)
                if (vid != null) BitmapFactory.decodeFile(vid[i / 2 % vid.size].path)?.let { c.drawBitmap(it, null, android.graphics.RectF(0f, 0f, 1920f, 1080f), p) }
                Engine.feed(b, SystemClock.elapsedRealtime()); i++
                if (toc != null && vid != null) { Engine.epTocDo = toc[(i / 2 % vid.size / 15).coerceAtMost(toc.size - 1)]; if ((i - 1) % 60 == 0) android.util.Log.i("THUCAN", "${i / 30}s ${LanMay.tinhCan()} | thước ${LanMay.tuCan?.thuoc?.times(1280)}") }
                val now = SystemClock.elapsedRealtime()
                if (now - moc >= 5000) { android.util.Log.i("THUHINH", "đưa ${(i - n0) * 1000 / (now - moc)} hiện ${ve * 1000L / (now - moc)} nhận diện ${nd * 1000L / (now - moc)} mỗi giây; ${Engine.status}"); moc = now; n0 = i; ve = 0; nd = 0 }
                val cho = t0 + i * 33L - now; if (cho > 0) Thread.sleep(cho)
            }
        }
    }
    /** Xe giả rộng 1,8 m cách [d] mét, để xem khung ngắm và số mét. */
    private fun vat(b: android.graphics.Bitmap, hy: Float, hf: Float, d: Float): Box { val y = hy + hf / d; val w = 1.8f * hf / d / 1.3f / 2f; val c = b.width / 2f; return Box(android.graphics.RectF(c - w, y - w * 1.7f, c + w, y), "car", 0, 0.9f, d) }
    override fun onDestroy() { chay = false; super.onDestroy() }
}
