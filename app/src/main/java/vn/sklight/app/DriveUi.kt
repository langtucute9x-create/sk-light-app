package vn.sklight.app

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import org.jetbrains.compose.resources.painterResource
import vn.sklight.app.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val DeepPink: Color get() = AccentText
private val RAINBOW_DOT = listOf(Color(0xFFFE2B48), Color(0xFFFED119), Color(0xFF40E01E), Color(0xFF1AF4EA), Color(0xFF4E78FF), Color(0xFF8A01FF))

private fun sceneBrush(sc: Scene): Brush = if (sc.rainbow) Brush.horizontalGradient(RAINBOW_DOT) else SolidColor(rgbColor(sc.c1))

// ===================== BỐI CẢNH YÊU THÍCH =====================
/** Hàng bối cảnh ở đầu trang Đèn: "Thêm" để lưu cài đặt đang dùng và xóa bớt; chạm để dùng; giữ lâu để đổi tên, cập nhật, xóa. */
@Composable
fun SceneRow() {
    var manage by remember { mutableStateOf(false) }
    var edit by remember { mutableIntStateOf(-1) }
    val all = Scenes.all()
    val scScroll = rememberScrollState()
    var scW by remember { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().onSizeChanged { scW = it.width }.horizontalScroll(scScroll).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(CardBg).border(1.dp, Pink, RoundedCornerShape(22.dp))
                .clickable { manage = true }.padding(start = 10.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Add, "Thêm hoặc xóa bối cảnh yêu thích", tint = DeepPink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            T("Thêm", 13, FontWeight.Bold, DeepPink)
        }
        all.forEachIndexed { i, sc ->
            val on = S.sceneSel.intValue == i
            val tap by rememberUpdatedState({ Scenes.apply(i) })
            val hold by rememberUpdatedState({ edit = i })
            Row(
                Modifier.height(44.dp).arc3d(scScroll) { scW }.tilt3d().clip(RoundedCornerShape(22.dp)).background(if (on) tint(0.12f) else ChipBg)
                    .border(1.dp, if (on) Pink else Bd, RoundedCornerShape(22.dp))
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { hold() }, onTap = { tap() }) }
                    .padding(start = 10.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(sceneBrush(sc)).border(1.dp, Color(0x26172032), CircleShape))
                Spacer(Modifier.width(8.dp))
                T(sc.name, 13, if (on) FontWeight.ExtraBold else FontWeight.SemiBold)
            }
        }
    }
    if (manage) {
        var name by remember { mutableStateOf("") }
        val full = all.size >= Scenes.MAX
        androidx.compose.ui.window.Dialog(onDismissRequest = { manage = false }) {
            val sh = RoundedCornerShape(26.dp)
            Column(Modifier.fillMaxWidth().clip(sh).background(CardBg).border(1.dp, Bd, sh).padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("Bối cảnh yêu thích", 19, FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Box(Modifier.size(40.dp).clip(CircleShape).background(ChipBg).clickable { manage = false }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, "Đóng", tint = SubTxt, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(ChipBg).border(1.dp, Bd, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.text.BasicTextField(
                        name, { name = it.take(18) }, singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Txt, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Pink),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (name.isEmpty()) T("Tên bối cảnh, ví dụ: Đi làm", 14, color = Grey); inner() } }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(18.dp)).background(if (full) Grey else Pink).clickable { if (!full && Scenes.saveCurrent(name)) name = "" },
                    contentAlignment = Alignment.Center
                ) { T(if (full) "Đã đủ ${Scenes.MAX} bối cảnh, xóa bớt để thêm" else "Lưu cài đặt đang dùng", 14, FontWeight.Bold, Color.White) }
                Spacer(Modifier.height(18.dp))
                T("Đang có", 12, FontWeight.Bold, SubTxt)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (all.isEmpty()) T("Chưa có bối cảnh nào.", 13, color = Grey)
                    all.forEachIndexed { i, sc ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(ChipBg).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(22.dp).clip(CircleShape).background(sceneBrush(sc)).border(1.dp, Color(0x26FFFFFF), CircleShape))
                            Spacer(Modifier.width(12.dp))
                            T(sc.name, 15, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Box(Modifier.size(40.dp).clip(CircleShape).clickable { Scenes.delete(i) }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Close, "Xóa bối cảnh ${sc.name}", tint = Grey, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(16.dp)).clickable { Scenes.restore() }, contentAlignment = Alignment.Center) {
                    T("Khôi phục 5 bối cảnh có sẵn", 13, FontWeight.Bold, Pink)
                }
            }
        }
    }
    val cur = all.getOrNull(edit)
    if (cur != null) {
        var name by remember(edit) { mutableStateOf(cur.name) }
        AlertDialog(
            onDismissRequest = { edit = -1 },
            confirmButton = { TextButton(onClick = { Scenes.rename(edit, name); edit = -1 }) { T("Lưu tên", 14, FontWeight.Bold, Pink) } },
            dismissButton = { TextButton(onClick = { edit = -1 }) { T("Đóng", 14, FontWeight.Bold) } },
            title = { T("Bối cảnh: ${cur.name}", 17, FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it.take(18) }, singleLine = true)
                    OutlineBtn("Cập nhật theo cài đặt đang dùng", Modifier.fillMaxWidth()) { Scenes.update(edit); edit = -1 }
                    OutlineBtn("Xóa bối cảnh này", Modifier.fillMaxWidth()) { Scenes.delete(edit); edit = -1 }
                }
            }
        )
    }
}

