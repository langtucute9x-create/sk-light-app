package vn.sklight.app

import kotlin.test.Test
import kotlin.test.assertEquals

class KhungAppTest {
    private val t = TrangRieng({}, { _, _ -> })
    private val day = PhanRieng(trangChaoMung = t, trangDanDuong = t, trangCaiDat = t, trangSkDriver = t)
    private val iphone = PhanRieng(trangChaoMung = t, trangTrangThai = t, trangCaiDat = t)

    @Test fun androidDuNamTrangDungThuTu() {
        assertEquals(listOf(0, 1, 2, 3, 4), cacMuc(day).map { it.so })
        assertEquals(listOf("Đèn", "Chào mừng", "Dẫn đường", "Cài đặt", "Khoảng cách"), cacMuc(day).map { it.ten })
    }

    @Test fun iphoneAnTrangKhongCo() {
        assertEquals(listOf("Đèn", "Chào mừng", "Trạng thái xe", "Cài đặt"), cacMuc(iphone).map { it.ten })
        assertEquals(listOf(0), cacMuc(PhanRieng()).map { it.so })
    }

    @Test fun vuotNhayQuaTrangAn() {
        val m = cacMuc(iphone)
        assertEquals(5, trangKe(m, 1, 1)); assertEquals(3, trangKe(m, 5, 1)); assertEquals(5, trangKe(m, 3, -1))
        assertEquals(0, trangKe(m, 0, -1)); assertEquals(3, trangKe(m, 3, 1))
        assertEquals(0, trangKe(m, 4, 1), "trang không có trên máy này thì về trang đầu")
    }
}
