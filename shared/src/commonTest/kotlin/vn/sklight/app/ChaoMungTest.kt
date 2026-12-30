package vn.sklight.app

import kotlin.test.*

/** Trang Chào mừng và Chức năng xe: chưa đọc được cài đặt của hộp thì không ghi mò; đổi một mục thì các mục khác giữ nguyên. */
class ChaoMungTest {
    private val h = HopGia(); private val g = dungS(h)
    @AfterTest fun tra() { S.blk = null; S.p07 = null; S.fac = null; X.p09 = null; traS() }
    private fun ghi() = h.daGui.filter { it.startsWith("2E8D") }

    @Test fun chuaDocThiMoiNutDeuKhongGhi() {
        h.batDau("AA:BB:CC:DD:EE:01"); g.qua(3000)
        S.blk = null; S.p07 = null; S.fac = null; X.p09 = null; S.got06 = false; S.got08 = false; h.daGui.clear(); MayGia.daBao.clear();
        assertFalse(S.setBlk(1, 0x04, 0x04)); assertFalse(S.setBlk(3, 0x10, 0x10)); assertFalse(S.setBlk(3, 0x07, 7)); assertFalse(S.setBlk(3, 0x08, 0x08))
        assertFalse(S.setBlkNhieu(listOf(Triple(1, 0x02, 0x02), Triple(0, 0x80, 0x80))))
        assertFalse(X.setFlow(0, true)); assertFalse(X.setVoiceBit(1, true)); assertFalse(X.setFac(0, 0x40, 0x40)); assertFalse(X.pickWelcomeRgb(false, 0x00FF00))
        S.setWSpeed(2); S.setWStart(3); S.setWDir(1, true); S.setLed(2, 40)
        need(); g.qua(1000)
        assertEquals(emptyList(), ghi())
        assertTrue(MayGia.daBao.any { it.startsWith("Chưa đọc được cài đặt từ hộp") }, MayGia.daBao.toString())
    }

    @Test fun doiMotMucChiDoiDungBitDo() {
        h.batDau("AA:BB:CC:DD:EE:01"); g.qua(3000)
        val goc = intArrayOf(0xA5, 0x5A, 0x11, 0x1A, 60, 0x10, 0x03, 0x20)
        for (i in 0..3) for (bit in 0..7) {
            S.blk = goc.copyOf(); h.daGui.clear()
            val m = 1 shl bit; assertTrue(S.setBlk(i, m, goc[i].inv() and m)); g.qua(200)
            val moi = goc.copyOf(); moi[i] = moi[i] xor m
            assertContentEquals(moi, S.blk)
            assertEquals(Protocol.block05(moi).hexChu(), ghi().single(), "byte $i bit $bit")
        }
    }

    @Test fun kieuChaoVaMauChaoKhongDungMucKhac() {
        h.batDau("AA:BB:CC:DD:EE:01"); g.qua(3000)
        S.blk = intArrayOf(0xFF, 0xFF, 0xFF, 0xFF, 60, 0xFF, 0xFF, 0xFF)
        S.setBlk(3, 0x07, 2); assertEquals(0xFA, S.blk!![3])
        X.p09 = intArrayOf(1, 10, 20, 30, 2, 40, 50, 60); X.pickWelcomeRgb(false, 0x00FF00)
        assertContentEquals(intArrayOf(11, 0, 255, 0, 2, 40, 50, 60), X.p09)
    }

    @Test fun iphoneKhongDanToiTrangNapHop() { assertFalse(Cong.coTrang(17)); assertFalse(XeHinh.co3D); assertEquals(emptyList(), Cong.banHop()) }
}
