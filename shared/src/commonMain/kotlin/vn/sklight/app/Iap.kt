package vn.sklight.app

import kotlin.concurrent.Volatile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Nâng cấp phần mềm CAN của hộp qua vi điều khiển (tệp .upg). Làm đúng theo app gốc LAMPFRGN 1.2.7
 * (lớp IapUpgradeCmd và IapUpgradeViewModel.ota, đọc từ mã app gốc ngày 26/11/2026), không có lệnh nào tự đoán:
 *
 * Khung: 2E | D9 | độ dài | loại | dữ liệu | ck.
 *   App gửi:  06 hỏi phiên bản bộ nạp, 07 hỏi phiên bản phần mềm, 01 5E 6A EA 87 xin nâng cấp,
 *             81 sẵn sàng (đã có tệp), 82 chưa sẵn sàng, 83 | vị trí (3 byte, byte cao trước) | dữ liệu tệp.
 *   Hộp gửi:  01 yêu cầu nâng cấp, 02 | số byte | vị trí (3 byte) = xin một đoạn tệp, 83 | phần trăm,
 *             84 | lỗi | tham số 1 | tham số 2, 85 xong, 86 chuỗi phiên bản bộ nạp, 87 chuỗi phiên bản phần mềm.
 * Hộp tự hỏi từng đoạn tệp và tự kiểm tra tệp (lỗi 5 = sai phiên bản); app chỉ trả đúng đoạn được hỏi, gửi nguyên văn tệp (không giải mã).
 * Đã nạp thành công trên hộp thật (12/2026). Nạp giữa chừng mà mất kết nối thì theo app gốc hộp sẽ tự gửi lại loại 01 khi nối lại, nạp tiếp được.
 */
object Iap {
    @Volatile var busy = false                     // đang nạp: BleLed chặn mọi lệnh khác
        set(v) {
            // 11/12/2026: app cũ LAMP&FRGN xin kết nối ưu tiên cao (requestConnectionPriority HIGH), nạp hết 3 phút; SK Light không xin, mất 13–15 phút.
            // Bật khi bắt đầu nạp, trả về cân bằng khi xong / dừng / lỗi.
            if (field != v) { field = v; val ok = duongNap.priority(v); if (v) add("Xin kết nối ưu tiên cao: " + if (ok) "được" else "máy không nhận") }
        }
    var status by mutableStateOf("")
    var iapVer by mutableStateOf("")
    var appVer by mutableStateOf("")
    val progress = mutableIntStateOf(-1)
    val log = mutableStateListOf<String>()
    var fileName by mutableStateOf("")
    private var file: ByteArray? = null
    @Volatile private var lastRx = 0L
    @Volatile private var chunks = 0
    /** Nạp nhanh như app gốc (13/12): mỗi khung hộp gửi -> báo nhận 1 byte FF, 20 ms sau mới gửi đoạn dữ liệu.
     *  Anh Sơn đã nạp thành công trên hộp thật nên để mặc định. Tắt = cách cũ (chậm ~12 phút). Hỏng giữa chừng thì hộp vẫn ở bộ nạp: chọn nạp kiểu cũ rồi nạp lại. */
    var fast by mutableStateOf(true)
    @Volatile private var lastOff = -1
    @Volatile private var lastOffMs = 0L
    @Volatile private var skipped = 0
    private var startMs = 0L

    @Volatile private var lastLogged = -1

    /**
     * Gọi trên luồng Bluetooth ngay khi hộp xin dữ liệu (loại 02): trả khung 2E D9 83 … để BleLed ghi luôn, không chờ luồng chính.
     * 11/12/2026: trước đây trả lời đi qua luồng chính cùng lúc ghi nhật ký từng khung, nên hộp phải hỏi lại 3 lần mỗi đoạn (13–15 phút).
     * App cũ trả lời ngay, nạp 3 phút. Trả null nếu không phải lúc trả lời.
     */
    /** Khung hộp hỏi dữ liệu nạp (2E 69/D9 .. 02 len off3 ck). */
    fun isAsk(d: ByteArray) = file != null && d.size >= 9 && (d[3].toInt() and 0xFF) == 0x02

