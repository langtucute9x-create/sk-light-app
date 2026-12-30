package vn.sklight.app

import kotlin.concurrent.Volatile

/** Hộp thấy khi tìm. [mac]: địa chỉ Bluetooth (Android) hoặc mã CoreBluetooth cấp cho máy này (iPhone). */
class Dev(val name: String, val mac: String, val rssi: Int)

/** Đường nối tới hộp đèn mà phần điều khiển chung dùng. Mỗi máy có một bản: BleLed (Android), BoxSession (iPhone). */
interface HopDen {
    /** Đang có kết nối hoặc đang kết nối dở. */
    val busy: Boolean
    /** Bluetooth của máy đang bật và dùng được. */
    val ready: Boolean
    /** Đang nối hoặc đang thử nối lại một hộp. */
    val wants: Boolean
    val mtu: Int
    /** 0 = dùng được, 1 = máy không có Bluetooth, 2 = đang tắt, 3 = app chưa có quyền. */
    val btState: Int
    /** Số thiết bị Bluetooth mọi loại thấy trong lần quét vừa rồi, -1 = không biết. */
    val thayHet: Int
    val connAt: Long
    val ownFxMs: Long
    fun scan(); fun stopScan(); fun connect(mac: String); fun disconnect()
    /** [key] >= 0: lệnh cùng key chưa gửi bị thay bằng lệnh mới. */
    fun send(data: ByteArray, key: Int = -1, isSet: Boolean = false)
    fun sendText(s: String, key: Int = -1)
    /** Đo sóng Bluetooth tới hộp, kết quả vào S.rssi. false = máy chưa đo được. */
    fun doSong(): Boolean = false
}

/** Hàng đợi ghi: 40 ms một gói; máy báo bận thì giữ gói, thử lại sau 120 ms, tối đa 8 lần. Mọi hàm gọi trên luồng giao diện. */
class HangDoi(private val coKenh: () -> Boolean, private val nhip: () -> Long, private val tamDung: () -> Boolean = { false }, private val ghi: (ByteArray) -> Boolean) {
    private class Goi(val key: Int, val data: ByteArray) { var lan = 0 }
    private val q = ArrayDeque<Goi>()
    private var lai: Goi? = null             // gói ghi chưa đi được, thử lại trước gói khác
    private var chay = false
    private val bom: Viec = Viec { buoc() }
    val trong: Boolean get() = q.isEmpty()
    fun them(data: ByteArray, key: Int = -1) {
        if (key >= 0) q.removeAll { it.key == key }
        q.addLast(Goi(key, data))
        if (!chay) { chay = true; bom.sau(0) }
    }
    fun xoa() { q.clear(); lai = null }
    private fun buoc() {
        if (tamDung()) { bom.sau(120); return }
        val g = lai ?: q.removeFirstOrNull(); lai = null
        if (g == null || !coKenh()) { chay = false; return }
        if (!ghi(g.data) && g.lan < 8) { g.lan++; lai = g; bom.sau(120); return }
        bom.sau(nhip())
    }
}

/** Phần giống nhau của hai máy: luật gửi lệnh, trình tự hỏi hộp lúc mới nối, đọc khung hộp gửi về. Mọi hàm gọi trên luồng giao diện. */
abstract class HopChung : HopDen {
    /** Đang nối hộp giao thức chữ (ATW / RCH): chỉ cho lệnh chữ <...> đi xuống hộp. */
    @Volatile var txt = false
        protected set
    @Volatile override var ownFxMs = 0L      // lần gần nhất app tự ghi lệnh màu (01), hiệu ứng (02) hoặc hướng chạy (07) xuống hộp
        protected set
    @Volatile override var connAt = 0L
        protected set
    @Volatile private var lastSetMs = 0L
    private var luot = 0
    /** Chỉ bài kiểm thử gán: chép lệnh app định gửi thay vì gửi xuống hộp. Bản phát hành luôn là null. */
    @Volatile var ngheLenh: ((ByteArray) -> Unit)? = null

