package vn.sklight.app

import kotlinx.coroutines.CoroutineScope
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
    override val incoming = MutableSharedFlow<ByteArray>()
    var scans = 0; var drops = 0; var busy = 0
    val connects = ArrayList<String>(); val sent = ArrayList<ByteArray>()
    override fun scan() { scans++ }
    override fun stopScan() {}
    override fun connect(id: String) { connects.add(id) }
    override fun disconnect() { drops++; connected.value = false }
    override suspend fun write(frame: ByteArray): Boolean { if (busy > 0) { busy--; return false }; sent.add(frame); return true }
}

@OptIn(ExperimentalCoroutinesApi::class)
class BoxSessionTest {
    private fun TestScope.mo(l: FakeLink): BoxSession = BoxSession(l, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
    private fun TestScope.noi(l: FakeLink, s: BoxSession) { s.connect("A"); l.connected.value = true; advanceTimeBy(10_000); runCurrent(); l.sent.clear() }

    @Test fun tenHop() {
        for (n in listOf("CTH2-11", "CZH2-13", "Pocket Link", "XBT2", "atw-01", "rch 5")) assertTrue(isBoxName(n), n)
        for (n in listOf("AirPods", "", "iPhone", "my rch")) assertFalse(isBoxName(n), n)
    }

    @Test fun noiXongGuiDungThuTuHoi() = runTest {
        val l = FakeLink(); val s = mo(l); s.connect("A"); l.connected.value = true
        advanceTimeBy(700); runCurrent(); assertEquals(0, l.sent.size, "chờ hộp sẵn sàng 0,8 giây như Android")
        advanceTimeBy(5_000); runCurrent()
        val e = Protocol.init(); assertEquals(e.size, l.sent.size)
        e.indices.forEach { assertContentEquals(e[it], l.sent[it]) }
    }

    @Test fun keoMauNhanhChiGiuMauCuoi() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        for (i in 1..50) { s.color(i); advanceTimeBy(5) }
        advanceTimeBy(2_000); runCurrent()
        assertTrue(l.sent.size in 2..20, "gửi ${l.sent.size} lệnh")
        assertContentEquals(Protocol.color(true, 50, 50, false), l.sent.last())
    }

    @Test fun mauKhongDeMatDoSang() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        s.brightness(30); s.color(0xFF0000); s.power(false)
        advanceTimeBy(1_000); runCurrent()
        assertTrue(l.sent.any { it.contentEquals(Protocol.color(true, 0xFF0000, 0xFF0000, false)) })
        assertContentEquals(Protocol.bright(false, true, 100, 100), l.sent.last { it[3].toInt() == 0 })
        s.power(true); advanceTimeBy(1_000); runCurrent()
        assertContentEquals(Protocol.bright(true, true, 30, 30), l.sent.last())
    }

    @Test fun mayBanThiGuiLai() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        l.busy = 3; s.color(7); advanceTimeBy(1_000); runCurrent()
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

    @Test fun tuNgatThiKhongNoiLai() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s); l.connects.clear()
        s.disconnect(); advanceTimeBy(300_000); runCurrent()
        assertEquals(1, l.drops); assertEquals(0, l.connects.size)
    }

    @Test fun matNoiThiBoLenhCu() = runTest {
        val l = FakeLink(); val s = mo(l); noi(l, s)
        l.busy = 1; s.color(1); l.connected.value = false; runCurrent(); advanceTimeBy(500); runCurrent()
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
        s.color(5); s.power(false); advanceTimeBy(5_000); runCurrent(); assertEquals(0, l.sent.size)
    }
}
