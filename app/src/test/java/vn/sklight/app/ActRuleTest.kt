package vn.sklight.app

import org.junit.Assert.*
import org.junit.Test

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
        for (s in listOf("K0M2X9", "K7M2X", "", "ABCDEFG", "ABCDEFGHJ")) assertEquals(s, CodeKind.BAD, ActRule.kind(s))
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

    @Test fun luuRoiDocLai() {
        for (b in listOf(trial(3, now, 5).copy(pending = listOf("a", "b")), trial(0),
            BoxSaved("done", "2026-01-05", "2028-01-05", true, false, 0, 0, 0, emptyList()))) assertEquals(b, ActRule.parse(ActRule.format(b)))
        assertTrue(ActRule.format(BoxSaved("done", "2026-01-05", "2028-01-05", false, false, 0, 0, 0, emptyList())).startsWith("2026-01-05|2028-01-05|0"))
    }
}
