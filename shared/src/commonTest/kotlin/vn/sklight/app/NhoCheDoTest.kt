package vn.sklight.app

import kotlin.test.*

/** App bị tắt giữa lúc đang vẽ chế độ tự tạo rồi mở lại: chế độ chạy tiếp, màu anh chọn không bị nhịp tối của chế độ đè lên. */
class NhoCheDoTest {
    private val hop = HopGia(); private val g = dungS(hop)
    private val nhoSeq = Seqs.list.toList()
    @AfterTest fun tra() { Auto.leave(); S.savedMac = ""; Seqs.list.clear(); Seqs.list.addAll(nhoSeq); traS() }
    private fun mau() = hop.daGui.filter { it.startsWith("2E8D0801") }

    /** Tắt ngang rồi mở lại: chỉ còn những gì đã ghi vào kho. */
    private fun moLai() {
        g.qua(2_000); S.saveSettings()
        val mac = S.savedMac
        Auto.main.intValue = 0; S.mode.intValue = 0; for (i in 0..2) S.col[i] = 0x123456
        S.sens.intValue = 6; S.speed.intValue = 5; S.connected.value = false; S.customs.clear(); S.pins.clear(); S.docCaiDat(); S.savedMac = mac; Auto.resume(); g.qua(1_000)
        hop.daGui.clear(); hop.batDau(mac); g.qua(1_000)
        hop.ve("2E7C0801481101031101" + "0308"); g.qua(8_000)          // hộp báo màu đang giữ: nhịp tối 17,1,3
    }
    private fun noi() { S.savedMac = "A"; MayGia.kho("sklight").ghi { dat("mac", "A") }; hop.batDau("A"); g.qua(12_000) }

    @Test fun nhipTimChayTiepVaGiuMau() {
        noi(); S.setColor(0x00A0FF); g.qua(1_000); S.pickAuto(109); moLai()
        assertEquals(109, Auto.main.intValue); assertEquals(109, S.mode.intValue)
        assertEquals(0x00A0FF, S.col[0], "không lấy nhịp tối làm màu đã chọn")
        assertTrue(mau().size > 20, "đèn được vẽ tiếp, có ${mau().size}")
    }
    @Test fun choTheoMauCuaBoiCanhVanDungMau() {
        noi(); S.setColor(0xFF0000); g.qua(1_000)
        S.applyScene(Scene("Thử", true, 0x00FF00, 0x00FF00, 101, 0, 5, 80, 0)); moLai()
        assertEquals(101, Auto.main.intValue); assertEquals(0x00FF00, S.col[0])
    }
    @Test fun giuTocDoVaDoNhay() {
        noi(); S.sens.intValue = 3; S.pickAuto(109); S.setSpeed(8); moLai()
        assertEquals(8, S.speed.intValue); assertEquals(3, S.sens.intValue)
        val fx = hop.daGui.filter { it.startsWith("2E8D0502") }
        assertTrue(fx.isNotEmpty() && fx.all { it.startsWith("2E8D050230") }, "không ghi độ nhạy mặc định đè lên hộp: $fx")
    }
    @Test fun daRoiCheDoThiKhongChayLai() {
        noi(); S.pickAuto(109); g.qua(1_000); S.setColor(0x00A0FF); moLai()
        assertEquals(0, Auto.main.intValue); assertEquals(0, S.mode.intValue)
    }
    @Test fun hopKhacThiKhongChay() {
        noi(); S.pickAuto(109); g.qua(1_000); MayGia.kho("sklight").ghi { dat("mac", "B") }; S.savedMac = "B"; moLai()
        assertEquals(0, Auto.main.intValue)
    }
    @Test fun chuoiMauDaXoaVaXemThuThiKhongChay() {
        Seqs.list.clear(); Seqs.list.add(Seq("Thử", listOf(0xFF0000, 0x00FF00), true, false)); S.saveSettings()
        noi(); S.pickAuto(Auto.SEQ_BASE + 99); moLai(); assertEquals(0, Auto.main.intValue, "đang xem thử")
        S.pickAuto(Auto.SEQ_BASE + 7); Auto.main.intValue = 0; S.customs.clear(); S.pins.clear(); S.docCaiDat(); assertEquals(0, Auto.main.intValue, "chuỗi không còn")
    }
}
