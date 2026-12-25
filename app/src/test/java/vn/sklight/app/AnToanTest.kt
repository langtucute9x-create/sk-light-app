package vn.sklight.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.4.263: giới hạn tốc độ lấy từ bản đồ mở chỉ hiện biển, không nháy đèn; mật khẩu nghiên cứu chỉ so mã băm. */
class AnToanTest {
    @Test fun bienTuAppBanDoVuotThiBao() { assertTrue(Upg.speedAlert(1, 50, 54, false)) }
    @Test fun bienTuBanDoMoVuotKhongBao() { assertFalse(Upg.speedAlert(2, 50, 80, false)) }
    @Test fun bienTuBanDoMoDangBaoCungTat() { assertFalse(Upg.speedAlert(2, 50, 80, true)) }
    @Test fun vuotChua3KmThiChuaBao() { assertFalse(Upg.speedAlert(1, 50, 53, false)) }
    @Test fun dangBaoThiGiuDenKhiVeBangGioiHan() { assertTrue(Upg.speedAlert(1, 50, 51, true)); assertFalse(Upg.speedAlert(1, 50, 50, true)) }
    @Test fun soTuBanDoMoKhongToDo() { assertFalse(Upg.quaGioiHan(2, 50, 80)); assertTrue(Upg.quaGioiHan(1, 50, 51)); assertFalse(Upg.quaGioiHan(0, 0, 80)) }
    @Test fun chuaCoGioiHanThiKhongBao() { assertFalse(Upg.speedAlert(1, 0, 80, false)) }

    private val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    @Test fun matKhauDungThiQua() { assertTrue(Upg.pwOk("abc", abc)); assertTrue(Upg.pwOk("abc", abc.uppercase())) }
    @Test fun matKhauSaiThiKhong() { assertFalse(Upg.pwOk("abd", abc)) }
    @Test fun banDungKhongCoMaBamThiKhongAiVao() { assertFalse(Upg.pwOk("", "")); assertFalse(Upg.pwOk("abc", "")) }
}
