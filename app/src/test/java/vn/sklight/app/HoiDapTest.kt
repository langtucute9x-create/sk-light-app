package vn.sklight.app

import org.junit.Assert.*
import org.junit.Test

/** 1.4.272: câu hỏi quen trả lời trên máy, câu khác vẫn để trợ lý AI lo. */
class HoiDapTest {
    private fun co(q: String, chu: String, play: Boolean = false) { val a = HoiDap.traLoi(q, play); assertNotNull(q, a); assertTrue("$q -> $a", a!!.contains(chu)) }
    private fun khong(q: String) = assertNull(q, HoiDap.traLoi(q, false))

    @Test fun cauHoiQuen() {
        co("Sao không thấy hộp đèn", "Bluetooth"); co("một cửa không sáng", "Ghép nối hộp phụ"); co("làm sao để lưu bối cảnh", "Thêm")
        co("xóa bối cảnh kiểu gì", "giữ lâu"); co("đổi ngôn ngữ ở đâu", "ngôn ngữ"); co("đổi hình nền màn hình chờ thế nào", "Màn hình chờ khi xe chạy")
        co("cách cài lời chào", "Lời chào"); co("cài chế độ chào thế nào", "tab Chào mừng"); co("xem bảo hành ở đâu", "Bảo hành")
    }
    @Test fun capNhatTheoBan() { co("cập nhật app thế nào", "CH Play", true); co("cập nhật app thế nào", "Kiểm tra cập nhật") }
    @Test fun khongPhaiCauHoiThiBo() { khong("lưu bối cảnh"); khong("màn hình chờ"); khong("bật đèn"); khong("màu đỏ"); khong("") }
    @Test fun chuyenKhacDeAiLo() {
        khong("hôm nay tôi buồn quá"); khong("tối nay nên để màu gì"); khong("kể chuyện cười đi"); khong("thời tiết thế nào"); khong("làm sao để hết buồn ngủ")
        khong("chế độ sao chổi"); khong("đèn đẹp thế nào cũng được miễn là hợp với xe của tôi và vợ tôi thích màn hình chờ")
    }
    @Test fun lenhNganSauLoiGoi() { for (q in listOf("bật đèn", "tắt đèn đi", "màu đỏ", "độ sáng 50%", "sáng hơn", "khu vực 2 màu xanh", "Chế độ thở")) assertTrue(q, HoiDap.lenhNgan(q)) }
    @Test fun khongPhaiLenhNgan() {
        for (q in listOf("tôi buồn quá", "tối nay chán thật", "sáng nay mệt quá", "màu gì đẹp", "bật màu nào cho lãng mạn", "chế độ chào là gì", "bật đèn đỏ rồi kể anh nghe chuyện vui", ""))
            assertFalse(q, HoiDap.lenhNgan(q))
    }
}
