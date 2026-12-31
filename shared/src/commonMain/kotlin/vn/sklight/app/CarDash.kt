package vn.sklight.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 1.4.224 — BẢN DEMO giao diện "Trạng thái xe" để chủ dự án duyệt (chỉ ở chế độ nghiên cứu, Khu kiểm tra > Trạng thái xe trực tiếp).
 * Lấy dữ liệu từ vòng đọc ngầm CarLive (hộp MG5 v5j trở lên), hoặc "Dữ liệu mẫu" chạy vòng 40 giây để xem giao diện không cần hộp.
 * Nếu duyệt: mở cho người dùng thường và đưa các ô số lên màn hình chờ (chưa làm).
 * Cửa sau: hộp báo bit2/bit3 của ô 0x57 là "sau"; bên trái/phải của 2 bit này CHƯA kiểm trên xe, demo tạm vẽ bit2 = sau trái, bit3 = sau phải.
 */
class CarView(
    val acc: Boolean, val speed: Int, val gear: Int /* 1 P 2 R 3 N 4 D 0 ? */, val handbrake: Boolean, val turn: Int /* bit0 trái bit1 phải */,
    val doors: Int /* bit0 tài, bit1 phụ, bit2 sau trái, bit3 sau phải */, val belt: Boolean, val belt2: Boolean, val lights: Boolean,
    val mod: Int, val tempC: Float /* <0 = không rõ */, val fan: Int, val fxZone: Int = -1, val fxRgb: Int = 0, val fxHalf: Int = 0,
    val src: String,
    val goc: Float? = null /* góc vô lăng (độ, dương = trái), null = hộp không báo */,
    val ext: IntArray? = null /* v5s: cờ (bit0 cốp, bit1 vị trí, bit2 cos, bit3 pha, bit4/5 khóa, bit6 phanh chân), vòng tua, ODO */,
)

object CarDemo {
    /** Trạng thái mẫu tại giây [t] của vòng 40 giây. */
    fun at(t: Float): CarView {
        val s = t % 40f
        fun ramp(a: Float, b: Float, v0: Int, v1: Int) = (v0 + (v1 - v0) * ((s - a) / (b - a)).coerceIn(0f, 1f)).toInt()
        return when {
            s < 5 -> CarView(true, 0, 1, true, 0, 1, false, false, false, 7, 22f, 2, 3, 0xFF0000, 150, "mẫu")
            s < 8 -> CarView(true, 0, 1, false, 0, 0, true, true, false, 0, 22f, 2, src = "mẫu")
            s < 14 -> CarView(true, ramp(8f, 14f, 0, 45), 4, false, 0, 0, true, true, s >= 12, 0, 22f, 2, src = "mẫu")
            s < 18 -> CarView(true, ramp(14f, 18f, 45, 62), 4, false, 1, 0, true, true, true, 8, 22f, 3, 3, 0xFF5000, 400, "mẫu")
            s < 26 -> CarView(true, ramp(20f, 26f, 62, 0), 4, false, if (s in 22f..25f) 2 else 0, 0, true, true, true, if (s in 22f..25f) 8 else 0, 22f, 3,
                if (s in 22f..25f) 12 else -1, 0xFF5000, 400, "mẫu")
            s < 27 -> CarView(true, 0, 3, false, 0, 0, true, true, true, 0, 22f, 3, src = "mẫu")
            s < 30 -> CarView(true, 4, 2, false, 0, 0, true, true, true, 2, 22f, 3, 15, 0xFF0000, 100, "mẫu")
            s < 35 -> CarView(true, 0, 1, true, 0, 0, true, true, true, 0, 24f, 4, src = "mẫu")
            else -> CarView(true, 0, 1, true, 0, if (s >= 36) 0x0A else 0, false, false, true, if (s >= 36) 7 else 0, 24f, 4,
                if (s >= 36) 12 else -1, 0xFF0000, 150, "mẫu")
        }
    }

    /** Vòng mẫu đủ mọi ô hộp v6c báo được: thêm cốp, đèn, khóa, phanh chân, vòng tua, ODO và góc vô lăng. */
    fun du(t: Float): CarView {
        val v = at(t); val s = t % 40f
        var f = 0
        if (s >= 37f) f = f or 1                                  // cốp mở cuối vòng
        if (v.lights) f = f or (if (s in 14f..20f) 8 else 4)      // cos, có đoạn bật pha
        if (s < 3f) f = f or 0x10                                 // đầu vòng xe còn khóa
        if (s in 20f..27f || s in 30f..33f) f = f or 0x40         // đạp phanh lúc giảm tốc
        val rpm = if (v.speed > 0) 900 + v.speed * 34 else 780
        val goc = when { s in 14f..18f -> 20f; s in 22f..25f -> -90f; s in 27f..30f -> 180f; else -> 0f }
        return CarView(v.acc, v.speed, v.gear, v.handbrake, v.turn, v.doors, v.belt, v.belt2, v.lights, v.mod, v.tempC, v.fan, v.fxZone, v.fxRgb, v.fxHalf, "mẫu",
            goc, intArrayOf(f, rpm / 64 * 64, 12480))
    }