// ===================== THẺ "KHI LÁI XE" TRONG CÀI ĐẶT =====================
// 4 kiểu đầu giữ nguyên thứ tự cũ (số thứ tự đã lưu trong máy người dùng)
val IDLE_STYLES = listOf("Đồng hồ + tốc độ", "Chỉ đồng hồ", "Tốc độ lớn", "Ảnh của tôi", "Đồng hồ kim", "Vòng tốc độ", "Dẫn đường", "Nhạc đang phát", "Tối giản", "Đồng hồ 2,5D", "Số lật", "Mô phỏng xe 3D")
/** Kiểu đồng hồ số trên màn hình chờ (áp dụng cho các bố cục có đồng hồ số). */
val IDLE_CLOCKS = listOf("Số đậm", "Số mảnh", "Neon", "Số viền", "Số lật", "Kim")
/** Hình nền màn hình chờ. Bố cục "Tối giản" luôn nền đen. */
val IDLE_BGS = listOf("Theo màu đèn", "Đen", "Đêm sao", "Hoàng hôn", "Lưới neon", "Cực quang", "Ảnh của tôi")
/** Các bố cục hiện trong danh sách chọn (bỏ số 3 "Ảnh của tôi" cũ: ảnh giờ là một hình nền, dùng được với mọi bố cục). */
val IDLE_LAYOUTS = IDLE_STYLES.indices.filter { it != 3 }
fun photoFile(ctx: Context) = File(ctx.filesDir, "idle.jpg")

/** Máy có cho SK Light tự chạy ở lần khởi động gần nhất không; không cho thì chỉ cách bật. */
@Composable
fun TuChayDong(ctx: Context) {
    if (S.isCar.value && SA.autoBoot.value) KhoiDong.ketQua(ctx)?.let { (cua, giay) ->
        if (cua.isNotEmpty()) T(L.tr("Lần khởi động gần nhất: đã tự chạy") + " · " + giay + " s · " + L.tr(cua), 12, color = Grey)
        else {
            T("Lần khởi động gần nhất: máy KHÔNG cho SK Light tự chạy.", 13, FontWeight.Bold, color = Pink)
            T("Bấm nút dưới, tìm mục Tự khởi động (Autostart) và bật cho SK Light, chọn Pin là Không hạn chế. Bật thêm quyền đọc thông báo trong trang Dẫn đường để máy tự gọi app dậy.", 12)
            Spacer(Modifier.height(8.dp))
            OutlineBtn("Mở cài đặt máy cho SK Light", Modifier.fillMaxWidth()) { try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Notice.show(ctx, L.tr("Máy này không mở được trang cài đặt app.")) } }
        }
    }
}

