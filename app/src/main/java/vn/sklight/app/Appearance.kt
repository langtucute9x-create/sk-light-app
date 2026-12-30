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

/** Nút nổi và màn hình nổi. (Màn hình chờ đã tách sang trang riêng, xem [IdleSettingsPage].) */
@Composable
fun AppearanceIdle() {
    if (!co(TinhNang.NUT_NOI)) return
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
}
