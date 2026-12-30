package vn.sklight.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ===================== TRANG CHÀO MỪNG =====================
private val SEG_NAMES = listOf("Bảng đồng hồ trái", "Bảng đồng hồ phải", "Cửa trước trái", "Cửa trước phải", "Cửa sau trái", "Cửa sau phải", "Cửa đuôi trái", "Cửa đuôi phải")
private val SEG_SHORT = listOf("", "", "Trước trái", "Trước phải", "Sau trái", "Sau phải", "Đuôi trái", "Đuôi phải")
private val STARTS = listOf("Bảng đồng hồ trái" to 0, "Bảng đồng hồ phải" to 1, "Cửa trước trái" to 2, "Cửa sau trái" to 4, "Cửa sau phải" to 5)

@Composable
fun WelcomePage() { WelcomeTop(); WelcomeDiagram() }

/** Công tắc chào mừng + chế độ + tốc độ. */
@Composable
fun WelcomeTop() {
    val ver = S.blkVer.intValue      // đọc để vẽ lại khi hộp trả lời
    fun needBlock() = Notice.show(L.tr("Chưa đọc được cài đặt chào mừng từ hộp (v$ver). Kiểm tra kết nối rồi thử lại."))
    Card {
        SwitchRow("Hiệu ứng chào mừng", "Bật/Tắt", S.blkBit(1, 0x04)) { if (!S.setBlk(1, 0x04, if (it) 0x04 else 0)) { S.refreshBlocks(); needBlock() } }
        Divider()
        // Chỉ bật được khi Hiệu ứng chào mừng đang bật. Tắt = cả 5 hộp chạy cùng lúc, bật = chào lần lượt từng cửa.
        // Bit 0x10 của b4 khối 05 = công tắc "liền mạch" trong app gốc của hộp (chưa kiểm chứng trên hộp thật).
        SwitchRow("Chào xung quanh xe", "Hiệu ứng chào xung quanh xe", S.blkBit(3, 0x10), enabled = S.blkBit(1, 0x04)) {
            if (!S.setBlk(3, 0x10, if (it) 0x10 else 0)) { S.refreshBlocks(); needBlock() }
        }
    }
    Card {
        GroupTitle(Icons.Filled.Tune, "Hiệu ứng chào xung quanh xe", 16)
        Spacer(Modifier.height(12.dp))
        val cur = (S.blk?.get(3) ?: 0) and 0x07
        val modes = listOf("Chế độ 1" to 0, "Chế độ 2" to 1, "Chế độ 3" to 2, "Chế độ 4" to 3, "Chế độ 5" to 4, "Chế độ 6" to 5, "Tùy chỉnh" to 7)
        Grid(modes, 4) { (label, v), m -> Chip(label, S.blk != null && cur == v, m, 48.dp, 12) { if (!S.setBlk(3, 0x07, v)) { S.refreshBlocks(); needBlock() } } }
        if (S.blk != null && cur == 7) WelcomeColors()
    }
    Card {
        GroupTitle(Icons.Filled.Speed, "Tốc độ chào mừng liền mạch", 16)
        Spacer(Modifier.height(12.dp))
        Grid(listOf(0, 1, 2, 3), 4) { v, m -> Chip("Tốc độ ${v + 1}", S.wSpeed.intValue == v, m, 48.dp, 12) { S.setWSpeed(v) } }
    }
    Card {
        GroupTitle(Icons.Filled.MeetingRoom, "Vị trí bắt đầu chào mừng", 16)
        Spacer(Modifier.height(12.dp))
        Grid(STARTS, 2) { (label, code), m -> Chip(label, S.wStart.intValue == code, m, 44.dp, 12) { S.setWStart(code) } }
    }
}

