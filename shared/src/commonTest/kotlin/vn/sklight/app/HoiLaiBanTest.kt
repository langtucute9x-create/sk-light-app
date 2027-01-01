package vn.sklight.app

import kotlin.test.*

/** Vừa nạp xong, hộp trả lời 9C thiếu dữ liệu một lúc (hộp bàn 2/1/2027): app phải biết là chưa đọc được để hỏi lại. */
class HoiLaiBanTest {
    private val du = "2E9C1701DDFE4D859000010001000100005A5001C416001878".let { it + "00F6" }
    private val thieu = "2E9C0301DDFE84"
    @AfterTest fun tra() { X.clear(); MayGia.khoDs.remove("sklight_fw"); traS() }

    @Test fun hopSkTraLoiThieuThiPhaiHoiLai() {
        val h = HopGia(); dungS(h); MayGia.khoDs.remove("sklight_fw"); h.batDau("AA:01")
        assertFalse(X.choBaoBan, "chưa trả lời lần nào")
        h.ve(du); assertEquals(8, X.fwGen); assertEquals("SK MG5 v6d", X.fwText()); assertFalse(X.choBaoBan)
        h.batDau("AA:01"); h.ve(thieu); assertEquals(0, X.fwGen); assertTrue(X.choBaoBan)
        h.ve(du); assertEquals(8, X.fwGen); assertFalse(X.choBaoBan)
    }
    @Test fun hopNguyenBanKhongHoiMai() {
        val h = HopGia(); dungS(h); MayGia.khoDs.remove("sklight_fw"); h.batDau("AA:02"); h.ve(thieu); assertFalse(X.choBaoBan)
    }
}
