package vn.sklight.app

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Quay màn hình thay cho chụp (Android 10 trở xuống). Cần người bấm đồng ý ở hộp hỏi của Android trong 40 giây; không bấm thì bỏ qua. */
@RunWith(AndroidJUnit4::class)
class QuayManTest {
    @Test fun chupLienTiep() {
        val may = InstrumentationRegistry.getInstrumentation(); val c = may.targetContext
        may.runOnMainSync { SA.init(c); QuayMan.epThu = true; QuayMan.bat.value = true }
        c.startActivity(Intent(c, XinQuayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val t0 = System.currentTimeMillis(); while (!QuayMan.dang.value && System.currentTimeMillis() - t0 < 40000) Thread.sleep(200)
        assumeTrue(QuayMan.dang.value)
        try {
            // có ảnh xe thật để sẵn trong máy thì phủ kín màn hình bằng ảnh đó, như đang nổi bong bóng
            val anh = java.io.File(c.filesDir, "bong/f-xe-50-72.png")
            if (anh.exists()) may.runOnMainSync {
                val v = android.widget.ImageView(c).apply { setImageBitmap(android.graphics.BitmapFactory.decodeFile(anh.path)); scaleType = android.widget.ImageView.ScaleType.FIT_XY }
                c.getSystemService(android.view.WindowManager::class.java).addView(v, android.view.WindowManager.LayoutParams(-1, -1, android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN, -1))
            }
            Thread.sleep(3000)
            repeat(5) { i ->
                var b: Bitmap? = null; val x = CountDownLatch(1); val t = System.currentTimeMillis()
                may.runOnMainSync { QuayMan.chup { b = it; x.countDown() } }
                assertTrue(x.await(5, TimeUnit.SECONDS)); val ms = System.currentTimeMillis() - t
                val a = b; var k: BongBong.Kq? = null
                if (a != null) { val y = CountDownLatch(1); may.runOnMainSync { ScreenLogic.bongO = null; ScreenLogic.timBong(a) { k = it; y.countDown() } }; y.await(20, TimeUnit.SECONDS)
                    java.io.File(c.filesDir, "quay$i.png").outputStream().use { a.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                Log.i("QUAY", "lần $i: ${a?.width}x${a?.height}, $ms ms, $k")
                assertTrue(a != null); Thread.sleep(1500)
            }
            may.runOnMainSync { QuayMan.datBat(c, false) }; Thread.sleep(1000)
            assertTrue(!QuayMan.dang.value && QuayService.inst == null)
        } finally { may.runOnMainSync { QuayMan.bat.value = false; QuayMan.epThu = false } }
    }
}
