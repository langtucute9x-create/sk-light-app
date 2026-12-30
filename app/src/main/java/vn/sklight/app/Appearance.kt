package vn.sklight.app

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore

// ===================== CÀI ĐẶT GIAO DIỆN =====================
@Composable
fun AppearancePage() {
    // 1.4.208: trang gọn lại: mỗi mục chỉ hiện dòng tên + lựa chọn đang dùng; chạm vào mới mở bảng chọn (mở mục này thì mục kia đóng)
    AppearanceTheme(); AppearanceIdle()
}

/** Mục đang mở trên trang Cài đặt giao diện (dùng chung cho cả hai cột khi màn hình ngang). */
private val appearOpen = androidx.compose.runtime.mutableStateOf("")

/** Một dòng gập: tên mục, lựa chọn đang dùng, mũi tên; chạm để mở bảng chọn bên dưới. */
@Composable
private fun Fold(open: androidx.compose.runtime.MutableState<String>, key: String, title: String, value: String, content: @Composable () -> Unit) {
    val on = open.value == key
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(Theme.r(8))).clickable { open.value = if (on) "" else key }.padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        T(title, 14, FontWeight.Bold, modifier = Modifier.weight(1f))
        T(value, 13, FontWeight.SemiBold, Pink, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Icon(if (on) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = SubTxt, modifier = Modifier.size(22.dp))
    }
    if (on) { Spacer(Modifier.height(6.dp)); content(); Spacer(Modifier.height(10.dp)) }
}