    protected abstract val hang: HangDoi

    override fun send(data: ByteArray, key: Int, isSet: Boolean) {
        // Máy chưa kích hoạt (hoặc đang mô phỏng trên hình): không gửi lệnh ghi xuống hộp; lệnh hỏi trạng thái vẫn đi.
        if (data.size > 1 && data.o(1) == Protocol.T_WRITE && !Cong.duocGui(data)) return
        put(data, key, isSet)
    }

    /** Lệnh chữ cho hộp ATW / RCH. Chưa kích hoạt thì chỉ cho lệnh hỏi trạng thái đi. */
    override fun sendText(s: String, key: Int) {
        if (!txt) return
        val b = s.encodeToByteArray()
        if (s != "<0A01>" && !Cong.duocGui(b)) return
        Tx.sent(s)
        put(b, key)
    }

    protected open fun put(data: ByteArray, key: Int = -1, isSet: Boolean = false) {
        if (Demo.on.value) return                // chế độ demo: không có hộp thật, bỏ mọi lệnh
        // hộp giao thức chữ: khung 2E của Pocket Link không được đi xuống hộp
        if (txt && (data.isEmpty() || data[0] != 0x3C.toByte())) return
        if (!Cong.choXuong(data)) return         // đang nạp phần mềm CAN: chỉ khung nâng cấp được đi
        Cong.nhanBan(data)                       // nhóm đồng bộ: chép lệnh sang các hộp kèm
        if (isSet) lastSetMs = gio()
        if (data.size > 3 && data.o(1) == Protocol.T_WRITE) { val sb = data.o(3); if (sb == 0x01 || sb == 0x02 || sb == 0x07) ownFxMs = gio() }
        ngheLenh?.let { it(data); return }
        hang.them(data, key)
    }

    /** Cài đặt đọc từ hộp trước không dùng cho lần kết nối mới (có thể là hộp khác). */
    protected fun quenHopTruoc() { S.blk = null; S.moKhoaLan = 0; S.clim = null; S.blkVer.intValue++; S.fac = null; S.p07 = null; S.got06 = false; S.got08 = false; S.m1 = 0 }

    /**
     * Vừa nối xong hộp khung 2E: gói mở app + độ sáng trước; các lệnh hỏi gửi sau 700 ms để câu trả lời không rơi vào khoảng "vừa gửi lệnh" bị bỏ qua.
     */
    protected fun hoiHop(mac: String) {
        val l = ++luot
        fun con() = l == luot && S.connected.value
        X.onConnect(mac)
        henGio.sau(800) {
            if (!con()) return@sau
            val init = Protocol.init()
            put(init[0])
            if (S.on.value) S.sendBright()          // kết nối lại không bao giờ tự tắt đèn của hộp
            henGio.sau(700) { if (con()) { S.restoreP07(); S.syncUntil = gio() + 4000; send(Protocol.query(0x01)); for (f in init.drop(1)) put(f) } }
            modePoll.sau(7000)
            if (!S.commonBox()) henGio.sau(2500) { hoiKhoiThieu(l, 0) }
        }
    }

    /**
     * 1.4.251: lúc mới kết nối hộp có thể chưa sẵn sàng (CAN đang khởi động) hoặc một lệnh hỏi bị rớt, khi đó khối cài đặt (05 / 0D / 07) không bao giờ đọc được
     * và màn hình báo "Chưa đọc được cài đặt từ hộp", chào mừng không chạy. Nay hỏi lại những khối còn thiếu mỗi 2 giây, tối đa 8 lần, cho tới khi đủ.
     */
    private fun hoiKhoiThieu(l: Int, n: Int) {
        if (l != luot || !S.connected.value || txt || Cong.dangNap() || Cong.giuDuong()) return
        val thieu = listOfNotNull(if (S.blk == null) 0x05 else null, if (S.fac == null) 0x0D else null, if (S.p07 == null) 0x07 else null)
        if (thieu.isEmpty()) return
        for (b in thieu) put(Protocol.query(b))
        if (n < 8) henGio.sau(2000) { hoiKhoiThieu(l, n + 1) }
    }

