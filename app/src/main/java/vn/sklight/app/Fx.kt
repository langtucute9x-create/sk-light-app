package vn.sklight.app

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ===================== GIAO DIỆN NỔI KHỐI (đợt 1) =====================
// Ý tưởng hình thức tham khảo kho Lucian UX/UI (MIT, github.com/Seokwoooo/lucian-uxui-prompt): mẫu 001, 013, 017, 020, 039.
// Viết lại hoàn toàn bằng Compose và bảng màu của app; không sao chép mã.

/** Hiệu ứng nổi khối đang bật. Tắt bằng công tắc "Giảm hiệu ứng" trong Cài đặt giao diện: mọi thứ vẽ phẳng như bản cũ. */
val Fx: Boolean get() = Theme.fx.value

fun lite(c: Color, k: Float) = lerp(c, Color.White, k)
fun dim(c: Color, k: Float) = lerp(c, Color.Black, k)
private val Shine = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0f)))

/** Nền một ô bấm: màu nhấn khi [on], màu ô khi không. Bật hiệu ứng thì có chuyển sắc, viền sáng phía trên và quầng màu khi đang chọn. */
fun Modifier.block(on: Boolean, shape: Shape, idle: Color = ChipBg, accent: Color = Pink): Modifier {
    val a = accent
    if (!Fx) return clip(shape).background(if (on) a else idle).border(1.dp, if (on) a else Bd, shape)
    val base = if (on) shadow(5.dp, shape, clip = false, ambientColor = a, spotColor = a) else this
    val fill = if (on) Brush.verticalGradient(listOf(lite(a, 0.30f), a, dim(a, 0.22f)))
    else Brush.verticalGradient(listOf(lite(idle, if (Theme.dark) 0.07f else 0.6f), dim(idle, if (Theme.dark) 0.12f else 0.03f)))
    return base.clip(shape).background(fill).border(1.dp, if (on) Shine else if (Theme.dark) GlassEdge else SolidColor(Bd), shape)
}
/** Viền "kính": sáng ở mép trên, mờ dần xuống dưới. */
private val GlassEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.07f)))

/** Quầng màu [c] quanh ô đang chọn (chỉ khi bật hiệu ứng). Đặt trước clip / background. */
fun Modifier.glow(on: Boolean, c: Color, shape: Shape): Modifier = if (on && Fx) shadow(5.dp, shape, clip = false, ambientColor = c, spotColor = c) else this

/** Rung rất nhẹ khi bấm các nút chính (máy không có bộ rung thì không có gì xảy ra; tắt cùng "Giảm hiệu ứng"). */
@Composable
fun rememberTick(): () -> Unit {
    val h = LocalHapticFeedback.current
    return { if (Fx) try { h.performHapticFeedback(HapticFeedbackType.TextHandleMove) } catch (e: Exception) {} }
}

/** Nền nút tròn (nguồn, micro): quả cầu màu nhấn khi [on]. */
fun Modifier.orb(on: Boolean): Modifier {
    val a = Pink
    val idle = CardBg
    if (!Fx) return clip(CircleShape).background(if (on) a else idle).border(1.dp, if (on) a else Bd, CircleShape)
    val dark = Theme.dark
    val glow = if (on) a else Color.Black
    return shadow(if (on) 7.dp else 3.dp, CircleShape, clip = false, ambientColor = glow, spotColor = glow)
        .clip(CircleShape)
        .drawBehind {
            if (on) drawCircle(Brush.radialGradient(listOf(lite(a, 0.45f), a, dim(a, 0.35f)), center = Offset(size.width * 0.34f, size.height * 0.26f), radius = size.width * 0.85f))
            else drawRect(Brush.verticalGradient(listOf(lite(idle, if (dark) 0.10f else 0f), dim(idle, if (dark) 0.10f else 0.05f))))
        }
        .border(1.dp, if (on) Shine else SolidColor(Bd), CircleShape)
}