/** Chế độ màu, phong cách, màu nhấn, kiểu chữ, cỡ chữ. */
@Composable
fun AppearanceTheme() {
    val open = appearOpen
    BackToSettings()
    Card {
        GroupTitle(Icons.Filled.DarkMode, "Chế độ màu", 16)
        Spacer(Modifier.height(12.dp))
        Grid(Theme.MODES.indices.toList(), 3) { i, m -> Chip(Theme.MODES[i], Theme.mode.intValue == i, m, 44.dp, 13) { Theme.mode.intValue = i; S.saveSettings() } }
        Spacer(Modifier.height(8.dp))
        val w = Night.window()
        T("Tự động: giao diện tối từ ${Night.hm(w.first)} đến ${Night.hm(w.second)}, ngoài giờ đó là giao diện sáng. Giờ lấy theo mục Tự dịu đèn ban đêm.", 11, color = Grey)
        Divider(12.dp, 4.dp)
        SwitchRow("Giảm hiệu ứng", "", !Theme.fx.value) { Theme.fx.value = !it; S.saveSettings() }
    }
    Card {
        GroupTitle(Icons.Filled.Style, "Giao diện", 16)
        Spacer(Modifier.height(4.dp))
        val st = Theme.style.intValue.coerceIn(0, Theme.STYLES.size - 1)
        Fold(open, "style", "Phong cách", if (Theme.dark) Theme.STYLES[st].second else Theme.STYLES[st].first) {
            Grid(listOf(5, 3, 0, 1, 2, 4), 3) { i, m ->
                val on = Theme.style.intValue == i
                val p = Theme.palOf(i, Theme.dark)
                Column(
                    m.clip(RoundedCornerShape(Theme.r(8))).background(p.bgBot).border(if (on) 2.dp else 1.dp, if (on) Pink else Bd, RoundedCornerShape(Theme.r(8)))
                        .clickable { Theme.style.intValue = i; S.saveSettings() }.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(Theme.r(6))).background(p.card).border(1.dp, p.bd, RoundedCornerShape(Theme.r(6))).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Pink))
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(p.txt))
                    }
                    T(if (Theme.dark) Theme.STYLES[i].second else Theme.STYLES[i].first, 12, if (on) FontWeight.ExtraBold else FontWeight.SemiBold, p.txt)
                }
            }
        }
        Divider()
        Fold(open, "corner", "Bo góc", Theme.CORNERS[Theme.corner.intValue.coerceIn(0, Theme.CORNERS.size - 1)]) {
            Grid(Theme.CORNERS.indices.toList(), 3) { i, m -> Chip(Theme.CORNERS[i], Theme.corner.intValue == i, m, 44.dp, 12) { Theme.corner.intValue = i; S.saveSettings() } }
        }
        Divider()
        Fold(open, "accent", "Màu nhấn", Theme.ACCENTS[Theme.accent.intValue.coerceIn(0, Theme.ACCENTS.size - 1)].first) {
            Grid(Theme.ACCENTS.indices.toList(), 3) { i, m ->
                val on = Theme.accent.intValue == i
                val c = rgbColor(Theme.ACCENTS[i].second)
                Row(
                    m.height(48.dp).clip(RoundedCornerShape(Theme.r(8))).background(if (on) mix(c, 0.14f) else ChipBg).border(if (on) 2.dp else 1.dp, if (on) c else Bd, RoundedCornerShape(Theme.r(8)))
                        .clickable { Theme.accent.intValue = i; S.saveSettings() }.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) { if (on) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
                    Spacer(Modifier.width(8.dp))
                    FitT(Theme.ACCENTS[i].first, 12, if (on) FontWeight.ExtraBold else FontWeight.SemiBold, modifier = Modifier.weight(1f), align = androidx.compose.ui.text.style.TextAlign.Start)
                }
            }
        }
        Divider()
        Fold(open, "font", "Kiểu chữ", Theme.FONTS[Theme.font.intValue.coerceIn(0, Theme.FONTS.size - 1)]) {
            Grid(Theme.FONTS.indices.toList(), 2) { i, m ->
                val on = Theme.font.intValue == i
                Column(
                    m.heightIn(min = 58.dp).clip(RoundedCornerShape(Theme.r(8))).background(if (on) tint(0.12f) else ChipBg).border(if (on) 2.dp else 1.dp, if (on) Pink else Bd, RoundedCornerShape(Theme.r(8)))
                        .clickable { Theme.font.intValue = i; S.saveSettings() }.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(L.tr(Theme.FONTS[i]), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) AccentText else Txt, fontFamily = fontFam(i), maxLines = 1)
                    Text("Đèn viền nội thất 123", fontSize = 12.sp, color = SubTxt, fontFamily = fontFam(i), maxLines = 1)
                }
            }
        }
        Divider()
        Fold(open, "scale", "Cỡ chữ", Theme.SCALES[Theme.scale.intValue.coerceIn(0, Theme.SCALES.size - 1)].first) {
            Grid(Theme.SCALES.indices.toList(), 4) { i, m -> Chip(Theme.SCALES[i].first, Theme.scale.intValue == i, m, 44.dp, 12) { Theme.scale.intValue = i; S.saveSettings() } }
        }
    }
}

/**
 * Trang Cài đặt màn hình chờ (trang 25). 18/12/2026 (chủ dự án): tách khỏi Cài đặt giao diện cho gọn;
 * mở bằng cách chạm dòng "Màn hình chờ khi xe chạy" ở Cài đặt, và chỉ hiện các lựa chọn khi công tắc đang bật.
 */
@Composable
fun IdleSettingsPage() {
    IdleSettingsLeft(false)
}

/** Cột cài đặt của trang màn hình chờ. [split] = màn hình ngang: hình xem thử nằm riêng ở cột phải ([IdlePreviewCard]), cột này chỉ còn các lựa chọn. */
@Composable
fun IdleSettingsLeft(split: Boolean) {
    BackRow(0, "Cài đặt")
    Card {
        SwitchRow("Màn hình chờ khi xe chạy", "", S.idleOn.value) { S.idleOn.value = it; S.saveSettings() }
        T(if (S.idleOn.value) "Tốc độ đang đọc được: ${S.carSpeed()} km/h (từ ${S.speedSrc()}). Màn hình chờ chỉ tự mở khi xe chạy từ 10 km/h; xe đứng yên thì không mở."
          else "Bật lên để chọn bố cục, hình nền và thời gian chờ.", 11, color = Grey)
    }
    if (S.idleOn.value) IdleSettingsCard(!split)
}