/** Sơ đồ xe: ghép hộp phụ, số LED, hướng chạy. */
@Composable
fun WelcomeDiagram() {
    DisposableEffect(Unit) { onDispose { S.stopFlash() } }      // rời trang khi hộp phụ đang nháy học cửa -> trả hộp về vị trí cũ
    Card {
        GroupTitle(Icons.Filled.MeetingRoom, "Sơ đồ xe", 16)
        Spacer(Modifier.height(8.dp))
        Hint("Chạm một hộp phụ: đèn ở cửa gắn hộp đó sẽ nhấp nháy. Thấy cửa nào nháy thì chạm hình xe đang mở cửa đó. Giữ lâu một hộp để bỏ gán.", 12)
        Spacer(Modifier.height(12.dp))
        // chỉ hiện đúng số hộp phụ của xe (khối 0D b2, 4 bit thấp); chưa đọc được từ hộp thì hiện đủ 4 (chủ dự án yêu cầu 30/11/2026)
        val nBox = S.nBox()
        if (nBox == 0) Hint("Xe này chưa có hộp phụ. Ghép hộp phụ ở Cài đặt → Cài đặt nhà máy → Ghép nối hộp phụ.", 12)
        else Grid((1..nBox).toList(), if (nBox > 4) 3 else nBox.coerceAtLeast(2), 8.dp) { n, m ->
            val on = S.pickBox.intValue == n
            val p = S.boxPos[n - 1]
            Column(
                m.height(56.dp).clip(RoundedCornerShape(Theme.r(8))).background(if (on) Pink else ChipBg).border(1.dp, if (on) Pink else Bd, RoundedCornerShape(Theme.r(8)))
                    .pointerInput(n) { detectTapGestures(onLongPress = { S.unassignBox(n) }, onTap = { S.flashBox(n) }) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                T("Hộp phụ $n", 12, FontWeight.Bold, if (on) Color.White else Txt)
                T(if (on) "Đang nháy" else if (p >= 2) SEG_SHORT[p] else if (p == 0) "Khác" else "Theo hộp", 10, color = if (on) Color.White else Grey)
            }
        }
        Spacer(Modifier.height(12.dp))
        StepDiagram()
        Spacer(Modifier.height(8.dp))
        Hint("Số LED: chạm − / + để chỉnh từng bóng, giữ nút để chạy nhanh, chạm vào số để gõ thẳng. Chạm hình xe hoặc ‹ › để đổi đoạn.", 11)
        Spacer(Modifier.height(16.dp))
        var ask by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth().height(43.dp).clip(RoundedCornerShape(Theme.r(6))).background(CardBg).border(1.dp, Pink, RoundedCornerShape(Theme.r(6))).clickable { ask = true }, contentAlignment = Alignment.Center) {
            T("Khôi phục mặc định", 13, FontWeight.Bold, Pink)
        }
        if (ask) AlertDialog(
            onDismissRequest = { ask = false },
            confirmButton = { TextButton(onClick = { S.resetDoors(); ask = false }) { T("Khôi phục", 14, FontWeight.Bold, Pink) } },
            dismissButton = { TextButton(onClick = { ask = false }) { T("Hủy", 14, FontWeight.Bold) } },
            title = { T("Xác nhận khôi phục mặc định", 17, FontWeight.Bold) },
            text = { T("Bạn có chắc muốn khôi phục cấu hình cửa xe của tất cả hộp phụ về mặc định?", 14) }
        )
    }
}


