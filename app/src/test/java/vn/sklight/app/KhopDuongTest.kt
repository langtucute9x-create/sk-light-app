package vn.sklight.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** Khớp vị trí xe với đường trong bản đồ mở. Trục: 0,00001 độ vĩ khoảng 1,1 m; xe ở vĩ độ 21. */
class KhopDuongTest {
    private val la = 21.0; private val lo = 105.8
    private fun m(x: Double, y: Double) = doubleArrayOf(la + y / 111320.0, lo + x / (111320.0 * Math.cos(Math.toRadians(la))))
    /** Đường chạy theo hướng bắc nam, cách xe [x] mét về phía đông. */
    private fun doc(v: Int, x: Double) = KhopDuong.Duong(v, listOf(m(x, -300.0), m(x, 300.0)))
    private fun ngang(v: Int, y: Double) = KhopDuong.Duong(v, listOf(m(-300.0, y), m(300.0, y)))
    private fun chon(h: Float?, cu: Int, vararg w: KhopDuong.Duong) = KhopDuong.chon(la, lo, h, w.toList(), cu)

    @Test fun motDuong() = assertEquals(70, chon(0f, 0, doc(70, 5.0)))
    @Test fun nguocChieuVanLaDuongDo() = assertEquals(70, chon(180f, 0, doc(70, 5.0)))
    @Test fun quaXaThiKhongLay() = assertEquals(0, chon(0f, 0, doc(50, 40.0)))
    @Test fun duongCatNgangKhongDuocLay() = assertEquals(70, chon(2f, 0, doc(70, 8.0), ngang(50, 1.0)))
    @Test fun chiCoDuongCatNgangThiKhongCoSo() = assertEquals(0, chon(0f, 0, ngang(50, 1.0)))
    @Test fun duongDangDiKhongGhiSoThiKhongMuonSoDuongBen() = assertEquals(0, chon(0f, 0, doc(0, 2.0), doc(50, 20.0)))
    @Test fun haiDuongSongSongSatNhauKhacSoThiKhongDoan() = assertEquals(0, chon(0f, 0, doc(70, 6.0), doc(50, -4.0)))
    @Test fun dangO70ThiGiu70KhiGpsLechSangDuongGom() = assertEquals(70, chon(0f, 70, doc(70, 9.0), doc(50, 1.0)))
    @Test fun roiHanDuongCuThiDoi() = assertEquals(50, chon(0f, 70, doc(70, 25.0), doc(50, 1.0)))
    @Test fun chuaBietHuongVanDungDuoc() = assertEquals(60, chon(null, 0, doc(60, 3.0)))
}