/** Hình xem thử màn hình chờ, thu nhỏ đúng tỉ lệ màn hình. */
@Composable
fun IdlePreview() {
    val cfg = LocalConfiguration.current
    val sw = cfg.screenWidthDp; val sh = cfg.screenHeightDp
    val wideScr = sw > sh && sw >= 600
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(sw.toFloat() / sh).clip(RoundedCornerShape(Theme.r(10))).border(1.dp, Bd, RoundedCornerShape(Theme.r(10)))) {
        val k = maxWidth.value / sw
        Box(Modifier.requiredSize(sw.dp, sh.dp).graphicsLayer(scaleX = k, scaleY = k, transformOrigin = TransformOrigin(0.5f, 0.5f))) { IdleScreen(wideScr, true) }
    }
}

/** Cột phải ở màn hình ngang: hình xem thử, hoặc lời nhắc khi màn hình chờ đang tắt. */
@Composable
fun IdlePreviewCard() {
    Card {
        GroupTitle(Icons.Filled.Wallpaper, "Xem thử màn hình chờ", 16)
        Spacer(Modifier.height(4.dp))
        if (S.idleOn.value) IdlePreview() else T("Bật \"Màn hình chờ khi xe chạy\" ở cột bên trái để xem thử.", 12, color = Grey)
    }
}

/** Thẻ cài đặt màn hình chờ: hình xem thử, bố cục, kiểu đồng hồ, hình nền, thời gian chờ. */
@Composable
fun IdleSettingsCard(withPreview: Boolean = true) {
    val open = appearOpen
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            // 1.4.263: chép ảnh ở luồng riêng, ảnh lớn hoặc ảnh trên đám mây không làm đứng màn hình
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            Thread {
                try {
                    ctx.contentResolver.openInputStream(uri)?.use { inp -> photoFile(ctx).outputStream().use { inp.copyTo(it) } }
                    main.post { S.idlePhotoVer.intValue++; S.idleBg.intValue = 6; S.saveSettings(); Notice.show(ctx, L.tr("Đã đặt ảnh làm màn hình chờ.")) }
                } catch (e: Exception) { main.post { Notice.show(ctx, L.tr("Không đọc được ảnh này.")) } }
            }.start()
        }
    }
    Card {
        GroupTitle(Icons.Filled.Wallpaper, "Màn hình chờ", 16)
        Spacer(Modifier.height(4.dp))
        // hình xem thử luôn hiện (chủ dự án 04/12: ẩn hiện làm trang nhảy)
        if (withPreview) { IdlePreview(); Spacer(Modifier.height(8.dp)) }
        Fold(open, "idleLayout", "Bố cục", IDLE_STYLES[S.idleStyle.intValue.coerceIn(0, IDLE_STYLES.size - 1)]) {
            Grid(IDLE_LAYOUTS, 2) { i, m -> Chip(IDLE_STYLES[i], S.idleStyle.intValue == i, m, 44.dp, 12) { S.idleStyle.intValue = i; S.saveSettings() } }
            if (S.idleStyle.intValue == 11) IdleClusterOptions()
        }
        Divider()
        Fold(open, "idleClock", "Kiểu đồng hồ", IDLE_CLOCKS[S.idleClock.intValue.coerceIn(0, IDLE_CLOCKS.size - 1)]) {
            Grid(IDLE_CLOCKS.indices.toList(), 3) { i, m -> Chip(IDLE_CLOCKS[i], S.idleClock.intValue == i, m, 44.dp, 12) { S.idleClock.intValue = i; S.saveSettings() } }
            Hint("Kiểu đồng hồ dùng cho các bố cục có đồng hồ số. Bố cục Đồng hồ kim, Đồng hồ 2,5D và Số lật giữ kiểu riêng.", 11)
        }
        Divider()
        Fold(open, "idleBg", "Hình nền", IDLE_BGS[S.idleBg.intValue.coerceIn(0, IDLE_BGS.size - 1)]) {
            val hasPhoto = androidx.compose.runtime.remember(S.idlePhotoVer.intValue) { photoFile(ctx).exists() }
            Grid(IDLE_BGS.indices.toList(), 3) { i, m -> Chip(IDLE_BGS[i], S.idleBg.intValue == i, m, 44.dp, 12) {
                if (i == 6 && !hasPhoto) { try { pick.launch("image/*") } catch (e: Exception) { Notice.show(ctx, L.tr("Máy không có trình chọn ảnh.")) } }
                else { S.idleBg.intValue = i; S.saveSettings() }
            } }
            Spacer(Modifier.height(10.dp))
            OutlineBtn("Đổi ảnh của tôi", Modifier.fillMaxWidth()) { try { pick.launch("image/*") } catch (e: Exception) { Notice.show(ctx, L.tr("Máy không có trình chọn ảnh.")) } }
        }
        Divider()
        Fold(open, "idleDelay", "Vào màn hình chờ sau", "${S.idleDelay.intValue} " + L.tr("giây")) {
            Grid(listOf(5, 10, 15, 20, 30, 60), 3) { v, m -> Chip("$v " + L.tr("giây"), S.idleDelay.intValue == v, m, 40.dp, 12) { S.idleDelay.intValue = v; S.saveSettings() } }
        }
    }
}