@Composable
fun DriveCard() {
    val ctx = LocalContext.current
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.DirectionsCar, null, tint = Pink, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            T("Khi lái xe", 16, FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        SwitchRow("Tự kết nối khi khởi động máy", "", SA.autoBoot.value) {
            SA.autoBoot.value = it; S.saveSettings(); SA.syncService(ctx)
        }
        TuChayDong(ctx)
        Divider()
        SwitchRow("Tự mở app khi khởi động xe", "Mở giao diện khi máy khởi động, hoặc khi nối lại hộp đèn sau lúc xe tắt máy", SA.autoOpen.value) {
            SA.autoOpen.value = it; S.saveSettings()
            if (it && !(try { Settings.canDrawOverlays(ctx) } catch (e: Exception) { false })) {
                Notice.show(ctx, L.tr("Cần bật quyền Hiện trên ứng dụng khác cho SK Light thì app mới tự mở được."))
                try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
            }
        }
        if (SA.autoOpen.value && !(try { Settings.canDrawOverlays(ctx) } catch (e: Exception) { false })) T("Chưa có quyền Hiện trên ứng dụng khác: app chưa tự mở được.", 11, color = Pink)
        Divider()
        SwitchRow("Tự dịu đèn ban đêm", "", S.nightOn.value) {
            S.nightOn.value = it; S.saveSettings(); Night.tick()
        }
        if (S.nightOn.value) {
            S.placeVer.intValue                       // đọc để vẽ lại khi có vị trí
            listOf("Theo giờ mặt trời lặn và mọc (tự tính theo vị trí)", "Theo giờ tự đặt").forEachIndexed { i, label ->
                val on = S.nightMode.intValue == i
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { S.nightMode.intValue = i; S.saveSettings(); Night.tick() }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(18.dp).border(2.dp, if (on) Pink else Grey, CircleShape), contentAlignment = Alignment.Center) {
                        if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(Pink))
                    }
                    Spacer(Modifier.width(10.dp))
                    T(label, 13, if (on) FontWeight.Bold else FontWeight.Medium)
                }
            }
            if (S.nightMode.intValue == 1) {
                fun ask(cur: Int, set: (Int) -> Unit) = TimePickerDialog(ctx, { _, h, m -> set(h * 60 + m); S.saveSettings(); Night.tick() }, cur / 60, cur % 60, true).show()
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                    OutlineBtn("Từ ${Night.hm(S.nightFrom.intValue)}", Modifier.weight(1f)) { ask(S.nightFrom.intValue) { S.nightFrom.intValue = it } }
                    OutlineBtn("Đến ${Night.hm(S.nightTo.intValue)}", Modifier.weight(1f)) { ask(S.nightTo.intValue) { S.nightTo.intValue = it } }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                T("Độ sáng ban đêm", 14, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Box(Modifier.height(27.dp).widthIn(min = 52.dp).clip(RoundedCornerShape(Theme.r(6))).background(tint(0.2f)).border(1.dp, tint(0.6f), RoundedCornerShape(Theme.r(6))).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    T("${S.nightBri.intValue}%", 14, FontWeight.ExtraBold, DeepPink)
                }
            }
            SkSlider((S.nightBri.intValue - 5) / 95f, { Night.setLevel(5 + (it * 19).roundToInt() * 5) }, Pink, tint(0.2f), Pink,
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp), 8.dp, 21.dp)
            val w = Night.window()
            val noPlace = S.nightMode.intValue == 0 && Night.sunToday() == null
            T(
                (if (noPlace) "Chưa có vị trí của máy, tạm dùng giờ tự đặt: " else "Hôm nay dịu đèn ") + "từ ${Night.hm(w.first)} đến ${Night.hm(w.second)}. Mức sáng ban đêm đặt riêng ở thanh bên dưới, không đổi theo thanh độ sáng ở trang Đèn.",
                11, color = Grey, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
            )
        }
        Divider()
        // 18/12/2026 (chủ dự án): chạm dòng này mở trang Cài đặt màn hình chờ (chỉ khi đang bật), công tắc vẫn bật tắt tại chỗ
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 52.dp)) {
            Row(Modifier.weight(1f).clickable(enabled = S.idleOn.value) { S.subPage.intValue = 25 }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Màn hình chờ khi xe chạy", 15, FontWeight.Bold)
                    if (S.idleOn.value) T("Chạm để chọn bố cục, hình nền, thời gian chờ", 12, color = Grey)
                }
                if (S.idleOn.value) Icon(Icons.Filled.ChevronRight, null, tint = Grey, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            SkSwitch(S.idleOn.value) { S.idleOn.value = it; S.saveSettings() }
        }
        Divider()
        SwitchRow("Nút nổi trên màn hình", "", SA.floatOn.value) {
            SA.floatOn.value = it; S.saveSettings(); SA.syncService(ctx)
            if (it && !Settings.canDrawOverlays(ctx)) {
                Notice.show(ctx, L.tr("Bật quyền \"Hiển thị trên ứng dụng khác\" cho SK Light rồi quay lại."), true)
                try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {}
            }
        }
    }
}

// ===================== MÀN HÌNH CHỜ KHI LÁI =====================
private val DimTxt = Color(0xFFB9C0CE)
private val DAYS = listOf("Chủ nhật", "Thứ hai", "Thứ ba", "Thứ tư", "Thứ năm", "Thứ sáu", "Thứ bảy")