/** Nút lún nhẹ khi bấm. */
@Composable
fun pressScale(src: InteractionSource, to: Float = 0.92f): Modifier {
    if (!Fx) return Modifier
    val p by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (p) to else 1f, spring(dampingRatio = 0.55f, stiffness = 700f), label = "press")
    return Modifier.graphicsLayer { scaleX = s; scaleY = s }
}

/** Màn ngang (màn hình xe): các dòng giải thích được ẩn cho đỡ rối, chạm nút "i" ở góc thẻ để hiện. */
val LocalCompact = compositionLocalOf { false }
/** Nút "i" ở góc thẻ chỉ còn ở trang Sơ đồ xe. */
object InfoBtn { var on by mutableStateOf(false) }
class HintBox { var count by mutableIntStateOf(0); var show by mutableStateOf(false) }
val LocalHintBox = compositionLocalOf<HintBox?> { null }

/** true khi các dòng giải thích của thẻ đang chứa nó bị ẩn. */
@Composable
fun hintsHidden(): Boolean { val b = LocalHintBox.current; return LocalCompact.current && InfoBtn.on && b != null && !b.show }

/** Một dòng giải thích (chữ xám). Ở màn ngang chỉ hiện sau khi chạm nút "i" của thẻ. */
@Composable
fun Hint(text: String, size: Int = 11, modifier: Modifier = Modifier) {
    val b = LocalHintBox.current
    if (b != null) DisposableEffect(b) { b.count++; onDispose { b.count-- } }
    if (!(LocalCompact.current && InfoBtn.on && b != null && !b.show)) T(text, size, color = Grey, modifier = modifier)
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val sh = RoundedCornerShape(Theme.r(10))
    val c = CardBg
    val m = if (Fx) {
        // thẻ kính nổi khối cho MỌI phong cách (1.4.111): bóng đổ sâu, mặt chuyển sắc chéo, mép trên sáng
        val dk = Theme.dark
        modifier.fillMaxWidth().shadow(if (dk) 12.dp else 9.dp, sh, ambientColor = if (dk) Color.Black else dim(Bd, 0.5f), spotColor = if (dk) Color.Black else dim(Bd, 0.5f))
            .background(Brush.linearGradient(if (dk) listOf(lite(c, 0.13f), c, dim(c, 0.18f)) else listOf(Color.White, c, dim(c, 0.045f))), sh)
            .border(1.dp, if (dk) GlassEdge else Brush.verticalGradient(listOf(Color.White, Bd)), sh)
    } else if (Fx) {
        val dark = Theme.dark
        modifier.fillMaxWidth().shadow(if (dark) 6.dp else 4.dp, sh)
            .background(Brush.verticalGradient(listOf(lite(c, if (dark) 0.05f else 0f), dim(c, if (dark) 0.10f else 0.015f))))
            .border(1.dp, Brush.verticalGradient(listOf(if (dark) lite(Bd, 0.18f) else Bd, Bd)), sh)
    } else modifier.fillMaxWidth().clip(sh).background(c).border(1.dp, Bd, sh)
    val box = remember { HintBox() }
    val compact = LocalCompact.current
    Box(m) {
        CompositionLocalProvider(LocalHintBox provides box) { Column(Modifier.fillMaxWidth().padding(15.dp), content = content) }
        if (compact && box.count > 0 && InfoBtn.on) Box(
            Modifier.align(Alignment.TopEnd).padding(1.dp).size(24.dp).clip(CircleShape).clickable { box.show = !box.show },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Outlined.Info, "Xem giải thích", tint = if (box.show) Pink else Grey, modifier = Modifier.size(16.dp)) }
    }
}

@Composable
fun Chip(text: String, sel: Boolean, modifier: Modifier = Modifier, h: Dp = 41.dp, size: Int = 13, onClick: () -> Unit) {
    val sh = RoundedCornerShape(Theme.r(8))
    Box(
        modifier.height(h).block(sel, sh).clickable(onClick = onClick).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) { FitT(text, size, if (sel) FontWeight.Bold else FontWeight.SemiBold, if (sel) Color.White else Txt) }
}

