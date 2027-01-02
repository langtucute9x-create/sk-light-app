package vn.sklight.app

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Đọc bong bóng Vietmap từ ảnh cả màn hình để sẵn trong máy (ảnh thật không để trong kho mã): files/bong/<giới hạn>-<tốc độ>-<sắp tới>-<còn>.png; không có ảnh thì bỏ qua. */
@RunWith(AndroidJUnit4::class)
class BongBongAnhTest {
    /** Trọn đường đi: đang mở app khác, không có cửa sổ bản đồ; thấy bong bóng hai lần thì đổi giới hạn, đổi sang nền đỏ thì đọc tiếp. */
    @Test fun tuBongBongToiGioiHan() {
        val may = InstrumentationRegistry.getInstrumentation(); val c = may.targetContext; val anh = java.io.File(c.filesDir, "bong"); if (!anh.exists()) return
        var bmp = BitmapFactory.decodeFile(java.io.File(anh, "a-80-75-50-352.png").path)
        val nguon = object : ScreenSource {
            override fun snap(all: Boolean, cb: (Snap?) -> Unit) = cb(Snap(listOf(SWin("com.app.khac", android.graphics.Rect(0, 0, 1920, 1080), false)), emptyList()))
            override fun shot(cb: (android.graphics.Bitmap?) -> Unit) = cb(bmp)
            override fun split() = false
        }
        fun cho(v: Int) { val t = System.currentTimeMillis(); while (S.speedLimit.intValue != v && System.currentTimeMillis() - t < 20000) Thread.sleep(200); Log.i("BONG", "giới hạn ${S.speedLimit.intValue} nguồn ${Limit.source} sau ${System.currentTimeMillis() - t} ms; ${SA.ocrNote.value}"); org.junit.Assert.assertEquals(v, S.speedLimit.intValue); org.junit.Assert.assertEquals(1, Limit.source) }
        try {
            may.runOnMainSync { SA.init(c); SA.screenUntil = System.currentTimeMillis() + 60000; SA.screenOn.value = true; ScreenLogic.attach(c, nguon) }
            cho(80); bmp = BitmapFactory.decodeFile(java.io.File(anh, "b-do-50-69.png").path); cho(50)
        } finally { may.runOnMainSync { ScreenLogic.detach(nguon); SA.screenOn.value = false } }
    }
    @Test fun anhThat() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        for (f in java.io.File(c.filesDir, "bong").listFiles()?.sorted() ?: return) {
            var r: BongBong.Kq? = null; val x = CountDownLatch(1); val t = System.currentTimeMillis()
            InstrumentationRegistry.getInstrumentation().runOnMainSync { ScreenLogic.bongO = null; ScreenLogic.timBong(BitmapFactory.decodeFile(f.path)) { r = it; x.countDown() } }
            assertTrue(x.await(30, TimeUnit.SECONDS)); Log.i("BONG", "${f.name} -> $r, ${System.currentTimeMillis() - t} ms")
        }
    }
}
