package vn.sklight.app

/** Loại mã người dùng gõ. NEED00: tem cũ 4 ký tự, phải thêm 00 ở đầu. */
enum class CodeKind { NEW6, OLD00, MASTER8, NEED00, BAD }

/** OPEN dùng được; OPEN_REMIND dùng được, nhắc bổ sung hồ sơ; ASK_INFO hiện bảng thông tin có nút Bỏ qua;
 *  FORCE_INFO hết 5 lần, phải điền; ASK_CODE phải nhập mã; NEED_NET phải có mạng. */
enum class Gate { OPEN, OPEN_REMIND, ASK_CODE, ASK_INFO, FORCE_INFO, NEED_NET }
enum class Net { OK, OFFLINE, SERVER_DOWN }

/** Một hộp đã lưu trên máy. state: "done" (đã có thông tin khách, hoặc khách cũ) hoặc "trial" (đang trong 5 lần bỏ qua). */
data class BoxSaved(
    val state: String, val at: String, val until: String, val needCust: Boolean, val needPlate: Boolean,
    val skipsLeft: Int, val windowEndMs: Long, val graceStartMs: Long, val pending: List<String>,
    /** Lúc hết 30 phút theo đồng hồ chạy liên tục, và lần bật máy lúc đó: vặn giờ máy không kéo dài được. */
    val winEndEl: Long = 0L, val winBoot: Int = 0,
    /** Mã chuyển app (Lệnh 748 SK Core): dùng luôn, không có bảo hành. */
    val noWarranty: Boolean = false,
    /** iPhone: lần gần nhất gõ đúng mã của hộp này. */
    val codeAtMs: Long = 0L
)

/** Đếm số lần đổi trạng thái theo từng hộp: câu trả lời hỏi từ trước lần đổi thì bỏ, nhưng chỉ của đúng hộp đó. */
class BoxVer {
    private val m = HashMap<String, Int>()
    fun of(mac: String) = m[mac.uppercase()] ?: 0
    fun bump(mac: String) { m[mac.uppercase()] = of(mac) + 1 }
}

/** Phần quyết định của kích hoạt (Lệnh 724 SK Core), không dùng lớp nào của Android để kiểm thử được. */
object ActRule {
    const val WINDOW_MS = 30 * 60_000L
    const val GRACE_MS = 7 * 86_400_000L
    const val DAY_MS = 86_400_000L
    private val NEW = Regex("[A-HJ-NP-Z2-9]{6}")
    private val OLD = Regex("00[A-Z0-9]{4}")

    fun clean(raw: String) = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    fun kind(raw: String): CodeKind {
        val c = clean(raw)
        return when {
            OLD.matches(c) -> CodeKind.OLD00
            NEW.matches(c) -> CodeKind.NEW6
            c.length == 8 -> CodeKind.MASTER8
            c.length == 4 -> CodeKind.NEED00
            else -> CodeKind.BAD
        }
    }

    /** App tới 1.4.269 lưu "ngày|hết hạn|thiếu khách"; ba ô đầu giữ nguyên, phần mới nối thêm phía sau. */
    fun parse(saved: String?): BoxSaved? {
        if (saved.isNullOrEmpty()) return null
        val p = saved.split('|')
        fun s(i: Int) = p.getOrElse(i) { "" }
        return BoxSaved(s(3).ifEmpty { "done" }, s(0), s(1), s(2) == "1", s(4) == "1", s(5).toIntOrNull() ?: 0,
            s(6).toLongOrNull() ?: 0L, s(7).toLongOrNull() ?: 0L, s(8).split(',').filter { it.isNotEmpty() },
            s(9).toLongOrNull() ?: 0L, s(10).toIntOrNull() ?: 0, s(11) == "1", s(12).toLongOrNull() ?: 0L)
    }

    fun format(b: BoxSaved): String = listOf(b.at, b.until, if (b.needCust) 1 else 0, b.state, if (b.needPlate) 1 else 0,
        b.skipsLeft, b.windowEndMs, b.graceStartMs, b.pending.joinToString(","), b.winEndEl, b.winBoot, if (b.noWarranty) 1 else 0, b.codeAtMs).joinToString("|")

