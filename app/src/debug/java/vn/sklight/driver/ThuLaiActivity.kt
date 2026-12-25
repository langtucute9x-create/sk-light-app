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
        window.decorView.systemUiVisibility = 0x1706
        val d = File(filesDir, "lai"); val ds = File(d, "lai.csv").readLines().map { it.split(',') }.filter { it[0].toFloat() >= tu }
        thread { val t0 = SystemClock.elapsedRealtime() - (tu * 1000).toLong(); var i = 0
            while (chay && i < ds.size) {
                val r = ds[i]; val bmp = BitmapFactory.decodeFile(File(d, r[1]).path)
                val cho = t0 + (r[0].toFloat() * 1000).toLong() - SystemClock.elapsedRealtime(); if (cho > 0) Thread.sleep(cho)
                val kmh = r[3].toFloat(); val hy = r[4].toFloat(); val f = r[5].toFloat()
                Engine.frames++; Engine.lastFrameAt = SystemClock.elapsedRealtime()
                runOnUiThread { v.show(Frame(bmp, emptyList(), null, -1f, 0f, kmh, Engine.cfg.minDist(kmh), 0, 12f, 0f, hy, bmp.width / 2f, 1.75f / 1.3f, 1.3f * f, false, false, 40, spdCar = true, rev = r[6] == "1", steer = r[2].toFloat())) }
                i++
                while (i < ds.size - 1 && SystemClock.elapsedRealtime() - t0 > ds[i + 1][0].toFloat() * 1000) i++          // máy chậm: bỏ bớt khung cho kịp giờ thật
            }
        }
    }
    override fun onDestroy() { chay = false; super.onDestroy() }
}