/** true nếu có dòng bị ngắt giữa một từ (ví dụ "Huyề" / "n ảo") vì từ đó dài hơn bề rộng ô. */
private fun brokenWord(r: androidx.compose.ui.text.TextLayoutResult, s: String): Boolean {
    for (i in 0 until r.lineCount - 1) {
        val e = r.getLineEnd(i)
        if (e in 1 until s.length && !s[e - 1].isWhitespace() && !s[e].isWhitespace()) return true
    }
    return false
}

/**
 * Chữ tự co cho vừa ô, không bao giờ ngắt giữa một từ.
 * [wrapFirst] = false (ô chọn): thử một dòng trước, thu nhỏ dần tới 82%; vẫn không vừa thì cho xuống tối đa [lines] dòng rồi thu nhỏ tiếp.
 * [wrapFirst] = true (ô chế độ): cho xuống dòng theo từ ngay ở cỡ chữ gốc, chỉ thu nhỏ khi quá [lines] dòng hoặc có từ dài hơn ô.
 * Nhỏ nhất 70% cỡ gốc; tới đó vẫn không vừa thì hiện dấu ba chấm.
 */
@Composable
fun FitT(
    text: String, size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Txt, modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Center, lines: Int = 2, wrapFirst: Boolean = false
) {
    val str = L.tr(text)
    val base = size * Theme.scaleF
    var k by remember(str, base) { mutableFloatStateOf(1f) }
    var wrap by remember(str, base) { mutableStateOf(wrapFirst && lines > 1) }
    var ok by remember(str, base) { mutableStateOf(false) }
    Text(
        str, modifier = modifier.drawWithContent { if (ok) drawContent() },
        fontSize = (base * k).sp, lineHeight = (base * k * 1.2f).sp, fontWeight = weight, color = color, fontFamily = Inter, letterSpacing = 0.sp, textAlign = align,
        maxLines = if (wrap) lines else 1, softWrap = wrap, overflow = TextOverflow.Ellipsis,
        onTextLayout = { r ->
            val bad = r.hasVisualOverflow || (wrap && brokenWord(r, str))
            if (!bad) ok = true
            else if (!wrap && k <= 0.83f && lines > 1) { wrap = true; k = 1f }
            else if (k > 0.71f) k -= 0.06f
            else ok = true
        }
    )
}

// ----- nút nguồn + thanh menu -----
@Composable
fun PowerBtn(size: Int = 46) {
    val on = S.on.value
    val src = remember { MutableInteractionSource() }
    val tick = rememberTick()
    Box(
        Modifier.size(size.dp).then(pressScale(src)).orb(on).clickable(src, LocalIndication.current) { tick(); if (Act.canControl() || !S.connected.value) S.setPower(!on) },
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Filled.PowerSettingsNew, if (on) "Tắt đèn" else "Bật đèn", tint = if (on) Color.White else Grey, modifier = Modifier.size((size / 2).dp)) }
}

/** Nút mở màn hình chờ bằng tay ở menu trái (màn ngang). Chạm vào màn hình chờ để quay lại. */
@Composable
fun IdleBtn(size: Int = 46) {
    val src = remember { MutableInteractionSource() }
    Box(
        Modifier.size(size.dp).then(pressScale(src)).orb(false).clickable(src, LocalIndication.current) { S.idleShow.value = true },
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Filled.Wallpaper, "Mở màn hình chờ", tint = SubTxt, modifier = Modifier.size((size * 0.48f).dp)) }
}

private fun trough(): Brush = if (Fx) Brush.verticalGradient(listOf(dim(CardBg, if (Theme.dark) 0.30f else 0.07f), CardBg)) else SolidColor(CardBg)

/** Viên màu nhấn nằm dưới mục đang chọn của thanh menu. */
private fun DrawScope.pill(a: Color, fx: Boolean, o: Offset, s: Size, r: Float) {
    val cr = CornerRadius(r, r)
    if (!fx) { drawRoundRect(a, o, s, cr); return }
    drawRoundRect(a.copy(alpha = 0.28f), Offset(o.x, o.y + 2.dp.toPx()), s, cr)
    drawRoundRect(Brush.verticalGradient(listOf(lite(a, 0.30f), a, dim(a, 0.22f)), startY = o.y, endY = o.y + s.height), o, s, cr)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0f)), startY = o.y, endY = o.y + s.height), o, s, cr, style = Stroke(1.dp.toPx()))
}

