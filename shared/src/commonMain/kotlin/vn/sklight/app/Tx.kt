package vn.sklight.app

import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt


/** 15 màu nhanh = đúng bảng màu của hộp (số 0..14 dùng cho dải màu tự chọn và màu chào mừng). */
val PAL = listOf(0xFF0000, 0xFF4000, 0xFFFF00, 0x00FF00, 0x46FFFF, 0x0000FF, 0x8B00FF, 0xFF0020, 0xFF00FF, 0xFFFFFF, 0x00FF80, 0x51FFAE, 0xFF2C40, 0xC1FF98, 0x596EFF)

/** Tên loại hộp đang nối (ATW / RCH), gắn vào tên các mục Cài đặt chỉ dành cho loại hộp này. */
private fun txKind() = if (S.devName.value.contains("ATW", true)) "ATW" else "RCH"

@Composable
private fun TxHeadKind(t: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(L.tr(t), 15, FontWeight.Bold, modifier = Modifier.weight(1f, fill = false)); Spacer(Modifier.width(8.dp))
        Box(Modifier.clip(RoundedCornerShape(99.dp)).background(Pink).padding(horizontal = 8.dp, vertical = 3.dp)) { T(L.tr("Hộp") + " " + txKind(), 11, FontWeight.ExtraBold, color = Color.White) }
    }
}

@Composable
private fun TxHead(t: String, right: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) { T(L.tr(t), 15, FontWeight.Bold); Spacer(Modifier.weight(1f)); if (right.isNotEmpty()) T(right, 13, color = Grey) }
}

@Composable
private fun Dot(c: Int, sel: Boolean, size: Int = 36, onClick: () -> Unit) {
    // cùng kiểu bóng màu nổi khối như bảng màu của hộp Pocket Link (tắt "Giảm hiệu ứng" thì có hiệu ứng)
    if (Fx) ColorOrb(rgbColor(c), sel, Modifier.clickable(onClick = onClick)) {}
    else Box(Modifier.size(size.dp).clip(CircleShape).background(rgbColor(c)).border(if (sel) 3.dp else 1.dp, if (sel) Txt else Bd, CircleShape).clickable(onClick = onClick))
}

/** Ô màu vuông: có hiệu ứng thì nổi khối (chuyển sáng tối, ánh trên, quầng theo màu), đang chọn thì nổi cao hơn. */
@Composable
private fun Modifier.tile(c: Color, sel: Boolean, r: androidx.compose.ui.unit.Dp, selColor: Color = Txt): Modifier {
    val shape = RoundedCornerShape(r)
    return if (Fx) this.shadow(if (sel) 8.dp else 3.dp, shape, clip = false, ambientColor = c, spotColor = c).clip(shape)
        .drawBehind {
            drawRect(Brush.verticalGradient(listOf(lite(c, 0.45f), c, dim(c, 0.25f))))
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.Transparent), endY = size.height * 0.5f))
        }.border(if (sel) 3.dp else 1.dp, if (sel) selColor else Color.White.copy(alpha = 0.6f), shape)
    else this.clip(shape).background(c).border(if (sel) 3.dp else 1.dp, if (sel) selColor else Bd, shape)
}

@Composable
private fun Steps(n: Int, from: Int, to: Int, onPick: (Int) -> Unit) {
    SkSlider((n - from).toFloat() / (to - from), { f -> val v = from + (f * (to - from)).roundToInt(); if (v != n) onPick(v) }, Pink, SoftTrack, Color.White, Modifier.fillMaxWidth(), dots = to - from + 1)
}

