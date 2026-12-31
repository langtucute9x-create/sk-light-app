package vn.sklight.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CarDashTest {
    @Test fun vongMauCoDuMoiO() {
        for (i in 0 until 400) { val v = CarDemo.du(i / 10f); assertTrue(v.ext != null && v.goc != null, "giây ${i / 10f}") }
        assertEquals(1, CarDemo.du(38f).ext!![0] and 1)          // cốp mở cuối vòng
        assertEquals("Sát", CarDemo.du(28f).let { mucRadar(it.mod, it.fxRgb) })
    }
    @Test fun mucRadarTheoMauHop() {
        assertEquals("Xa", mucRadar(2, 0x00FF00)); assertEquals("Gần", mucRadar(2, 0xFFFF00)); assertEquals("Sát", mucRadar(2, 0xFF0000))
        assertEquals("Chưa báo vật", mucRadar(2, 0)); assertEquals("Chưa báo vật", mucRadar(0, 0xFF0000))          // hộp giữ màu cuối khi đã hết báo
    }
    @Test fun gocLaiThanhChu() { assertEquals("Trái 90°", chuGoc(90f)); assertEquals("Phải 45°", chuGoc(-45.2f)); assertEquals("Thẳng", chuGoc(1f)); assertEquals("—", chuGoc(null)) }
}
