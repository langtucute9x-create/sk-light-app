package vn.sklight.app

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Trạng thái xe đọc trực tiếp từ hộp CAN (nhóm 3). Chỉ firmware MG5 v4 trở lên trả lời.
 * App gửi 2E D9 01 B0 ck. Hộp trả 2E 69 0E B0 01 + 12 ô trạng thái (thứ tự theo build_v4.py):
 * 0x44 ACC (bit7), 0x65 tốc độ km/h, 0x67 (b0 phanh tay, b1 lùi, b4 xi-nhan trái, b5 phải; b2/b3 = pha nháy trái/phải), 0x57 cửa (b0 tài, b1 phụ, b2/b3 sau),
 * 0x89 số (1 P, 2 R, 3 N, 4 D), 0x70 dây ghế tài (b0 = đã thắt), 0x75 dây ghế phụ, 0x6F đèn xe (b0), 0x4B mô-đun đang chạy,
 * 0x8B mã nhiệt độ điều hòa (0x50 + 2 × (°C − 15)), 0x8E quạt (0x50 + mức), 0x40 cờ ACC qua CAN (b0).
 * Chưa kiểm trên hộp thật: chip Bluetooth phải chuyển lệnh D9 xuống và khung 69 lên (lúc nạp và hỏi phiên bản thì có).
 */
object CarLive {
    var raw by mutableStateOf<IntArray?>(null)
    val at = mutableLongStateOf(0L)
    fun on(p: IntArray) { if (p.size >= 14 && p[1] == 1) { raw = p.copyOf(); at.longValue = System.currentTimeMillis(); GhiXe.onStatus(p) } }

