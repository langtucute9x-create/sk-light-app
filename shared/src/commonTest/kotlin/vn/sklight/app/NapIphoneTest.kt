package vn.sklight.app

import kotlin.test.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*

/** Hộp giả ở chế độ nạp: nối trần, xin từng đoạn tệp, báo xong. */
private class HopNap : BleLink {
    override val state = MutableStateFlow(BtState.ON)
    override val found = MutableStateFlow(listOf<BoxDev>())
    override val connected = MutableStateFlow(false)
    override val textBox = MutableStateFlow(false)
    override val error = MutableStateFlow<String?>(null)
    override val saiLoai = MutableStateFlow(false)
    override val name = MutableStateFlow<String?>("CZH2-13")
    override val mtu = 180
    override val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    val gui = ArrayList<String>(); var lanNoi = 0; var ban = 0; var lanNgat = 0
    override fun scan() {}
    override fun stopScan() {}
    override fun connect(id: String) { lanNoi++; connected.value = true }
    override fun disconnect() { lanNgat++; connected.value = false }
    override fun write(frame: ByteArray): Boolean { if (!connected.value) return false; if (ban > 0) { ban--; return false }; gui.add(frame.hexChu()); return true }
    fun ve(vararg b: Int) { incoming.tryEmit(Protocol.frame(0x69, *b)) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NapIphoneTest {
    private val tep = ByteArray(2000) { (it * 7).toByte() }
    private fun TestScope.mo(l: HopNap): BoxSession {
        val sc = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        dungS(HopGia()); S.connected.value = false
        henGio = object : HenGio { override fun sau(ms: Long, viec: () -> Unit): Hen { val j = sc.launch { delay(ms); viec() }; return object : Hen { override fun huy() { j.cancel() } } } }
        gioThu = { 1_800_000_000_000L + testScheduler.currentTime }
        val s = BoxSession(l, sc); S.ble = s; duongNap = s; ganNap { s }; Iap.fast = true; Iap.setFile("thu.upg", tep)
        s.connect("A"); cho(20_000); l.gui.clear(); return s
    }
    private fun TestScope.cho(ms: Long) { advanceTimeBy(ms); runCurrent() }
    @AfterTest fun tra() {
        Iap.cancel(); duongNap = object : DuongNap { override var rawNext = false; override var rawHold = false; override var rawSeq = 0; override val wProps = 0; override fun reconnectRaw() = false; override fun reconnectAfterFlash(at: Long) {} }
        Iap.setFile("", null); Cong.dangNap = { false }; Cong.choNap = { false }; Cong.giuDuong = { false }; Cong.khungRieng = { false }; Cong.banHop = { emptyList() }; traS()
    }
    private val hoi = listOf(Protocol.frame(0xD9, 0x06), Protocol.frame(0xD9, 0x07), Protocol.frame(0xD9, 0x01, 0x5E, 0x6A, 0xEA, 0x87)).map { it.hexChu() }

    @Test fun noiLaiTranRoiNapDenXong() = runTest {
        val l = HopNap(); mo(l)
        Iap.start(); assertFalse(l.connected.value); assertTrue(Iap.active())
        cho(2000)
        assertEquals(hoi, l.gui.take(3), "nối lại xong chỉ gửi đúng ba lệnh nạp, không lệnh nào khác"); assertEquals(3, l.gui.size); assertTrue(Iap.busy)
        S.ble.send(Protocol.query(0x05)); cho(200); assertEquals(3, l.gui.size, "đang nạp thì lệnh khác bị chặn")
        l.ve(0x01); cho(100); assertEquals(Protocol.frame(0xD9, 0x81).hexChu(), l.gui.last())
        l.gui.clear(); l.ve(0x02, 72, 0, 0, 144); runCurrent(); assertEquals(listOf("FF"), l.gui, "báo nhận trước")
        cho(25)
        val d = IntArray(76); d[0] = 0x83; d[3] = 144; for (i in 0 until 72) d[4 + i] = tep[144 + i].toInt() and 0xFF
        assertEquals(Protocol.frame(0xD9, *d).hexChu(), l.gui[1])
        l.gui.clear(); l.ban = 3; l.ve(0x02, 72, 0, 0, 216); cho(100); assertEquals(2, l.gui.size, "máy bận thì ghi lại, không mất đoạn")
        l.ve(0x83, 40); cho(10); assertEquals(40, Iap.progress.intValue)
        val noi = l.lanNoi; l.ve(0x85); cho(10); assertFalse(Iap.busy); assertEquals(100, Iap.progress.intValue)
        cho(Upg.DONE_WAIT_MS + 5000); assertEquals(noi, l.lanNoi, "nghỉ đủ 10 giây rồi mới nối lại"); assertFalse(l.connected.value)
        cho(Upg.RECONNECT_GAP_MS); assertTrue(l.connected.value); assertTrue(l.gui.size > 3, "nối lại kiểu thường, có hỏi hộp")
    }

    @Test fun rotGiuaChungThiNoiTranVaNapTiep() = runTest {
        val l = HopNap(); mo(l); Iap.start(); cho(2000); l.ve(0x01); cho(100)
        l.gui.clear(); l.connected.value = false; cho(5000)
        assertTrue(Iap.busy, Iap.status); assertEquals(hoi, l.gui)
    }

    @Test fun chonHopKhacLucChoThiKhongNapVaoHopDo() = runTest {
        val l = HopNap(); val s = mo(l); Iap.start(); s.connect("B"); cho(3000)
        assertFalse(Iap.busy); assertFalse(hoi[2] in l.gui)
    }

    @Test fun nguoiDungNgatThiThoi() = runTest { val l = HopNap(); val s = mo(l); Iap.start(); s.disconnect(); cho(30_000); assertFalse(Iap.busy); assertFalse(l.connected.value) }
}
