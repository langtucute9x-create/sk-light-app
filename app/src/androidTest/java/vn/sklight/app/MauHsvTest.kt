package vn.sklight.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** hsvRgb của phần chung phải ra đúng từng màu như Color.HSVToColor của Android, vì màu này được gửi xuống đèn. */
@RunWith(AndroidJUnit4::class)
class MauHsvTest {
    @Test fun giongAndroid() {
        val a = FloatArray(3)
        for (h in 0..1440) for (s in 0..50) for (v in intArrayOf(10, 7, 3, 1, 0)) {
            a[0] = h / 4f; a[1] = s / 50f; a[2] = v / 10f
            assertEquals("h=${a[0]} s=${a[1]} v=${a[2]}", android.graphics.Color.HSVToColor(a) and 0xFFFFFF, hsvRgb(a[0], a[1], a[2]))
        }
    }
    @Test fun nguocLaiGiongAndroid() {
        val a = FloatArray(3); var c = 0
        while (c <= 0xFFFFFF) {
            android.graphics.Color.colorToHSV(c or (0xFF shl 24), a); val b = rgbHsv(c)
            for (i in 0..2) assertEquals("mau ${Integer.toHexString(c)} phan $i", a[i], b[i], if (i == 0) 0.001f else 0.00001f)
            c += 37
        }
    }
}