@Composable
private fun tabPos(sel: Int): Float {
    val spec: AnimationSpec<Float> = if (Fx) spring(dampingRatio = 0.62f, stiffness = 420f) else snap()
    val pos by animateFloatAsState(sel.toFloat(), spec, label = "tab")
    return pos
}

/** Menu dọc cho màn ngang. */
@Composable
fun TabsV(sel: Int, big: Boolean = false, onPick: (Int) -> Unit) {
    val fx = Fx
    val a = Pink
    val pos = tabPos(sel)
    val sh = RoundedCornerShape(Theme.r(10))
    val rad = Theme.r(8)
    val tick = rememberTick()
    val cw = if (big) 60.dp else 44.dp      // màn đủ cao: ô to hơn, có tên dưới biểu tượng
    val ch = if (big) 58.dp else 46.dp
    Column(
        Modifier.clip(sh).background(trough()).border(1.dp, Bd, sh).padding(4.dp).drawBehind {
            val h = ch.toPx()
            pill(a, fx, Offset(0f, pos * (h + 4.dp.toPx())), Size(size.width, h), rad.toPx())
        },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TAB_ITEMS.forEachIndexed { i, (label, icon) ->
            val on = sel == i
            Column(
                Modifier.size(cw, ch).clip(RoundedCornerShape(rad)).clickable { if (sel != i) tick(); onPick(i) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Icon(icon, label, tint = if (on) Color.White else SubTxt, modifier = Modifier.size(if (big) 24.dp else 22.dp))
                if (big) FitT(label, 10, if (on) FontWeight.Bold else FontWeight.Medium, if (on) Color.White else SubTxt, Modifier.padding(horizontal = 2.dp), lines = 1)
            }
        }
    }
}

@Composable
fun Tabs(sel: Int, modifier: Modifier = Modifier, height: Int = 40, labels: Boolean = false, onPick: (Int) -> Unit) {
    val fx = Fx
    val a = Pink
    val pos = tabPos(sel)
    val sh = RoundedCornerShape(Theme.r(10))
    val rad = Theme.r(8)
    val n = TAB_ITEMS.size
    val tick = rememberTick()
    Row(
        modifier.clip(sh).background(trough()).border(1.dp, Bd, sh).padding(if (height < 36) 3.dp else 4.dp).drawBehind {
            val gap = 4.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            pill(a, fx, Offset(pos * (w + gap), 0f), Size(w, size.height), rad.toPx())
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TAB_ITEMS.forEachIndexed { i, (label, icon) ->
            Row(
                Modifier.weight(1f).height(height.dp).clip(RoundedCornerShape(rad)).clickable { if (sel != i) tick(); onPick(i) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
            ) {
                Icon(icon, label, tint = if (sel == i) Color.White else SubTxt, modifier = Modifier.size(if (height < 36) 20.dp else 22.dp))
                if (labels) {
                    Spacer(Modifier.width(7.dp))
                    FitT(label, 13, if (sel == i) FontWeight.Bold else FontWeight.SemiBold, if (sel == i) Color.White else SubTxt, lines = 1)
                }
            }
        }
    }
}

// ----- thanh trượt -----
/** Thanh trượt vẽ tay. [frac] 0..1. [label] = chữ hiện trong bong bóng phía trên núm lúc đang kéo (chỉ khi bật hiệu ứng). */
@Composable
fun SkSlider(
    frac: Float, onFrac: (Float) -> Unit, color: Color, rest: Color, thumb: Color, modifier: Modifier = Modifier,
    trackH: Dp = 9.dp, thumbD: Dp = 25.dp, dots: Int = 0, label: String? = null
) {
    val cb by rememberUpdatedState(onFrac)
    val fx = Fx
    var drag by remember { mutableStateOf(false) }
    var lean by remember { mutableFloatStateOf(0f) }
    val tilt by animateFloatAsState(lean, spring(dampingRatio = 0.5f, stiffness = 300f), label = "tilt")
    val pop by animateFloatAsState(if (drag && fx && label != null) 1f else 0f, label = "pop")
    LaunchedEffect(lean) { if (lean != 0f) { delay(140); lean = 0f } }
    val tm = rememberTextMeasurer()
    val fam = Inter
    val ink = if (color.luminance() > 0.6f) Color(0xFF172032) else Color.White
    val lay = remember(label, fam, ink) {
        if (label == null) null else tm.measure(AnnotatedString(label), TextStyle(color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = fam))
    }
    Canvas(
        modifier.height(30.dp)
            .pointerInput(Unit) { detectTapGestures { o -> val r = thumbD.toPx() / 2f; cb(((o.x - r) / (size.width - 2f * r)).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                // chỉ bắt thao tác kéo NGANG: vuốt dọc ngang qua thanh trượt thì trang vẫn cuộn, không đổi nhầm giá trị
                detectHorizontalDragGestures(onDragStart = { drag = true }, onDragEnd = { drag = false; lean = 0f }, onDragCancel = { drag = false; lean = 0f }) { ch, dx ->
                    lean = (-dx * 1.5f).coerceIn(-16f, 16f)
                    val r = thumbD.toPx() / 2f
                    cb(((ch.position.x - r) / (size.width - 2f * r)).coerceIn(0f, 1f))
                }
            }
    ) {
        val r = thumbD.toPx() / 2f
        val w = size.width - 2f * r
        val cy = size.height / 2f
        val th = trackH.toPx()
        val f = frac.coerceIn(0f, 1f)
        val x = r + w * f
        val top = cy - th / 2f
        val cr = CornerRadius(th / 2f, th / 2f)
        if (true) {
            // áp dụng cho mọi phong cách, kể cả khi bật "Giảm hiệu ứng" (1.4.108)
            // kiểu "Kính neon" (chủ dự án chọn 27/11): rãnh tối, thanh chuyển sắc xanh ngọc sang màu nhấn có quầng sáng, không có núm
            val gh = th * 1.5f; val gt = cy - gh / 2f; val gr = CornerRadius(gh / 2f, gh / 2f)
            val x0 = r - gh / 2f; val full = w + gh
            drawRoundRect(if (Theme.dark) Color(0xFF060A1A) else dim(rest, 0.12f), Offset(x0, gt), Size(full, gh), gr)
            val fw = (gh + w * f)
            for ((g, al) in listOf(5.dp.toPx() to 0.12f, 3.dp.toPx() to 0.22f, 1.5.dp.toPx() to 0.35f))
                drawRoundRect(color.copy(alpha = al), Offset(x0 - g, gt - g), Size(fw + 2f * g, gh + 2f * g), CornerRadius(gh / 2f + g, gh / 2f + g))
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF22D3EE), color), startX = x0, endX = x0 + maxOf(fw, gh * 3f)), Offset(x0, gt), Size(fw, gh), gr)
            drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), startY = gt, endY = gt + gh * 0.6f), Offset(x0, gt), Size(fw, gh), gr)
        } else if (fx) {
            drawRoundRect(Brush.verticalGradient(listOf(dim(rest, 0.22f), rest), startY = top, endY = top + th), Offset(r, top), Size(w, th), cr)
            val g = 2.dp.toPx()
            drawRoundRect(color.copy(alpha = 0.28f), Offset(r, top - g), Size(w * f, th + 2f * g), CornerRadius(th / 2f + g, th / 2f + g))
            drawRoundRect(Brush.verticalGradient(listOf(lite(color, 0.35f), color), startY = top, endY = top + th), Offset(r, top), Size(w * f, th), cr)
        } else {
            drawRoundRect(rest, Offset(r, top), Size(w, th), cr)
            drawRoundRect(color, Offset(r, top), Size(w * f, th), cr)
        }
        if (dots > 1) for (i in 0 until dots) drawCircle(Color(0xBFFFFFFF), 2.dp.toPx(), Offset(r + w * i / (dots - 1), cy))
        if (true) {
        } else if (fx) {
            drawCircle(Color.Black.copy(alpha = 0.28f), r, Offset(x, cy + 2.5.dp.toPx()))
            drawCircle(Brush.radialGradient(listOf(lite(thumb, 0.6f), thumb, dim(thumb, 0.28f)), center = Offset(x - r * 0.3f, cy - r * 0.35f), radius = r * 1.5f), r, Offset(x, cy))
        } else {
            drawCircle(Color(0x40172032), r, Offset(x, cy + 1.5.dp.toPx()))
            drawCircle(thumb, r, Offset(x, cy))
        }
        if (pop > 0.01f && lay != null) {
            val bw = maxOf(lay.size.width + 14.dp.toPx(), 34.dp.toPx())
            val bh = 22.dp.toPx()
            val by = cy - r - 7.dp.toPx() - bh
            withTransform({ rotate(tilt, Offset(x, cy)); scale(pop, pop, Offset(x, by + bh)) }) {
                drawRoundRect(color, Offset(x - bw / 2f, by), Size(bw, bh), CornerRadius(7.dp.toPx(), 7.dp.toPx()))
                drawText(lay, topLeft = Offset(x - lay.size.width / 2f, by + (bh - lay.size.height) / 2f))
            }
        }
    }
}

