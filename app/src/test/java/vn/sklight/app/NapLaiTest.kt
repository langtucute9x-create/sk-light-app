package vn.sklight.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.4.263: mất kết nối giữa lúc nạp CAN thì nối lại "trần" và nạp tiếp; sơ đồ ghép cửa nhớ riêng từng hộp. */
class NapLaiTest {
    @Test fun matKetNoiGiuaLucNapThiTuNapTiep() { assertTrue(Upg.resumeAfterLoss(true, true, 0)) }
    @Test fun khongDangNapThiNoiLaiBinhThuong() { assertFalse(Upg.resumeAfterLoss(false, true, 0)) }
    @Test fun khongConTepThiKhongNapTiep() { assertFalse(Upg.resumeAfterLoss(true, false, 0)) }
    @Test fun tuNapTiepToiDa3Lan() { assertTrue(Upg.resumeAfterLoss(true, true, 2)); assertFalse(Upg.resumeAfterLoss(true, true, 3)) }

    // thử máy thật 23/12: vừa nối lại để nạp tiếp thì hộp báo lỗi 1 (hết giờ 5 giây) của lượt bị ngắt
    @Test fun loiHetGioNgaySauKhiNapTiepLaCuaLuotCu() { assertTrue(Upg.staleTimeout(true, 1, 1500, 1)) }
    @Test fun loiHetGioKhiNapBinhThuongThiDung() { assertFalse(Upg.staleTimeout(false, 1, 1500, 0)) }
    @Test fun loiKhacKhongThuLai() { assertFalse(Upg.staleTimeout(true, 5, 1500, 1)) }
    @Test fun loiHetGioMuonThiDung() { assertFalse(Upg.staleTimeout(true, 1, 20000, 1)) }
    @Test fun thuLaiCungChiToiDa3Lan() { assertFalse(Upg.staleTimeout(true, 1, 1500, 3)) }

    @Test fun hopDaCoSoDoRiengThiDungSoDoDo() { assertEquals("2,3,-1,-1,-1,-1", Upg.doorMap("2,3,-1,-1,-1,-1", "4,5,-1,-1,-1,-1", true)) }
    @Test fun hopDangGiuSoDoChungThiGiuNguyen() { assertEquals("4,5,-1,-1,-1,-1", Upg.doorMap(null, "4,5,-1,-1,-1,-1", true)) }
    @Test fun hopKhacKhongLaySoDoCuaHopCu() { assertEquals("", Upg.doorMap(null, "4,5,-1,-1,-1,-1", false)) }
}