private fun loadPhoto(ctx: Context): Bitmap? = try {
    val f = photoFile(ctx)
    if (!f.exists()) null else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var k = 1
        while (maxOf(o.outWidth, o.outHeight) / k > 2048) k *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = k })
    }
} catch (e: Throwable) { null }

private val LimitRed = Color(0xFFE5202E)

@Composable
private fun Big(text: String, size: Float, color: Color = Color.White) {
    Text(text, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.ExtraBold, color = color, fontFamily = Inter, maxLines = 1)
}

private fun dirIcon(d: String): ImageVector = when (d) {
    "L" -> Icons.Filled.TurnLeft; "R" -> Icons.Filled.TurnRight; "U" -> Icons.Filled.UTurnLeft; "O" -> Icons.Filled.RoundaboutRight; "A" -> Icons.Filled.Flag; else -> Icons.Filled.Straight
}
private fun dirText(d: String) = when (d) { "L" -> "Rẽ trái"; "R" -> "Rẽ phải"; "U" -> "Quay đầu"; "O" -> "Vòng xuyến"; "A" -> "Đến nơi"; "S" -> "Đi thẳng"; else -> "" }

/** Biển giới hạn tốc độ: vòng tròn viền đỏ. */
@Composable
private fun LimitSign(limit: Int, d: Dp) {
    Box(Modifier.size(d).clip(CircleShape).background(Color.White).border(d / 9, LimitRed, CircleShape), contentAlignment = Alignment.Center) {
        Text("$limit", fontSize = (d.value * 0.4f).sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF14161C), fontFamily = Inter, maxLines = 1)
    }
}