/** Nút bấm một lần hoặc giữ để chạy nhanh. */
@Composable
fun RepeatBtn(icon: ImageVector, desc: String, modifier: Modifier = Modifier, onStep: () -> Unit) {
    val cb by rememberUpdatedState(onStep)
    val scope = rememberCoroutineScope()
    var down by remember { mutableStateOf(false) }
    val sh = RoundedCornerShape(Theme.r(8))
    val lift = if (Fx) Modifier.graphicsLayer { translationY = if (down) 2.dp.toPx() else 0f }.shadow(if (down) 0.dp else 3.dp, sh, clip = false) else Modifier
    Box(
        modifier.size(44.dp, 40.dp).then(lift).block(false, sh)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    down = true
                    cb()
                    val job = scope.launch { delay(400); while (true) { cb(); delay(60) } }
                    tryAwaitRelease()
                    job.cancel()
                    down = false
                })
            },
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = Txt, modifier = Modifier.size(18.dp)) }
}

/**
 * Công tắc dùng chung cho cả app: phím gạt 3D (kiểu 3, chủ dự án chọn 27/11). Nửa phải nổi lên và sáng màu nhấn khi bật,
 * nửa trái nổi lên màu xám khi tắt; nửa còn lại lõm xuống. "Giảm hiệu ứng" thì vẽ phẳng, không quầng sáng.
 */
