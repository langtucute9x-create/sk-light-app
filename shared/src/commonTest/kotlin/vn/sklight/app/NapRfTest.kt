package vn.sklight.app

import kotlin.test.*

class NapRfTest {
    @AfterTest fun tra() { NapRf.batDau = null; NapRf.busy = false; Iap.setFile("", null); S.dev.value = false; traS() }

    @Test fun chiNapKhiDuDieuKien() {
        dungS(HopGia()).qua(600_000); NapRf.batDau = null      // qua mốc "vừa nạp xong" của bài nạp CAN chạy trước
        assertEquals("Chưa làm được nâng cấp RF trong app này.", NapRf.chan())
        NapRf.batDau = {}
        Iap.setFile("a.upg", ByteArray(5000)); assertEquals("Hãy chọn tệp .ufw trước.", NapRf.chan())
        Iap.setFile("RF.UFW", ByteArray(5000)); assertNull(NapRf.chan())
        S.connected.value = false; assertEquals("Chưa kết nối hộp đèn.", NapRf.chan()); S.connected.value = true
        NapRf.busy = true; assertTrue(Iap.active(), "vuốt tắt app lúc đang nạp RF thì không được ngắt"); assertNotNull(NapRf.chan())
    }
    @Test fun khachKhongThayTrangVoiHopDungChung() {
        val ten = S.devName.value
        dungS(HopGia()); NapRf.batDau = {}; S.devName.value = "RZ-CTH-01"
        assertTrue(S.commonBox(), "khách: ẩn trang Nâng cấp"); assertTrue(NapRf.hopChiRf())
        S.dev.value = true; assertFalse(S.commonBox(), "chế độ nghiên cứu: mở trang")
        S.devName.value = ten
    }
}