/** Thẻ chỉ đường trên màn hình chờ, hiện khi app bản đồ đang dẫn đường. [hero] = bản lớn của kiểu "Dẫn đường". */
@Composable
private fun NavCard(hero: Boolean, wide: Boolean) {
    val d = S.navDist.intValue
    val dist = if (d < 0) "—" else if (d >= 1000) "${d / 100 / 10.0} km" else "$d m"
    val box = if (hero) (if (wide) 120.dp else 100.dp) else 60.dp
    val turn = L.tr(dirText(S.navDir.value))
    val line = listOf(turn, S.navStreet.value).filter { it.isNotEmpty() }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x1FFFFFFF)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp)).padding(if (hero) 18.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TurnIcon(S.navDir.value, box)
        Spacer(Modifier.width(if (hero) 18.dp else 14.dp))
        Column(Modifier.weight(1f)) {
            val fs = if (hero) (if (wide) 64 else 50) else 30
            Text(dist, fontSize = fs.sp, lineHeight = fs.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, fontFamily = Inter, maxLines = 1)
            if (line.isNotEmpty()) Text(line, fontSize = (if (hero) 22 else 16).sp, fontWeight = FontWeight.SemiBold, color = Color.White, fontFamily = Inter, maxLines = if (hero) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (hero && S.navApp.value.isNotEmpty()) Text(S.navApp.value, fontSize = 13.sp, color = DimTxt, fontFamily = Inter, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (S.speedLimit.intValue > 0) { Spacer(Modifier.width(10.dp)); SpeedSign(S.speedLimit.intValue, if (hero) 76.dp else 52.dp, Upg.quaGioiHan(Limit.source, S.speedLimit.intValue, S.carSpeed())) }
        else if (S.limitNoData.value) { Spacer(Modifier.width(10.dp)); NoLimitTag(hero) }
    }
}

/** Đồng hồ giờ theo kiểu người dùng chọn (S.idleClock). [size] = cỡ chữ gốc của bố cục; đồng hồ kim không lớn hơn [maxD]. */
@Composable
private fun IdleClock(time: String, cal: Calendar, size: Float, accent: Color, maxD: Dp, color: Color = Color.White) {
    when (S.idleClock.intValue) {
        1 -> Text(time, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.Light, letterSpacing = (size * 0.04f).sp, color = color, fontFamily = FontFamily.SansSerif, maxLines = 1)
        2 -> Box(contentAlignment = Alignment.Center) {
            // neon: lớp dưới là quầng màu nhấn, lớp trên là chữ trắng có viền sáng
            val glow = TextStyle(shadow = Shadow(accent, Offset.Zero, size * 1.1f))
            Text(time, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.Bold, color = accent, fontFamily = Inter, maxLines = 1, style = glow)
            Text(time, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.Bold, color = Color.White, fontFamily = Inter, maxLines = 1, style = TextStyle(shadow = Shadow(accent, Offset.Zero, size * 0.35f)))
        }
        3 -> Text(time, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.ExtraBold, color = color, fontFamily = Inter, maxLines = 1, style = TextStyle(drawStyle = Stroke(width = size * 0.06f, join = StrokeJoin.Round)))
        4 -> FlipClock(time, (size * 0.95f).dp, accent)
        5 -> AnalogClock(cal, minOf((size * 1.9f).dp, maxD), accent)
        else -> Big(time, size, color)
    }
}

/** Hình nền vẽ sẵn của màn hình chờ (2 Đêm sao, 3 Hoàng hôn, 4 Lưới neon, 5 Cực quang). */
@Composable
private fun IdleBackdrop(kind: Int) {
    val stars = remember { val r = java.util.Random(27); List(110) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) } }
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        when (kind) {
            2 -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1030), Color(0xFF060818), Color(0xFF02030A))))
                for ((x, y, k) in stars) drawCircle(Color.White.copy(alpha = 0.25f + 0.65f * k), (0.6f + 1.6f * k) * density, Offset(x * w, y * h * 0.85f))
                drawCircle(Brush.radialGradient(listOf(Color(0x554E78FF), Color.Transparent), Offset(w * 0.8f, h * 0.15f), h * 0.6f), h * 0.6f, Offset(w * 0.8f, h * 0.15f))
            }
            3 -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF1B0B3A), Color(0xFF6B1E5E), Color(0xFFC2415A), Color(0xFFF08A3C))))
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE08A), Color(0x00FFE08A)), Offset(w * 0.5f, h * 0.95f), h * 0.5f), h * 0.5f, Offset(w * 0.5f, h * 0.95f))
                drawRect(Color(0x66000000))
            }
            4 -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF07061A), Color(0xFF1A0B3A), Color(0xFF07061A))))
                val hz = h * 0.58f                                   // đường chân trời
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x66FF2D8F), Color.Transparent), hz - h * 0.12f, hz + h * 0.06f), Offset(0f, hz - h * 0.12f), Size(w, h * 0.18f))
                val line = Color(0xFF22D3EE)
                for (i in 0..9) { val t = i / 9f; val y = hz + (h - hz) * t * t; drawLine(line.copy(alpha = 0.15f + 0.5f * t), Offset(0f, y), Offset(w, y), (1f + t) * density) }
                for (i in -12..12) drawLine(Color(0xFFFF2D8F).copy(alpha = 0.45f), Offset(w / 2f + i * w * 0.02f, hz), Offset(w / 2f + i * w * 0.16f, h), 1.2f * density)
            }
            5 -> {
                drawRect(Color(0xFF040A14))
                fun blob(c: Long, x: Float, y: Float, r: Float) { val o = Offset(w * x, h * y); drawCircle(Brush.radialGradient(listOf(Color(c), Color.Transparent), o, h * r), h * r, o) }
                blob(0x7734D399, 0.2f, 0.25f, 0.8f); blob(0x6622D3EE, 0.6f, 0.1f, 0.7f); blob(0x667C3AED, 0.9f, 0.5f, 0.8f)
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC040A14)), h * 0.45f, h))
            }
        }
    }
}

/** Đồng hồ kim. */
@Composable
private fun AnalogClock(cal: Calendar, d: Dp, accent: Color) {
    val hh = cal.get(Calendar.HOUR); val mm = cal.get(Calendar.MINUTE); val ss = cal.get(Calendar.SECOND)
    Canvas(Modifier.size(d)) {
        val c = center
        val r = size.minDimension / 2f
        fun pt(deg: Double, k: Float): Offset { val a = Math.toRadians(deg - 90.0); return Offset(c.x + (cos(a) * r * k).toFloat(), c.y + (sin(a) * r * k).toFloat()) }
        drawCircle(Color(0x14FFFFFF), r, c)
        drawCircle(Color(0x59FFFFFF), r * 0.99f, c, style = Stroke(r * 0.02f))
        for (i in 0 until 60) {
            val five = i % 5 == 0
            drawLine(if (five) Color.White else Color(0x80FFFFFF), pt(i * 6.0, if (five) 0.84f else 0.9f), pt(i * 6.0, 0.94f), strokeWidth = r * (if (five) 0.024f else 0.01f), cap = StrokeCap.Round)
        }
        drawLine(Color.White, c, pt((hh + mm / 60.0) * 30.0, 0.5f), strokeWidth = r * 0.05f, cap = StrokeCap.Round)
        drawLine(Color.White, c, pt((mm + ss / 60.0) * 6.0, 0.74f), strokeWidth = r * 0.032f, cap = StrokeCap.Round)
        drawLine(accent, pt(ss * 6.0 + 180.0, 0.12f), pt(ss * 6.0, 0.82f), strokeWidth = r * 0.013f, cap = StrokeCap.Round)
        drawCircle(accent, r * 0.045f, c)
    }
}

