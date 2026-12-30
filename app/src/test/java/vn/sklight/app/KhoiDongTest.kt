package vn.sklight.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Màn hình xe khởi động lại thì SK Light phải chạy và chào đúng một lần, dù tín hiệu nào tới trước. */
class KhoiDongTest {
    private val NGAY = 86_400_000L
    @Test fun `tin hieu khoi dong thi chao`() = assertTrue(KhoiDong.vuaKhoiDong(true, 12, 11, 40_000, NGAY))
    @Test fun `hang chan tin hieu, Android goi qua quyen doc thong bao van chao`() = assertTrue(KhoiDong.vuaKhoiDong(false, 12, 11, 40_000, NGAY))
    @Test fun `cua thu hai toi sau thi khong chao lai`() { assertFalse(KhoiDong.vuaKhoiDong(true, 12, 12, 45_000, 5_000)); assertFalse(KhoiDong.vuaKhoiDong(false, 12, 12, 45_000, 5_000)) }
    @Test fun `app bi tat giua duong roi song lai thi khong chao`() = assertFalse(KhoiDong.vuaKhoiDong(false, 12, 12, 3_600_000, 3_500_000))
    @Test fun `moi cai app luc may bat da lau thi khong chao`() = assertFalse(KhoiDong.vuaKhoiDong(false, 12, -1, 3_600_000, NGAY))
    @Test fun `khoi dong nhanh khong tang so lan van chao`() = assertTrue(KhoiDong.vuaKhoiDong(true, 12, 12, 7_000_000, NGAY))
    @Test fun `khoi dong nhanh ma dong ho lui ve truoc van chao`() = assertTrue(KhoiDong.vuaKhoiDong(true, 12, 12, 9_000, -NGAY))
    @Test fun `may khong cho biet so lan thi chi tin tin hieu khoi dong`() { assertTrue(KhoiDong.vuaKhoiDong(true, -1, -1, 40_000, NGAY)); assertFalse(KhoiDong.vuaKhoiDong(false, -1, -1, 40_000, NGAY)) }
    @Test fun `box khai pin gia van la man xe`() { assertTrue(KhoiDong.khongCoPin(true, 0)); assertTrue(KhoiDong.khongCoPin(false, 0)); assertFalse(KhoiDong.khongCoPin(true, 4100)); assertFalse("không rõ điện áp thì coi là có pin", KhoiDong.khongCoPin(true, -1)) }
}
