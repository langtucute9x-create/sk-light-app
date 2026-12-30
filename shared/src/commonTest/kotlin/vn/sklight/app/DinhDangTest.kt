package vn.sklight.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DinhDangTest {
    @Test fun lamTronNuaLen() {
        assertEquals("1.3", soThapPhan(1.25, 1, '.')); assertEquals("0.4", soThapPhan(0.35, 1, '.')); assertEquals("10.0", soThapPhan(9.96, 1, '.'))
        assertEquals("2.50", soThapPhan(2.5, 2, '.')); assertEquals("3", soThapPhan(2.5, 0, '.')); assertEquals("120.0", soThapPhan(120.0, 1, '.'))
    }
    @Test fun soAmVaSoRatNho() { assertEquals("-0.0", soThapPhan(-0.04, 1, '.')); assertEquals("-1.3", soThapPhan(-1.25, 1, '.')); assertEquals("0.000", soThapPhan(1.0e-5, 3, '.')) }
    @Test fun dauPhayKieuViet() { assertEquals("2,48", soThapPhan(2.48, 2, ',')) }
    @Test fun haiChuSo() { assertEquals("05", hai(5)); assertEquals("12", hai(12)); assertEquals("123", hai(123)) }
    @Test fun maHex() { assertEquals("0A", hex2(10)); assertEquals("FF", hex2(-1)); assertEquals("1FE0A3", hex(0x1FE0A3, 6)); assertEquals("00000A", hex(10, 6)) }
    @Test fun boDauTiengViet() { assertEquals("bat den do", boDau("Bật đèn đỏ")); assertEquals("dan duong", boDau("DẪN ĐƯỜNG")) }
    @Test fun bamSha256() { assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex("abc".encodeToByteArray())) }
    @Test fun lichDungMoc() {
        // giữa trưa giờ quốc tế ngày 1/2/2026 (Chủ nhật): mọi múi giờ từ -11 tới +11 đều cùng ngày
        val l = lich(1769947200000L)
        assertEquals(listOf(2026, 2, 1, 1, 32), listOf(l.nam, l.thang, l.ngay, l.thu, l.ngayTrongNam))
        assertTrue(l.gio in 0..23 && l.phut in 0..59 && l.giay == 0)
    }
    @Test fun dongHoChay() { val a = daBat(); val b = daBat(); assertTrue(b >= a); assertTrue(gio() > 1767000000000L) }
}
