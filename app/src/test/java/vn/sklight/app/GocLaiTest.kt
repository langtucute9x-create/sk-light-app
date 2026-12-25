package vn.sklight.app

import org.junit.Assert.*
import org.junit.Test

/** 1.4.267: khung trả lời 9C D3 của hộp v6c (mẫu lấy từ giả lập sim_v6c.py): 2E 9C 09 S92 S93 S94 44 03 | góc i16 (1/16 độ) | tuổi 10 ms | đã có | ck. */
class GocLaiTest {
    private fun k(vararg x: Int) = ByteArray(x.size) { x[it].toByte() }
    private fun khung(goc: Int, tuoi: Int = 3, co: Int = 1) = k(0x2E, 0x9C, 9, 1, 0xFD, 0xFC, 0x44, 3, goc and 255, (goc shr 8) and 255, tuoi, co, 0)

    @Test fun docDungGocHaiBen() { assertEquals(90f, GocLai.giai(khung(1440))!!, 0f); assertEquals(-472f, GocLai.giai(khung(-7552))!!, 0f) }
    @Test fun hopChuaThayGocLaiThiKhongCo() { assertTrue(GocLai.giai(khung(-32768, co = 0))!!.isNaN()) }
    @Test fun gocCuQuaNuaGiayThiKhongDung() { assertTrue(GocLai.giai(khung(1440, tuoi = 60))!!.isNaN()) }
    @Test fun khungKhacKhongBiNhamLaGocLai() {
        assertNull(GocLai.giai(k(0x2E, 0x9C, 0x15, 1, 0xFD, 0xFC, 0x44, 1, 0, 0, 0, 0, 0)))          // khung chẩn đoán D1
        assertNull(GocLai.giai(k(0x2E, 0x9C, 0x17, 1, 0xFD, 0xFC, 0x4D, 0x75, 0, 0, 0, 0, 0)))          // khung trạng thái
        assertNull(GocLai.giai(k(0x2E, 0x9C, 9, 1, 0xFD, 0xFC, 0x44, 3)))
    }

    @Test fun chiHoiKhiHopCoGocLaiVaSkDriverDangChay() {
        assertTrue(GocLai.nenHoi(doi = 7, driverCach = 300, hoiCach = 100, daTraLoi = true))
        assertFalse(GocLai.nenHoi(6, 300, 100, true)); assertFalse(GocLai.nenHoi(7, 3000, 100, true)); assertFalse(GocLai.nenHoi(7, 300, 50, true))
        assertFalse(GocLai.nenHoi(7, 300, 200, false)); assertTrue(GocLai.nenHoi(7, 300, 400, false))          // chưa thấy trả lời thì chờ lâu hơn, không dồn hàng đợi
    }
}
