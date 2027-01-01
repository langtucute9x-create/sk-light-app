package vn.sklight.app

import kotlin.test.Test
import kotlin.test.assertEquals

class KhungAppTest {
    private val t = TrangRieng({}, { _, _ -> })
    private val day = PhanRieng(trangDanDuong = t, trangCaiDat = t, trangSkDriver = t)
    private val iphone = PhanRieng(trangTrangThai = t, trangCaiDat = t)

    @Test fun androidDuNamTrangDungThuTu() {
        assertEquals(listOf(0, 1, 2, 3, 4), cacMuc(day).map { it.so })
        assertEquals(listOf("Đèn", "Chào mừng", "Dẫn đường", "Cài đặt", "Khoảng cách"), cacMuc(day).map { it.ten })
    }

    @Test fun iphoneAnTrangKhongCo() {
        assertEquals(listOf("Đèn", "Chào mừng", "Trạng thái xe", "Cài đặt"), cacMuc(iphone).map { it.ten })
        assertEquals(listOf(0, 1), cacMuc(PhanRieng()).map { it.so })
    }

    @Test fun trangXeChiHienVoiHopCoCan() {
        val p = PhanRieng(trangTrangThai = t, trangCaiDat = t, coTrangThai = { S.hopCoXe() })
        fun co() = cacMuc(p).any { it.so == 5 }
        val cu = listOf(S.connected.value, S.txt.value, S.dev.value); val ten = S.devName.value
        try {
            S.connected.value = false; S.txt.value = false; S.dev.value = false; S.devName.value = ""
            assertEquals(false, co(), "chưa nối hộp")
            S.connected.value = true
            for ((n, dung) in listOf("Pocket Link CZH2-11" to true, "Pocket Link CZH2-12" to true, "Pocket Link DZH05" to true, "Pocket Link CTH2-10" to false)) { S.devName.value = n; assertEquals(dung, co(), n) }
            S.dev.value = true; assertEquals(true, co(), "chế độ nghiên cứu mở hết")
            S.dev.value = false; S.devName.value = "ATW-01"; S.txt.value = true; assertEquals(false, co(), "hộp ATW / RCH")
        } finally { S.connected.value = cu[0]; S.txt.value = cu[1]; S.dev.value = cu[2]; S.devName.value = ten }
    }

    @Test fun vuotNhayQuaTrangAn() {
        val m = cacMuc(iphone)
        assertEquals(5, trangKe(m, 1, 1)); assertEquals(3, trangKe(m, 5, 1)); assertEquals(5, trangKe(m, 3, -1))
        assertEquals(0, trangKe(m, 0, -1)); assertEquals(3, trangKe(m, 3, 1))
        assertEquals(0, trangKe(m, 4, 1), "trang không có trên máy này thì về trang đầu")
    }
}
