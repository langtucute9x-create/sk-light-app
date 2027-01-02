package vn.sklight.driver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kiểm tra logic 0.7.0: mức báo, giới hạn tốc độ, câu đọc, chống lặp, ghi chuyến đi. */
class LogicTest {
    @Test fun mucBaoGan() {
        assertEquals(Rules.nearDist(55f), Rules.nearDist(55f, 1), 0f)   // mặc định = tiêu chuẩn như trước
        assertEquals(63.25f, Rules.nearDist(55f, 0), 0.01f)              // sớm: +15%
        assertEquals(46.75f, Rules.nearDist(55f, 2), 0.01f)                // muộn: -15%
        assertEquals(85f, Rules.nearDist(100f, 2), 0.01f)
        assertEquals(2, Rules.level(63f, 55f, 0))
        assertEquals(1, Rules.level(63f, 55f, 1))
        assertEquals(2, Rules.level(46f, 55f, 2)); assertEquals(1, Rules.level(48f, 55f, 2)); assertEquals(3, Rules.level(15f, 55f, 2, 70f))
    }

    @Test fun gioiHanTocDo() {
        val g = LimitPick()
        assertEquals(0 to 0, g.pick(0))
        assertEquals(60 to 1, g.pick(60))
        g.tap(80); assertEquals(80 to 2, g.pick(60))      // chọn tay đè lên số SK Light
        assertEquals(80 to 2, g.pick(60))                 // SK Light vẫn báo số cũ: giữ chọn tay
        assertEquals(50 to 1, g.pick(50))                 // gặp biển mới: bỏ chọn tay
        g.tap(90); g.tap(90); assertEquals(50 to 1, g.pick(50))  // chạm lại số đang chọn: về số SK Light
        g.tap(70); assertEquals(70 to 2, g.pick(0))       // SK Light mất tín hiệu: vẫn dùng số chọn tay
        assertTrue(overSpeed(63f, 60)); assertFalse(overSpeed(62f, 60)); assertFalse(overSpeed(150f, 0))
    }

    @Test fun cauDoc() {
        assertEquals("Chú ý xe phía trước", Speak.phrase(1, 2, 0, false, false, 0))
        assertEquals("Phanh", Speak.phrase(2, 3, 0, false, false, 0))
        assertEquals("Có người phía trước", Speak.phrase(1, 3, 3, false, false, 0))
        assertNull(Speak.phrase(3, 3, 0, false, false, 0))          // vẫn quá gần: không đọc lại
        assertNull(Speak.phrase(3, 2, 0, false, false, 0))          // từ quá gần lùi về gần: không đọc
        assertEquals("Quá tốc độ, giới hạn 60", Speak.phrase(1, 1, 0, false, true, 60))
        assertNull(Speak.phrase(1, 1, 0, true, true, 60))
    }

    @Test fun chongLap() {
        val g = Gate(8000L)
        assertTrue(g.allow("Phanh", 1000L)); assertFalse(g.allow("Phanh", 8999L)); assertTrue(g.allow("Phanh", 9000L))
        assertTrue(g.allow("Chú ý xe phía trước", 9001L))
    }

    @Test fun chuyenDi() {
        val t = TripLog()
        assertFalse(t.feed(0L, 5f, 1, 50f, 0, 0.0)); assertFalse(t.active)       // chưa chạy: chưa bắt đầu
        var now = 10_000L
        t.feed(now, 50f, 1, 80f, 60, 0.0)
        for (i in 1..60) { now += 1000; t.feed(now, 50f, 1, 80f, 60, 14.0) }      // 60 giây an toàn
        assertEquals(60_000L, t.driveMs); assertEquals(840.0, t.distM, 0.01)
        now += 1000; t.feed(now, 70f, 2, 60f, 60, 0.0)                            // vào gần + quá tốc độ
        now += 1000; t.feed(now, 70f, 3, 40f, 60, 0.0)                            // vào quá gần
        now += 1000; t.feed(now, 70f, 3, 38f, 60, 0.0)                            // vẫn quá gần: không đếm thêm
        assertEquals(1, t.nNear); assertEquals(1, t.nClose); assertEquals(1, t.nOver); assertEquals(3, t.events.size)
        now += 10_000; t.feed(now, 70f, 1, 80f, 60, 0.0)                          // mất hình 10 giây: không cộng
        assertEquals(63_000L, t.driveMs)
        val stop = now
        now += 60_000; assertFalse(t.feed(now, 0f, 0, -1f, 60, 0.0))
        now += 5 * 60_000; assertTrue(t.feed(now, 0f, 0, -1f, 60, 0.0))           // đứng yên quá 5 phút: hết chuyến
        assertEquals(stop, t.end); assertFalse(t.active)
    }

    /** 25/12/2026: đường 70 mà đọc "quá tốc độ, giới hạn 50": số lấy từ bản đồ mở có thể là đường bên cạnh nên chỉ hiện, không báo. */
    @Test fun gioiHanTuBanDoMoChiHienKhongBao() {
        val g = LimitPick()
        assertEquals(50 to 3, g.pick(50, sure = false))
        assertFalse(baoQuaTocDo(80f, 50, 3)); assertTrue(baoQuaTocDo(80f, 50, 1)); assertTrue(baoQuaTocDo(80f, 50, 2)); assertFalse(baoQuaTocDo(51f, 50, 1))
        g.tap(70); assertEquals(70 to 2, g.pick(50, sure = false))          // chọn tay thì vẫn được báo
    }

    @Test fun soChopMatRoiHienLaiThiVanGiuChonTay() {
        val g = LimitPick()
        g.pick(50); g.tap(70); g.pick(0); assertEquals(70 to 2, g.pick(50))
    }
}
