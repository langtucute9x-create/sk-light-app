package vn.sklight.app

import kotlin.test.*

/** iPhone treo app khi chạy nền: lúc mở lại chỉ được gửi trạng thái mới nhất, không gửi bù các nhịp đã lỡ. */
class ChayNenTest {
    private val hop = HopGia(); private val g = dungS(hop)
    private val nhoSeq = Seqs.list.toList()
    @AfterTest fun tra() { ChayNen.ra(); Auto.leave(); Seqs.list.clear(); Seqs.list.addAll(nhoSeq); traS() }
    private fun mau() = hop.daGui.filter { it.startsWith("2E8D0801") }

    @Test fun moLaiKhongGuiBu() {
        Seqs.list.clear(); Seqs.list.add(Seq("Thử", listOf(0xFF0000, 0x00FF00, 0x0000FF), true, false))
        hop.batDau("A"); g.qua(12_000); hop.daGui.clear()
        S.pickAuto(Auto.SEQ_BASE); g.qua(2_000)
        assertTrue(mau().size in 8..12, "đang chạy: 5 lần mỗi giây, có ${mau().size}")
        g.ngu(60_000); hop.daGui.clear(); g.qua(1_000)
        assertTrue(mau().size in 4..7, "một giây sau khi mở lại, có ${mau().size}")
        assertTrue(hop.daGui.size <= mau().size + 3, "không dồn câu hỏi trạng thái: ${hop.daGui}")
    }

    @Test fun nhipKhongPhuThuocLucNgu() {
        Seqs.list.clear(); Seqs.list.add(Seq("Thử", listOf(0xFF0000, 0x00FF00, 0x0000FF), true, false))
        fun mauSau(ngu: Boolean): String { S.pickAuto(Auto.SEQ_BASE); g.qua(2_000); if (ngu) g.ngu(60_000) else g.qua(60_000); hop.daGui.clear(); g.qua(200); val m = mau().last(); Auto.leave(); return m }
        assertEquals(mauSau(false), mauSau(true), "mở lại phải ra đúng màu của thời điểm đó")
    }

    // ---- giữ app thức khi chạy nền (iPhone) ----
    private fun batDauVe() {
        may.kho("chaynen").ghi { xoa("chay"); xoa("lau"); xoa("lan") }
        hop.batDau("A"); g.qua(12_000); S.pickAuto(101); g.qua(1_000); hop.daGui.clear()
    }

    @Test fun oNenDangVeThiHoiHopMoiHaiGiay() {
        batDauVe(); ChayNen.vao(); g.qua(20_000)
        val n = hop.daGui.count { it == Protocol.query(0x00).hexChu() }
        assertTrue(n in 10..11, "20 giây hỏi khoảng 10 lần, có $n")
        assertTrue(mau().size > 80, "đèn vẫn được vẽ, có ${mau().size}")
        ChayNen.ra(); hop.daGui.clear(); g.qua(10_000)
        assertEquals(0, hop.daGui.count { it == Protocol.query(0x00).hexChu() }, "về lại màn hình thì thôi hỏi")
    }
    @Test fun cheDoCuaHopThiKhongHoi() {
        batDauVe(); Auto.leave(); hop.daGui.clear(); ChayNen.vao(); g.qua(20_000)
        assertEquals(0, hop.daGui.count { it == Protocol.query(0x00).hexChu() })
        S.pickAuto(101); g.qua(4_000); assertTrue(hop.daGui.any { it == Protocol.query(0x00).hexChu() }, "đang ở nền mà chạy hiệu ứng app vẽ thì hỏi lại")
        ChayNen.ra()
    }
    @Test fun tatDenHoacMatNoiThiKhongHoi() {
        batDauVe(); ChayNen.vao(); S.on.value = false; assertFalse(ChayNen.canGiuThuc()); S.on.value = true; assertTrue(ChayNen.canGiuThuc())
        S.connected.value = false; assertFalse(ChayNen.canGiuThuc()); ChayNen.ra()
        S.connected.value = true; assertFalse(ChayNen.canGiuThuc(), "app đang mở thì không cần")
    }
    @Test fun mayTuBatLaiAppThiChayTiep() {
        batDauVe(); ChayNen.vao(); g.qua(4_000); Auto.leave()              // app bị tắt ngang: không có lần gọi ra()
        ChayNen.khoiPhuc(); assertEquals(101, Auto.main.intValue)
        ChayNen.ra(); Auto.leave(); ChayNen.khoiPhuc(); assertEquals(0, Auto.main.intValue, "người dùng đã mở lại app thì không tự chạy")
    }
    @Test fun doDuocLucDenDung() {
        batDauVe(); ChayNen.vao(); g.qua(10_000); g.ngu(30_000); g.qua(10_000); ChayNen.ra()
        assertEquals("0 phút 50 giây, đứng quá 2 giây 1 lần, lâu nhất 28 giây", ChayNen.ketQua())
        batDauVe(); ChayNen.vao(); g.qua(60_000); ChayNen.ra()
        assertEquals("1 phút 0 giây, đứng quá 2 giây 0 lần, lâu nhất 0 giây", ChayNen.ketQua())
    }
}
