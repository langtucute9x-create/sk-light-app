package vn.sklight.app

import kotlin.test.*

/** iPhone treo app khi chạy nền: lúc mở lại chỉ được gửi trạng thái mới nhất, không gửi bù các nhịp đã lỡ. */
class ChayNenTest {
    private val hop = HopGia(); private val g = dungS(hop)
    private val nhoSeq = Seqs.list.toList()
    @AfterTest fun tra() { Auto.leave(); Seqs.list.clear(); Seqs.list.addAll(nhoSeq); traS() }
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
}