@Composable
fun SkSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val fx = Fx
    val src = remember { MutableInteractionSource() }
    val t by animateFloatAsState(if (on) 1f else 0f, if (fx) spring(dampingRatio = 0.7f, stiffness = 600f) else snap(), label = "sw")
    val a = Pink
    val dark = Theme.dark
    val body = if (dark) Color(0xFF0C1330) else Color(0xFFD5DAE6)
    val pit = if (dark) Color(0xFF060A1A) else Color(0xFFBAC1D1)
    val key = if (dark) Color(0xFF39477A) else Color(0xFFFFFFFF)
    val tick = rememberTick()
    val sh = RoundedCornerShape(9.dp)
    Box(Modifier.size(60.dp, 34.dp).then(if (fx) Modifier.shadow(3.dp, sh, clip = false) else Modifier).clip(sh).clickable(src, null) { tick(); onChange(!on) }.drawBehind {
        val k = t.coerceIn(0f, 1f)
        val p = 3.dp.toPx()
        val hw = (size.width - 3f * p) / 2f
        val hh = size.height - 2f * p
        val cr = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        drawRoundRect(if (fx) Brush.verticalGradient(listOf(lite(body, 0.10f), body)) else SolidColor(body), cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx()))
        val lo = Offset(p, p); val ro = Offset(2f * p + hw, p); val hs = Size(hw, hh)
        // hai hốc lõm
        drawRoundRect(pit, lo, hs, cr); drawRoundRect(pit, ro, hs, cr)
        // nửa trái (tắt) nổi lên khi k -> 0
        if (k < 0.99f) {
            if (fx) drawRoundRect(Color.Black.copy(alpha = 0.35f * (1f - k)), Offset(lo.x, lo.y + 2.dp.toPx()), hs, cr)
            drawRoundRect(if (fx) Brush.verticalGradient(listOf(lite(key, 0.15f), dim(key, 0.30f)), startY = p, endY = p + hh) else SolidColor(key), lo, hs, cr, alpha = 1f - k)
        }
        // nửa phải (bật) nổi lên và sáng khi k -> 1
        if (k > 0.01f) {
            if (fx) for ((g, al) in listOf(4.dp.toPx() to 0.14f, 2.dp.toPx() to 0.28f)) drawRoundRect(a.copy(alpha = al * k), Offset(ro.x - g, ro.y - g), Size(hw + 2f * g, hh + 2f * g), CornerRadius(6.dp.toPx() + g, 6.dp.toPx() + g))
            drawRoundRect(if (fx) Brush.verticalGradient(listOf(lite(a, 0.35f), a, dim(a, 0.20f)), startY = p, endY = p + hh) else SolidColor(a), ro, hs, cr, alpha = k)
            if (fx) drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), startY = p, endY = p + hh * 0.5f), ro, hs, cr, alpha = k, style = Stroke(1.dp.toPx()))
        }
    })
}