    /**
     * Đồng bộ chiều hộp -> app cho chế độ đèn: 4 giây hỏi lại hộp một lần bằng lệnh đọc 7C 02 (lệnh app vẫn dùng lúc kết nối).
     * Không hỏi khi app vừa tự gửi lệnh, đang cảnh báo, đang chạy chế độ do app điều khiển hoặc hàng đợi còn lệnh.
     */
    private val modePoll: Viec = Viec { hoiCheDo() }
    private fun hoiCheDo() {
        val now = gio()
        if (S.connected.value && !tamDung() && !X.snapOn && Auto.main.intValue == 0 && S.alertKind.intValue == 0 && !Cong.dangMoPhong() &&
            now >= S.syncUntil && now - ownFxMs > 2500 && hang.trong) put(Protocol.query(0x02), 41)
        modePoll.sau(4000)
    }
    protected open fun tamDung() = false

    /** Mọi byte hộp báo về một lần, chưa tách khung. */
    protected fun nhan(raw: ByteArray) {
        if (X.recOn) X.rec(raw)
        if (raw.size == 1) { X.onNack(raw.o(0)); return }
        for (d in phanTich(raw)) nhanKhung(d)
    }

    protected fun nhanKhung(d: ByteArray) {
        X.logRx(d)
        if (X.snapOn) X.onSnapFrame(d)
        if (d.size >= 5 && d.o(0) == 0x2E) {
            val t = d.o(1)
            if (Cong.khungRieng(d)) return
            if (t == 0x8C) { X.onCarFrame(d); return }
            if (t == 0xAC) { X.onDiagFrame(d); return }
            // v5r: sau trả lời 9C chính hộp gửi thêm khung 9C phụ 20 byte (độ dài 0x10; v5s 0x15 = thêm 5 byte dữ liệu xe, byte tính năng bit3) = khung vẽ đèn; không ghi đè X.sup / fwFeat
            if (t == 0x9C && d.size >= 19 && (d.o(2) == 0x10 || d.o(2) == 0x15) && d.o(6) == 0x4D && (d.o(7) and 0x08) != 0) { CarLive.onFx(d); nhatKy("9C", d); return }
            if (t == 0x9C && d.size >= 7) {
                val sig = d.o(2) >= 5 && d.size >= 9 && d.o(6) == 0x4D; val f = if (sig) d.o(7) else 0
                X.onSup(d.o(4), d.o(5), f, sig)
                // firmware MG5 v5j: byte tính năng bit 2 = sau 4D và byte tính năng có 12 ô trạng thái xe + 6 ô cài đặt (cùng thứ tự trả lời D9 B0)
                if (f and 4 != 0 && d.size >= 8 + 18) CarLive.on(IntArray(20) { when (it) { 0 -> 0xB0; 1 -> 1; else -> d.o(6 + it) } })
                nhatKy("9C", d)
                return
            }
            val sb = d.o(3)
            if (t == 0x7C && sb == 0x04) { X.onDoorRaw(d); return }
            if (t == 0x7C && (sb == 0x8F || sb == 0x90) && d.size >= 6) {
                val n = minOf(d.o(2) - 1, d.size - 5)
                if (n > 0) X.onModel(sb, d.decodeToString(4, 4 + n))
                return
            }
            // đang ghép hộp phụ: app gốc lấy byte đầu sau byte độ dài (d[3]) làm trạng thái: C8 đang ghép, 49..4F ghép được, 08 xong, 88 lỗi
            if (X.pairing && (sb == 0xC8 || sb == 0x08 || sb == 0x88 || sb in 0x49..0x4F)) { X.onPair(sb); return }
            // trạng thái ghép nối hộp phụ: hộp tự gửi khung khối 03 (nhận cả khi loại khung không phải 7C)
            if (t != 0x90 && sb == 0x03 && d.size >= 6 && d.o(2) >= 2) { X.onPair(d.o(4)); return }
            if (t != 0x8D && sb == 0x0E && d.size >= 6 && d.o(4) == 0xF1) { X.onReset(); return }
        }
        if (d.size < 6 || d.o(0) != 0x2E || d.o(1) != 0x7C) return
        if (gio() - lastSetMs < 500) return
        val len = d.o(2); val sub = d.o(3)
        val v = IntArray(d.size) { d.o(it) }
        when {
            sub == 0x05 && len >= 7 && v.size >= 10 -> { S.blk = IntArray(if (len >= 9 && v.size >= 12) 8 else 6) { v[4 + it] }; S.blkVer.intValue++; S.boChaoMoKhoa(); X.keepBlk() }
            sub == 0x08 && len >= 4 && v.size >= 7 -> S.on08(v[4], v[5], v[6])
            sub == 0x0A && len >= 2 && v.size >= 5 -> { S.clim = intArrayOf(v[4] and 7, if (len >= 3 && v.size >= 6) v[5] else 0x3F, if (len >= 4 && v.size >= 7) v[6] else 0); S.blkVer.intValue++ }      // app gốc nhận cả khi hộp chỉ trả 1–2 byte
            sub == 0x06 && len >= 7 && v.size >= 10 -> S.onLeds(IntArray(minOf(16, len - 1, v.size - 4)) { v[4 + it] })
            sub == 0x0D && len >= 3 && v.size >= 6 -> S.onFactory(v[4], v[5])
            sub == 0x07 && len >= 4 && v.size >= 7 -> { S.p07 = intArrayOf(v[4], v[5], v[6]); X.on07() }
            sub == 0x03 && len >= 2 && v.size >= 5 -> X.onPair(v[4])
            sub == 0x09 && len >= 9 && v.size >= 13 -> X.on09(IntArray(8) { v[4 + it] })
            sub == 0x0F && len >= 3 && v.size >= 6 -> { Cong.nhatKy("XE " + hex2(v[4]) + " " + hex2(v[5])); X.onCarCur(v[4], v[5]) }
            sub == 0x02 && len >= 5 && v.size >= 8 -> S.onEffect(v[4], v[5], v[6], v[7])
            sub == 0x01 && len >= 8 && v.size >= 11 -> S.onColor(v[4], (v[5] shl 16) or (v[6] shl 8) or v[7], (v[8] shl 16) or (v[9] shl 8) or v[10])
            sub == 0x00 && len >= 4 && v.size >= 7 -> S.onBright(v[4], v[5], v[6])
        }
    }
    private fun nhatKy(dau: String, d: ByteArray) = Cong.nhatKy(dau + " " + d.joinToString(" ") { hex2(it.toInt()) })
}

private fun ByteArray.o(i: Int) = this[i].toInt() and 0xFF

/**
 * Một lần báo có thể chứa nhiều khung dính nhau (danh sách loại xe, chẩn đoán): tách theo byte độ dài.
 * FF (hộp đã nhận) có thể dính ngay trước khung dữ liệu.
 */
fun phanTich(raw: ByteArray): List<ByteArray> {
    val all = if (raw.size > 4 && raw.o(0) == 0xFF && raw.o(1) == 0x2E) raw.copyOfRange(1, raw.size) else raw
    val ra = ArrayList<ByteArray>()
    var o = 0
    while (o + 4 <= all.size && all.o(o) == 0x2E) {
        val n = all.o(o + 2) + 4
        if (o == 0 && n >= all.size) break
        if (o + n > all.size) { ra.add(all.copyOfRange(o, all.size)); return ra }
        ra.add(all.copyOfRange(o, o + n)); o += n
    }
    if (o == 0) ra.add(all)
    return ra
}
