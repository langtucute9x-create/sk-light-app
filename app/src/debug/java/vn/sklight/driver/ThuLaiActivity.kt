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
        val gh = intent.getIntExtra("gh", 0); val ngu = intent.getIntExtra("nguon", 0); val can = intent.getIntExtra("can", 0); val xe = intent.getFloatExtra("xe", -1f)
        window.decorView.systemUiVisibility = 0x1706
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
                runOnUiThread { v.show(Frame(bmp, if (xe > 0f) listOf(vat(bmp, hy, 1.3f * f, xe)) else emptyList(), if (xe > 0f) vat(bmp, hy, 1.3f * f, xe) else null, xe, 1f, kmh, Engine.cfg.minDist(kmh), if (xe > 0f) Rules.levelDrive(xe, Engine.cfg.minDist(kmh), 1, false) else 0, 12f, 0f, hy, bmp.width / 2f, 1.75f / 1.3f, 1.3f * f, false, false, 40, calib = can, limit = gh, limSrc = ngu, over = baoQuaTocDo(kmh, gh, ngu), spdCar = true, rev = r[6] == "1")) }
                i++
                while (i < ds.size - 1 && SystemClock.elapsedRealtime() - t0 > ds[i + 1][0].toFloat() * 1000) i++          // máy chậm: bỏ bớt khung cho kịp giờ thật
            }
        }
    }
    /** Xe giả rộng 1,8 m cách [d] mét, để xem khung ngắm và số mét. */
    private fun vat(b: android.graphics.Bitmap, hy: Float, hf: Float, d: Float): Box { val y = hy + hf / d; val w = 1.8f * hf / d / 1.3f / 2f; val c = b.width / 2f; return Box(android.graphics.RectF(c - w, y - w * 1.7f, c + w, y), "car", 0, 0.9f, d) }
    override fun onDestroy() { chay = false; super.onDestroy() }
}