    fun chunk(d: ByteArray): ByteArray? {
        val f = file
        if (!busy || f == null || d.size < 9 || (d[3].toInt() and 0xFF) != 0x02) return null
        val len = d[4].toInt() and 0xFF
        val off = ((d[5].toInt() and 0xFF) shl 16) or ((d[6].toInt() and 0xFF) shl 8) or (d[7].toInt() and 0xFF)
        if (len > S.ble.mtu - 3 - 8) return null
        val now = gio()
        lastRx = now
        if (fast && off == lastOff && now - lastOffMs < 150) { skipped++; return null }      // nạp nhanh: hộp đã được báo nhận nên chỉ bỏ khung hỏi trùng sát nhau
        lastOff = off; lastOffMs = now
        val out = IntArray(4 + len)
        out[0] = 0x83; out[1] = (off shr 16) and 0xFF; out[2] = (off shr 8) and 0xFF; out[3] = off and 0xFF
        for (i in 0 until len) out[4 + i] = if (off + i < f.size) f[off + i].toInt() and 0xFF else 0      // app gốc: đọc quá cuối tệp thì là 0
        chunks++
        return Protocol.frame(0xD9, *out)
    }

    private fun add(s: String) { log.add(0, gioMs() + "  " + s); while (log.size > 300) log.removeAt(log.size - 1) }
    private fun hex(b: ByteArray, n: Int = 12) = b.take(n).joinToString(" ") { hex2(it.toInt()) } + if (b.size > n) " …" else ""

    /** Ghi khung thô hộp gửi về (mọi loại, không lọc) trong lúc nâng cấp và 30 giây sau khi hỏi phiên bản / bắt đầu. Gọi trên luồng chính. */
    @Volatile private var sniffUntil = 0L
    fun sniffing() = busy || gio() < sniffUntil
    fun rawRx(d: ByteArray) { if (!busy && sniffing()) add("← " + hex(d, 40)) }      // đang nạp: không ghi từng khung (3 khung / đoạn làm nghẽn màn hình)
    /** Gửi một khung và ghi vào nhật ký (khung dữ liệu 83 chỉ ghi thưa, xem onFrame). */
    private fun tx(f: ByteArray, logIt: Boolean = true, key: Int = -1) { if (logIt) add("→ " + hex(f, 40)); S.ble.send(f, key) }

    fun setFile(name: String, data: ByteArray?) { fileName = name; file = data; if (data != null) add("Tệp: $name, ${data.size} byte") }
    fun hasFile() = (file?.size ?: 0) > 1024
    /** Tệp đang chọn, cho nâng cấp RF (NapRf). */
    fun fileData(): ByteArray? = file
    /** Ghi một dòng vào nhật ký nâng cấp từ nơi khác. Gọi trên luồng chính. */
    fun note(s: String) = add(s)
    /** 1.4.263: đang trong một lượt nạp, tính cả lúc ngắt Bluetooth để nối lại (busy chưa bật). Dùng để giữ trang Nâng cấp và không ngắt hộp khi vuốt tắt app. */
    fun active() = busy || NapRf.busy || duongNap.rawNext || duongNap.rawHold || gio() < doneUntil
    /** Vừa nạp xong, app sắp tự ngắt rồi nối lại hộp: giữ trang Nâng cấp tới lúc đó. */
    @Volatile private var doneUntil = 0L
    /** 1.4.263: lý do tệp đang chọn không nạp được vào hộp đang nối (null = được). Xem Upg.problem. */
    fun fileProblem(): String? = file?.let { Upg.problem(it, X.canModel) }
    /** sha256 của tệp đang chọn (chữ thường), rỗng nếu chưa có tệp. */
    fun fileSha(): String = file?.let { f -> sha256Hex(f) } ?: ""

    /** Hỏi phiên bản bộ nạp và phiên bản phần mềm CAN (chỉ đọc). */
    fun askVersions() {
        if (!S.connected.value) return
        sniffUntil = gio() + 30000
        add("Hỏi phiên bản (06, 07)")
        tx(Protocol.frame(0xD9, 0x06)); tx(Protocol.frame(0xD9, 0x07))
    }

