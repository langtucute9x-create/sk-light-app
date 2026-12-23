package vn.sklight.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Android Auto chỉ cho 5 màn mẫu lồng nhau; danh sách chế độ phải chia sao cho không quá: Trang chủ > Nhóm > (Khoảng) > Chế độ. */
class ManXeTest {
    @Test fun `nhom vua mot man thi khong chia`() = assertEquals(listOf(0..5), Upg.carPages(6, 6))
    @Test fun `nhom 17 che do chia 3 khoang`() = assertEquals(listOf(0..5, 6..11, 12..16), Upg.carPages(17, 6))
    @Test fun `nhom 28 che do chia 5 khoang van vua mot man`() = assertEquals(5, Upg.carPages(28, 6).size)
    @Test fun `nhom rong khong co khoang`() = assertTrue(Upg.carPages(0, 6).isEmpty())
    @Test fun `man qua nho van chia duoc`() = assertEquals(listOf(0..1, 2..3, 4..4), Upg.carPages(5, 1))
    @Test fun `moi nhom hien co deu vua 4 man`() { for (n in listOf(17, 7, 4, 6, 5, 21, 28)) assertTrue(Upg.carPages(n, 6).size <= 6) }

    // ---- khôi phục cài đặt gốc: hộp không trả lời thì phải báo, không chờ mãi
    @Test fun `het gio khi dang cho thi bao khong tra loi`() = assertEquals(3, Upg.resetTimeout(1))
    @Test fun `het gio khi da xong thi giu nguyen`() = assertEquals(2, Upg.resetTimeout(2))
    @Test fun `hop tra loi khi dang cho la xong`() = assertEquals(2, Upg.resetReply(1))
    @Test fun `hop tra loi muon sau khi het gio van la xong`() = assertEquals(2, Upg.resetReply(3))
    @Test fun `hop tra loi khi khong ai hoi thi bo qua`() = assertEquals(0, Upg.resetReply(0))
}