    /** Số ngày bảo hành của mã (12 hoặc 24 tháng), từ ngày kích hoạt tới ngày hết hạn dạng yyyy-MM-dd. Thiếu ngày thì coi là 24 tháng. */
    fun totalDays(at: String, until: String): Int {
        val a = dayNo(at); val b = dayNo(until)
        return if (a == null || b == null || b <= a) 730 else b - a
    }

    internal fun dayNo(d: String): Int? {
        val p = d.split('-').map { it.toIntOrNull() ?: return null }
        if (p.size != 3 || p[1] !in 1..12) return null
        val y = if (p[1] <= 2) p[0] - 1 else p[0]
        return 365 * y + y / 4 - y / 100 + y / 400 + (153 * ((p[1] + 9) % 12) + 2) / 5 + p[2]
    }

    /** Cùng lần bật máy thì theo đồng hồ chạy liên tục [el]; máy đã khởi động lại (màn xe tắt bật theo khóa) thì theo giờ máy. */
    fun inWindow(b: BoxSaved, nowMs: Long, el: Long = 0L, boot: Int = 0) =
        if (b.winBoot != 0 && b.winBoot == boot) b.winEndEl - el in 1..WINDOW_MS else b.windowEndMs - nowMs in 1..WINDOW_MS

    /** Bấm Bỏ qua lúc mất mạng: SK Core không mở 30 phút cho lần đó, nên giữ 30 phút còn đang chạy thật trên máy. */
    fun keepWindow(new: BoxSaved, old: BoxSaved?, nowMs: Long, el: Long, boot: Int): BoxSaved =
        if (old == null || new.state == "done" || boot == 0 || old.winBoot != boot || !inWindow(old, nowMs, el, boot) || new.winEndEl >= old.winEndEl) new
        else new.copy(windowEndMs = old.windowEndMs, winEndEl = old.winEndEl, winBoot = old.winBoot)

    /** Người dùng được điều khiển đèn chưa. Đang chờ bấm Bỏ qua thì chưa; cảnh báo và lời chào chạy nền vẫn theo [ok]. */
    fun canControl(ok: Boolean, g: Gate, dev: Boolean) = dev || (ok && g != Gate.ASK_INFO)

    fun gate(b: BoxSaved?, nowMs: Long, net: Net, el: Long = 0L, boot: Int = 0, iphone: Boolean = false): Gate = when {
        b == null -> if (net == Net.OK) Gate.ASK_CODE else Gate.NEED_NET
        b.state == "done" -> if (b.needCust || b.needPlate) Gate.OPEN_REMIND else Gate.OPEN
        inWindow(b, nowMs, el, boot) -> Gate.OPEN
        b.skipsLeft > 0 -> Gate.ASK_INFO
        // iPhone hết 5 lần: không khóa, mỗi ngày nhập mã lại nhiều nhất một lần
        iphone -> if (nowMs - b.codeAtMs in 0 until DAY_MS) Gate.OPEN_REMIND else Gate.ASK_CODE
        net == Net.OFFLINE -> Gate.NEED_NET
        net == Net.SERVER_DOWN && (b.graceStartMs == 0L || nowMs - b.graceStartMs in 0 until GRACE_MS) -> Gate.OPEN
        else -> Gate.FORCE_INFO
    }

    /** Có phải hỏi SK Core khi nối hộp không. Hộp đã đủ thông tin thì không gọi. */
    fun needAsk(b: BoxSaved?) = b == null || b.state != "done" || b.needCust || b.needPlate

    fun skipLocal(b: BoxSaved, nowMs: Long, id: String, el: Long = 0L, boot: Int = 0) =
        b.copy(skipsLeft = (b.skipsLeft - 1).coerceAtLeast(0), windowEndMs = nowMs + WINDOW_MS, pending = b.pending + id, winEndEl = el + WINDOW_MS, winBoot = boot)

    /** Mã đại lý còn dùng được bao lâu, theo đồng hồ chạy liên tục của máy; máy đã khởi động lại thì 0 (phải hỏi SK Core). */
    fun masterLeftMs(grantElapsed: Long, grantBoot: Int, leftAtGrantMs: Long, nowElapsed: Long, nowBoot: Int): Long =
        if (grantBoot != nowBoot || nowElapsed < grantElapsed) 0L else (leftAtGrantMs - (nowElapsed - grantElapsed)).coerceAtLeast(0L)
}