    private var resumeTries = 0
    private var resumed = false      // lượt nạp hiện tại là lượt tự nạp tiếp sau khi mất kết nối
    private val giveUp: Viec = Viec {
        // 23/12/2026 thử máy thật: Bluetooth tắt lâu hơn 90 giây. Không bỏ chế độ nối trần (bỏ thì lúc nối lại app gửi chuỗi lệnh thường vào hộp đang ở bộ nạp),
        // chỉ báo cho người dùng; nối lại được lúc nào thì nạp tiếp lúc đó. Bấm Ngắt kết nối hoặc chọn hộp khác mới thôi.
        if (!busy && duongNap.rawNext) { status = "Chưa nối lại được hộp. Bật Bluetooth và để điện thoại gần hộp, app sẽ tự nạp tiếp khi nối được."; add("Chưa nối lại sau 90 giây, vẫn chờ") }
    }
    /** BleLed gọi (luồng chính) khi mất kết nối. True = đang nạp dở: lần nối lại tới phải là kết nối trần, nối xong BleLed gọi begin() để nạp tiếp. Xem Upg.resumeAfterLoss. */
    fun onLost(): Boolean {
        if (!Upg.resumeAfterLoss(busy, hasFile(), resumeTries)) return false
        resumeTries++; resumed = true; busy = false; watch.huy()
        status = "Mất kết nối khi đang nạp. Đang nối lại để nạp tiếp (lần $resumeTries)…"; add("Mất kết nối, tự nối lại để nạp tiếp (lần $resumeTries)")
        giveUp.sau(90000)
        return true
    }

    /** Bấm Bắt đầu: như app gốc, ngắt Bluetooth rồi nối lại không bắt tay (hộp xóa hộp phụ, dồn sức cho việc nạp), xong mới xin nâng cấp. */
    fun start() {
        val f = file
        if (!S.connected.value) { status = "Chưa kết nối hộp đèn"; return }
        if (f == null || !hasFile()) { status = "Chưa chọn tệp .upg"; return }
        resumeTries = 0; resumed = false
        X.onIapStart()
        if (!duongNap.reconnectRaw()) { begin(); return }
        status = "Đang nối lại hộp để nạp…"; add("Ngắt rồi nối lại Bluetooth (như app gốc)")
        val seq = duongNap.rawSeq
        henGio.sau(20000) { if (duongNap.rawNext && duongNap.rawSeq == seq) { duongNap.rawNext = false; status = "Không nối lại được hộp. Bấm Bắt đầu lần nữa." ; add("Nối lại quá 20 giây") } }
    }

    fun begin() {
        val f = file
        if (!S.connected.value) { status = "Chưa kết nối hộp đèn"; return }
        if (f == null || !hasFile()) { status = "Chưa chọn tệp .upg"; return }
        duongNap.rawHold = false; giveUp.huy()
        if (!S.dev.value) fast = true      // công tắc nạp kiểu cũ chỉ hiện ở chế độ nghiên cứu
        busy = true; progress.intValue = 0; chunks = 0; skipped = 0; lastOff = -1; lastRx = gio(); startMs = lastRx
        status = "Đã gửi yêu cầu nâng cấp, chờ hộp trả lời…"
        val wp = duongNap.wProps
        add("Kênh ghi: thuộc tính 0x${hex2(wp)}, khi nạp ghi " + if (wp and 0x04 != 0) "không chờ xác nhận" else "có xác nhận")
        add("Bắt đầu: $fileName (${f.size} byte), MTU ${S.ble.mtu}" + if (fast) ", nạp nhanh" else ", nạp kiểu cũ")
        sniffUntil = gio() + 30000
        // Đúng thứ tự app gốc LAMPFRGN 1.2.7 (IapUpgradeViewModel.startOtaByMcu, đối chiếu lại 09/12/2026 từ APK): hỏi 06, hỏi 07, rồi mới xin nâng cấp.
        // App gốc không có bước nào khác trước lệnh này: cùng dịch vụ AE30, ghi AE01, nghe AE02, cùng khung 2E D9.
        tx(Protocol.frame(0xD9, 0x06)); tx(Protocol.frame(0xD9, 0x07))
        tx(Protocol.frame(0xD9, 0x01, 0x5E, 0x6A, 0xEA, 0x87))
        watch.sau(3000)
    }

    fun cancel() {
        if (!busy) return
        busy = false; watch.huy()
        status = "Đã dừng gửi. Nếu hộp đang chờ dữ liệu, hộp sẽ báo lỗi hết giờ; nối lại rồi nạp lại từ đầu."
        add("Người dùng dừng")
    }

