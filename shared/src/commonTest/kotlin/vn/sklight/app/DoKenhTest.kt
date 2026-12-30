package vn.sklight.app

import kotlin.test.Test
import kotlin.test.assertEquals

class DoKenhTest {
    @Test fun duKenhThiChon() {
        val d = DoKenh<String>()
        assertEquals(KetQuaDo.CHO, d.dichVu(listOf("AE30", "1800"), false, true))
        assertEquals(KetQuaDo.CHO, d.kenh("AE30", false, true)); assertEquals(KetQuaDo.CHO, d.kenh("la", false, true), "dịch vụ không hỏi thì bỏ qua")
        assertEquals(KetQuaDo.DU, d.kenh("1800", false, true))
    }
    @Test fun rotSongGiuaChungKhongPhaiSaiLoaiHop() {
        val d = DoKenh<String>()
        assertEquals(KetQuaDo.HONG, d.dichVu(emptyList(), true, true), "lỗi ngay khi hỏi dịch vụ")
        assertEquals(KetQuaDo.HONG, d.dichVu(emptyList(), false, false), "máy đã báo rớt")
        d.dichVu(listOf("AE30", "1800"), false, true)
        assertEquals(KetQuaDo.HONG, d.kenh("AE30", true, true), "một kênh lỗi là hỏng cả lượt")
        assertEquals(KetQuaDo.CHO, d.kenh("1800", false, true), "đã hỏng thì không chọn kênh nữa")
        d.dichVu(listOf("AE30"), false, true); assertEquals(KetQuaDo.DU, d.kenh("AE30", false, true), "lần nối sau làm lại từ đầu")
    }
    @Test fun hopKhongCoDichVuNaoLaSaiLoai() = assertEquals(KetQuaDo.DU, DoKenh<String>().dichVu(emptyList(), false, true))
}
