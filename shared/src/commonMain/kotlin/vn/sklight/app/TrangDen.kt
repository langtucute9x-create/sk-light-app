package vn.sklight.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ===================== TRANG ĐÈN =====================
@Composable
fun LedPage() { PlugCard(); SceneRow(); LedMain(); LedEffects(3) }

/** Khu vực + độ sáng + chọn màu. */
@Composable
fun LedMain() {
    Card {
        ZoneTabs(S.zone.intValue) { S.setZoneSel(it) }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.LightMode, null, tint = Txt, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            T("Độ sáng", 16, FontWeight.Bold, modifier = Modifier.weight(1f))
            T("${S.bri[S.zone.intValue]}%", 15, FontWeight.ExtraBold, Pink)
        }
        SkSlider(S.bri[S.zone.intValue] / 100f, { S.setBright((it * 100).roundToInt()) }, Pink, SoftTrack, Color.White,
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp), label = "${S.bri[S.zone.intValue]}%")
        Divider(16.dp, 14.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Palette, null, tint = Pink, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            T("Chọn màu", 17, FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.size(35.dp, 22.dp).clip(RoundedCornerShape(Theme.r(6))).background(rgbColor(S.col[S.czone.intValue])).border(1.dp, Bd, RoundedCornerShape(Theme.r(6))))
        }
        Spacer(Modifier.height(12.dp))
        ZoneTabs(S.czone.intValue) { S.setColorZone(it) }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            if (manDoc()) { Swatches(Modifier.weight(1f)); ColorWheel() } else { ColorWheel(); Swatches(Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(14.dp))
        val c = S.col[S.czone.intValue]
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Tune, null, tint = Grey, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            T("Màu hiện tại: RGB(${(c shr 16) and 255}, ${(c shr 8) and 255}, ${c and 255})", 12, color = Grey)
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().border(1.dp, Bd, RoundedCornerShape(Theme.r(8))).padding(horizontal = 12.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.GraphicEq, null, tint = Pink, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                T("Chọn chế độ màu vùng 2 huyền ảo", 13, FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            val opts = listOf("Màu tĩnh", "Màu tự động", "Màu nhấp nháy") + Auto.Z2_NAMES
            Grid(opts.indices.toList(), 3, 0.dp, 0.dp) { i, m ->
                val hw = i < 3
                val on = if (hw) (S.z2.intValue == i && Auto.z2.intValue == 0) else Auto.z2.intValue == i - 2
                Row(m.heightIn(min = 40.dp).clickable {
                    if (hw) {
                        Auto.clearZ2()
                        if (!S.setZ2(i)) { S.refreshBlocks(); Notice.show(L.tr("Chưa đọc được cài đặt từ hộp. Kiểm tra kết nối rồi thử lại.")) }
                    } else if (!S.connected.value) Notice.show(L.tr("Chưa kết nối hộp đèn."))
                    else Auto.startZ2(i - 2)
                }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(18.dp).border(2.dp, if (on) Pink else Grey, CircleShape), contentAlignment = Alignment.Center) {
                        if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(Pink))
                    }
                    Spacer(Modifier.width(6.dp))
                    T(opts[i], 11, if (on) FontWeight.Bold else FontWeight.Medium, if (on) Txt else Grey)
                }
            }
            // tốc độ riêng cho 3 kiểu khu vực 2 do app chạy (thở, chớp, cầu vồng); "Ngược màu khu 1" đứng yên nên không cần
            if (Auto.z2.intValue in 1..3) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    T("Tốc độ khu vực 2", 13, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    T("${S.z2Speed.intValue}", 13, FontWeight.ExtraBold, Pink)
                }
                SkSlider((S.z2Speed.intValue - 1) / 9f, { S.z2Speed.intValue = 1 + (it * 9).roundToInt(); S.saveSettings() }, Pink, tint(0.2f), Pink,
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp), 8.dp, 21.dp, 10, "${S.z2Speed.intValue}")
            }
            if (Auto.z2.intValue != 0) { Spacer(Modifier.height(4.dp)); Hint("Kiểu thêm do app điều khiển: được nhớ khi đổi chế độ, đổi màu; chạy khi app còn mở và đang kết nối.", 11) }
        }
    }
}

/** Các nhóm chế độ + thẻ Hiệu ứng. [cols] = số cột của lưới chế độ. */
@Composable
fun LedEffects(cols: Int, tune: Boolean = true) {       // tune = false: màn ngang, thẻ Tốc độ / Độ nhạy đã nằm cố định ở cột trái
    // Màn dọc: thẻ Tốc độ / Độ nhạy luôn nằm DƯỚI CÙNG trang Đèn như app gốc (chủ dự án yêu cầu 23/11; bỏ kiểu đi theo nhóm chế độ của 0.5.53).
    PinnedCard(cols)
    Effects.groups.forEachIndexed { i, g -> EffectGroupCard(g, cols, i == 0 && S.pins.isEmpty()) }
    MyModesCard(cols)
    if (tune) EffectTuneCard()
}