    /** Từ dữ liệu hộp (CarLive.raw, thứ tự ô xem đầu Live.kt) + khung vẽ v5r (CarLive.fx). */
    fun fromBox(): CarView? {
        val r = CarLive.raw ?: return null
        fun b(i: Int, bit: Int) = (r[i] shr bit) and 1 == 1
        val fx = CarLive.fx?.takeIf { gio() - CarLive.fxAt.longValue < 3000 }
        return CarView(
            acc = b(2, 7), speed = r[3], gear = when (r[6] and 0x0F) { 1 -> 1; 2 -> 2; 3 -> 3; 4, 5 -> 4; else -> 0 },
            handbrake = b(4, 0), turn = (if (b(4, 4)) 1 else 0) or (if (b(4, 5)) 2 else 0), doors = r[5] and 0x0F,
            belt = b(7, 0), belt2 = b(8, 0), lights = b(9, 0), mod = r[10] and 0x3F,
            tempC = if (r[11] >= 0x50) (r[11] - 0x50) / 2f + 15f else -1f, fan = if (r[12] > 0x50) r[12] - 0x50 else 0,
            fxZone = fx?.get(0) ?: -1, fxRgb = fx?.get(1) ?: 0, fxHalf = fx?.get(3) ?: 0,
            src = if (CarLive.fresh()) "hộp" else "hộp (cũ)",
            goc = GocLai.gocMoi(),
            ext = CarLive.ext?.takeIf { gio() - CarLive.fxAt.longValue < 3000 },
        )
    }
}

/** Mức radar lùi suy từ màu hộp đang báo (xanh xa, vàng gần, đỏ sát). Hộp chỉ báo khi công tắc Cảnh báo radar bật và phía sau có vật. */
internal fun mucRadar(mod: Int, rgb: Int): String {
    val r = (rgb shr 16) and 0xFF; val g = (rgb shr 8) and 0xFF
    return when { mod != 2 || rgb == 0 -> "Chưa báo vật"; g < 0x30 -> "Sát"; r < 0x30 -> "Xa"; else -> "Gần" }
}

/** Góc vô lăng thành chữ, lệch dưới 3 độ coi như thẳng. */
internal fun chuGoc(g: Float?): String = when { g == null -> "—"; g > 3f -> "Trái ${g.roundToInt()}°"; g < -3f -> "Phải ${(-g).roundToInt()}°"; else -> "Thẳng" }

private val Amber = Color(0xFFFFA31A)
private val Bad = Color(0xFFFF4D4F)
private val MODS_DASH = listOf("Không hiệu ứng", "Chào mừng", "Radar lùi", "Quá tốc độ", "Điểm mù", "Dây an toàn", "Phanh tay", "Cửa mở", "Xi nhan", "Áp suất lốp", "Xi nhan", "Phím")

