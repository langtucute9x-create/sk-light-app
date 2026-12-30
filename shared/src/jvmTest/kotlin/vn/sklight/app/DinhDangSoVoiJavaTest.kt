package vn.sklight.app

import java.util.Locale
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** App Android trước đây dùng String.format: hàm mới phải ra đúng từng chữ. */
class DinhDangSoVoiJavaTest {
    @Test fun trungStringFormat() {
        val r = Random(7)
        repeat(200_000) {
            val v = when (it % 4) { 0 -> r.nextInt(-9999, 9999) / 100.0; 1 -> r.nextInt(-99999, 99999) / 1000.0; 2 -> r.nextDouble(-500.0, 500.0); else -> r.nextDouble(-1.0, 1.0) }
            for (le in 0..3) assertEquals(String.format(Locale.US, "%.${le}f", v), soThapPhan(v, le, '.'), "$v / $le")
        }
    }
}
