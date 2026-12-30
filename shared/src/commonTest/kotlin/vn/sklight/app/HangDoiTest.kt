package vn.sklight.app

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HangDoiTest {
    private val h = HopGia(); private val g = dungS(h)
    @AfterTest fun tra() = traS()
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun banThiGiuGoiThuLai() { h.ban = 3; h.send(b(0x2E, 0x90, 1), 1); g.qua(1000); assertEquals(listOf("2E9001"), h.daGui) }
    @Test fun banMaiThiBoSauTamLan() {
        h.ban = 9; h.send(b(0x2E, 0x90, 1)); h.send(b(0x2E, 0x90, 2)); g.qua(3000)
        assertEquals(listOf("2E9002"), h.daGui, "gói đầu bỏ sau 1 lần gửi và 8 lần thử lại, gói sau vẫn đi")
    }
    @Test fun cungKhoaThiChiGiuGoiCuoi() {
        for (i in 1..50) { h.send(Protocol.color(true, i, i, false), 2); g.qua(5) }
        g.qua(2000); assertTrue(h.daGui.size in 2..20); assertEquals(Protocol.color(true, 50, 50, false).hexChu(), h.daGui.last())
    }
    @Test fun cachNhau40ms() { for (i in 1..5) h.send(b(0x2E, 0x90, i)); g.qua(100); assertEquals(3, h.daGui.size); g.qua(80); assertEquals(5, h.daGui.size) }
    @Test fun matKenhThiDungVaChayLaiDuoc() { h.noi = false; h.send(b(0x2E, 0x90, 1)); g.qua(500); h.hang.xoa(); h.noi = true; h.send(b(0x2E, 0x90, 2)); g.qua(100); assertEquals(listOf("2E9002"), h.daGui) }

    @Test fun hopChuKhongBaoGioNhanKhung2E() {
        h.datTxt(true); S.txt.value = true
        h.send(Protocol.query(5)); h.send(Protocol.bright(true, true, 9, 9)); h.sendText("<0A01>"); g.qua(500)
        assertEquals(listOf("<0A01>".encodeToByteArray().hexChu()), h.daGui)
    }
    @Test fun hopKhungKhongNhanLenhChu() { h.sendText("<0A01>"); g.qua(500); assertEquals(0, h.daGui.size) }
    @Test fun khongDuocGuiThiChiChanLenhGhi() {
        Cong.duocGui = { false }; h.send(Protocol.bright(true, true, 9, 9)); h.send(Protocol.query(5)); g.qua(500)
        assertEquals(listOf(Protocol.query(5).hexChu()), h.daGui)
    }
    @Test fun demoThiBoMoiLenh() { Demo.on.value = true; h.send(Protocol.query(5)); g.qua(500); Demo.on.value = false; assertEquals(0, h.daGui.size) }

    @Test fun tachKhung() {
        fun t(s: String) = phanTich(s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()).map { it.hexChu() }
        val a = "2E7C0300112233"; val c = "2E7C020144AA"
        assertEquals(listOf(a), t(a)); assertEquals(listOf(a, c, a), t(a + c + a))
        assertEquals(listOf(a, c), t("FF$a$c"), "FF báo đã nhận dính ngay trước khung")
        assertEquals(listOf(a, "2E7C02"+"01"), t(a + "2E7C0201"), "khung cuối cụt vẫn đưa lên")
        assertEquals(listOf("2E7C09000102"), t("2E7C09000102"), "khung đầu cụt")
        assertEquals(listOf("0102030405"), t("0102030405")); assertEquals(listOf(a), t(a + "0102030405"), "rác sau khung thì bỏ")
        assertEquals(listOf("FF"), t("FF"))
    }

    @Test fun moiNoiThiHoiDungThuTu() {
        h.batDau("A"); g.qua(799); assertEquals(0, h.daGui.size, "chờ hộp sẵn sàng 0,8 giây")
        g.qua(1600)
        val i = Protocol.init().map { it.hexChu() }
        assertEquals(listOf(i[0], Protocol.bright(true, true, 100, 100).hexChu(), Protocol.query(1).hexChu()) + i.drop(1), h.daGui)
    }
    @Test fun hoiLaiKhoiConThieuToiDaChinLuot() {
        h.batDau("A"); g.qua(3200); h.daGui.clear(); g.qua(2000)
        assertEquals(listOf(5, 0x0D, 7).map { Protocol.query(it).hexChu() }, h.daGui)
        S.p07 = intArrayOf(0, 0, 7); S.onFactory(5, 4); h.daGui.clear(); g.qua(2000); assertEquals(listOf(Protocol.query(5).hexChu()), h.daGui.filter { it != Protocol.query(2).hexChu() && it != Protocol.query(15).hexChu() })
        g.qua(30_000); h.daGui.clear(); g.qua(20_000)
        assertEquals(emptyList(), h.daGui.filter { it == Protocol.query(5).hexChu() }, "hết lượt thì thôi hỏi")
    }
    @Test fun khoi05VeThiDocDuocVaVuaGhiThiBoQua() {
        h.batDau("A"); g.qua(100); h.ve(Protocol.frame(0x7C, 5, 0x11, 0x44, 0x22, 1, 8, 0, 3, 0xF0).hexChu())
        assertEquals(listOf(0x11, 0x44, 0x22, 1, 8, 0, 3, 0xF0), S.blk!!.toList())
        h.send(Protocol.block05(S.blk!!), 10, true); h.ve(Protocol.frame(0x7C, 5, 0, 0, 0, 0, 0, 0, 0, 0).hexChu())
        assertEquals(0x11, S.blk!![0], "nửa giây sau khi ghi thì bỏ trả lời cũ"); g.qua(600)
        h.ve(Protocol.frame(0x7C, 5, 1, 0, 0, 0, 0, 0, 0, 0).hexChu()); assertEquals(1, S.blk!![0])
    }
    @Test fun baKhungDinhNhauDeuDocDuoc() {
        h.batDau("A"); h.ve("FF" + Protocol.frame(0x7C, 0x0D, 5, 4).hexChu() + Protocol.frame(0x7C, 7, 1, 2, 7).hexChu() + Protocol.frame(0x7C, 8, 1, 2, 7).hexChu())
        assertEquals(listOf(1, 2, 7), S.p07!!.toList()); assertTrue(S.fac != null && S.got08)
    }
}
