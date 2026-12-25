package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test

/** Đường dẫn cong theo góc lái. Số đối chiếu lấy từ log MG5 thật (0x1E5 với tốc độ bốn bánh). */
class DuongLaiTest {
    @Test fun hetLaiMg5RaBanKinhQuayKhoangNamMet() { assertEquals(5.2f, 1f / DuongLai.doCong(462f, 0f), 0.3f); assertEquals(-5.1f, 1f / DuongLai.doCong(-472f, 0f), 0.3f) }

    @Test fun chayNhanhThiCongItHonCungGocLai() { val a = DuongLai.doCong(60f, 0f); val b = DuongLai.doCong(60f, 60f); assertTrue(b < a && b > a * 0.8f) }

    @Test fun lechVaiDoCoiNhuThang() { assertEquals(0f, DuongLai.doCong(2f, 40f), 0f); assertEquals(0f, DuongLai.doCong(Float.NaN, 0f), 0f) }

    @Test fun thangThiHaiMepSongSong() { for (d in listOf(1f, 5f, 20f)) { assertEquals(0.95f, DuongLai.ngang(0f, 0.95f, d)!!, 1e-4f); assertEquals(-0.95f, DuongLai.ngang(0f, -0.95f, d)!!, 1e-4f) } }

    /** Ngang: dương là bên phải. Góc lái dương là đánh trái. */
    @Test fun danhTraiThiDuongCongSangTraiVaNguocLai() {
        val t = DuongLai.doCong(200f, 0f); assertTrue(DuongLai.ngang(t, 0f, 6f)!! < -1f); assertEquals(-DuongLai.ngang(t, 0f, 6f)!!, DuongLai.ngang(-t, 0f, 6f)!!, 1e-3f)
        assertTrue(DuongLai.ngang(t, 0f, 8f)!! < DuongLai.ngang(t, 0f, 4f)!!)          // càng xa càng lệch
    }

    @Test fun quaTamQuayThiKhongVeNua() { val k = DuongLai.doCong(462f, 0f); assertNull(DuongLai.ngang(k, -0.95f, 8f)); assertNotNull(DuongLai.ngang(k, 0.95f, 2f)) }

    @Test fun danhLaiKhiChayChamThiCatTheDeNhinDuongGan() {
        assertTrue(DuongLai.thuGon(60f, 10f, false)); assertTrue(DuongLai.thuGon(-60f, 10f, false))
        assertFalse(DuongLai.thuGon(10f, 0f, false)); assertFalse(DuongLai.thuGon(60f, 50f, false)); assertFalse(DuongLai.thuGon(Float.NaN, 0f, true))
        assertTrue(DuongLai.thuGon(30f, 30f, true)); assertFalse(DuongLai.thuGon(20f, 10f, true)); assertFalse(DuongLai.thuGon(60f, 40f, true))          // có khoảng đệm để thẻ không thụt ra thụt vào
    }

    /** Đi [s] mét dọc theo cung: phải nằm đúng trên đường mà hàm ngang() tính. */
    @Test fun diTheoCungThiNamDungTrenMepDuong() {
        val o = FloatArray(2)
        for (goc in listOf(0f, 40f, -120f, 300f, -466f)) for (m in listOf(-0.95f, 0f, 0.95f)) for (s in listOf(3f, 4.5f, 6f)) {
            val c = DuongLai.doCong(goc, 0f); DuongLai.theo(c, m, s, o); val x = DuongLai.ngang(c, m, o[1]) ?: continue
            assertEquals("góc $goc mép $m đi $s", x, o[0], 0.01f)
        }
        DuongLai.theo(0f, 0.5f, 6.6f, o); assertEquals(0.5f, o[0], 0f); assertEquals(5f, o[1], 1e-4f)
    }

    @Test fun hienRoKhiChamHoacDanhNhieu() {
        assertEquals(1f, DuongLai.doRo(0f, 10f), 0f); assertEquals(1f, DuongLai.doRo(300f, 50f), 0f); assertEquals(0f, DuongLai.doRo(3f, 60f), 0f); assertEquals(0f, DuongLai.doRo(Float.NaN, 0f), 0f)
        assertTrue(DuongLai.doRo(0f, 30f) in 0.1f..0.9f)
    }
}