/** Nút nổi và màn hình nổi, vị trí menu; nút về mặc định. (Màn hình chờ đã tách sang trang riêng, xem [IdleSettingsPage].) */
@Composable
fun AppearanceIdle() {
    val open = appearOpen
    val ctx = LocalContext.current
    Card {
        GroupTitle(Icons.Filled.Wallpaper, "Nút nổi và màn hình nổi", 16)
        Spacer(Modifier.height(12.dp))
        FloatPreview(SA.floatStyle.intValue)
        Spacer(Modifier.height(8.dp))
        Fold(open, "fIcon", "Biểu tượng nút nổi", Mascot.NAMES[SA.floatMascot.intValue.coerceIn(0, Mascot.NAMES.size - 1)]) {
            Grid(listOf(1, 4, 5), 3) { i, m -> Chip(Mascot.NAMES[i], SA.floatMascot.intValue == i, m, 44.dp, 12) { SA.floatMascot.intValue = i; S.saveSettings(); FloatButton.sync(ctx) } }
        }
        Divider()
        Fold(open, "fSize", "Kích thước nút nổi", "${SA.floatSize.intValue}%") {
            Grid(listOf(60, 80, 100, 125, 150, 175, 200, 250), 4) { v, m -> Chip("$v%", SA.floatSize.intValue == v, m, 44.dp, 12) { SA.floatSize.intValue = v; S.saveSettings(); FloatButton.sync(ctx) } }
        }
        Divider()
        Fold(open, "fStyle", "Kiểu màn hình nổi", FloatButton.STYLES[SA.floatStyle.intValue.coerceIn(0, FloatButton.STYLES.size - 1)]) {
            Grid(listOf(5, 1, 2, 3, 4), 2) { i, m -> Chip(FloatButton.STYLES[i], SA.floatStyle.intValue == i, m, 44.dp, 12) { SA.floatStyle.intValue = i; S.saveSettings(); FloatButton.sync(ctx) } }
        }
    }
    Card {
        GroupTitle(Icons.Filled.Style, "Vị trí menu khi màn hình ngang", 16)
        Spacer(Modifier.height(12.dp))
        Grid(listOf(true, false), 2) { top, m -> Chip(if (top) "Menu ở trên" else "Menu bên trái", S.menuTop.value == top, m, 44.dp, 12) { S.menuTop.value = top; S.saveSettings() } }
    }
    OutlineBtn("Về giao diện mặc định", Modifier.fillMaxWidth()) { Theme.reset(); S.saveSettings() }
}