/** Tốc độ nháy & chạy + độ nhạy nhịp điệu. */
@Composable
fun EffectTuneCard() {
    Card {
        GroupTitle(Icons.Filled.Tune, "Hiệu ứng", 19)
        Spacer(Modifier.height(14.dp))
        ValueRow(Icons.Filled.Speed, Cyan, "Tốc độ nháy & chạy", S.speed.intValue, Color(0xFFD9FBF9), Cyan, Color(0xFF12C9C0))
        SliderRow("Chậm", "Nhanh") { m ->
            SkSlider((S.speed.intValue - 1) / 9f, { S.setSpeed(1 + (it * 9).roundToInt()) }, Cyan, Color(0xFFD9FBF9), Cyan, m, 8.dp, 21.dp, 10, "${S.speed.intValue}")
        }
        Divider(14.dp, 14.dp)
        ValueRow(Icons.Filled.GraphicEq, Pink, "Độ nhạy nhịp điệu", S.sens.intValue, tint(0.2f), tint(0.6f), AccentText)
        SliderRow("Thấp", "Cao") { m ->
            SkSlider(S.sens.intValue / 7f, { S.setSens((it * 7).roundToInt()) }, Pink, tint(0.2f), Pink, m, 8.dp, 21.dp, 8, "${S.sens.intValue}")
        }
    }
}

@Composable
fun ValueRow(icon: ImageVector, iconTint: Color, title: String, value: Int, boxBg: Color, boxBd: Color, numColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        T(title, 15, FontWeight.Bold, modifier = Modifier.weight(1f))
        Box(Modifier.size(36.dp, 27.dp).clip(RoundedCornerShape(Theme.r(6))).background(boxBg).border(1.dp, boxBd, RoundedCornerShape(Theme.r(6))), contentAlignment = Alignment.Center) {
            T("$value", 14, FontWeight.ExtraBold, numColor)
        }
    }
}

@Composable
fun SliderRow(left: String, right: String, slider: @Composable (Modifier) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp)) {
        T(left, 11, color = Grey, modifier = Modifier.widthIn(min = 40.dp).padding(end = 4.dp))
        slider(Modifier.weight(1f))
        T(right, 11, color = Grey, modifier = Modifier.widthIn(min = 40.dp).padding(start = 4.dp), align = TextAlign.End)
    }
}