@Composable
fun CarDashCard() {
    var demo by remember { mutableStateOf(CarLive.raw == null) }
    var t by remember { mutableFloatStateOf(0f) }
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { var n = 0; while (true) { delay(100); n++; if (demo) t += 0.1f else if (n % 5 == 0) GocLai.xem(); if (n % 4 == 0) blink = !blink } }
    val v = if (demo) CarDemo.du(t) else CarDemo.fromBox()
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Trạng thái xe", 17, FontWeight.Bold, modifier = Modifier.weight(1f))
            T("BẢN DEMO", 11, FontWeight.Bold, AccentText)
        }
        SwitchRow("Dữ liệu mẫu", "Chạy vòng 40 giây để xem giao diện, không cần hộp", demo) { demo = it; t = 0f }
        if (v == null) { T("Chưa có dữ liệu từ hộp. Hộp cần firmware CAN MG5 v5j trở lên.", 13, color = Grey); return@Card }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("TỐC ĐỘ · ${v.src.uppercase()}", 11, FontWeight.SemiBold, Grey)
                Row(verticalAlignment = Alignment.Bottom) {
                    T("${v.speed}", 54, FontWeight.ExtraBold)
                    T(" km/h", 15, FontWeight.SemiBold, Grey, Modifier.padding(bottom = 10.dp))
                }
                GearRow(v.gear)
            }
            CarTop(v, blink, Modifier.width(118.dp).height(196.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("ACC", if (v.acc) "Bật" else "Tắt", if (v.acc) OkGreen else Grey, Modifier.weight(1f))
            Pill("Phanh tay", if (v.handbrake) "Đang kéo" else "Đã hạ", if (v.handbrake) Amber else OkGreen, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Dây an toàn tài", if (v.belt) "Đã thắt" else "Chưa thắt", if (v.belt) OkGreen else Bad, Modifier.weight(1f))
            Pill("Đèn xe", if (v.lights) "Bật" else "Tắt", if (v.lights) Cyan else Grey, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Xi nhan", when (v.turn) { 1 -> "Trái"; 2 -> "Phải"; 3 -> "Khẩn cấp"; else -> "Tắt" }, if (v.turn != 0) Amber else Grey, Modifier.weight(1f))
            Pill("Cửa", doorText(v.doors), if (v.doors != 0) Amber else OkGreen, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val rd = mucRadar(v.mod, v.fxRgb)
            Pill("Radar lùi", rd, when (rd) { "Sát" -> Bad; "Gần" -> Amber; "Xa" -> OkGreen; else -> Grey }, Modifier.weight(1f))
            Pill("Vô lăng", chuGoc(v.goc), if (v.goc == null) Grey else Cyan, Modifier.weight(1f))
        }
        v.ext?.let { x ->
            fun f(bit: Int) = (x[0] shr bit) and 1 == 1
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Cốp", if (f(0)) "Mở" else "Đóng", if (f(0)) Amber else OkGreen, Modifier.weight(1f))
                Pill("Khóa cửa", if (f(4) || f(5)) "Đã khóa" else "Mở khóa", if (f(4) || f(5)) OkGreen else Grey, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Đèn pha / cos", when { f(3) -> "Pha"; f(2) -> "Cos"; f(1) -> "Vị trí"; else -> "Tắt" }, if (f(1) || f(2) || f(3)) Cyan else Grey, Modifier.weight(1f))
                Pill("Phanh chân", if (f(6)) "Đang đạp" else "Nhả", if (f(6)) Bad else Grey, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Vòng tua", "${x[1]} v/p", Cyan, Modifier.weight(1f))
                Pill("ODO", "${x[2]} km", Grey, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(12.dp))
        T("ĐIỀU HOÀ", 11, FontWeight.SemiBold, Grey)
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(if (v.fan == 0) "Tắt" else if (v.tempC < 0) "—" else soThapPhan(v.tempC, 1) + " °C", 22, FontWeight.Bold, modifier = Modifier.weight(1f))
            FanBars(v.fan)
        }
        Spacer(Modifier.height(12.dp))
        T("HIỆU ỨNG ĐÈN ĐANG CHẠY", 11, FontWeight.SemiBold, Grey)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            val on = v.fxZone > 0 && v.mod != 0
            Box(Modifier.size(22.dp).clip(CircleShape).background(if (on && blink) rgbColor(v.fxRgb) else if (on) rgbColor(v.fxRgb).copy(alpha = 0.35f) else SoftTrack).border(1.dp, Bd, CircleShape))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                T(MODS_DASH.getOrElse(v.mod) { "Mã ${v.mod}" }, 15, FontWeight.Bold)
                if (on) T("${zoneText(v.fxZone)} · nháy ${v.fxHalf} ms", 12, color = Grey)
                else if (v.mod != 0) T("Firmware chưa báo vùng / màu (cần v5r)", 12, color = Grey)
            }
        }
    }
}

private fun doorText(d: Int): String {
    if (d == 0) return "Đóng hết"
    val l = listOfNotNull(if (d and 1 != 0) "tài" else null, if (d and 2 != 0) "phụ" else null, if (d and 12 != 0) "sau" else null)
    return "Mở " + l.joinToString(", ")
}

private fun zoneText(z: Int): String = when {
    z and 3 != 0 && z and 12 != 0 -> "cả hai bên"
    z and 3 != 0 -> "bên trái"
    z and 12 != 0 -> "bên phải"
    else -> "vùng $z"
}

@Composable
private fun GearRow(g: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
        listOf("P" to 1, "R" to 2, "N" to 3, "D" to 4).forEach { (n, k) ->
            val sel = g == k
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (sel) (if (k == 2) Bad else Pink) else SoftTrack),
                contentAlignment = Alignment.Center
            ) { T(n, 15, FontWeight.Bold, if (sel) Color.White else Grey) }
        }
    }
}