/** Bóng màu nổi khối trong bảng chọn màu; bóng đang chọn to hơn, có vòng viền và quầng sáng theo màu của nó. */
@Composable
fun ColorOrb(col: Color, on: Boolean, gestures: Modifier, content: @Composable BoxScope.() -> Unit) {
    val sc by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "orb")
    val ring = Txt
    val gapC = CardBg
    Box(
        Modifier.size(39.dp).graphicsLayer { scaleX = sc; scaleY = sc }
            .shadow(if (on) 9.dp else 3.dp, CircleShape, clip = false, ambientColor = col, spotColor = col)
            .clip(CircleShape)
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(lite(col, 0.55f), col, dim(col, 0.32f)), center = Offset(size.width * 0.35f, size.height * 0.28f), radius = size.width * 0.85f))
                if (on) {
                    val rr = size.minDimension / 2f
                    drawCircle(ring, rr - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                    drawCircle(gapC, rr - 3.dp.toPx(), style = Stroke(2.dp.toPx()))
                }
            }
            .then(gestures),
        contentAlignment = Alignment.Center, content = content
    )
}

// ----- các nút chữ dùng chung -----
@Composable
fun OutlineBtn(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Box(
        modifier.height(44.dp).then(pressScale(src, 0.96f)).block(false, RoundedCornerShape(Theme.r(8)), CardBg).pressSweep(src).clickable(src, LocalIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { T(text, 12, FontWeight.SemiBold) }
}

@Composable
fun FillBtn(text: String, icon: ImageVector, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Row(
        modifier.height(43.dp).then(pressScale(src, 0.96f)).block(true, RoundedCornerShape(Theme.r(6)), accent = bg).pressSweep(src).clickable(src, LocalIndication.current, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        T(text, 13, FontWeight.Bold, Color.White)
    }
}

/** Nút mũi tên chọn hướng ánh sáng chạy. */
@Composable
fun DirBtn(icon: ImageVector, desc: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val sh = RoundedCornerShape(Theme.r(10))
    val m = if (on) modifier.height(44.dp).block(true, sh) else modifier.height(44.dp).clip(sh).background(tint(0.12f)).border(1.dp, tint(0.5f), sh)
    Box(m.clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, desc, tint = if (on) Color.White else Pink, modifier = Modifier.size(20.dp)) }
}