/** Một ô chế độ. Chạm = chạy; chạm giữ = ghim lên đầu trang / bỏ ghim. */
@Composable
fun EffectTile(e: Effect, m: Modifier) {
    val on = S.mode.intValue == e.id
    val sh = RoundedCornerShape(Theme.r(8))
    Row(
        m.height(56.dp).tilt3d().glow(on, e.color, sh).clip(sh).background(if (on) mix(e.color, 0.5f) else ChipBg)
            .border(if (on) 2.dp else 1.dp, if (on) e.color else Bd, sh)
            .pointerInput(e.id) {
                detectTapGestures(
                    onLongPress = {
                        when (S.togglePin(e.id)) {
                            1 -> Notice.show(L.tr("Đã ghim lên đầu trang: ${e.name}"))
                            0 -> Notice.show(L.tr("Đã bỏ ghim: ${e.name}"))
                            else -> Notice.show(L.tr("Đã ghim đủ ${S.MAX_PINS} chế độ, bỏ bớt để ghim thêm."))
                        }
                    },
                    onTap = { S.pickEffect(e) }
                )
            }
            .padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(e.icon, null, tint = e.color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        // tên xuống dòng theo từ (tối đa 3 dòng trong ô cao 56), chỉ thu nhỏ khi thật sự không vừa; không ngắt giữa từ
        FitT(e.name, 12, if (on) FontWeight.ExtraBold else FontWeight.SemiBold, if (on) Txt else SubTxt, Modifier.weight(1f), TextAlign.Start, 3, true)
        if (S.pins.contains(e.id)) Icon(Icons.Filled.PushPin, null, tint = Grey, modifier = Modifier.align(Alignment.Top).padding(top = 6.dp, end = 2.dp).size(11.dp))
        Effects.numOf(e.id)?.let { T("$it", 10, FontWeight.Bold, Grey, Modifier.align(Alignment.Top).padding(start = 2.dp, top = 5.dp)) }
    }
}

/** Các chế độ đã ghim, nằm trên cùng phần chế độ. */
@Composable
fun PinnedCard(cols: Int) {
    val list = S.pins.mapNotNull { Effects.byId(it) }
    if (list.isEmpty()) return
    Card {
        GroupTitle(Icons.Filled.PushPin, "ĐÃ GHIM")
        Spacer(Modifier.height(14.dp))
        Grid(list, cols, 9.dp, 11.dp) { e, m -> EffectTile(e, m) }
    }
}

const val APP_RUN_NOTE = "Các chế độ do app điều khiển (từ Cầu vồng mượt đến Giáng sinh): chạy khi app còn mở và đang kết nối."

@Composable
fun EffectGroupCard(g: EffectGroup, cols: Int = 3, hint: Boolean = false) {
    Card {
        GroupTitle(g.icon, g.name)
        Spacer(Modifier.height(14.dp))
        Grid(g.items, cols, 9.dp, 11.dp) { e, m -> EffectTile(e, m) }
        if (hint) { Spacer(Modifier.height(8.dp)); Hint("Mẹo: chạm giữ một chế độ để ghim lên đầu trang.", 11) }
        if (g.items.any { it.id >= 100 }) { Spacer(Modifier.height(8.dp)); Hint(APP_RUN_NOTE, 11) }
        val cur = g.items.firstOrNull { it.id == S.mode.intValue && it.subs.isNotEmpty() }
        if (cur != null) {
            Spacer(Modifier.height(13.dp))
            Grid(cur.subs.indices.toList(), cols) { i, m ->
                val on = S.sub[cur.id] == i
                Box(
                    m.height(51.dp).glow(on, cur.color, RoundedCornerShape(Theme.r(8))).clip(RoundedCornerShape(Theme.r(8))).background(if (on) mix(cur.color, 0.2f) else ChipBg)
                        .border(if (on) 2.dp else 1.dp, if (on) cur.color else Bd, RoundedCornerShape(Theme.r(8))).clickable { S.pickSub(cur, i) }.padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) { FitT(cur.subs[i], 11, if (on) FontWeight.ExtraBold else FontWeight.SemiBold, if (on) Txt else SubTxt, lines = 3, wrapFirst = true) }
            }
        }
    }
}

/** Màn dọc: vòng màu nằm bên phải. Cầm điện thoại tay trái, vuốt trang ở nửa trái thì không chạm nhầm vào vòng làm đổi màu. */
@Composable
fun manDoc() = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.let { it.height >= it.width }

@Composable
fun ColorWheel() {
    val z = S.czone.intValue
    val hsv = rgbHsv(S.col[z])
    val hep = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width < with(androidx.compose.ui.platform.LocalDensity.current) { 350.dp.toPx() }
    Canvas(
        Modifier.size(if (hep) 132.dp else 168.dp)          // màn rất hẹp: vòng nhỏ lại để ô màu còn đủ to mà bấm
            .pointerInput(Unit) { detectTapGestures { o -> wheelPick(o, size.width.toFloat()) } }
            .pointerInput(Unit) { detectDragGestures { ch, _ -> wheelPick(ch.position, size.width.toFloat()) } }
    ) {
        val r = min(size.width, size.height) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val hues = (0..6).map { rgbColor(hsvRgb((it * 60f) % 360f, 1f, 1f)) }
        drawCircle(Brush.sweepGradient(hues, c), r, c)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), c, r * 0.72f), r, c)
        val a = hsv[0] * PI / 180.0
        val k = r * 0.93f * hsv[1]
        val p = Offset(c.x + (cos(a) * k).toFloat(), c.y + (sin(a) * k).toFloat())
        drawCircle(Color(0xFF5A5A5A), 10.dp.toPx(), p)
        drawCircle(Color.White, 8.dp.toPx(), p)
    }
}

private fun wheelPick(o: Offset, w: Float) {
    val r = w / 2f
    val dx = o.x - r
    val dy = o.y - r
    var h = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
    if (h < 0) h += 360f
    val s = (sqrt(dx * dx + dy * dy) / r).coerceIn(0f, 1f)
    S.setColor(hsvRgb(h, s, 1f))
}

private val PRESETS = listOf(0xFF2A48, 0xFF7A1A, 0xFFE114, 0x41E01F, 0x17F4EA, 0x4E78FF, 0xFFFFFF, 0x8A00FF)

