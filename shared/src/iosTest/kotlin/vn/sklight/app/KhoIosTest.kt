package vn.sklight.app

import platform.Foundation.NSUserDefaults
import kotlin.test.*

class KhoIosTest {
    private val k = KhoIos(NSUserDefaults(suiteName = "vn.sklight.thu"))
    @Test fun docLaiDungKieu() {
        k.ghi { dat("a", "chữ"); dat("b", 7); dat("c", 5_000_000_000L); dat("d", false); dat("e", 0) }
        assertEquals("chữ", k.chuoi("a")); assertEquals(7, k.so("b", 1)); assertEquals(5_000_000_000L, k.soLon("c")); assertFalse(k.co("d", true)); assertEquals(0, k.so("e", 9))
        k.ghi { xoa("a") }; assertFalse(k.coKhoa("a")); assertEquals("mặc định", k.chuoi("a", "mặc định")); assertTrue(k.co("chua co", true)); assertEquals(3, k.so("chua co", 3))
    }
}
