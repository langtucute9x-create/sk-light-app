package vn.sklight.app

import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Đường nối hộp đèn của iPhone: đưa trạng thái của [link] vào S, tự nối lại đúng hộp đã chọn. Luật gửi và đọc khung nằm ở [HopChung].
 * Mọi hàm gọi trên luồng giao diện; [scope] cũng phải chạy trên luồng giao diện.
 */
class BoxSession(private val link: BleLink, scope: CoroutineScope) : HopChung(), DuongNap {
    override val hang = HangDoi({ link.connected.value }, { if (txt) 80L else 40L }) { link.write(it) }
    private var want: String? = null
    private var lan = 0                                  // số lần nối lại liền nhau chưa được: nối lại thưa dần để đỡ tốn pin
    private var daNoi = false
    private val bt = mutableStateOf(BtState.UNKNOWN)      // để giao diện vẽ lại khi bật tắt Bluetooth
    private val noiLai: Viec = Viec { thuLai() }
    private val hetQuet: Viec = Viec { stopScan() }

    override val busy: Boolean get() = want != null
    override val ready: Boolean get() = link.state.value == BtState.ON
    override val wants: Boolean get() = want != null
    override val mtu: Int get() = link.mtu
    override val btState: Int get() = when (bt.value) { BtState.UNSUPPORTED -> 1; BtState.OFF -> 2; BtState.NO_PERMISSION -> 3; else -> 0 }
    override val thayHet: Int get() = -1

    init {
        scope.launch { combine(link.connected, link.state) { c, b -> c to b }.distinctUntilChanged().collect { (c, b) -> doi(c, b) } }
        scope.launch { link.found.collect { l -> S.devices.clear(); for (d in l) S.devices.add(Dev(d.name, d.id, d.rssi)) } }
        scope.launch { link.incoming.collect { if (link.textBox.value) Tx.rx(it) else ve(it) } }
        scope.launch { link.error.collect { e -> S.scanErr.value = e ?: "" } }
        // nối được nhưng không phải hộp đèn SK: thôi thử lại, để người dùng chọn hộp khác
        scope.launch { link.saiLoai.collect { if (it) { want = null; noiLai.huy(); S.conn.value = "Không điều khiển được hộp này" } } }
    }

    private fun doi(c: Boolean, b: BtState) {
        val moiBat = b == BtState.ON && bt.value != BtState.ON; bt.value = b
        if (c && !daNoi) { daNoi = true; noiXong(); return }
        if (!c && daNoi) {
            daNoi = false; hang.xoa(); S.lostAt = gio(); S.connected.value = false; rotLucNap(); BaoNoi.ngat()
            S.conn.value = if (want != null) "Mất kết nối" else "Chưa kết nối"
        }
        if (c || Demo.on.value) return
        if (b != BtState.ON) {
            noiLai.huy(); stopScan()
            if (b == BtState.OFF) S.conn.value = "Bluetooth đang tắt"
        } else if (moiBat) { lan = 0; val m = want; S.conn.value = "Chưa kết nối"; if (m != null) connect(m) else S.autoConnect(); Group.resumeExtras() }
        else if (want != null && !nghi) henThu()
    }

    override fun scan() {
        if (!ready || S.scanning.value) return
        S.devices.clear(); S.scanErr.value = ""; S.scanning.value = true
        link.scan(); hetQuet.sau(7000)
    }
    override fun doSong() = link.doSong { S.rssi.intValue = it }
    override fun stopScan() { hetQuet.huy(); if (S.scanning.value) { S.scanning.value = false; link.stopScan() } }

    override fun connect(mac: String) {
        // nối tay một hộp khác thì thôi điều khiển nhóm
        if (Group.active.intValue >= 0 && Group.groups.getOrNull(Group.active.intValue)?.macs?.firstOrNull()?.equals(mac, true) != true) Group.stop()
        if (Demo.on.value) Demo.stop(false)          // chọn hộp thật thì thoát chế độ demo
        stopScan(); S.userOff = false; nghi = false
        if (rawNext && mac != rawMac) { rawNext = false; rawHold = false }      // chọn hộp khác trong lúc chờ nối lại để nạp: không nạp vào hộp đó
        want = mac; S.savedMac = mac; S.loadBoxPos(mac)
        quenHopTruoc(); X.clear()
        lan = 0; S.conn.value = "Đang kết nối…"
        S.devices.firstOrNull { it.mac == mac }?.let { S.devName.value = it.name; tenHop(mac, it.name) }
        if (ready) { link.connect(mac); henThu() }
    }

    override fun disconnect() {
        if (Demo.on.value) { Demo.stop(false); return }
        Group.stop(); rawNext = false; rawHold = false; nghi = false
        want = null; noiLai.huy(); link.disconnect(); hang.xoa()
        daNoi = false; BaoNoi.ngat(true); S.connected.value = false; S.conn.value = "Chưa kết nối"
    }