@Composable
fun Swatches(modifier: Modifier = Modifier) {
    val cur = S.col[S.czone.intValue]
    val cells: List<Int> = PRESETS + S.customs + listOf(-1)      // -1 = ô thêm màu
    // 3 cột trải kín bề ngang, ô to tối đa 50dp nên 3 hàng cao bằng vòng màu (168dp); màn hẹp thì ô tự nhỏ lại
    Box(modifier) { Column(Modifier.widthIn(max = 230.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        cells.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                for (i in 0..2) Box(Modifier.weight(1f), contentAlignment = androidx.compose.ui.BiasAlignment(i - 1f, 0f)) {
                    val c = row.getOrNull(i) ?: return@Box
                    val co = Modifier.widthIn(max = 50.dp).fillMaxWidth().aspectRatio(1f)
                    if (c < 0) {
                        Box(co.clip(RoundedCornerShape(Theme.r(6))).background(CardBg).border(1.dp, Bd, RoundedCornerShape(Theme.r(6))).clickable { S.addCustom() }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Add, "Thêm màu tùy chỉnh", tint = Txt, modifier = Modifier.size(20.dp))
                        }
                    } else {
                        val on = c == cur
                        if (Fx) ColorOrb(rgbColor(c), on, Modifier.pointerInput(c) { detectTapGestures(onLongPress = { if (!PRESETS.contains(c)) S.removeCustom(c) }, onTap = { S.setColor(c) }) }, co) {
                            if (on) Icon(Icons.Filled.Check, null, tint = if (c == 0xFFFFFF || c == 0xFFE114) Color(0xFF172032) else Color.White, modifier = Modifier.size(20.dp))
                        } else Box(
                            co.clip(RoundedCornerShape(Theme.r(6))).background(rgbColor(c))
                                .border(if (on) 2.dp else 1.dp, if (on) Txt else Bd, RoundedCornerShape(Theme.r(6)))
                                .pointerInput(c) { detectTapGestures(onLongPress = { if (!PRESETS.contains(c)) S.removeCustom(c) }, onTap = { S.setColor(c) }) },
                            contentAlignment = Alignment.Center
                        ) { if (on) Icon(Icons.Filled.Check, null, tint = if (c == 0xFFFFFF) Txt else Color.White, modifier = Modifier.size(20.dp)) }
                    }
                }
            }
        }
    } }
}

// ===================== DẢI MÀU XEM TRƯỚC =====================
private val RAINBOW = listOf(Color(0xFFFE2B48), Color(0xFFFED119), Color(0xFF40E01E), Color(0xFF1AF4EA), Color(0xFF4E78FF), Color(0xFF8A01FF))
private val NAME_COLOR = listOf("đỏ" to 0xFE2B48, "vàng" to 0xFFE115, "xanh lá" to 0x40E01E, "xanh lam" to 0x1AF4EA, "xanh dương" to 0x4E78FF, "tím" to 0x8A01FF, "trắng" to 0xFFFFFF)
private val AMBER = Color(0xFFFF9600)
private val ALERT_RED = Color(0xFFFE2B48)
private val DARK = Color(0xFF2A2F3A)

/** Dải màu dưới menu: nửa trái = khu vực 1, nửa phải = khu vực 2; đổi theo màu, chế độ và cảnh báo đang chạy. */
@Composable
fun Strip(modifier: Modifier = Modifier) {
    val uni = S.czone.intValue == 0
    var l: Brush = SolidColor(rgbColor(if (uni) S.col[0] else S.col[1]))
    var r: Brush = SolidColor(rgbColor(if (uni) S.col[0] else S.col[2]))
    val k = S.alertKind.intValue
    val ph = S.alertPhase.value
    if (!S.on.value) { l = SolidColor(Color(0xFFD5D9E3)); r = l }
    else if (k != 0) {          // hai thanh = khu vực 1 và khu vực 2
        val c = SolidColor(if (ph) (if (k >= 8) rgbColor(Cong.mauBao(k)) else if (k == 3) ALERT_RED else AMBER) else DARK)
        if (Cong.denBao(1)) l = c
        if (Cong.denBao(2)) r = c
    } else if (S.mode.intValue != 0) {
        val e = Effects.byId(S.mode.intValue)
        val name = (if (e != null) e.subs.getOrNull(S.sub.getOrElse(e.id) { 0 }) ?: "" else "").lowercase()
        val hit = NAME_COLOR.firstOrNull { name.endsWith(it.first) }
        l = if (hit != null) SolidColor(rgbColor(hit.second)) else Brush.horizontalGradient(RAINBOW)
        if (S.z2.intValue == 1) r = Brush.horizontalGradient(RAINBOW)
    }
    Row(modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(l).border(1.dp, Bd, RoundedCornerShape(4.dp)))
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(r).border(1.dp, Bd, RoundedCornerShape(4.dp)))
    }
}

