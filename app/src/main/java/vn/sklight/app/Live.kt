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
 * 0x44 ACC (bit7), 0x65 tốc độ km/h, 0x67 (b0 phanh tay, b1 lùi, b2 xi-nhan trái, b3 phải), 0x57 cửa (b0 tài, b1 phụ, b2/b3 sau),
 * 0x89 số (1 P, 2 R, 3 N, 4 D), 0x70 dây ghế tài (b0 = đã thắt), 0x75 dây ghế phụ, 0x6F đèn xe (b0), 0x4B mô-đun đang chạy,
 * 0x8B mã nhiệt độ điều hòa (0x50 + 2 × (°C − 15)), 0x8E quạt (0x50 + mức), 0x40 cờ ACC qua CAN (b0).
 * Chưa kiểm trên hộp thật: chip Bluetooth phải chuyển lệnh D9 xuống và khung 69 lên (lúc nạp và hỏi phiên bản thì có).
 */
object CarLive {
    var raw by mutableStateOf<IntArray?>(null)
    val at = mutableLongStateOf(0L)
    fun on(p: IntArray) { if (p.size >= 14 && p[1] == 1) { raw = p.copyOf(); at.longValue = System.currentTimeMillis() } }
    fun ask() { if (S.connected.value && !Iap.busy) S.ble.send(Protocol.frame(0xD9, 0xB0)) }
    val acc get() = raw?.let { it[2] and 0x80 != 0 }
    val speed get() = raw?.get(3)
    val gear get() = raw?.let { when (it[6] and 0x0F) { 1 -> "P"; 2 -> "R"; 3 -> "N"; 4, 5 -> "D"; else -> "—" } }
}

private val MODS = listOf("không", "chào mừng", "radar lùi", "quá tốc độ", "điểm mù", "dây an toàn", "phanh tay", "cửa", "xi-nhan", "áp suất lốp", "xi-nhan video", "phím")

@Composable
fun LiveCarPage() {
    var on by remember { mutableStateOf(true) }
    LaunchedEffect(on) { while (on) { CarLive.ask(); delay(500) } }
    BackRow(20, "Khu kiểm tra")
    Card {
        GroupTitle(Icons.Filled.Speed, "Trạng thái xe trực tiếp", 16)
        Hint("Hỏi hộp 2 lần mỗi giây. Chỉ hộp đã nạp firmware MG5 v4 trả lời; hộp khác thì trang này để trống. Chưa kiểm trên hộp thật.", 12)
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
        Kv("Xi-nhan", listOfNotNull(if (b(r[4], 2)) "trái" else null, if (b(r[4], 3)) "phải" else null).joinToString(" + ").ifEmpty { "tắt" })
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
        Spacer(Modifier.height(6.dp))
        T(r.joinToString(" ") { "%02X".format(it) }, 11, color = SubTxt)
    }
}