/** Vòng tốc độ 0..160 km/h, có vạch đỏ ở mức giới hạn nếu biết. */
@Composable
private fun SpeedGauge(spd: Int, limit: Int, d: Dp, cA: Color, cB: Color) {
    val over = Upg.quaGioiHan(Limit.source, limit, spd)
    Box(Modifier.size(d), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = size.minDimension * 0.07f
            val tl = Offset(sw, sw)
            val sz = Size(size.width - sw * 2, size.height - sw * 2)
            drawArc(Color(0x26FFFFFF), 150f, 240f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            val f = (spd / 160f).coerceIn(0f, 1f)
            if (f > 0.005f) drawArc(if (over) SolidColor(LimitRed) else Brush.horizontalGradient(listOf(cA, cB)), 150f, 240f * f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            if (limit in 1..160) {
                val a = Math.toRadians(150.0 + 240.0 * limit / 160.0)
                val r = size.minDimension / 2f
                val c = center
                drawLine(LimitRed, Offset(c.x + (cos(a) * (r - sw * 2.2f)).toFloat(), c.y + (sin(a) * (r - sw * 2.2f)).toFloat()), Offset(c.x + (cos(a) * (r - sw * 0.3f)).toFloat(), c.y + (sin(a) * (r - sw * 0.3f)).toFloat()), strokeWidth = sw * 0.35f, cap = StrokeCap.Round)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Big("$spd", d.value * 0.34f, if (over) LimitRed else Color.White)
            T("km/h", 18, FontWeight.SemiBold, DimTxt)
        }
    }
}

@Composable
fun IdleScreen(wide: Boolean, preview: Boolean = false) {
    val ctx = LocalContext.current
    val cfg = LocalConfiguration.current
    val view = LocalView.current
    if (!preview) DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        var n = 0
        while (true) { now = System.currentTimeMillis(); if (n % 3 == 0) Media.refresh(ctx); n++; delay(1000) }
    }
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val time = "%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    val date = L.tr(DAYS[cal.get(Calendar.DAY_OF_WEEK) - 1]) + ", %02d/%02d".format(cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1)
    val style = S.idleStyle.intValue
    val plain = style == 8                               // tối giản: nền đen, không nút, không hàng bối cảnh
    val bg = if (plain) 1 else S.idleBg.intValue
    val photo = remember(S.idlePhotoVer.intValue, bg) { if (bg == 6) loadPhoto(ctx) else null }
    val uni = S.czone.intValue == 0
    val fx = S.mode.intValue != 0                       // đang chạy hiệu ứng nhiều màu: dùng hai màu nhấn cố định
    val cL = if (!S.on.value) Color(0xFF3A4050) else if (fx) Color(0xFFFE2B48) else rgbColor(if (uni) S.col[0] else S.col[1])
    val cR = if (!S.on.value) Color(0xFF3A4050) else if (fx) Color(0xFF4E78FF) else rgbColor(if (uni) S.col[0] else S.col[2])
    val exit = { if (!preview) { S.idleShow.value = false; S.lastTouch = System.currentTimeMillis() } }
    val nextStyle = { var n = (style + 1) % IDLE_STYLES.size; if (n == 3) n = 4; S.idleStyle.intValue = n; S.saveSettings(); S.lastTouch = System.currentTimeMillis() }
    val nav = S.navOn.value
    val spd = S.carSpeed()
    val limit = S.speedLimit.intValue
    val spdColor = if (Upg.quaGioiHan(Limit.source, limit, spd)) LimitRed else Color.White
    Box(Modifier.fillMaxSize().background(if (bg == 1) Color.Black else Color(0xFF0D0F15)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = exit)) {
        if (photo != null) {
            Image(photo.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color(0x73000000)))
        } else if (bg in 2..5) IdleBackdrop(bg)
        else if (bg != 1) Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.8f
            val a = Offset(0f, size.height * 0.6f)
            val b = Offset(size.width, size.height * 0.6f)
            drawCircle(Brush.radialGradient(listOf(cL.copy(alpha = 0.55f), Color.Transparent), a, r), r, a)
            drawCircle(Brush.radialGradient(listOf(cR.copy(alpha = 0.55f), Color.Transparent), b, r), r, b)
        }
        Column((if (preview) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding()).padding(horizontal = if (wide) 40.dp else 20.dp, vertical = 22.dp)) {
            if (!plain) Row(verticalAlignment = Alignment.CenterVertically) {
                T(date, if (wide) 16 else 13, FontWeight.SemiBold, DimTxt, Modifier.weight(1f))
                // đổi kiểu màn hình chờ ngay tại đây: mỗi lần chạm sang kiểu kế tiếp
                Row(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(22.dp))
                        .clickable(enabled = !preview, onClick = nextStyle).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Autorenew, "Đổi kiểu màn hình chờ", tint = Color.White, modifier = Modifier.size(20.dp))
                    if (wide) { Spacer(Modifier.width(8.dp)); T(IDLE_STYLES[style.coerceIn(0, IDLE_STYLES.size - 1)], 14, FontWeight.Bold, Color.White) }
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, Color(0x59FFFFFF), RoundedCornerShape(22.dp)).clickable(onClick = exit).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) { T(if (wide) "Về trang điều khiển" else "Điều khiển", 14, FontWeight.Bold, Color.White) }
            }
            val big = if (wide) cfg.screenHeightDp * 0.27f else cfg.screenWidthDp * 0.26f
            val round = (if (wide) cfg.screenHeightDp * 0.5f else cfg.screenWidthDp * 0.68f).dp       // cỡ đồng hồ kim / vòng tốc độ
            val accent = if (S.on.value) cL else Pink
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    style == 1 || style == 3 -> IdleClock(time, cal, Upg.clockFit(big * 1.2f, cfg.screenWidthDp, androidx.compose.ui.platform.LocalDensity.current.fontScale), accent, round)
                    style == 2 -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Big("$spd", big * 1.2f, spdColor); T("km/h", 20, FontWeight.SemiBold, DimTxt) }
                    style == 4 -> if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        AnalogClock(cal, round, accent)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { Big("$spd", big * 0.72f, spdColor); T("km/h", 20, FontWeight.SemiBold, DimTxt) }
                    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AnalogClock(cal, round, accent); Spacer(Modifier.height(14.dp)); Big("$spd", big * 0.5f, spdColor); T("km/h", 16, FontWeight.SemiBold, DimTxt)
                    }
                    style == 5 -> {
                        val a = if (S.on.value) cL else Color.White
                        val b = if (S.on.value) cR else Color.White
                        if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { SpeedGauge(spd, limit, round, a, b); IdleClock(time, cal, big * 0.8f, accent, round * 0.8f) }
                        else Column(horizontalAlignment = Alignment.CenterHorizontally) { SpeedGauge(spd, limit, round, a, b); Spacer(Modifier.height(10.dp)); IdleClock(time, cal, big * 0.5f, accent, round * 0.5f) }
                    }
                    style == 6 && nav -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                        NavCard(true, wide)
                        Spacer(Modifier.height(18.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Big(time, big * 0.42f)
                            Spacer(Modifier.weight(1f))
                            Big("$spd", big * 0.42f, spdColor)
                            Spacer(Modifier.width(8.dp))
                            T("km/h", 16, FontWeight.SemiBold, DimTxt)
                        }
                    }
                    style == 7 -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.MusicNote, null, tint = accent, modifier = Modifier.size(if (wide) 56.dp else 46.dp))
                        Spacer(Modifier.height(10.dp))
                        val fs = if (wide) 40 else 28
                        Text(if (S.song.value.isEmpty()) L.tr("Chưa phát nhạc") else S.song.value, fontSize = fs.sp, lineHeight = (fs * 1.2f).sp, fontWeight = FontWeight.Bold, color = Color.White, fontFamily = Inter, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(16.dp))
                        IdleClock(time, cal, big * 0.5f, accent, round * 0.5f, Color(0xD9FFFFFF))
                    }
                    style == 8 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IdleClock(time, cal, big * 0.8f, accent, round, Color(0xB3FFFFFF))
                        Spacer(Modifier.height(6.dp))
                        T(date, 15, FontWeight.Medium, Color(0xFF8A919E))
                        if (spd > 0) { Spacer(Modifier.height(10.dp)); Text("$spd km/h", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = if (spdColor == LimitRed) LimitRed else Color(0xFF8A919E), fontFamily = Inter) }
                    }
                    style == 9 -> if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        Gauge25(spd, limit, round * 1.2f, accent)
                        FlipClock(time, (big * 0.75f).dp, accent)
                    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Gauge25(spd, limit, round * 1.1f, accent); Spacer(Modifier.height(16.dp)); FlipClock(time, (big * 0.6f).dp, accent)
                    }
                    style == 11 -> BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { IdleCluster(preview, maxHeight) }     // bảng đồng hồ xe + xe 3D theo trạng thái xe trực tiếp
                    style == 10 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FlipClock(time, (if (wide) big * 1.3f else big * 0.85f).dp, accent)
                        if (spd > 0) { Spacer(Modifier.height(14.dp)); Text("$spd km/h", fontSize = (if (wide) 30 else 22).sp, fontWeight = FontWeight.Bold, color = spdColor, fontFamily = Inter) }
                    }
                    wide -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        IdleClock(time, cal, big, accent, round)
                        Column(horizontalAlignment = Alignment.End) { Big("$spd", big * 0.72f, spdColor); T("km/h", 20, FontWeight.SemiBold, DimTxt) }
                    }
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) { IdleClock(time, cal, big, accent, round * 0.8f); Spacer(Modifier.height(10.dp)); Big("$spd", big * 0.62f, spdColor); T("km/h", 18, FontWeight.SemiBold, DimTxt) }
                }
            }
            // logo SK thở phía dưới đồng hồ (vị trí 2 trong bản demo, chủ dự án duyệt 27/11)
            Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) { if (style != 11) LogoBreath(if (wide) 30.dp else 24.dp, plain) }
            if (style == 6 && !nav) T("Chưa có chỉ đường. Mở app bản đồ và bắt đầu dẫn đường, chỉ dẫn sẽ hiện lớn ở đây.", 13, color = DimTxt, modifier = Modifier.padding(bottom = 10.dp))
            // app bản đồ đang dẫn đường: mọi kiểu đều có thẻ chỉ đường (kiểu "Dẫn đường" đã hiện bản lớn ở trên)
            if (nav && style != 6 && style != 11) { NavCard(false, wide); Spacer(Modifier.height(10.dp)) }     // kiểu xe 3D đã có biển rẽ ngay trên đồng hồ
            if (S.song.value.isNotEmpty() && style != 7 && !plain) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    Icon(Icons.Filled.MusicNote, null, tint = DimTxt, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(S.song.value, fontSize = 16.sp, color = DimTxt, fontFamily = Inter, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!plain) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Scenes.all().forEachIndexed { i, sc ->
                        val on = S.sceneSel.intValue == i
                        Row(
                            Modifier.height(50.dp).clip(RoundedCornerShape(25.dp)).background(if (on) Color(0x38FFFFFF) else Color(0x14FFFFFF))
                                .border(1.dp, if (on) Color.White else Color(0x40FFFFFF), RoundedCornerShape(25.dp))
                                .clickable { Scenes.apply(i); S.lastTouch = System.currentTimeMillis() }.padding(start = 14.dp, end = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(18.dp).clip(CircleShape).background(sceneBrush(sc)))
                            Spacer(Modifier.width(10.dp))
                            T(sc.name, 15, FontWeight.Bold, Color.White)
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                IdleMic(Modifier, wide)          // đứng yên ở góc phải, hàng bối cảnh cuộn bên cạnh
            }
        }
        // kiểu Tối giản không có hàng nút phía trên: để một nút mờ ở góc để vẫn đổi được kiểu
        if (plain && !preview) Box(
            Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(10.dp).size(46.dp).clip(CircleShape).clickable(onClick = nextStyle),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Filled.Autorenew, "Đổi kiểu màn hình chờ", tint = Color(0x66FFFFFF), modifier = Modifier.size(22.dp)) }
        if (plain) IdleMic(Modifier.align(Alignment.BottomEnd).systemBarsPadding().padding(10.dp), false, dim = true)
    }
}

// ===================== LOGO =====================
/** Logo SK ở cuối mỗi trang (màn dọc). */
@Composable
fun LogoFooter() {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
        Image(painterResource(Res.drawable.sk_logo), "SK Ambient Light", Modifier.height(34.dp).alpha(0.95f).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { Group.toggleStrip() }, contentScale = ContentScale.Fit)
    }
}

/** Chỗ biển giới hạn khi bản đồ mở chưa có số cho đoạn đang đi (1.4.182, chủ dự án yêu cầu: không để trống). */
@Composable
fun NoLimitTag(big: Boolean = false) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xCC15161C)).border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(L.tr("Chưa có dữ liệu"), fontSize = (if (big) 14 else 11).sp, fontWeight = FontWeight.Bold, color = Color.White, fontFamily = Inter, maxLines = 1)
        Text(L.tr("đoạn này"), fontSize = (if (big) 12 else 10).sp, color = Color(0xFFB8BCC6), fontFamily = Inter, maxLines = 1)
    }
}