    /**
     * 1.4.224: đọc ngầm. Khi đã nối hộp, hộp báo 9C có ô trạng thái (X.fwFeat bit2, firmware MG5 v5j trở lên) thì hỏi 9C 2 lần mỗi giây,
     * kể cả khi app ở nền, để tốc độ thật (S.carSpeed), SK Driver (DriverInService) và đèn theo xe dùng chung. Chưa biết hộp là loại nào
     * (chưa có trả lời 9C từ lần nối này) thì hỏi 9C mỗi 3 giây, tối đa 5 lần. Đang nạp firmware, chế độ Demo: không hỏi.
     */
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private var started = false
    private var wasConn = false
    private var connAt = 0L
    private var probes = 0
    private var probeAt = 0L
    /** 1.4.243: trang đang hiện bảng đồng hồ xe (màn hình chờ xe 3D) đặt mốc này để vòng đọc hỏi 5 lần mỗi giây thay vì 2, cho số tốc độ bám sát xe hơn. Chưa đo trên xe. */
    @Volatile var fastUntil = 0L
    @Volatile var supAt = 0L                                 // lúc nhận trả lời 9C gần nhất (X.onSup)
    val polling get() = S.connected.value && X.fwFeat and 4 != 0 && supAt >= connAt
    fun start() { if (started) return; started = true; h.post(loop) }
    private var askAt = 0L
    /**
     * 1.4.252: hỏi 9C có điều tiết. Trước đây cứ 200 ms (màn chờ) hoặc 500 ms gửi một gói dù hộp chưa kịp trả lời gói trước, nên khi hộp / BLE chậm
     * hàng đợi dồn lại và số liệu trên màn chờ trễ, giật. Nay chỉ hỏi tiếp khi gói trước đã có trả lời (hoặc quá 800 ms không thấy trả lời),
     * và gói hỏi cũ chưa gửi thì bị thay bằng gói mới (cùng key) thay vì xếp hàng.
     */
    private fun pollStep(now: Long) {
        val gap = if (now < fastUntil || GhiXe.on) 200L else 500L
        val replied = at.longValue >= askAt
        if (now - askAt >= (if (replied) gap else 800L)) { askAt = now; S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, GhiXe.askParam()), 90) }
    }
    private val loop = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val c = S.connected.value && !Demo.on.value
            if (c && !wasConn) { connAt = now; probes = 0; probeAt = 0L; raw = null; fx = null }
            wasConn = c
            if (c && !Iap.busy) {
                if (X.fwFeat and 4 != 0 && supAt >= connAt) pollStep(now)
                else if (supAt < connAt && probes < 5 && now - probeAt >= 3000) { probes++; probeAt = now; S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0x01)) }
            }
            h.postDelayed(this, if (now < fastUntil || GhiXe.on) 100L else 250L)
        }
    }
    /** Có dữ liệu xe còn mới (dưới 2 giây) từ lần nối hiện tại. */
    fun fresh(now: Long = System.currentTimeMillis()) = raw != null && S.connected.value && !Demo.on.value && now - at.longValue < 2000
    private fun bit(i: Int, b: Int) = raw?.let { (it[i] shr b) and 1 == 1 } ?: false
    /** Tốc độ xe đọc từ CAN (km/h) khi dữ liệu còn mới và ACC bật; null = không có, dùng GPS. */
    fun speedNow(): Int? = if (fresh() && acc == true) raw?.get(3) else null
    /** Số: 1 P, 2 R, 3 N, 4 D, 0 = không rõ / không có dữ liệu. */
    fun gearCode(): Int = if (!fresh()) 0 else when (raw!![6] and 0x0F) { 1 -> 1; 2 -> 2; 3 -> 3; 4, 5 -> 4; else -> 0 }
    fun reverse() = fresh() && (gearCode() == 2 || bit(4, 1))
    /** bit0 xi nhan trái, bit1 phải. Ô 0x67: bit4 / bit5 = đang xi nhan trái / phải (firmware giữ thêm ~1 s sau pha nháy cuối, 0x08011A4C);
     *  bit2 / bit3 chỉ là pha nháy (bật tắt theo nhịp), không dùng. Hộp bàn v5r 14/12: trái 0x50/0x54, phải 0x60/0x68. */
    fun turn(): Int = if (!fresh()) 0 else (if (bit(4, 4)) 1 else 0) or (if (bit(4, 5)) 2 else 0)
    fun handbrake() = fresh() && bit(4, 0)
    /** Cửa mở: bit0 tài, bit1 trước phụ, bit2/bit3 sau. */
    fun doors(): Int = if (!fresh()) 0 else raw!![5] and 0x0F
    fun beltDriver() = fresh() && bit(7, 0)
    fun lights() = fresh() && bit(9, 0)
    fun module(): Int = if (!fresh()) 0 else raw!![10] and 0x3F

    /** v5r: khung 9C phụ 20 byte (2E 9C 10 | S92 S93 S94 4D 0D | S45 RGB S49 S4C S4D | khung lo hi | đổi lo hi | ck): vùng, màu, độ sáng pha, nửa nhịp. */
    var fx by mutableStateOf<IntArray?>(null)
    val fxAt = mutableLongStateOf(0L)
    fun onFx(d: ByteArray) {
        if (d.size < 19) return
        fun u(i: Int) = d[i].toInt() and 0xFF
        fx = intArrayOf(u(8), (u(9) shl 16) or (u(10) shl 8) or u(11), u(12), (u(13) shl 8) or u(14), u(15) or (u(16) shl 8), u(17) or (u(18) shl 8))
        fxAt.longValue = System.currentTimeMillis()
        // v5s: khung phụ dài 0x15 (25 byte) thêm 5 byte dữ liệu xe đo 15/12 (log full2mg): cờ, vòng tua/64, ODO km 3 byte
        ext = if ((d[2].toInt() and 0xFF) == 0x15 && d.size >= 24) intArrayOf(u(19), u(20) * 64, (u(21) shl 16) or (u(22) shl 8) or u(23)) else null
    }
    /** v5s: [0] cờ: bit0 cốp mở, bit1 đèn vị trí, bit2 cos, bit3 pha, bit4 khóa cửa, bit5 khóa từ xa, bit6 đạp phanh chân; [1] vòng/phút (bước 64); [2] ODO km. */
    var ext by mutableStateOf<IntArray?>(null)
    // v5j: hỏi qua 9C (chip Bluetooth luôn chuyển xuống hộp CAN); D9 B0 chỉ còn cho v4..v5i (chip chỉ chuyển D9 lúc vừa nạp)
    fun ask() {
        if (!S.connected.value || Iap.busy) return
        S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0x01), 90)
        if (X.fwFeat and 4 == 0) S.ble.send(Protocol.frame(0xD9, 0xB0))
    }
    val acc get() = raw?.let { it[2] and 0x80 != 0 }
    val speed get() = raw?.get(3)
    val gear get() = raw?.let { when (it[6] and 0x0F) { 1 -> "P"; 2 -> "R"; 3 -> "N"; 4, 5 -> "D"; else -> "—" } }
}

internal val MODS = listOf("không", "chào mừng", "radar lùi", "quá tốc độ", "điểm mù", "dây an toàn", "phanh tay", "cửa", "xi-nhan", "áp suất lốp", "xi-nhan video", "phím")