/** Trang Đèn: khu vực, độ sáng, vòng màu + 15 màu nhanh. Cùng kiểu với trang Đèn của hộp Pocket Link. */
@Composable
fun TxMain() {
    Card {
        ZoneTabs(Tx.zone.intValue) { Tx.zone.intValue = it; S.czone.intValue = it; S.col[it] = Tx.col[it]; if (it != 0 && !Tx.split.value) Tx.setSplit(true) }
        val z = Tx.zone.intValue
        TxHead("Độ sáng", "${Tx.bri[z]} / 9")
        Steps(Tx.bri[z], 0, 9) { Tx.bright(it) }
        val vong = @Composable { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorWheel()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(rgbColor(Tx.col[1]))); Spacer(Modifier.width(4.dp)); T(L.tr("Khu 1"), 12) }
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(rgbColor(Tx.col[2]))); Spacer(Modifier.width(4.dp)); T(L.tr("Khu 2"), 12) }
            }
        } }
        val mau: @Composable RowScope.() -> Unit = { Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PAL.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { c -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Dot(c, Tx.col[z] == c) { Tx.color(c) } } } } }
        } }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            if (manDoc()) { mau(); vong() } else { vong(); mau() }
        }
    }
}

/** Các thẻ chế độ (tách khỏi TxMain để màn ngang đặt sang cột phải). */
@Composable
fun TxModes(per: Int = 3) {
    // các chế độ của hộp, xếp theo hàng như app gốc của hộp: mỗi hàng một kiểu, các ô là biến thể màu
    TX_SECTIONS.forEachIndexed { gi, (title, rows) ->
        Card {
            TxHead(title)
            rows.forEach { (label, items) ->
                Row(verticalAlignment = Alignment.Top) {
                    T(L.tr(label), 13, FontWeight.Bold, modifier = Modifier.width(84.dp).padding(top = 12.dp))
                    Column(Modifier.weight(1f).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.chunked(per).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { (n, c) -> Chip(L.tr(n), Tx.mode.value == c, Modifier.weight(1f), h = 44.dp, size = 12) { Tx.setMode(c) } }
                                repeat(per - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            if (gi == 2) {
                T(L.tr("Kiểu chuyển hiệu ứng"), 13, FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { (1..6).forEach { n -> Chip("0$n", Tx.fx.intValue == n, Modifier.weight(1f)) { Tx.setFx(n) } } }
                TxStrip(true)
            }
            if (gi == 1) {
                TxStrip(false)
                TxHead("Tốc độ đổi màu", "${Tx.rgbSpeed.intValue} / 10")
                Steps(Tx.rgbSpeed.intValue, 1, 10) { Tx.setRgbSpeed(it) }
            }
        }
    }
}

/** Chế độ theo nhóm và hàng (lệnh giữ nguyên như Tx.BASIC / RGB / MAGIC / FLOW). */
val TX_SECTIONS: List<Pair<String, List<Pair<String, List<Pair<String, String>>>>>> = listOf(
    "Chế độ cơ bản" to listOf(
        "Cơ bản" to listOf("Đơn sắc" to "<0800>", "Thở" to "<0802>", "Chuyển màu" to "<0803>", "Nhấp nháy" to "<0806>", "Tự động" to "<0804>", "Theo nhạc" to "<0801>")),
    "Chế độ RGB" to listOf(
        "Một màu" to listOf("Màu đang chọn" to "<0400>", "Nhiều màu" to "<0401>", "Ngẫu nhiên" to "<0402>"),
        "Thở" to listOf("Màu đang chọn" to "<0403>", "Nhiều màu" to "<0404>", "Ngẫu nhiên" to "<0405>"),
        "Chuyển màu" to listOf("Nhiều màu" to "<0406>", "Lam vàng tím" to "<0407>", "Hồng vàng" to "<0408>", "Đỏ lam" to "<0409>", "Lục lam" to "<040A>", "Ngẫu nhiên" to "<040B>"),
        "Nhấp nháy" to listOf("Nhiều màu" to "<040C>", "Đỏ lục lam" to "<040D>", "Lam vàng tím" to "<040E>"),
        "Nhịp điệu" to listOf("Nhiều màu" to "<040F>", "Hồng vàng" to "<0410>", "Lam vàng tím" to "<0411>"),
        "Thể thao" to listOf("Lam đỏ" to "<0412>", "Lục đỏ" to "<0413>", "Ngọc đỏ" to "<0414>")),
    "Chế độ ảo ảnh" to listOf(
        "Hiệu ứng" to listOf("Ảo ảnh" to "<1E00>", "Ánh bóng" to "<1E01>", "Thở" to "<1E02>", "Dòng chảy" to "<1E03>", "Mở đóng" to "<1E04>", "Sóng sáng" to "<1E05>",
            "Mở màn" to "<1E06>", "Khép màn" to "<1E07>", "Bóng bàn" to "<1E19>", "Đuổi sáng" to "<1E09>", "Ma thuật" to "<1E0A>", "Sao băng" to "<1E0B>",
            "Xếp chồng" to "<1E08>", "Chất đống" to "<1E1A>", "Tụ lại" to "<1E1B>"),
        "Kéo đuôi" to listOf("Nhiều màu" to "<1E0C>", "Đa sắc" to "<1E0D>", "Một màu" to "<1E0E>"),
        "Nhịp điệu" to listOf("Quang phổ" to "<1E0F>", "Co giãn" to "<1E10>", "Sóng nhạc" to "<1E11>", "Hấp thụ" to "<1E12>", "Cột ánh sáng" to "<1E13>", "Một màu" to "<1E14>"),
        "Thể thao" to listOf("Kéo dài" to "<1E15>", "Hấp thụ" to "<1E16>", "Đỏ và lam" to "<1E17>"),
        "Đồng bộ" to listOf("Đồng bộ RGB" to "<1E18>")),
    "Chế độ dòng chạy" to listOf(
        "Dòng chạy" to listOf("Đơn sắc" to "<1100>", "Ảo ảnh" to "<1101>", "Theo nhạc" to "<1102>", "Kéo đuôi" to "<1103>", "Năng động" to "<1104>", "Ánh bóng" to "<1105>")))

/** Ô chọn màu cho dải tự chọn / màu chào: 15 màu của hộp + ô Trống. */
@Composable
private fun PalPick(sel: Int, withEmpty: Boolean, onPick: (Int) -> Unit) {
    // 6 ô mỗi hàng, cách nhau rộng để các ô nổi khối không dính vào nhau (chủ dự án góp ý 29/11)
    val cells = PAL.indices.toList() + (if (withEmpty) listOf(15) else emptyList())
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cells.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { i ->
                    Box(Modifier.weight(1f).height(36.dp).let { if (i < 15) it.tile(rgbColor(PAL[i]), sel == i, 10.dp) else it.clip(RoundedCornerShape(10.dp)).background(CardBg).border(if (sel == i) 3.dp else 1.dp, if (sel == i) Txt else Bd, RoundedCornerShape(10.dp)) }.clickable { onPick(i) }, contentAlignment = Alignment.Center) {
                        if (i == 15) T(L.tr("Trống"), 10, color = Grey)
                    }
                }
                repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Dải màu tự chọn của một nhóm chế độ: hcSet = nhóm ảo ảnh (<3A…>, có độ dài + khoảng cách), ngược lại nhóm RGB (<2A…>). */
@Composable
private fun TxStrip(hcSet: Boolean) {
    var slot by remember { mutableIntStateOf(0) }
    T(L.tr("Dải màu tự chọn"), 13, FontWeight.Bold)
    PowerRow(L.tr("Dùng dải màu tự chọn"), if (hcSet) Tx.hcOn.value else Tx.qcOn.value) { Tx.setCustomOn(hcSet, it) }
    val l = if (hcSet) Tx.hc else Tx.qc
    Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 0 until 8) {
            val c = l[i]
            Box(Modifier.weight(1f).height(40.dp).let { if (c in 0..14) it.tile(rgbColor(PAL[c]), slot == i, 10.dp, Pink) else it.clip(RoundedCornerShape(10.dp)).background(CardBg).border(if (slot == i) 3.dp else 1.dp, if (slot == i) Pink else Bd, RoundedCornerShape(10.dp)) }.clickable { slot = i }, contentAlignment = Alignment.Center) {
                if (c !in 0..14) T("+", 16, color = Grey)
            }
        }
    }
    Hint(L.tr("Chọn một ô ở trên rồi chọn màu cho ô đó."), 12)
    PalPick(l[slot], true) { Tx.setSlot(hcSet, slot, it); if (slot < 7 && it != 15) slot++ }
    OutlineBtn(L.tr("Xóa hết màu"), Modifier.fillMaxWidth()) { Tx.clearSlots(hcSet); slot = 0 }
    if (hcSet) {
        TxHead("Độ dài mỗi khối màu", "${Tx.hcLen.intValue} / 9")
        Steps(Tx.hcLen.intValue, 1, 9) { Tx.setHcLen(it) }
        TxHead("Khoảng cách giữa khối", "${Tx.hcGap.intValue} / 9")
        Steps(Tx.hcGap.intValue, 0, 9) { Tx.setHcGap(it) }
    }
}

/** Trang Đèn phần dưới: dải màu tự chọn, dòng chạy, nhạc, khung hộp trả lời. */
@Composable
fun TxEffects(cols: Int = 2) {
    Card {
        TxHead("Dòng chạy")
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(L.tr("Hướng chạy"), 14, FontWeight.Bold, modifier = Modifier.weight(1f))
            Chip(L.tr("Thuận"), Tx.flowDir.intValue == 0, Modifier.width(96.dp)) { Tx.setFlowDir(0) }
            Spacer(Modifier.width(8.dp))
            Chip(L.tr("Ngược"), Tx.flowDir.intValue == 1, Modifier.width(96.dp)) { Tx.setFlowDir(1) }
        }
        TxHead("Tốc độ chạy", "${Tx.flowSpeed.intValue} / 5")
        Steps(Tx.flowSpeed.intValue, 1, 5) { Tx.setFlowSpeed(it) }
        PowerRow(L.tr("Chia hai khu vực"), Tx.split.value) { Tx.setSplit(it) }
        PowerRow(L.tr("Giảm nửa độ sáng ban đêm"), Tx.night.value) { Tx.setNight(it) }
        if (Tx.nightNote.value) Hint(L.tr("Hộp này không nhận cài đặt giảm sáng ban đêm."), 12)
    }
    Card {
        TxHead("Độ nhạy", "${Tx.voiceSen.intValue} / 9")
        Steps(Tx.voiceSen.intValue, 0, 9) { Tx.setVoiceSen(it) }
    }
}

@Composable
private fun TxReplies() {
    var open by remember { mutableStateOf(false) }
    Card {
        val clip = LocalClipboardManager.current
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            T(L.tr("Hộp trả lời"), 15, FontWeight.Bold); Spacer(Modifier.weight(1f)); T(if (open) "▲" else "▼", 13, color = Grey)
        }
        if (open) {
            if (Tx.log.isEmpty()) T(L.tr("Chưa nhận được gì từ hộp."), 12, color = Grey)
            else Row(Modifier.horizontalScroll(rememberScrollState())) { Column { Tx.log.take(16).forEach { T(it, 11, color = Grey, maxLines = 1) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineBtn(L.tr("Hỏi lại hộp"), Modifier.weight(1f)) { Tx.ask() }
                OutlineBtn(L.tr("Sao chép"), Modifier.weight(1f)) { clip.setText(AnnotatedString(S.devName.value + "\n" + Tx.log.joinToString("\n"))); Notice.show(L.tr("Đã sao chép")) }
            }
        }
    }
}

private val WEL_MODES = listOf("Quanh táp lô", "Quanh cửa", "Cửa quay về", "Đồng bộ 4 cửa 1", "Đồng bộ 4 cửa 2", "Đồng bộ 4 cửa 3")

/** Trang Chào mừng với hộp ATW / RCH. */
@Composable
fun TxWelcome() {
    Card {
        TxHead("Chào mừng khi mở cửa")
        PowerRow(L.tr("Bật chào mừng"), Tx.welOn.value) { Tx.setWelOn(it) }
        T(L.tr("Kiểu chào"), 13, FontWeight.Bold)
        Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WEL_MODES.chunked(2).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { row.forEachIndexed { k, n -> val i = r * 2 + k; Chip(L.tr(n), Tx.welMode.intValue == i, Modifier.weight(1f)) { Tx.setWelMode(i) } } }
            }
        }
        T(L.tr("Màu chào"), 13, FontWeight.Bold)
        PalPick(Tx.welCol.intValue, false) { Tx.setWelCol(it) }
    }
    TxInstallCard()
}

private val ACT_NAMES = listOf("Cửa mở", "Radar lùi", "Quá tốc độ", "Đánh lái", "Điều hòa", "Điểm mù")
private val ACT_COLS = listOf("Màu cửa" to listOf(0xFF0000, 0xFFFF00, 0xFF00FF, 0x0000FF), "Màu đánh lái" to listOf(0xFF0000, 0xFFFF00, 0xFF00FF, 0x0000FF), "Màu điểm mù" to listOf(0xFF0000, 0xFFFF00))

/** Cài đặt: chức năng gốc xe (hộp tự đổi màu theo tín hiệu xe). Mục hộp báo không hỗ trợ thì mờ. */
@Composable
fun TxCarCard() {
    Card {
        TxHeadKind("Đèn thích ứng môi trường")
        if (Tx.act.all { it < 0 }) Hint(L.tr("Hộp này chưa đọc được tín hiệu xe (chưa nối CAN hoặc xe không hỗ trợ)."), 12)
        ACT_NAMES.forEachIndexed { i, n -> SwitchRow(L.tr(n), "", Tx.act[i] == 1, Tx.act[i] >= 0) { Tx.setAct(i, it) } }
        ACT_COLS.forEachIndexed { r, (n, cs) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(L.tr(n), 13, FontWeight.Bold, modifier = Modifier.width(104.dp))
                cs.forEachIndexed { j, c -> Box(Modifier.weight(1f).height(34.dp).tile(rgbColor(c), Tx.actCol[r] == j, 10.dp).clickable { Tx.setActCol(r, j) }) }
                repeat(4 - cs.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val LAMP_NAMES = listOf("Táp lô bên lái", "Táp lô bên phụ", "Cửa trước", "Cửa sau")

/** Cài đặt: thông tin hộp, đặt lại, cài đặt lắp đặt (cho thợ). */
@Composable
fun TxBoxCard() {
    var ask by remember { mutableStateOf(false) }
    Card {
        TxHeadKind("Thông tin hộp")
        Row { T(L.tr("Tên"), 13, color = Grey, modifier = Modifier.weight(1f)); T(S.devName.value, 13, FontWeight.Bold) }
        if (Tx.fw.value.isNotEmpty()) Row { T(L.tr("Phần mềm"), 13, color = Grey, modifier = Modifier.weight(1f)); T(Tx.fw.value, 13, FontWeight.Bold) }
        if (!ask) OutlineBtn(L.tr("Đặt lại cài đặt của hộp"), Modifier.fillMaxWidth()) { ask = true }
        else {
            Hint(L.tr("Hộp sẽ về cài đặt gốc của nhà sản xuất. Bấm Đồng ý để làm."), 12)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineBtn(L.tr("Hủy"), Modifier.weight(1f)) { ask = false }
                OutlineBtn(L.tr("Đồng ý"), Modifier.weight(1f)) { ask = false; Tx.restore(); S.ble.sendText("<0A01>") }
            }
        }
    }
}

/** Trang Chào mừng: cài đặt lắp đặt (cho thợ) — chủ dự án chuyển từ Cài đặt sang Chào mừng 29/11/2026. */
@Composable
fun TxInstallCard() {
    var inst by remember { mutableStateOf(false) }
    var edit by remember { mutableIntStateOf(-1) }      // đoạn đang nhập số bóng, -1 = không
    DisposableEffect(Unit) { onDispose { if (inst) Tx.factory(false) } }
    if (edit >= 0) {
        val i = edit
        var txt by remember(i) { mutableStateOf(if (Tx.lamps[i] == 0) "" else Tx.lamps[i].toString()) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { edit = -1 },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { Upg.lampTyped(txt)?.let { Tx.setLamps(i, it) }; edit = -1 }) { T("Xong", 14, FontWeight.Bold, Pink) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { edit = -1 }) { T("Hủy", 14, FontWeight.Bold) } },
            title = { T(L.tr("Số bóng") + ": " + L.tr(LAMP_NAMES[i]), 16, FontWeight.Bold) },
            text = { androidx.compose.material3.OutlinedTextField(txt, { v -> txt = v.filter { it.isDigit() }.take(3) }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)) }
        )
    }
    Card {
        Row(Modifier.fillMaxWidth().clickable { inst = !inst; Tx.factory(inst) }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { TxHeadKind("Cài đặt lắp đặt") }; T(if (inst) "▲" else "▼", 13, color = Grey)
        }
        Hint(L.tr("Dành cho thợ lắp. Đổi sai có thể làm đèn chạy sai đoạn."), 12)
        if (inst) {
            LAMP_NAMES.forEachIndexed { i, n ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(L.tr(n), 14, FontWeight.Bold, modifier = Modifier.weight(1f))
                    OutlineBtn("−", Modifier.width(48.dp)) { Upg.lampStep(Tx.lamps[i], -1)?.let { Tx.setLamps(i, it) } ?: run { edit = i } }
                    T(if (Tx.lamps[i] == 0) "–" else "${Tx.lamps[i]}", 15, FontWeight.Bold, modifier = Modifier.width(44.dp).clickable { edit = i }, align = androidx.compose.ui.text.style.TextAlign.Center)
                    OutlineBtn("+", Modifier.width(48.dp)) { Upg.lampStep(Tx.lamps[i], 1)?.let { Tx.setLamps(i, it) } ?: run { edit = i } }
                }
            }
            Hint(L.tr("Số bóng của từng đoạn (1–200). Chạm vào số để nhập. Hộp không báo số đang đặt thì hiện gạch: nhập số bóng thật của đoạn đó."), 12)
            OutlineBtn(L.tr("Nháy thử đèn nguyên bản của xe"), Modifier.fillMaxWidth()) { Tx.originalLights() }
            Hint(L.tr("Mã xe công tắc gạt nằm ở Cài đặt › Cài đặt nhà máy › Chọn loại xe."), 12)
        }
    }
}

/** 1.4.208: Cài đặt nhà máy của hộp ATW / RCH: chỉ có Chọn loại xe (mã xe công tắc gạt); các mục còn lại là của hộp Pocket Link nên ẩn. */
@Composable
fun TxFactoryPage() {
    BackRow(0, "Cài đặt")
    Card {
        TxHeadKind("Cài đặt nhà máy")
        Feature(androidx.compose.material.icons.Icons.Filled.DirectionsCar, "Chọn loại xe", "Mã xe công tắc gạt") { S.subPage.intValue = 11 }
    }
}

/** 1.4.208: Chọn loại xe của hộp ATW / RCH = mã xe công tắc gạt (trước nằm trong Cài đặt lắp đặt ở trang Chào mừng). */
@Composable
fun TxCarPage() {
    BackRow(8, "Cài đặt nhà máy")
    Card {
        TxHeadKind("Chọn loại xe")
        Hint(L.tr("Dành cho thợ lắp. Chọn sai mã xe thì hộp đọc sai tín hiệu xe."), 12)
        TxDial()
    }
}

/** Trang Dẫn đường / Khoảng cách khi đang nối hộp loại này. */
@Composable
fun TxNotYet() {
    Card {
        TxHead("Chưa dùng được với loại hộp này")
        Hint(L.tr("Trang này mới chạy với hộp Pocket Link. Với hộp đang nối, hãy dùng trang Đèn."), 13)
    }
}