    /** Thử lại sau 1,2 giây hai lần đầu, rồi thưa dần tới 60 giây; luôn đúng hộp đã chọn. */
    private fun henThu() = noiLai.sau(if (lan < 2) 1_200L else min(3_000L shl min(lan - 2, 5), 60_000L))
    private fun thuLai() { lan++; if (link.connected.value) return; link.connect(want ?: return); henThu() }

    // iPhone không cho biết tên hộp khi nối thẳng hộp đã chọn từ trước: nhớ tên theo mã hộp
    private fun tenHop(mac: String, ten: String) = may.kho("hop").ghi { dat("ten_$mac", ten) }

    private fun noiXong() {
        val mac = want ?: return
        noiLai.huy(); lan = 0
        quenHopTruoc(); X.clear()               // máy khác có thể đã đổi cài đặt của hộp trong lúc mất nối: đọc lại rồi mới ghi
        txt = link.textBox.value
        val ten = link.name.value ?: may.kho("hop").chuoi("ten_$mac")
        if (ten.isNotEmpty()) tenHop(mac, ten)
        connAt = gio(); S.rssi.intValue = 0
        S.devName.value = ten; S.conn.value = "Đã kết nối"
        S.lostAt = 0L; val im = S.quiet(); S.quietUntil = 0L
        S.isCzh.value = ten.contains("CZH2"); S.txt.value = txt
        Group.remember(mac, ten.ifEmpty { "noName" }, txt)
        S.connected.value = true; Cong.khiNoi(mac); BaoNoi.ketNoi(mac, im)
        Notice.show(L.tr("Đã kết nối với $ten"))
        if (txt) henGio.sau(800) { if (S.connected.value) Tx.onConnected() } else if (rawNext) { rawNext = false; henGio.sau(800) { Iap.begin() } }      // nối lại để nạp: không gửi gói mở app, lệnh hỏi nào
        else hoiHop(mac)
    }

    // ---------------- nạp phần mềm CAN, cùng trình tự với BleLed của Android ----------------
    override var rawNext = false
    override var rawHold = false
    override var rawSeq = 0
    override val wProps: Int get() = link.thuocTinhGhi
    private var rawMac = ""
    private var nghi = false                             // vừa nạp xong, đang nghỉ trước khi nối lại: không tự nối sớm

    private fun rotLucNap() {
        val m = want ?: return
        if (!Iap.onLost()) return
        rawSeq++; rawMac = m; rawNext = true; rawHold = true
    }
    /** Ngắt nhưng vẫn nhớ hộp. */
    private fun ngatTam(chu: String) { noiLai.huy(); hang.xoa(); daNoi = false; link.disconnect(); S.connected.value = false; S.conn.value = chu }
    override fun reconnectRaw(): Boolean {
        val m = want ?: return false
        rawMac = m; val seq = ++rawSeq
        rawNext = true; rawHold = true
        henGio.sau(25000) { if (rawSeq == seq) rawHold = false }
        Group.stop(); ngatTam("Nối lại để nạp…")
        henGio.sau(500) { if (want == m) connect(m) }
        return true
    }
    override fun reconnectAfterFlash(at: Long) {
        val m = want ?: return
        if (at != connAt || !S.connected.value || Iap.busy || rawNext) return      // đã tự rớt và nối lại, hoặc người dùng đã ngắt
        S.quietUntil = gio() + 30000L
        nghi = true; ngatTam("Nối lại sau khi nạp…")
        henGio.sau(Upg.RECONNECT_GAP_MS) { if (nghi && want == m) connect(m) }
    }

    /** Hộp báo về. Đang nạp thì trả đoạn hộp hỏi trước, rồi mới lo phần hiển thị. */
    private fun ve(raw: ByteArray) {
        if (!Iap.busy && Iap.sniffing()) Iap.rawRx(raw)
        if (Iap.busy && raw.size > 1) for (d in phanTich(raw)) napDoan(d)
        nhan(raw)
    }
    private fun napDoan(d: ByteArray) {
        if (d.size < 5 || (d[0].toInt() and 0xFF) != 0x2E) return
        val t = d[1].toInt() and 0xFF
        if (t != 0xD9 && t != 0x69) return
        // nạp nhanh: báo đã nhận (FF) ngay, 20 ms sau mới gửi đoạn dữ liệu; gửi dính liền thì hộp báo lỗi 84
        if (Iap.fast) { ghiNgay(byteArrayOf(0xFF.toByte())); Iap.chunk(d)?.let { c -> henGio.sau(20) { ghiNgay(c) } } }
        else Iap.chunk(d)?.let { ghiNgay(it) }
    }
    private fun ghiNgay(f: ByteArray, lan: Int = 0) { if (!link.write(f) && lan < 20 && link.connected.value) henGio.sau(8) { ghiNgay(f, lan + 1) } }
}