@Composable
fun LiveCarPage() {
    var on by remember { mutableStateOf(true) }
    // 1.4.224: hộp có ô trạng thái thì vòng đọc ngầm (CarLive.start) đã hỏi 2 lần mỗi giây; trang này chỉ hỏi thêm cho hộp v4..v5i (D9 B0)
    LaunchedEffect(on) { while (on) { if (!CarLive.polling) CarLive.ask(); delay(500) } }
    BackRow(20, "Khu kiểm tra")
    CarDashCard()                                           // 1.4.224: bản demo giao diện (CarDash.kt), bảng ô thô bên dưới giữ cho nghiên cứu
    Spacer(Modifier.height(12.dp))
    Card {
        GroupTitle(Icons.Filled.Speed, "Dữ liệu thô từ hộp", 16)
        Hint("Hỏi hộp 2 lần mỗi giây. Hộp đã nạp firmware MG5 v5j trả lời qua câu hỏi phiên bản (9C); v4..v5i chỉ trả lời lúc vừa nạp. Hộp khác thì trang này để trống.", 12)
        SwitchRow("Đang đọc", "", on) { on = it }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        OutlineBtn("Sao chép", Modifier.fillMaxWidth()) {
            val r0 = CarLive.raw
            val txt = buildString {
                append("SK Light ${S.VER}, trạng thái xe trực tiếp\n")
                append("Trả lời hộp: ").append(r0?.joinToString(" ") { "%02X".format(it) } ?: "chưa có").append("\n")
                append("Khung hộp gửi về gần nhất:\n"); X.rxLog.take(12).forEach { append(it).append("\n") }
            }
            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("live", txt))
            Notice.show(ctx, L.tr("Đã sao chép"))
        }
        val r = CarLive.raw
        val age = System.currentTimeMillis() - CarLive.at.longValue
        if (r == null) {
            Spacer(Modifier.height(6.dp)); T("Chưa có trả lời từ hộp.", 13, color = SubTxt)
            // 11/12: nhật ký Bluetooth điện thoại cho thấy hộp có gửi lại ~75 ms sau mỗi câu hỏi; hiện khung thô để biết hộp gửi gì
            Spacer(Modifier.height(6.dp)); T("Khung hộp gửi về gần nhất (chụp màn hình gửi kỹ thuật):", 12, color = SubTxt)
            X.rxLog.take(8).forEach { T(it, 11, color = SubTxt) }
            return@Card
        }
        if (age > 3000) T("Hộp ngừng trả lời ${age / 1000} giây", 12, FontWeight.Bold, Pink)
        fun b(v: Int, bit: Int) = (v shr bit) and 1 == 1
        Kv("ACC", if (b(r[2], 7)) "bật" else "tắt")
        Kv("Tốc độ", "${r[3]} km/h")
        Kv("Số", CarLive.gear ?: "—")
        Kv("Phanh tay", if (b(r[4], 0)) "đang kéo" else "đã hạ")
        Kv("Xi-nhan", listOfNotNull(if (b(r[4], 4)) "trái" else null, if (b(r[4], 5)) "phải" else null).joinToString(" + ").ifEmpty { "tắt" })
        val doors = listOfNotNull(if (b(r[5], 0)) "tài" else null, if (b(r[5], 1)) "trước phụ" else null, if (b(r[5], 2) || b(r[5], 3)) "sau" else null)
        Kv("Cửa mở", doors.joinToString(", ").ifEmpty { "đóng hết" })
        Kv("Dây an toàn ghế tài", if (b(r[7], 0)) "đã thắt" else "chưa thắt")
        Kv("Đèn xe", if (b(r[9], 0)) "bật" else "tắt")
        Kv("Điều hòa", if (r[12] <= 0x50) "quạt tắt" else "quạt mức ${r[12] - 0x50}, ${if (r[11] >= 0x50) "%.1f °C".format((r[11] - 0x50) / 2.0 + 15) else "—"}")
        Kv("Hộp đang báo", MODS.getOrElse(r[10] and 0x3F) { "mã ${r[10] and 0x3F}" })
        if (r.size >= 20) {   // firmware MG5 v5i: 6 ô cài đặt hộp CAN đang giữ (khối 05 b1..b6)
            Kv("Cài đặt hộp CAN nhận (b1..b6)", (14 until 20).joinToString(" ") { "%02X".format(r[it]) })
            Kv("Chào khi mở cửa lái (b4 bit 3)", if (b(r[17], 3)) "bật" else "tắt")
            Kv("Chào khi mở khóa (b4 bit 5)", if (b(r[17], 5)) "bật" else "tắt")
        }
        CarLive.ext?.let { x ->
            fun f(bit: Int) = (x[0] shr bit) and 1 == 1
            Kv("Cốp", if (f(0)) "mở" else "đóng")
            Kv("Đèn", when { f(3) -> "pha"; f(2) -> "cos"; f(1) -> "vị trí"; else -> "tắt" })
            Kv("Phanh chân", if (f(6)) "đang đạp" else "nhả")
            Kv("Khóa cửa", if (f(4) || f(5)) "khóa" + (if (f(5)) " (chìa)" else "") else "mở")
            Kv("Vòng tua", "${x[1]} vòng/phút")
            Kv("ODO", "${x[2]} km")
        }
        Spacer(Modifier.height(6.dp))
        T(r.joinToString(" ") { "%02X".format(it) }, 11, color = SubTxt)
    }
}
