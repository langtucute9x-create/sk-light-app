package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test

/** Lịch nhìn ba kiểu và lọc khung ma (0.9.4). */
class KieuNhinTest {
    @Test fun nuaSoLanNhinGiua() { assertEquals(listOf(0, 1, 0, 2, 0, 1, 0, 2), (0..7).map { kieuNhin(it, true, false) }) }
    @Test fun xeSatHoacTatNhinXaThiDanhChoToanCanh() {
        assertEquals(listOf(0, 1, 0, 1), (0..3).map { kieuNhin(it, true, true) }); assertEquals(listOf(0, 1, 0, 1), (0..3).map { kieuNhin(it, false, false) })
    }
    @Test fun napCapoKhongPhaiXe() { assertTrue(khungMa(100f, 760f, 1800f, 1060f, 540f, 1920f, 1080f, 0f, 1.3f)) }
    @Test fun khungTrumCaHinhKhiDangChayLaMa() { assertTrue(khungMa(10f, 300f, 1900f, 1060f, 540f, 1920f, 1080f, 13f, 1.3f)); assertFalse(khungMa(10f, 300f, 1900f, 1060f, 540f, 1920f, 1080f, 0f, 1.3f)) }
    @Test fun xeThatThiGiu() { assertFalse(khungMa(600f, 420f, 1300f, 1060f, 540f, 1920f, 1080f, 40f, 1.3f)); assertFalse(khungMa(940f, 535f, 980f, 1060f, 540f, 1920f, 1080f, 60f, 1.3f)) }
    /** Xe tải, camera cao 2,3 m: nóc xe con ở cách 4 m nằm dưới chân trời 21% chiều cao hình vẫn là xe thật; nắp ca pô thì vẫn bỏ. */
    @Test fun cameraGanCaoVanThayNocXeCon() { assertFalse(khungMa(700f, 770f, 1230f, 1070f, 540f, 1920f, 1080f, 30f, 2.3f)); assertTrue(khungMa(100f, 990f, 1800f, 1079f, 540f, 1920f, 1080f, 30f, 2.3f)) }
}