@Composable
fun SegTile(i: Int, modifier: Modifier) {
    val door = i >= 2
    val picking = S.pickBox.intValue > 0
    val box = S.boxPos.indexOf(i)
    var edit by remember { mutableStateOf(false) }
    Column(
        modifier.alpha(if (!door && picking) 0.45f else 1f).clip(RoundedCornerShape(Theme.r(10))).background(CardBg)
            .border(if (door && picking) 2.dp else 1.dp, if (door && picking) Pink else Bd, RoundedCornerShape(Theme.r(10)))
            .then(if (door && picking) Modifier.clickable { S.assignBox(i) } else Modifier).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 30.dp)) {
            T(SEG_NAMES[i], 12, FontWeight.Bold, modifier = Modifier.weight(1f))
            if (!door) T("Hộp chính", 10, color = Grey)
            else if (picking) Box(Modifier.clip(RoundedCornerShape(9.dp)).border(1.dp, Pink, RoundedCornerShape(9.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) { T("Chọn", 10, FontWeight.Bold, Pink) }
            else if (box >= 0) Box(Modifier.clip(RoundedCornerShape(9.dp)).background(Pink).padding(horizontal = 7.dp, vertical = 2.dp)) { T("Hộp ${box + 1}", 10, FontWeight.Bold, Color.White) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            RepeatBtn(Icons.Filled.Remove, "Giảm số LED ${SEG_NAMES[i]}") { S.setLed(i, S.leds[i] - 1) }
            Column(Modifier.weight(1f).clickable { edit = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                T("${S.leds[i]}", 18, FontWeight.ExtraBold, Pink)
                T("LED", 10, color = Grey)
            }
            RepeatBtn(Icons.Filled.Add, "Tăng số LED ${SEG_NAMES[i]}") { S.setLed(i, S.leds[i] + 1) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DirBtn(Icons.Filled.ArrowBack, "${SEG_NAMES[i]}: hướng trái", !S.wDir[i], Modifier.weight(1f)) { S.setWDir(i, false) }
            DirBtn(Icons.Filled.ArrowForward, "${SEG_NAMES[i]}: hướng phải", S.wDir[i], Modifier.weight(1f)) { S.setWDir(i, true) }
        }
    }
    if (edit) {
        var txt by remember { mutableStateOf(S.leds[i].toString()) }
        AlertDialog(
            onDismissRequest = { edit = false },
            confirmButton = { TextButton(onClick = { txt.toIntOrNull()?.let { S.setLed(i, it) }; edit = false }) { T("Xong", 14, FontWeight.Bold, Pink) } },
            dismissButton = { TextButton(onClick = { edit = false }) { T("Hủy", 14, FontWeight.Bold) } },
            title = { T("Số lượng LED: ${SEG_NAMES[i]}", 16, FontWeight.Bold) },
            text = { OutlinedTextField(txt, { v -> txt = v.filter { it.isDigit() }.take(3) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }
        )
    }
}


/** Sơ đồ xe kiểu "Từng bước": mỗi lần chỉnh một đoạn, nút to. */
@Composable
fun StepDiagram() {
    var sel by remember { mutableIntStateOf(0) }
    val segN = if (S.six()) 8 else 6
    if (sel >= segN) sel = 0
    val i = sel
    val tail = i >= 6           // cửa đuôi xe 6 cửa: chỉ gán hộp phụ, số LED và hướng chạy hộp chưa có ô riêng (khối 06 / 08 chỉ có 6 đoạn)
    val col = SEG_COLORS[i]
    val door = i >= 2
    val picking = S.pickBox.intValue > 0
    val box = S.boxPos.indexOf(i)
    var edit by remember { mutableStateOf(false) }
    CarRow(i) { sel = it }
    Spacer(Modifier.height(10.dp))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.r(14))).background(CardBg).border(1.5.dp, col, RoundedCornerShape(Theme.r(14))).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).block(false, RoundedCornerShape(Theme.r(10))).clickable { sel = (i + segN - 1) % segN }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.ArrowBack, "Đoạn trước", tint = Txt, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                T(SEG_NAMES[i], 16, FontWeight.Bold, align = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                if (!door) T("Hộp chính", 11, color = Grey)
                else if (picking) Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Pink).clickable { S.assignBox(i) }.padding(horizontal = 12.dp, vertical = 5.dp)) { T("Gán hộp này vào cửa", 12, FontWeight.Bold, Color.White) }
                else if (box >= 0) Box(Modifier.clip(RoundedCornerShape(10.dp)).background(col).padding(horizontal = 10.dp, vertical = 3.dp)) { T("Hộp ${box + 1}", 11, FontWeight.Bold, Color.White) }
                else T("Theo hộp", 11, color = Grey)
            }
            Box(Modifier.size(44.dp).block(false, RoundedCornerShape(Theme.r(10))).clickable { sel = (i + 1) % segN }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.ArrowForward, "Đoạn sau", tint = Txt, modifier = Modifier.size(20.dp))
            }
        }
        if (tail) Hint("Cửa đuôi chỉ gán hộp phụ. Số LED và hướng chạy của cửa đuôi theo cài đặt sẵn của hộp phụ.", 12)
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RepeatBtn(Icons.Filled.Remove, "Giảm số LED ${SEG_NAMES[i]}", Modifier.size(52.dp, 50.dp)) { S.setLed(i, S.leds[i] - 1) }
            Column(Modifier.widthIn(min = 80.dp).clickable { edit = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                T("${S.leds[i]}", 24, FontWeight.ExtraBold, col)
                T("LED", 11, color = Grey)
            }
            RepeatBtn(Icons.Filled.Add, "Tăng số LED ${SEG_NAMES[i]}", Modifier.size(52.dp, 50.dp)) { S.setLed(i, S.leds[i] + 1) }
        }
        if (!tail) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DirBtn(Icons.Filled.ArrowBack, "${SEG_NAMES[i]}: hướng trái", !S.wDir[i], Modifier.width(56.dp).height(50.dp)) { S.setWDir(i, false) }
            DirBtn(Icons.Filled.ArrowForward, "${SEG_NAMES[i]}: hướng phải", S.wDir[i], Modifier.width(56.dp).height(50.dp)) { S.setWDir(i, true) }
        }
    }
    if (edit) {
        var txt by remember { mutableStateOf(S.leds[i].toString()) }
        AlertDialog(
            onDismissRequest = { edit = false },
            confirmButton = { TextButton(onClick = { txt.toIntOrNull()?.let { S.setLed(i, it) }; edit = false }) { T("Xong", 14, FontWeight.Bold, Pink) } },
            dismissButton = { TextButton(onClick = { edit = false }) { T("Hủy", 14, FontWeight.Bold) } },
            title = { T("Số lượng LED: ${SEG_NAMES[i]}", 16, FontWeight.Bold) },
            text = { OutlinedTextField(txt, { v -> txt = v.filter { it.isDigit() }.take(3) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }
        )
    }
}


// ===================== MÀU CHÀO MỪNG TÙY CHỈNH =====================
/** Màu chào mừng Tùy chỉnh bằng bảng màu tròn. Tắt "Chào xung quanh xe": 1 bảng cho cả hai chiều; bật: 2 bảng (thuận, ngược). */
@Composable
fun WelcomeColors() {
    X.ver.intValue; S.blkVer.intValue
    LaunchedEffect(Unit) { if (X.p09 == null && S.connected.value) S.ble.send(Protocol.query(0x09)) }
    val around = S.blkBit(3, 0x10)
    Spacer(Modifier.height(12.dp))
    if (!around) {
        T("Màu chào mừng (dùng cho cả hai chiều)", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(8.dp))
        WelcomeWheel(0) { rgb -> X.pickWelcomeRgb(false, rgb) && X.pickWelcomeRgb(true, rgb) }
    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {     // hai bảng màu cạnh nhau (chủ dự án yêu cầu 30/11/2026)
        for (rev in listOf(false, true)) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            T(if (rev) "Bảng màu 2: chiều ngược" else "Bảng màu 1: chiều thuận", 12, FontWeight.Bold, SubTxt, align = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            WelcomeWheel(if (rev) 4 else 0, small = true) { rgb -> X.pickWelcomeRgb(rev, rgb) }
        }
    }
}

@Composable
private fun WelcomeWheel(off: Int, small: Boolean = false, send: (Int) -> Boolean) {
    // Màu hiện tại đọc từ khối 09 (đảo lại nếu app đang đảo màu); trong lúc kéo dùng màu tạm, thả tay mới gửi hộp.
    val p = X.p09
    var r = p?.get(off + 1) ?: 255; var g = p?.get(off + 2) ?: 0; var b = p?.get(off + 3) ?: 0
    if (S.invert.value) { r = 255 - r; g = 255 - g; b = 255 - b }
    val base = rgbHsv((r shl 16) or (g shl 8) or b)
    var tmp by remember { mutableStateOf<FloatArray?>(null) }
    val hsv = tmp ?: base
    fun pick(o: androidx.compose.ui.geometry.Offset, w: Float): FloatArray {
        val c = w / 2f; val dx = o.x - c; val dy = o.y - c
        var h = doGoc(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat(); if (h < 0) h += 360f
        return floatArrayOf(h, (kotlin.math.sqrt(dx * dx + dy * dy) / c).coerceIn(0f, 1f), 1f)
    }
    fun commit(v: FloatArray) { tmp = null; if (!send(hsvRgb(v[0], v[1], v[2]))) need() }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(
            (if (small) Modifier.widthIn(max = 168.dp).fillMaxWidth().aspectRatio(1f) else Modifier.size(168.dp))
                .pointerInput(Unit) { detectTapGestures { o -> commit(pick(o, size.width.toFloat())) } }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { tmp?.let { commit(it) } }, onDragCancel = { tmp = null }
                    ) { ch, _ -> tmp = pick(ch.position, size.width.toFloat()) }
                }
        ) {
            val rad = minOf(size.width, size.height) / 2f
            val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
            val hues = (0..6).map { rgbColor(hsvRgb((it * 60f) % 360f, 1f, 1f)) }
            drawCircle(androidx.compose.ui.graphics.Brush.sweepGradient(hues, c), rad, c)
            drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.White, Color.Transparent), c, rad * 0.72f), rad, c)
            val a = rad(hsv[0].toDouble()); val k = rad * 0.93f * hsv[1]
            val pt = androidx.compose.ui.geometry.Offset(c.x + (kotlin.math.cos(a) * k).toFloat(), c.y + (kotlin.math.sin(a) * k).toFloat())
            drawCircle(Color(0xFF5A5A5A), 10.dp.toPx(), pt)
            drawCircle(Color.White, 8.dp.toPx(), pt)
        }
    }
}

@Composable
fun WelcomeColorPage() {
    BackRow(0, "Cài đặt")
    Card { GroupTitle(Icons.Filled.Palette, "Màu chào mừng tùy chỉnh", 16); WelcomeColors() }
}
