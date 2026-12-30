package vn.sklight.app

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay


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