    private val watch: Viec = Viec { canh() }
    private fun canh() {
        if (!busy) return
        val idle = gio() - lastRx
        if (!S.connected.value) { status = "Mất kết nối khi đang nạp. Nối lại hộp rồi bấm Bắt đầu để nạp tiếp."; add("Mất kết nối"); busy = false; return }
        if (idle > 20000) { status = "Hộp không trả lời 20 giây. Đã dừng. Kiểm tra hộp có hỗ trợ nâng cấp CAN không."; add("Hết giờ chờ hộp"); busy = false; return }
        watch.sau(2000)
    }

    private fun err(c: Int) = when (c) {
        1 -> "hộp chờ dữ liệu quá 5 giây"; 2 -> "khung sai (thiếu byte)"; 5 -> "tệp không đúng phiên bản / loại hộp"
        3, 4, 6, 7, 8, 9, 10, 13 -> "dữ liệu tệp lỗi (mã $c)"; 11, 12 -> "hộp ghi bộ nhớ thất bại (mã $c)"; 14 -> "địa chỉ ngoài phạm vi"; else -> "mã $c"
    }

    /** Khung nâng cấp hộp gửi về (gọi trên luồng chính). Hộp trả lời bằng mã lệnh 69 (theo mã firmware hộp) hoặc D9: nhận cả hai, cùng bố cục. */
    fun onFrame(d: ByteArray) {
        if (d.size < 5) return
        val n = minOf((d[2].toInt() and 0xFF), d.size - 4)
        if (n < 1) return
        val p = IntArray(n) { d[3 + it].toInt() and 0xFF }
        lastRx = gio()
        fun text() = try { val raw = d.copyOfRange(4, 3 + n); raw.decodeToString(0, raw.indexOf(0).let { if (it < 0) raw.size else it }) } catch (_: Exception) { "" }
        when (p[0]) {
            0x86 -> { iapVer = text(); add("Phiên bản bộ nạp: $iapVer") }
            0x87 -> { appVer = text(); add("Phiên bản phần mềm CAN: $appVer") }
            0x01 -> {
                if (busy && hasFile()) { tx(Protocol.frame(0xD9, 0x81)); status = "Hộp nhận yêu cầu, đang chờ hộp xin dữ liệu…"; add("Hộp: yêu cầu nâng cấp → trả lời sẵn sàng") }
                else add("Hộp đang chờ nâng cấp (chưa bấm Bắt đầu nên app không trả lời)")
            }
            0x81 -> add("Hộp: có thể nâng cấp")
            0x82 -> { add("Hộp: không thể nâng cấp"); if (busy) { status = "Hộp báo không thể nâng cấp."; busy = false } }
            0x02 -> {
                // khung trả lời đã gửi thẳng từ luồng Bluetooth (BleLed gọi chunk()); ở đây chỉ cập nhật màn hình, thưa
                val f = file
                if (!busy || f == null || n < 5) return
                val len = p[1]; val off = (p[2] shl 16) or (p[3] shl 8) or p[4]
                if (len > S.ble.mtu - 3 - 8) { status = "Hộp xin $len byte mỗi lần nhưng kết nối chỉ gửi được ${S.ble.mtu - 11} byte. Đã dừng, chưa ghi gì thêm."; add("Đoạn quá dài so với MTU ${S.ble.mtu}"); busy = false; return }
                val c = chunks
                if (progress.intValue < 0 || c % 8 == 1) status = "Đang gửi dữ liệu: ${minOf(off + len, f.size)} / ${f.size} byte"
                if (c % 40 == 1 && c != lastLogged) { lastLogged = c; add("Hộp xin $len byte tại $off (đã trả $c đoạn)") }
            }
            0x83 -> { if (n >= 2) { progress.intValue = p[1].coerceIn(0, 100); status = "Đang nâng cấp ${progress.intValue}%" } }
            0x84 -> {
                val e0 = p.getOrElse(1) { 0 }
                if (e0 == 0 || e0 == 15) { add("Hộp: 84 (không lỗi)"); return }
                if (busy && Upg.staleTimeout(resumed, e0, gio() - startMs, resumeTries)) {
                    resumeTries++; busy = false; watch.huy()
                    status = "Hộp báo hết giờ của lượt nạp bị ngắt. Đang xin nạp lại (lần $resumeTries)…"; add("Hộp báo hết giờ của lượt trước (84 1), nối lại và xin nạp lại (lần $resumeTries)")
                    henGio.sau(1500) { if (!busy && !duongNap.rawNext && hasFile()) { if (!duongNap.reconnectRaw()) begin() } }
                    return
                }
                status = "Nâng cấp lỗi: ${err(e0)} (${e0}_${p.getOrElse(2) { 0 }}_${p.getOrElse(3) { 0 }})"
                add(status); busy = false; watch.huy()
            }
            0x85 -> { progress.intValue = 100; status = X.iapDoneNote(); add("Hộp: nâng cấp xong"); resumeTries = 0; if (busy) { val at = S.ble.connAt; doneUntil = gio() + Upg.DONE_HOLD_MS; henGio.sau(Upg.DONE_WAIT_MS) { duongNap.reconnectAfterFlash(at) }; val sec = (gio() - startMs) / 1000; add("Thời gian nạp ${sec / 60} phút ${sec % 60} giây, gửi $chunks đoạn" + if (fast) ", bỏ $skipped lần hỏi lại" else "") }; busy = false; X.onIapDone(); FwUpdate.onFlashed(fileSha()); watch.huy() }
            0xB0 -> CarLive.on(p)              // trả lời câu hỏi trạng thái xe (firmware MG5 v4)
            else -> add("Hộp: " + hex(d))
        }
    }
}

