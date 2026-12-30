package vn.sklight.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.test.AfterTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeLink(bt: BtState = BtState.ON) : BleLink {
    override val state = MutableStateFlow(bt)
    override val found = MutableStateFlow(listOf<BoxDev>())
    override val connected = MutableStateFlow(false)
    override val textBox = MutableStateFlow(false)
    override val error = MutableStateFlow<String?>(null)
    override val saiLoai = MutableStateFlow(false)
    override val name = MutableStateFlow<String?>("CZH2-A")
    override val mtu = 180
    override val incoming = MutableSharedFlow<ByteArray>()
    var scans = 0; var dung = 0; var drops = 0; var busy = 0
    val connects = ArrayList<String>(); val sent = ArrayList<ByteArray>()
    override fun scan() { scans++ }
    override fun stopScan() { dung++ }
    override fun connect(id: String) { connects.add(id) }
    override fun disconnect() { drops++; connected.value = false }
    override fun write(frame: ByteArray): Boolean { if (busy > 0) { busy--; return false }; sent.add(frame); return true }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BoxSessionTest {
    /** Đồng hồ và hẹn giờ chạy theo giờ ảo của runTest. */
    private fun TestScope.mo(l: FakeLink): BoxSession {
        val sc = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        dungS(HopGia()); S.connected.value = false
        henGio = object : HenGio { override fun sau(ms: Long, viec: () -> Unit): Hen { val j = sc.launch { delay(ms); viec() }; return object : Hen { override fun huy() { j.cancel() } } } }
        gioThu = { 1_800_000_000_000L + testScheduler.currentTime }
        return BoxSession(l, sc).also { S.ble = it }
    }
    @AfterTest fun tra() = traS()
    private fun TestScope.noi(l: FakeLink, s: BoxSession) { s.connect("A"); l.connected.value = true; advanceTimeBy(10_000); runCurrent(); l.sent.clear() }

    @Test fun tenHop() {
        for (n in listOf("CTH2-11", "CZH2-13", "Pocket Link", "XBT2", "atw-01", "rch 5")) assertTrue(isBoxName(n), n)
        for (n in listOf("AirPods", "", "iPhone", "my rch")) assertFalse(isBoxName(n), n)
    }

    @Test fun noiXongGuiDungThuTuHoi() = runTest {
        val l = FakeLink(); val s = mo(l); s.connect("A"); l.connected.value = true
        advanceTimeBy(700); runCurrent(); assertEquals(0, l.sent.size, "chờ hộp sẵn sàng 0,8 giây như Android")
        advanceTimeBy(5_000); runCurrent()
        val e = Protocol.init().map { it.hexChu() }; val g = l.sent.map { it.hexChu() }
        assertEquals(listOf(e[0], Protocol.bright(true, true, 100, 100).hexChu(), Protocol.query(1).hexChu()) + e.drop(1), g.take(e.size + 2))
        assertTrue(S.connected.value); assertEquals("CZH2-A", S.devName.value); assertTrue(S.isCzh.value)
    }

    @Test fun noiDaKetNoiVaDaNgat() = runTest {
        val l = FakeLink(); val s = mo(l); BaoNoi.quen(); L.set(0); MayGia.daNoi.clear(); noi(l, s)
        assertEquals(listOf(BaoNoi.DA_NOI), MayGia.daNoi)
        l.connected.value = false; advanceTimeBy(5_000); l.connected.value = true; advanceTimeBy(20_000); runCurrent()
        assertEquals(listOf(BaoNoi.DA_NOI), MayGia.daNoi, "chập chờn")
        s.disconnect(); assertEquals(listOf(BaoNoi.DA_NOI, BaoNoi.DA_NGAT), MayGia.daNoi); BaoNoi.quen()
    }

    @Test fun keoMauNhanhChiGiuMauCuoi() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        for (i in 1..50) { S.setColor(i); advanceTimeBy(5) }
        advanceTimeBy(2_000); runCurrent()
        l.sent.removeAll { it[1] == 0x90.toByte() }                 // lệnh hỏi định kỳ, không phải lệnh màu
        assertTrue(l.sent.size in 2..20, "gửi ${l.sent.size} lệnh")
        assertContentEquals(Protocol.color(true, 50, 50, false), l.sent.last())
    }

    @Test fun mauKhongDeMatDoSang() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        S.setBright(30); S.setColor(0xFF0000); S.setPower(false)
        advanceTimeBy(1_000); runCurrent()
        assertTrue(l.sent.any { it.contentEquals(Protocol.color(true, 0xFF0000, 0xFF0000, false)) })
        S.setPower(true); advanceTimeBy(1_000); runCurrent()
        assertContentEquals(Protocol.bright(true, true, 30, 30), l.sent.last { it[1] == 0x8D.toByte() && it[3].toInt() == 0 })
    }

    @Test fun mayBanThiGuiLai() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        l.busy = 3; s.send(Protocol.color(true, 7, 7, false), 2); advanceTimeBy(1_000); runCurrent()
        assertContentEquals(Protocol.color(true, 7, 7, false), l.sent.single())
    }

    @Test fun rotThiNoiLaiDungHopDaChon() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s); l.connects.clear()
        l.found.value = listOf(BoxDev("B", "CZH2-B", -30), BoxDev("A", "CZH2-A", -80))
        l.connected.value = false; advanceTimeBy(1_199); runCurrent(); assertEquals(0, l.connects.size)
        advanceTimeBy(200_000); runCurrent()
        assertTrue(l.connects.size in 4..10, "thử ${l.connects.size} lần"); assertEquals(setOf("A"), l.connects.toSet())
        l.connected.value = true; runCurrent(); val n = l.connects.size
        advanceTimeBy(300_000); runCurrent(); assertEquals(n, l.connects.size, "nối được rồi thì thôi thử")
    }

    @Test fun noiLaiThiQuenCaiDatCuCuaHop() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        S.blk = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8); S.got06 = true; S.got08 = true
        l.connected.value = false; advanceTimeBy(5_000); runCurrent()
        l.connected.value = true; runCurrent()
        assertEquals(null, S.blk, "máy khác có thể đã đổi cài đặt trong hộp: phải đọc lại rồi mới cho ghi"); assertFalse(S.got06); assertFalse(S.got08)
    }

    @Test fun tuNgatThiKhongNoiLai() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s); l.connects.clear()
        s.disconnect(); advanceTimeBy(300_000); runCurrent()
        assertEquals(1, l.drops); assertEquals(0, l.connects.size)
    }

    @Test fun matNoiThiBoLenhCu() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        l.busy = 1; S.setColor(1); l.connected.value = false; runCurrent(); advanceTimeBy(500); runCurrent()
        assertEquals(0, l.sent.size)
    }

    @Test fun tatBluetoothHoacThieuQuyenThiKhongTim() = runTest {
        for (b in listOf(BtState.OFF, BtState.NO_PERMISSION, BtState.UNSUPPORTED, BtState.UNKNOWN)) { val l = FakeLink(b); mo(l).scan(); assertEquals(0, l.scans, b.name) }
        val l = FakeLink(); mo(l).scan(); assertEquals(1, l.scans)
    }

    @Test fun batLaiBluetoothThiNoiNgay() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s); l.connects.clear()
        l.state.value = BtState.OFF; l.connected.value = false; advanceTimeBy(120_000); runCurrent()
        assertEquals(0, l.connects.size, "tắt Bluetooth thì không thử")
        l.state.value = BtState.ON; runCurrent(); assertEquals(listOf("A"), l.connects)
    }

    @Test fun hopLenhChuKhongNhanKhung2E() = runTest {
        val l = FakeLink(); l.textBox.value = true; val s = mo(l); s.connect("A"); l.connected.value = true
        S.setColor(5); S.setPower(false); advanceTimeBy(5_000); runCurrent(); assertEquals(0, l.sent.count { it[0].toInt() == 0x2E })
    }

    @Test fun timHopTuDungSauBayGiay() = runTest {
        val l = FakeLink(); val s = mo(l); s.scan(); assertTrue(S.scanning.value); advanceTimeBy(6_900); runCurrent(); assertEquals(0, l.dung)
        l.found.value = listOf(BoxDev("A", "CZH2-A", -50)); runCurrent(); assertEquals("CZH2-A", S.devices.single().name)
        advanceTimeBy(200); runCurrent(); assertEquals(1, l.dung); assertFalse(S.scanning.value)
    }
    @Test fun saiLoaiHopThiThoiThuLai() = runTest {
        val l = FakeLink(); val s = mo(l); s.connect("A"); l.error.value = "Không đúng loại"; l.saiLoai.value = true; runCurrent(); l.connects.clear()
        advanceTimeBy(300_000); runCurrent(); assertEquals(0, l.connects.size); assertEquals("Không đúng loại", S.scanErr.value); assertFalse(s.wants)
    }
    @Test fun moAppThiTuNoiHopLanTruoc() = runTest {
        val l = FakeLink(BtState.UNKNOWN); mo(l); S.savedMac = "A"; S.autoConnect(); assertEquals(0, l.connects.size)
        l.state.value = BtState.ON; runCurrent(); assertEquals(listOf("A"), l.connects.take(1))
    }
    @Test fun hopTraLoiThiAppDocDuoc() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s); l.incoming.emit(Protocol.frame(0x7C, 0x0D, 0x0D, 3)); runCurrent()
        assertEquals(listOf(0x0D, 3), S.fac!!.toList())
    }
    @Test fun khongHoiCheDoKhiVuaDoiMau() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s); advanceTimeBy(9_000); runCurrent()
        assertTrue(l.sent.any { it.contentEquals(Protocol.query(2)) }, "rảnh thì 4 giây hỏi lại chế độ đèn một lần")
        l.sent.clear(); repeat(20) { S.setColor(it); advanceTimeBy(1_000) }
        assertFalse(l.sent.any { it.contentEquals(Protocol.query(2)) })
    }
}
