package vn.sklight.app

import kotlin.test.*
import kotlin.test.Test

class ActRuleTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val day = 86_400_000L
    private fun trial(left: Int, win: Long = 0, grace: Long = 0) = BoxSaved("trial", "", "", true, true, left, win, grace, emptyList())

    @Test fun loaiMa() {
        assertEquals(CodeKind.NEW6, ActRule.kind("k7m2x9"))
        assertEquals(CodeKind.NEW6, ActRule.kind(" K7M-2X9 "))
        assertEquals(CodeKind.OLD00, ActRule.kind("00K7M2"))
        assertEquals(CodeKind.OLD00, ActRule.kind("00OI10"))          // tem cũ có thể có O, I, 0, 1
        assertEquals(CodeKind.MASTER8, ActRule.kind("ABCDEFGH"))
        assertEquals(CodeKind.NEED00, ActRule.kind("K7M2"))
        for (s in listOf("K0M2X9", "K7M2X", "", "ABCDEFG", "ABCDEFGHJ")) assertEquals(CodeKind.BAD, ActRule.kind(s), s)
    }

    @Test fun banLuuCuaAppCu() {
        val b = ActRule.parse("2026-01-05|2028-01-05|0")!!
        assertEquals("done", b.state)
        for (n in Net.values()) assertEquals(Gate.OPEN, ActRule.gate(b, now, n))
        assertFalse(ActRule.needAsk(b))
        val c = ActRule.parse("2026-01-05|2028-01-05|1")!!
        for (n in Net.values()) assertEquals(Gate.OPEN_REMIND, ActRule.gate(c, now, n))
        assertTrue(ActRule.needAsk(c))
        assertNull(ActRule.parse(null)); assertNull(ActRule.parse(""))
        assertNotNull(ActRule.parse("||0"))                           // app cũ có thể lưu ngày trống
    }

    @Test fun thieuBienSoChiNhac() {
        val b = BoxSaved("done", "2026-01-05", "2028-01-05", false, true, 0, 0, 0, emptyList())
        assertEquals(Gate.OPEN_REMIND, ActRule.gate(b, now, Net.OFFLINE)); assertTrue(ActRule.needAsk(b))
    }

    @Test fun chuaTungNhapMa() {
        assertEquals(Gate.ASK_CODE, ActRule.gate(null, now, Net.OK))
        assertEquals(Gate.NEED_NET, ActRule.gate(null, now, Net.OFFLINE))
        assertEquals(Gate.NEED_NET, ActRule.gate(null, now, Net.SERVER_DOWN))
        assertTrue(ActRule.needAsk(null))
    }

    @Test fun namLanBoQua() {
        for (n in Net.values()) assertEquals(Gate.ASK_INFO, ActRule.gate(trial(1), now, n))
        assertEquals(Gate.OPEN, ActRule.gate(trial(0, now + 5 * min), now, Net.OFFLINE))
        assertEquals(Gate.FORCE_INFO, ActRule.gate(trial(0, now - 1), now, Net.OK))
        assertEquals(Gate.NEED_NET, ActRule.gate(trial(0, now - 1), now, Net.OFFLINE))
    }

    @Test fun chinhGioMayKhongKeoDai() {
        assertEquals(Gate.ASK_INFO, ActRule.gate(trial(2, now + 31 * min), now, Net.OK))
        assertEquals(Gate.FORCE_INFO, ActRule.gate(trial(0, now + 31 * min), now, Net.OK))
    }

    @Test fun skCoreHongChoDungTam7Ngay() {
        assertEquals(Gate.OPEN, ActRule.gate(trial(0), now, Net.SERVER_DOWN))
        assertEquals(Gate.OPEN, ActRule.gate(trial(0, grace = now - 6 * day), now, Net.SERVER_DOWN))
        assertEquals(Gate.FORCE_INFO, ActRule.gate(trial(0, grace = now - 8 * day), now, Net.SERVER_DOWN))
        assertEquals(Gate.FORCE_INFO, ActRule.gate(trial(0, grace = now + day), now, Net.SERVER_DOWN))
    }

    @Test fun boQuaTrenMay() {
        val b = ActRule.skipLocal(trial(1), now, "x1")
        assertEquals(0, b.skipsLeft); assertEquals(listOf("x1"), b.pending); assertEquals(now + 30 * min, b.windowEndMs)
        assertEquals(Gate.OPEN, ActRule.gate(b, now + 29 * min, Net.OFFLINE))
        assertEquals(Gate.FORCE_INFO, ActRule.gate(b, now + 31 * min, Net.OK))
        assertEquals(0, ActRule.skipLocal(b, now, "x2").skipsLeft)
    }

    @Test fun gioMaDaiLy() {
        assertEquals(20 * min, ActRule.masterLeftMs(1000, 3, 30 * min, 1000 + 10 * min, 3))
        assertEquals(0, ActRule.masterLeftMs(1000, 3, 30 * min, 1000 + 40 * min, 3))
        assertEquals(0, ActRule.masterLeftMs(1000, 3, 30 * min, 1000 + 10 * min, 4))
        assertEquals(0, ActRule.masterLeftMs(5000, 3, 30 * min, 1000, 3))
    }

    // Vặn lùi giờ máy không mở lại được 30 phút đã hết: trong cùng một lần bật máy thì đếm bằng đồng hồ chạy liên tục
    @Test fun vanLuiGioKhongMoLai30Phut() {
        val b = ActRule.skipLocal(trial(1), now, "x1", 1000, 7)
        assertEquals(Gate.OPEN, ActRule.gate(b, now + 29 * min, Net.OK, 1000 + 29 * min, 7))
        assertEquals(Gate.FORCE_INFO, ActRule.gate(b, now + min, Net.OK, 1000 + 40 * min, 7))      // giờ máy bị vặn lùi
        assertEquals(Gate.OPEN, ActRule.gate(b, now + 5 * min, Net.OK, 2 * min, 8))                // màn xe khởi động lại: theo giờ máy
        assertEquals(Gate.FORCE_INFO, ActRule.gate(b, now + 31 * min, Net.OK, 2 * min, 8))
    }

    // SK Core nói đã hết 30 phút thì chỉ giữ 30 phút đang chạy thật trên máy (bấm Bỏ qua lúc mất mạng)
    @Test fun gop30PhutVoiSkCore() {
        val old = ActRule.skipLocal(trial(1), now, "x1", 1000, 7); val sv = trial(0)
        val a = ActRule.keepWindow(sv, old, now + 5 * min, 1000 + 5 * min, 7)
        assertEquals(old.windowEndMs, a.windowEndMs); assertEquals(old.winEndEl, a.winEndEl); assertEquals(7, a.winBoot)
        assertEquals(sv, ActRule.keepWindow(sv, old, now + min, 1000 + 40 * min, 7))               // đã hết, giờ máy vặn lùi
        assertEquals(sv, ActRule.keepWindow(sv, old, now + min, 2 * min, 8))                       // máy đã khởi động lại: tin SK Core
        assertEquals(sv, ActRule.keepWindow(sv, null, now, 1000, 7))
        val done = sv.copy(state = "done"); assertEquals(done, ActRule.keepWindow(done, old, now, 1000, 7))
        val moi = trial(0, now + 30 * min).copy(winEndEl = 1000 + 35 * min, winBoot = 7)
        assertEquals(moi, ActRule.keepWindow(moi, old, now + 5 * min, 1000 + 5 * min, 7))          // SK Core cho dài hơn thì lấy của SK Core
    }

    // Câu trả lời muộn của hộp này không được làm bỏ câu trả lời của hộp khác
    @Test fun soLanDoiTheoTungHop() {
        val v = BoxVer(); val b0 = v.of("BB")
        v.bump("AA"); assertEquals(b0, v.of("bb"))
        v.bump("bb"); assertEquals(b0 + 1, v.of("BB"))
    }

    // Đang chờ điền thông tin hoặc bấm Bỏ qua: nút nổi, Android Auto, nút nguồn không điều khiển được đèn
    @Test fun choBoQuaThiChuaDieuKhien() {
        for (g in listOf(Gate.OPEN, Gate.OPEN_REMIND)) assertTrue(ActRule.canControl(true, g, false))
        assertFalse(ActRule.canControl(true, Gate.ASK_INFO, false))
        assertFalse(ActRule.canControl(false, Gate.FORCE_INFO, false))
        assertTrue(ActRule.canControl(false, Gate.ASK_INFO, true))      // chế độ nghiên cứu
    }

    /** Mã chuyển app: nhập là dùng luôn, không nhắc điền thông tin, không có ngày hết hạn. */
    @Test fun maChuyenAppKhongBaoHanh() {
        val b = BoxSaved("done", "2026-12-31", "", false, false, 0, 0, 0, emptyList(), noWarranty = true)
        assertEquals(b, ActRule.parse(ActRule.format(b)))
        assertEquals(Gate.OPEN, ActRule.gate(b, now, Net.OFFLINE)); assertFalse(ActRule.needAsk(b))
        // dòng lưu của bản trước không có ô này: vẫn là mã có bảo hành
        assertFalse(ActRule.parse("2026-01-05|2028-01-05|0|done|0|0|0|0||0|0")!!.noWarranty)
    }

    @Test fun vongTronTheoDungSoThang() {
        assertEquals(365, ActRule.totalDays("2026-01-05", "2027-01-05"))
        assertEquals(730, ActRule.totalDays("2026-01-05", "2028-01-05"))
        assertEquals(366, ActRule.totalDays("2027-12-31", "2028-12-31"))   // năm nhuận
        assertEquals(730, ActRule.totalDays("", "2028-01-05")); assertEquals(730, ActRule.totalDays("2026-01-05", "x"))
    }

    @Test fun luuRoiDocLai() {
        for (b in listOf(trial(3, now, 5).copy(pending = listOf("a", "b"), winEndEl = 9, winBoot = 4), trial(0),
            BoxSaved("done", "2026-01-05", "2028-01-05", true, false, 0, 0, 0, emptyList()))) assertEquals(b, ActRule.parse(ActRule.format(b)))
        assertTrue(ActRule.format(BoxSaved("done", "2026-01-05", "2028-01-05", false, false, 0, 0, 0, emptyList())).startsWith("2026-01-05|2028-01-05|0"))
    }
}