private fun so2(v: Int) = v.toString().padStart(2, '0')
private fun gioMs(): String { val t = gio(); val l = lich(t); return "${so2(l.gio)}:${so2(l.phut)}:${so2(l.giay)}.${(t % 1000).toString().padStart(3, '0')}" }

/** Việc nạp phần mềm hộp cần thêm ở đường nối: nối lại "trần" (không gửi lệnh nào) và trả lời thẳng. */
interface DuongNap {
    /** Xin máy nối nhanh hơn trong lúc nạp. false = máy không cho chọn. */
    fun priority(high: Boolean): Boolean = false
    /** Lần nối tới là kết nối trần, nối xong gọi [Iap.begin]. */
    var rawNext: Boolean
    /** Từ lúc ngắt để nạp tới khi [Iap.begin]: không lệnh nào khác được đi xuống hộp. */
    var rawHold: Boolean
    var rawSeq: Int
    /** Thuộc tính kênh ghi: bit 0x04 ghi không xác nhận, 0x08 ghi có xác nhận. */
    val wProps: Int
    fun reconnectRaw(): Boolean
    /** Nạp xong: nối lại kiểu thường. [at] = connAt lúc hộp báo xong. */
    fun reconnectAfterFlash(at: Long)
}
var duongNap: DuongNap = object : DuongNap {
    override var rawNext = false; override var rawHold = false; override var rawSeq = 0
    override val wProps = 0
    override fun reconnectRaw() = false
    override fun reconnectAfterFlash(at: Long) {}
}

/** Nối việc nạp vào phần chung; gọi một lần lúc mở app, sau khi có [d]. */
fun ganNap(d: () -> DuongNap) {
    Cong.choXuong = { x -> !((Iap.busy || d().rawHold) && !(x.size > 1 && (x[1].toInt() and 0xFF) == 0xD9)) }
    Cong.dangNap = { Iap.busy }
    Cong.choNap = { d().rawNext }
    Cong.giuDuong = { d().rawHold }
    Cong.banHop = { listOfNotNull(if (Iap.appVer.isNotEmpty() && Iap.appVer != "No") "Phiên bản CAN (hộp báo)" to Iap.appVer else null, if (Iap.iapVer.isNotEmpty()) "Phiên bản bộ nạp" to Iap.iapVer else null) }
    Cong.khungRieng = { k -> khungNap(k) }
}
/** Hộp trả lời việc nạp bằng mã 69 (theo mã firmware hộp) hoặc D9, cùng bố cục. */
fun khungNap(k: ByteArray): Boolean { val t = k[1].toInt() and 0xFF; if (t != 0xD9 && t != 0x69) return false; Iap.onFrame(k); return true }
