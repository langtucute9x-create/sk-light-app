package vn.sklight.app

import kotlin.test.*
import kotlin.test.Test

/** 1.4.272: câu hỏi quen trả lời trên máy, câu khác vẫn để trợ lý AI lo. */
class HoiDapTest {
    private fun co(q: String, chu: String, ban: Ban = Ban.APK) { val a = HoiDap.traLoi(q, ban); assertNotNull(a, q); assertTrue(a.contains(chu), "$q -> $a") }
    private fun khong(q: String) = assertNull(HoiDap.traLoi(q, Ban.APK), q)

    @Test fun cauHoiQuen() {
        co("Sao không thấy hộp đèn", "Bluetooth"); co("một cửa không sáng", "Ghép nối hộp phụ"); co("làm sao để lưu bối cảnh", "Thêm")
        co("xóa bối cảnh kiểu gì", "giữ lâu"); co("đổi ngôn ngữ ở đâu", "ngôn ngữ"); co("đổi hình nền màn hình chờ thế nào", "Màn hình chờ khi xe chạy")
        co("cách cài lời chào", "Lời chào"); co("cài chế độ chào thế nào", "tab Chào mừng"); co("xem bảo hành ở đâu", "Bảo hành")
    }
    @Test fun capNhatTheoBan() { co("cập nhật app thế nào", "CH Play", Ban.CH_PLAY); co("cập nhật app thế nào", "Kiểm tra cập nhật") }
    @Test fun khongPhaiCauHoiThiBo() { khong("lưu bối cảnh"); khong("màn hình chờ"); khong("bật đèn"); khong("màu đỏ"); khong("") }
    @Test fun chuyenKhacDeAiLo() {
        khong("hôm nay tôi buồn quá"); khong("tối nay nên để màu gì"); khong("kể chuyện cười đi"); khong("thời tiết thế nào"); khong("làm sao để hết buồn ngủ")
        khong("chế độ sao chổi"); khong("đèn đẹp thế nào cũng được miễn là hợp với xe của tôi và vợ tôi thích màn hình chờ")
    }
    @Test fun lenhNganSauLoiGoi() { for (q in listOf("bật đèn", "tắt đèn đi", "màu đỏ", "độ sáng 50%", "sáng hơn", "khu vực 2 màu xanh", "Chế độ thở")) assertTrue(HoiDap.lenhNgan(q), q) }
    @Test fun khongPhaiLenhNgan() {
        for (q in listOf("tôi buồn quá", "tối nay chán thật", "sáng nay mệt quá", "màu gì đẹp", "bật màu nào cho lãng mạn", "chế độ chào là gì", "bật đèn đỏ rồi kể anh nghe chuyện vui", ""))
            assertFalse(HoiDap.lenhNgan(q), q)
    }

    @Test fun dienThoaiKhongChiToiMucKhongCo() {
        for (q in listOf("đổi hình nền màn hình chờ thế nào", "cách cài lời chào")) assertEquals(KHONG_CO, HoiDap.traLoi(q, Ban.CH_PLAY), q)
        co("cài chế độ chào thế nào", "tab Chào mừng", Ban.CH_PLAY)
    }
    @Test fun cauNhacToiTinhNangNao() {
        for ((q, t) in listOf("mở màn hình chờ" to TinhNang.MAN_HINH_CHO, "tắt nút nổi" to TinhNang.NUT_NOI, "bật lời chào xuống xe" to TinhNang.LOI_CHAO, "mở lời chào" to TinhNang.LOI_CHAO,
            "mở SK Driver" to TinhNang.SK_DRIVER, "cảnh báo khoảng cách là gì" to TinhNang.KHOANG_CACH, "tắt báo camera vượt đèn đỏ" to TinhNang.CAMERA_DEN_DO, "tắt báo camera" to TinhNang.CAMERA_PHAT_NGUOI, "bật camera" to TinhNang.CAMERA_PHAT_NGUOI, "bật báo phạt nguội" to TinhNang.CAMERA_PHAT_NGUOI, "bật báo đèn đỏ" to TinhNang.CAMERA_DEN_DO, "bật báo giới hạn" to TinhNang.GIOI_HAN_GIAM,
            "chỉnh cảnh báo camera" to TinhNang.CAMERA_PHAT_NGUOI, "tắt báo biển cấm" to TinhNang.BIEN_CAM, "tắt báo quá tốc độ dẫn đường" to TinhNang.QUA_TOC_DO_BIEN, "chia đôi màn hình" to TinhNang.CHIA_DOI, "mở trang dẫn đường" to TinhNang.MO_PHONG))
            assertEquals(t, tinhNangCuaCau(q), q)
        for (q in listOf("bật đèn", "bật hiệu ứng chào mừng khi mở cửa", "bật cảnh báo quá tốc độ theo xe", "tắt hết cảnh báo", "thời tiết", "chế độ sao chổi", "tắt đèn đỏ", "phạt nguội bao nhiêu tiền", ""))
            assertNull(tinhNangCuaCau(q), q)
        for (q in listOf("bật báo rẽ", "báo rẽ trước 200 mét")) { assertEquals(TinhNang.CANH_BAO_RE, tinhNangCuaCau(q)); assertEquals(listOf(true, true, false), listOf(Ban.CH_PLAY, Ban.APK, Ban.IPHONE).map { cauDungDuoc(q, it) }, q) }
        assertEquals(listOf(true, true, false), listOf(Ban.CH_PLAY, Ban.APK, Ban.IPHONE).map { cauDungDuoc("mở trang dẫn đường", it) })
    }
}