@Composable
private fun Pill(k: String, v: String, c: Color, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(mix(c, 0.14f)).border(1.dp, mix(c, 0.45f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(8.dp))
        Column {
            T(k, 11, color = Grey, maxLines = 1)
            T(v, 14, FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun FanBars(n: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..7) Box(Modifier.width(7.dp).height((6 + i * 3).dp).clip(RoundedCornerShape(2.dp)).background(if (i <= n) Cyan else SoftTrack))
        Spacer(Modifier.width(6.dp)); T("Quạt $n", 12, color = Grey)
    }
}

/** Hình xe nhìn từ trên, đầu xe hướng lên: cửa mở sáng màu cam, xi nhan nháy, đèn pha, số R vẽ vệt lùi, dây an toàn ghế tài. */
@Composable
private fun CarTop(v: CarView, blink: Boolean, modifier: Modifier) {
    val body = Txt.copy(alpha = 0.10f); val edge = Txt.copy(alpha = 0.55f); val glass = Txt.copy(alpha = 0.22f)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val bx = w * 0.18f; val bw = w * 0.64f; val by = h * 0.10f; val bh = h * 0.80f
        if (v.lights) for (sx in listOf(bx + bw * 0.22f, bx + bw * 0.78f)) {
            val p = Path().apply { moveTo(sx, by + 4f); lineTo(sx - bw * 0.22f, 0f); lineTo(sx + bw * 0.22f, 0f); close() }
            drawPath(p, Cyan.copy(alpha = 0.22f))
        }
        if (v.gear == 2) for (i in 0..2) drawLine(Bad.copy(alpha = 0.7f - i * 0.2f), Offset(bx + bw * 0.2f, by + bh + 6f + i * 7f), Offset(bx + bw * 0.8f, by + bh + 6f + i * 7f), 3f, StrokeCap.Round)
        val wheel = Txt.copy(alpha = 0.6f)
        for ((x, y) in listOf(bx - 4f to by + bh * 0.16f, bx + bw - 6f to by + bh * 0.16f, bx - 4f to by + bh * 0.72f, bx + bw - 6f to by + bh * 0.72f))
            drawRoundRect(wheel, Offset(x, y), Size(10f, bh * 0.13f), CornerRadius(4f))
        drawRoundRect(body, Offset(bx, by), Size(bw, bh), CornerRadius(bw * 0.32f))
        drawRoundRect(edge, Offset(bx, by), Size(bw, bh), CornerRadius(bw * 0.32f), style = Stroke(2.5f))
        drawRoundRect(glass, Offset(bx + bw * 0.14f, by + bh * 0.20f), Size(bw * 0.72f, bh * 0.13f), CornerRadius(10f))
        drawRoundRect(glass, Offset(bx + bw * 0.16f, by + bh * 0.76f), Size(bw * 0.68f, bh * 0.08f), CornerRadius(8f))
        fun door(open: Boolean, left: Boolean, y0: Float, y1: Float) {
            val x = if (left) bx else bx + bw
            if (open) {
                val dx = if (left) -bw * 0.28f else bw * 0.28f
                drawLine(Amber, Offset(x, by + bh * y0), Offset(x + dx, by + bh * (y0 + 0.05f)), 7f, StrokeCap.Round)
            } else drawLine(edge, Offset(x, by + bh * y0), Offset(x, by + bh * y1), 4f, StrokeCap.Round)
        }
        door(v.doors and 1 != 0, true, 0.36f, 0.52f); door(v.doors and 2 != 0, false, 0.36f, 0.52f)
        door(v.doors and 4 != 0, true, 0.54f, 0.70f); door(v.doors and 8 != 0, false, 0.54f, 0.70f)
        drawCircle(if (v.belt) OkGreen else Bad, bw * 0.08f, Offset(bx + bw * 0.30f, by + bh * 0.44f))
        drawCircle(if (v.belt2) OkGreen else Txt.copy(alpha = 0.25f), bw * 0.08f, Offset(bx + bw * 0.70f, by + bh * 0.44f))
        if (blink) {
            if (v.turn and 1 != 0) arrow(Offset(bx - 2f, by + bh * 0.06f), true)
            if (v.turn and 2 != 0) arrow(Offset(bx + bw + 2f, by + bh * 0.06f), false)
        }
        if (v.handbrake) drawCircle(Amber, bw * 0.07f, Offset(bx + bw * 0.5f, by + bh * 0.60f))
    }
}

private fun DrawScope.arrow(at: Offset, left: Boolean) {
    val s = 14f; val d = if (left) -1f else 1f
    val p = Path().apply { moveTo(at.x + d * s, at.y); lineTo(at.x, at.y - s * 0.7f); lineTo(at.x, at.y + s * 0.7f); close() }
    drawPath(p, Amber)
}
