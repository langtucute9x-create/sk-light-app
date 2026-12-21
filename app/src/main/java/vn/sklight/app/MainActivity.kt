package vn.sklight.app

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.asImageBitmap
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig); Split.inSplit.value = isInMultiWindowMode
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); Notice.winFocus = hasFocus }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Crash.install(this)
        val report = Crash.take(this)
        if (report != null) { crashShown = true; Crash.show(this, report); return }
        crashShown = false
        S.init(this)
        Greet.onAppOpen(applicationContext)
        if (savedInstanceState == null) DriverLink.autoOpen(this)        // bật "Tự mở SK Driver": mỗi lần mở app gọi một lần
        setContent {
            val scheme = if (Theme.dark) darkColorScheme(primary = Pink, surface = CardBg, surfaceContainerHigh = CardBg, onSurface = Txt, onSurfaceVariant = SubTxt)
            else lightColorScheme(primary = Pink)
            // Nhiều màn hình ô tô đặt cỡ chữ hệ thống rất lớn (1,3–1,6 lần) làm chữ tràn khỏi ô. App có mục "Cỡ chữ" riêng nên chỉ nhận tối đa 1,15 lần từ máy.
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1.15f))) {
                MaterialTheme(colorScheme = scheme) { Root() }
            }
        }
    }

    /** Đang hiện màn hình báo lỗi của lần mở trước: không chạy các phần khác của app. */
    private var crashShown = false

    override fun onStart() { super.onStart(); if (crashShown) return; S.uiStarted = true; LimitSign.sync(); Gps.start(this); S.autoConnect(); S.syncService(this); rebindListener(this) }
    override fun onStop() {
        if (!crashShown) {
            S.uiStarted = false; LimitSign.sync()
            // Bật cảnh báo quá tốc độ và app còn chạy nền thì GPS chạy tiếp (tốc độ lấy từ GPS của máy, không đọc số trên app bản đồ)
            if (!(KeepService.alive && S.bgGps())) Gps.stop()
            S.syncService(this)
        }
        super.onStop()
    }
    override fun onResume() { super.onResume(); if (crashShown) return; PlusLink.start(this); Split.inSplit.value = isInMultiWindowMode; S.appVisible = true; S.lastTouch = System.currentTimeMillis(); FloatButton.sync(this)
        // vừa bấm mic ở màn hình nổi: nghe ngay khi app mở lên
        if (S.pendingMic) { S.pendingMic = false; if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) Voice.start(this) }
    }
    override fun onPause() { if (!crashShown) { S.appVisible = false; Voice.close(); FloatButton.sync(this) }; super.onPause() }
}

@Composable
fun Root() {
    var tab by remember { mutableIntStateOf(0) }
    InfoBtn.on = tab == 1
    var pickDev by remember { mutableStateOf(false) }
    val ctx0 = LocalContext.current
    val perms = remember {
        val l = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) { l.add(Manifest.permission.BLUETOOTH_SCAN); l.add(Manifest.permission.BLUETOOTH_CONNECT) }
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        l.toTypedArray()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // lần đầu mở app: xin luôn quyền đọc thông báo + Hỗ trợ tiếp cận (phải bật trong Cài đặt máy), xong mới chọn hộp đèn
        val needSetup = !Setup.asked(ctx0) && !(Setup.notifOn(ctx0) && Setup.accOn(ctx0))
        if (S.savedMac.isEmpty()) { if (needSetup) Setup.pickAfter = true else { S.ble.scan(); pickDev = true } } else S.autoConnect()
        if (needSetup) Setup.show.value = true
        Gps.start(ctx0); S.syncService(ctx0)
    }
    LaunchedEffect(Unit) { launcher.launch(perms) }
    LaunchedEffect(Unit) { delay(4000); Updater.auto(ctx0) }
    // nút Quay lại của máy: thoát màn hình chờ, hoặc ra khỏi trang con
    BackHandler(enabled = S.idleShow.value || S.subPage.intValue != 0) { if (S.idleShow.value) S.idleShow.value = false else S.subPage.intValue = 0 }
    // xe đang chạy và 10 giây không chạm: tự chuyển sang màn hình chờ
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            if (S.idleOn.value && !S.idleShow.value && S.carSpeed() >= 10 && System.currentTimeMillis() - S.lastTouch > S.idleDelay.intValue * 1000L) S.idleShow.value = true
        }
    }

    val cfg = LocalConfiguration.current
    val wide = cfg.screenWidthDp > cfg.screenHeightDp && cfg.screenWidthDp >= 600
    val frame = Modifier.fillMaxSize().appBg().systemBarsPadding()
    val pick: () -> Unit = { S.ble.scan(); pickDev = true }
    LaunchedEffect(S.pickNow.value) { if (S.pickNow.value) { S.pickNow.value = false; pick() } }
    // đã nối hộp đèn mà máy chưa kích hoạt: ba trang điều khiển nhường chỗ cho trang nhập mã, Cài đặt vẫn mở được
    val lock = S.connected.value && !Act.ok.value && !S.dev.value
    // chưa nối hộp đèn: chỉ còn Cài đặt cơ bản, để người ngoài không xem được tính năng của app
    val gated = (!S.connected.value || !Act.ok.value) && !S.dev.value          // chưa nối hộp hoặc chưa nhập mã kích hoạt
    val unplugged = !S.connected.value && !S.dev.value   // chế độ nghiên cứu mở hết, kể cả khi chưa nối hộp
    LaunchedEffect(S.subPage.intValue) { if (S.subPage.intValue == 13 && tab != 3) tab = 3 }
    // lệnh giọng nói "mở trang …": chuyển trang rồi xóa yêu cầu
    LaunchedEffect(S.goTab.intValue) { val g = S.goTab.intValue; if (g in 0..3) { tab = g; S.goTab.intValue = -1 } }
    LaunchedEffect(gated, S.subPage.intValue) { if (gated && S.subPage.intValue !in intArrayOf(0, 1, 2, 12, 13, 19) && !(S.dev.value && S.subPage.intValue == 11)) S.subPage.intValue = 0 }
    CompositionLocalProvider(LocalCompact provides wide) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); S.lastTouch = System.currentTimeMillis() } }
    }.pointerInput(Unit) {
        // vuốt trái / phải ở vùng trống để chuyển 4 trang menu (1.4.108). Thanh trượt, hàng bối cảnh, vòng màu tự xử lý thao tác kéo của mình nên không bị ảnh hưởng.
        var sum = 0f
        detectHorizontalDragGestures(
            onDragStart = { sum = 0f }, onDragCancel = { sum = 0f },
            onDragEnd = {
                if (!S.idleShow.value && S.subPage.intValue == 0 && kotlin.math.abs(sum) > 70.dp.toPx()) {
                    val n = (tab + if (sum < 0) 1 else -1).coerceIn(0, 4)
                    if (n != tab) tab = n
                }
                sum = 0f
            }
        ) { _, dx -> sum += dx }
    }) {
    if (S.idleShow.value) IdleScreen(wide) else
    if (wide) {
        // màn ngang (màn hình ô tô): nội dung chia hai cột cuộn riêng; menu nằm trên (mặc định) hoặc thành cột bên trái (chọn ở Cài đặt giao diện)
        val topMenu = S.menuTop.value
        val low = cfg.screenHeightDp < 420              // màn xe thấp: hàng menu trên nhỏ lại cho đỡ tốn chỗ
        val roomy = cfg.screenHeightDp >= 520
        val mid = !roomy && cfg.screenHeightDp >= 430
        val sideW = if (topMenu) 0 else if (roomy) 70 else if (mid) 64 else 54
        val avail = cfg.screenWidthDp - 24 - (if (topMenu) 0 else sideW + 12)
        val leftW = (avail * 0.43f).coerceIn(346f, 392f)
        val cols = if (avail - leftW - 12f >= 470f) 4 else 3
        val body: @Composable ColumnScope.() -> Unit = {
            UpdateBanner()
            FwBanner()
            PermBanner()
            if (tab == 0 || Group.active.intValue >= 0) GroupStrip()
            if (!gated) Strip()
            if (!gated) VoicePanel()
            key(tab, S.subPage.intValue, lock) {
              androidx.compose.runtime.CompositionLocalProvider(LocalScrollKey provides (if (S.subPage.intValue == 0) "t$tab" else null)) {
                if (unplugged && tab != 3) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Column(Modifier.widthIn(max = 460.dp).fillMaxWidth()) { PlugCard() } } else if (lock && tab != 3) WideOne { ActivationPage(true) } else if (S.txt.value && S.connected.value && (tab == 0 || tab == 1)) { if (tab == 0) TwoCol(leftW.dp, { PlugCard(); TxMain(); TxEffects(cols.coerceAtMost(3)) }, { TxModes(if (cols >= 4) 4 else 3) }) else if (tab == 1) WideOne { TxWelcome() } else WideOne { TxNotYet() } } else when (tab) {
                    0 -> TwoCol(leftW.dp, { PlugCard(); SceneRow(); LedMain(); EffectTuneCard() }, { LedEffects(cols, false) })
                    1 -> TwoCol(leftW.dp, { WelcomeTop() }, { WelcomeDiagram() })
                    2 -> {
                        val (granted, open) = navAccess()
                        // màn hình ngang: cột trái = trạng thái dẫn đường + mô phỏng, cột phải = cài đặt cảnh báo (bật tắt bên phải, xem đèn đổi bên trái)
                        TwoCol(leftW.dp, { NavTop(granted, open) { tab = 1 }; SimCard() }, { NavBottom(granted, open, false) }, half = true)
                    }
                    4 -> TwoCol(leftW.dp, { DriverTop() }, { DriverBottom() }, half = true)
                    else -> if (S.subPage.intValue == 25) TwoCol((avail * 0.32f).coerceIn(290f, 340f).dp, { IdleSettingsLeft(true) }, { IdlePreviewCard() })   // cài đặt màn hình chờ: cột trái hẹp là lựa chọn, cột phải là hình xem thử
                    else if (S.subPage.intValue == 13) WideOne { ExtraPage(S.subPage.intValue) }
                    else if (S.subPage.intValue == 24) Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, bottom = 10.dp)) { ExtraPage(24) }   // bảng đồng hồ xe: dùng hết bề ngang, không chia hai cột
                    else if (S.subPage.intValue >= 5) WideSub { ExtraPage(S.subPage.intValue) }
                    else if (S.subPage.intValue == 4) WideSub { VoicePage() }
                    else if (S.subPage.intValue == 3) WideSub { CustomTestPage() }
                    else if (S.subPage.intValue == 2) WideSub { LanguagePage() }
                    else if (S.subPage.intValue == 1) TwoCol(leftW.dp, { AppearanceTheme() }, { AppearanceIdle() })
                    else TwoCol(leftW.dp, { SettingsDevice(pick); MyBoxesCard(); if (S.connected.value || S.dev.value) WarrantyCard(); if (!gated) DriveCard() }, { if (S.txt.value && S.connected.value && Act.ok.value) { TxCarCard(); TxBoxCard() }; SettingsFeatures() })
                }
              }
            }
        }
        if (topMenu) Column(frame.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Menu trên: logo, nguồn, bốn trang (có tên), nút mở màn hình chờ, nút mic to ở góc phải
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LogoMark(if (low) 34.dp else 42.dp)
                PowerBtn(if (low) 42 else 52)
                Tabs(tab, Modifier.weight(1f), if (low) 38 else 46, true) { tab = it; S.subPage.intValue = 0 }
                SplitBtn(if (low) 42 else 52)
                if (!gated) IdleBtn(if (low) 42 else 52)
                if (L.cur.intValue == 0 && !gated) MicBtn(if (low) 46 else 60)
            }
            body()
        } else Row(frame.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Menu trái: nguồn ở trên cùng, bốn trang, nút mở màn hình chờ; nút mic to ở góc dưới, logo nhỏ dưới cùng
            Column(Modifier.width(sideW.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PowerBtn(if (roomy) 56 else 46)
                TabsV(tab, roomy) { tab = it; S.subPage.intValue = 0 }
                if (roomy || mid) { SplitBtn(if (roomy) 56 else 46); if (!gated) IdleBtn(if (roomy) 56 else 46) }
                Spacer(Modifier.weight(1f))
                if (L.cur.intValue == 0 && !gated) MicBtn(if (roomy) 66 else if (mid) 60 else 46)
                LogoMark(if (roomy || mid) 40.dp else 48.dp)
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) { body() }
        }
    } else {
        Column(frame) {
            // menu cố định trên cùng, nội dung cuộn bên dưới
            Box {
            Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                LogoMark(30.dp)
                Spacer(Modifier.width(6.dp))
                PowerBtn(36)
                Spacer(Modifier.width(6.dp))
                Tabs(tab, Modifier.weight(1f), 30) { tab = it; S.subPage.intValue = 0 }
                if (L.cur.intValue == 0 && !gated) { Spacer(Modifier.width(6.dp)); MicBtn(36) }
            }
            // chấm nhỏ ở góc trên phải: xanh = đã kết nối Bluetooth với hộp đèn, xám = chưa
            Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp).size(8.dp).clip(CircleShape).background(if (S.connected.value) OkGreen else Color(0xFFB8BCC6)))
            }
            UpdateBanner(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp))
            FwBanner(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp))
            PermBanner(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp))
            if (tab == 0 || Group.active.intValue >= 0) GroupStrip(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
            if (!gated) Strip(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
            if (!gated) VoicePanel(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
            Column(
                Modifier.weight(1f).verticalScroll(if (S.subPage.intValue == 0) ScrollMem.get("p$tab") else remember(tab, S.subPage.intValue) { ScrollState(0) }).padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (unplugged && tab != 3) PlugCard() else if (lock && tab != 3) ActivationPage(true) else if (S.txt.value && S.connected.value && (tab == 0 || tab == 1)) { if (tab == 0) { PlugCard(); TxMain(); TxModes(); TxEffects(2) } else if (tab == 1) TxWelcome() else TxNotYet() } else when (tab) {
                    0 -> LedPage()
                    1 -> WelcomePage()
                    2 -> NavPage { tab = 1 }
                    4 -> { DriverTop(); DriverBottom() }
                    else -> if (S.subPage.intValue >= 5) ExtraPage(S.subPage.intValue) else if (S.subPage.intValue == 4) VoicePage() else if (S.subPage.intValue == 3) CustomTestPage() else if (S.subPage.intValue == 2) LanguagePage() else if (S.subPage.intValue == 1) AppearancePage() else SettingsPage(pick)
                }
                LogoFooter()
            }
        }
    }
    SplitPicker()
    VoiceOverlay(Modifier.align(Alignment.BottomCenter))
    AiChip(Modifier.align(Alignment.BottomEnd))
    NoticeHost(Modifier.align(Alignment.BottomCenter))
    Splash()
    }
    }
    SetupSheet(Setup.show.value) { Setup.show.value = false; if (Setup.pickAfter) { Setup.pickAfter = false; S.ble.scan(); pickDev = true } }
    if (pickDev) DevDialog { pickDev = false }
    UpdateDialog()
    FwDialog()
}

@Composable
fun StatusRow(onPick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onPick).padding(horizontal = 2.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (S.connected.value) OkGreen else Color(0xFFB8BCC6)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            T(if (S.devName.value.isEmpty()) "Chưa chọn hộp đèn" else S.devName.value, 15, FontWeight.Bold)
            T(S.conn.value, 12, color = Grey)
        }
    }
}

val TAB_ITEMS: List<Pair<String, ImageVector>> =
    listOf("Đèn" to Icons.Outlined.Lightbulb, "Chào mừng" to Icons.Filled.PanTool, "Dẫn đường" to Icons.Filled.Navigation, "Cài đặt" to Icons.Filled.Settings, "Khoảng cách" to Icons.Filled.DirectionsCar)

/** Trang cài đặt con ở màn ngang: dùng hết chiều ngang, các thẻ tự xếp thành hai cột. */
/** Một trang đơn (nhập mã, thông tin bảo hành): một cột, căn giữa, không chia hai nửa như WideSub. */
@Composable
fun ColumnScope.WideOne(content: @Composable () -> Unit) {
    Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, bottom = 10.dp), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) { content() }
    }
}

@Composable
fun ColumnScope.WideSub(content: @Composable () -> Unit) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, bottom = 10.dp)) { Masonry(12.dp, content) }
}

/** Nhớ vị trí cuộn của các trang chính để quay lại từ trang con không bị về đầu trang. */
object ScrollMem {
    private val m = HashMap<String, ScrollState>()
    fun get(k: String): ScrollState = m.getOrPut(k) { ScrollState(0) }
}
val LocalScrollKey = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** Hai cột cuộn riêng cho màn ngang. */
@Composable
fun ColumnScope.TwoCol(leftW: Dp, left: @Composable () -> Unit, right: @Composable () -> Unit, half: Boolean = false) {
    // lề 4dp quanh mỗi cột để bóng đổ của thẻ không bị cắt ở mép vùng cuộn; khoảng cách giữa hai cột vẫn là 12dp
    val sk = LocalScrollKey.current
    val sl = if (sk == null) rememberScrollState() else ScrollMem.get("$sk-l")
    val sr = if (sk == null) rememberScrollState() else ScrollMem.get("$sk-r")
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        // [half]: hai cột rộng bằng nhau (trang Dẫn đường); mặc định cột trái hẹp cố định
        Column((if (half) Modifier.weight(1f) else Modifier.width(leftW + 8.dp)).fillMaxHeight().verticalScroll(sl).padding(start = 4.dp, end = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { left() }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(sr).padding(start = 4.dp, end = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { right() }
    }
}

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
            ColorWheel()
            Swatches(Modifier.weight(1f))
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
                        if (!S.setZ2(i)) { S.refreshBlocks(); Notice.show(S.app, L.tr("Chưa đọc được cài đặt từ hộp. Kiểm tra kết nối rồi thử lại.")) }
                    } else if (!S.connected.value) Notice.show(S.app, L.tr("Chưa kết nối hộp đèn."))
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
    val ctx = LocalContext.current
    val on = S.mode.intValue == e.id
    val sh = RoundedCornerShape(Theme.r(8))
    Row(
        m.height(56.dp).tilt3d().glow(on, e.color, sh).clip(sh).background(if (on) mix(e.color, 0.5f) else ChipBg)
            .border(if (on) 2.dp else 1.dp, if (on) e.color else Bd, sh)
            .pointerInput(e.id) {
                detectTapGestures(
                    onLongPress = {
                        when (S.togglePin(e.id)) {
                            1 -> Notice.show(ctx, L.tr("Đã ghim lên đầu trang: ${e.name}"))
                            0 -> Notice.show(ctx, L.tr("Đã bỏ ghim: ${e.name}"))
                            else -> Notice.show(ctx, L.tr("Đã ghim đủ ${S.MAX_PINS} chế độ, bỏ bớt để ghim thêm."))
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

@Composable
fun ColorWheel() {
    val z = S.czone.intValue
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(S.col[z] or (0xFF shl 24), hsv)
    Canvas(
        Modifier.size(168.dp)
            .pointerInput(Unit) { detectTapGestures { o -> wheelPick(o, size.width.toFloat()) } }
            .pointerInput(Unit) { detectDragGestures { ch, _ -> wheelPick(ch.position, size.width.toFloat()) } }
    ) {
        val r = min(size.width, size.height) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        val hues = (0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf((it * 60f) % 360f, 1f, 1f))) }
        drawCircle(Brush.sweepGradient(hues, c), r, c)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), c, r * 0.72f), r, c)
        val a = Math.toRadians(hsv[0].toDouble())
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
    var h = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    if (h < 0) h += 360f
    val s = (sqrt(dx * dx + dy * dy) / r).coerceIn(0f, 1f)
    S.setColor(android.graphics.Color.HSVToColor(floatArrayOf(h, s, 1f)) and 0xFFFFFF)
}

private val PRESETS = listOf(0xFF2A48, 0xFF7A1A, 0xFFE114, 0x41E01F, 0x17F4EA, 0x4E78FF, 0xFFFFFF, 0x8A00FF)

@Composable
fun Swatches(modifier: Modifier = Modifier) {
    val cur = S.col[S.czone.intValue]
    val cells: List<Int> = PRESETS + S.customs + listOf(-1)      // -1 = ô thêm màu
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        cells.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { c ->
                    if (c < 0) {
                        Box(Modifier.size(39.dp).clip(RoundedCornerShape(Theme.r(6))).background(CardBg).border(1.dp, Bd, RoundedCornerShape(Theme.r(6))).clickable { S.addCustom() }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Add, "Thêm màu tùy chỉnh", tint = Txt, modifier = Modifier.size(20.dp))
                        }
                    } else {
                        val on = c == cur
                        if (Fx) ColorOrb(rgbColor(c), on, Modifier.pointerInput(c) { detectTapGestures(onLongPress = { if (!PRESETS.contains(c)) S.removeCustom(c) }, onTap = { S.setColor(c) }) }) {
                            if (on) Icon(Icons.Filled.Check, null, tint = if (c == 0xFFFFFF || c == 0xFFE114) Color(0xFF172032) else Color.White, modifier = Modifier.size(20.dp))
                        } else Box(
                            Modifier.size(39.dp).clip(RoundedCornerShape(Theme.r(6))).background(rgbColor(c))
                                .border(if (on) 2.dp else 1.dp, if (on) Txt else Bd, RoundedCornerShape(Theme.r(6)))
                                .pointerInput(c) { detectTapGestures(onLongPress = { if (!PRESETS.contains(c)) S.removeCustom(c) }, onTap = { S.setColor(c) }) },
                            contentAlignment = Alignment.Center
                        ) { if (on) Icon(Icons.Filled.Check, null, tint = if (c == 0xFFFFFF) Txt else Color.White, modifier = Modifier.size(20.dp)) }
                    }
                }
            }
        }
    }
}

// ===================== TRANG CHÀO MỪNG =====================
private val SEG_NAMES = listOf("Bảng đồng hồ trái", "Bảng đồng hồ phải", "Cửa trước trái", "Cửa trước phải", "Cửa sau trái", "Cửa sau phải", "Cửa đuôi trái", "Cửa đuôi phải")
private val SEG_SHORT = listOf("", "", "Trước trái", "Trước phải", "Sau trái", "Sau phải", "Đuôi trái", "Đuôi phải")
private val STARTS = listOf("Bảng đồng hồ trái" to 0, "Bảng đồng hồ phải" to 1, "Cửa trước trái" to 2, "Cửa sau trái" to 4, "Cửa sau phải" to 5)

@Composable
fun WelcomePage() { WelcomeTop(); WelcomeDiagram() }

/** Công tắc chào mừng + chế độ + tốc độ. */
@Composable
fun WelcomeTop() {
    val ctx = LocalContext.current
    val ver = S.blkVer.intValue      // đọc để vẽ lại khi hộp trả lời
    fun needBlock() = Notice.show(ctx, L.tr("Chưa đọc được cài đặt chào mừng từ hộp (v$ver). Kiểm tra kết nối rồi thử lại."))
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

val SEG_COLORS = listOf(Color(0xFFD4537E), Color(0xFF378ADD), Color(0xFF1D9E75), Color(0xFFBA7517), Color(0xFF7F77DD), Color(0xFFD85A30), Color(0xFF2B9FB5), Color(0xFFB54FA8))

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
        val c = SolidColor(if (ph) (if (k >= 8) rgbColor(AlertBridge.showOf(k)) else if (k == 3) ALERT_RED else AMBER) else DARK)
        if (AlertBridge.lit(1)) l = c
        if (AlertBridge.lit(2)) r = c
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

// ===================== TRANG DẪN ĐƯỜNG (BẢN THỬ) =====================
/** Đã cấp quyền đọc thông báo mà dịch vụ chưa chạy (hay gặp trên màn hình xe Android 10 sau khi cài bản mới đè lên):
 *  bật tắt lại thành phần dịch vụ và xin hệ thống nối lại, để đọc lại được thông báo Google Maps / Vietmap (1.4.149). */
fun rebindListener(ctx: Context) {
    if (!listenerOn(ctx) || NavListener.connected) return
    try {
        val cn = android.content.ComponentName(ctx, NavListener::class.java)
        val pm = ctx.packageManager
        pm.setComponentEnabledSetting(cn, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP)
        pm.setComponentEnabledSetting(cn, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP)
        if (android.os.Build.VERSION.SDK_INT >= 24) android.service.notification.NotificationListenerService.requestRebind(cn)
    } catch (_: Exception) {}
}

private fun listenerOn(ctx: Context): Boolean =
    (Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: "").contains(ctx.packageName)

private fun boxText(seg: Int): String {
    val b = S.boxPos.indexOf(seg)
    return if (b >= 0) "Hộp phụ ${b + 1}" else "Theo hộp"
}

/** Quyền đọc thông báo đã cấp chưa (tự kiểm tra lại mỗi giây) + hàm mở trang cấp quyền của máy. */
@Composable
fun navAccess(): Pair<Boolean, () -> Unit> {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(listenerOn(ctx)) }
    LaunchedEffect(Unit) { while (true) { granted = listenerOn(ctx); delay(1000) } }
    val open: () -> Unit = { Setup.show.value = true }       // mở bảng hướng dẫn 2 bước (có cách gỡ "cài đặt bị hạn chế")
    return granted to open
}

@Composable
fun NavPage(toWelcome: () -> Unit) {
    val (granted, open) = navAccess()
    NavTop(granted, open, toWelcome)
    NavBottom(granted, open)
}

/** Trạng thái dẫn đường + cảnh báo rẽ. */
@Composable
fun NavTop(granted: Boolean, openAccess: () -> Unit, toWelcome: () -> Unit) {
    val k = S.alertKind.intValue
    SplitCard()

    // Hướng rẽ, khoảng cách, tốc độ và biển giới hạn giờ hiện ngay trên hình Mô phỏng (SimUi.Hud); ở đây chỉ còn lời nhắc cấp quyền.
    if (!granted) Card {
        T("Chưa cấp quyền đọc thông báo", 15, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Hint("App cần quyền này để đọc hướng rẽ và khoảng cách từ thông báo của Google Maps, Vietmap.", 12)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(43.dp).clip(RoundedCornerShape(Theme.r(6))).background(Pink).clickable(onClick = openAccess), contentAlignment = Alignment.Center) {
            T("Cấp quyền đọc thông báo", 13, FontWeight.Bold, Color.White)
        }
    }

}

/** Thử nháy + thông báo của app dẫn đường. */
@Composable
fun NavBottom(granted: Boolean, openAccess: () -> Unit, sim: Boolean = true) {
    val ctx = LocalContext.current
    val k = S.alertKind.intValue

    // ---- mô phỏng (màn hình ngang thì nằm ở cột trái, xem MainActivity) ----
    if (sim) SimCard()

    // ---- cảnh báo: rẽ, quá tốc độ, theo biển, gộp một mục ----
    AlertsCard()

    // ---- quyền còn thiếu: chỉ hiện khi chưa cấp đủ; cấp xong thì thẻ tự ẩn ----
    var accOn by remember { mutableStateOf(true) }
    val openAcc = { try { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {} }
    // bản CH Play chưa cài SK Light Plus: không có phần đọc màn hình, không nhắc bật Hỗ trợ tiếp cận
    LaunchedEffect(Unit) { while (true) { accOn = !Acc.available(ctx) || Acc.on(ctx); delay(1000) } }
    if (!granted || !accOn) Card {
        GroupTitle(Icons.Filled.Navigation, "Cần cấp quyền", 16)
        Spacer(Modifier.height(6.dp))
        T("Quyền đọc thông báo dùng cho Google Maps, Vietmap. Quyền Hỗ trợ tiếp cận dùng cho app không có thông báo như Gofa.", 12, color = Grey)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!granted) OutlineBtn("Cấp quyền thông báo", Modifier.weight(1f), openAccess)
            if (!accOn) OutlineBtn("Bật Hỗ trợ tiếp cận", Modifier.weight(1f)) { Setup.show.value = true }
        }
    }

    // ---- phần kiểm tra cho kỹ thuật: chỉ có ở chế độ kỹ thuật (chạm 7 lần vào dòng phiên bản ở trang Cài đặt, chế độ nghiên cứu) ----
    if (S.dev.value) Card {
        GroupTitle(Icons.Filled.Navigation, "Đọc app dẫn đường", 16)
        Spacer(Modifier.height(8.dp))
        Kv("Quyền đọc thông báo", if (granted) "Đã cấp" else "Chưa cấp")
        Kv("Quyền Hỗ trợ tiếp cận", if (accOn) "Đã bật" else "Chưa bật")
        if (!granted || !accOn) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!granted) OutlineBtn("Cấp quyền thông báo", Modifier.weight(1f), openAccess)
                if (!accOn) OutlineBtn("Bật Hỗ trợ tiếp cận", Modifier.weight(1f)) { Setup.show.value = true }
            }
        }
        SwitchRow("Tự đọc khi dùng Gofa và app bản đồ", "Cho app dẫn đường không có thông báo. Chỉ đọc màn hình của app bản đồ, cần quyền Hỗ trợ tiếp cận.", S.screenAuto.value) { S.screenAuto.value = it; S.saveSettings() }
    }

    // ---- 1.4.255: số liệu Waze trực tiếp qua SK Light Plus; chỉ hiện khi Plus báo máy có bản Waze hỗ trợ ----
    if (WazeLink.present()) Card {
        GroupTitle(Icons.Filled.Navigation, "${WazeLink.label.value} (dữ liệu trực tiếp)", 16)
        Spacer(Modifier.height(4.dp))
        SwitchRow("Nhận giới hạn tốc độ, camera và chỉ đường từ Waze", "Waze gửi thẳng số liệu cho SK Light qua SK Light Plus, chính xác hơn đọc màn hình. Không gửi vị trí, không cần mạng.", S.wazeOn.value) {
            S.wazeOn.value = it; S.saveSettings(); WazeLink.sync(); if (!it) Limit.setWaze(0)
        }
        when (WazeLink.state.intValue) {
            1 -> {
                T("Waze chưa cho SK Light Plus đọc số liệu. Bấm Cho phép rồi chọn Cho phép trong Waze.", 12, color = Grey)
                Spacer(Modifier.height(6.dp))
                OutlineBtn("Cho phép", Modifier.fillMaxWidth()) { if (!WazeLink.requestAccess(ctx)) Notice.show(ctx, L.tr("Không mở được SK Light Plus. Hãy cài bản Plus mới nhất.")) }
            }
            2 -> T(WazeLink.info.value.ifEmpty { "Đã nối. Mở Waze để nhận số liệu." }, 12, color = Grey)
            3 -> T("Chưa nối được Waze, đang thử lại. Mở Waze một lần nếu Waze đang tắt.", 12, color = Grey)
        }
    }

    // ---- tra giới hạn tốc độ theo vị trí (cách 2), luôn ở cuối màn hình dẫn đường ----
    Card {
        SwitchRow("Tra giới hạn tốc độ theo vị trí", "Dùng khi không đọc được biển từ app bản đồ. Cần mạng; gửi vị trí tới máy chủ OpenStreetMap, nhiều đoạn đường chưa có dữ liệu.", S.limitOsm.value) { S.limitOsm.value = it; S.saveSettings(); S.syncService(); if (!it) Limit.clearOsm() }
        if (S.limitOsm.value) {
            T(if (S.limitNote.value.isEmpty()) "Chưa tra lần nào (cần xe chạy trên 5 km/h và có GPS)." else S.limitNote.value, 11, color = Grey)
            if (S.uiStarted && Limit.source == 2) T("Biển nổi OSM đang bị ẩn vì SK Light đang hiện trên màn hình (kể cả khi chia đôi màn hình).", 11, color = Grey)
        }
    }
}

// ===================== KIỂM TRA ĐỌC APP DẪN ĐƯỜNG (Khu kiểm tra) =====================
@Composable
fun NavTestPage() {
    val ctx = LocalContext.current
    BackRow(20, "Khu kiểm tra")
    Card {
        // thông báo của app dẫn đường
        T("Thông báo của app dẫn đường", 13, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Kv("Biển báo tốc độ thấy được", if (S.signSeen.value.isEmpty()) "Chưa thấy" else S.signSeen.value)
        if (S.navLog.isEmpty()) T("Chưa ghi được thông báo nào.", 12, color = Grey)
        for (line in S.navLog) {
            Box(Modifier.padding(bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(Theme.r(6))).background(ChipBg).padding(horizontal = 9.dp, vertical = 7.dp)) { T(line, 11, color = SubTxt) }
        }
        T("Thông báo thô đủ trường", 12, FontWeight.Bold, color = SubTxt)
        if (S.navDump.isEmpty()) T("Chưa có thông báo nào từ app bản đồ (nếu đã cấp quyền đọc thông báo thì app này không đẩy thông báo).", 12, color = Grey)
        for (line in S.navDump) {
            Box(Modifier.padding(bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(Theme.r(6))).background(ChipBg).padding(horizontal = 9.dp, vertical = 7.dp)) { T(line, 11, color = SubTxt) }
        }
        OutlineBtn("Sao chép thông báo để gửi", Modifier.fillMaxWidth()) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SK Light", "SK Light ${S.VER}, thông báo app dẫn đường:\n" + S.navLog.joinToString("\n") + "\n--- thô đủ trường ---\n" + S.navDump.joinToString("\n")))
            Notice.show(ctx, L.tr("Đã sao chép ${S.navLog.size} dòng."))
        }
        Divider(12.dp, 10.dp)
        // đọc chữ trên màn hình
        T("Đọc chữ trên màn hình", 13, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Hint("Bấm Bắt đầu, mở app dẫn đường vài giây rồi quay lại đây. Chữ chỉ đọc trên máy, không gửi đi đâu, tự tắt sau 5 phút.", 12)
        Kv("Đang đọc thử", if (S.screenOn.value) "Có" else "Không")
        Kv("Đọc được", if (S.screenInfo.value.isEmpty()) "Chưa có" else S.screenInfo.value)
        Kv("App đọc gần nhất", if (S.screenPkg.value.isEmpty()) "Chưa có" else S.screenPkg.value)
        if (S.screenLines.isEmpty()) T("Chưa đọc được chữ nào.", 12, color = Grey)
        for (line in S.screenLines.take(80)) {
            Box(Modifier.padding(bottom = 4.dp).fillMaxWidth().clip(RoundedCornerShape(Theme.r(6))).background(ChipBg).padding(horizontal = 9.dp, vertical = 5.dp)) { T(line, 11, color = SubTxt) }
        }
        Divider()
        LaunchedEffect(Unit) { Samples.refresh(ctx) }
        SwitchRow("Chụp mẫu màn hình bản đồ", "Mỗi khi thấy biển hoặc dải chỉ đường, lưu ảnh cửa sổ app bản đồ kèm kết quả app đọc được, để gửi cho người sửa. Ảnh chỉ nằm trong máy.", Samples.on.value) { Samples.on.value = it }
        Kv("Số ảnh mẫu đã chụp", "${Samples.count.intValue}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlineBtn("Gửi mẫu", Modifier.weight(1f)) { if (Samples.count.intValue == 0) Notice.show(ctx, L.tr("Chưa có ảnh mẫu nào.")) else if (!Samples.share(ctx)) Notice.show(ctx, L.tr("Máy này không mở được bảng chia sẻ. Hãy dùng Lưu vào thư viện ảnh.")) }
            OutlineBtn("Lưu vào thư viện ảnh", Modifier.weight(1.3f)) { val n = Samples.toGallery(ctx); Notice.show(ctx, if (n > 0) "Đã lưu $n ảnh vào Pictures/SKLight" else L.tr("Chưa lưu được ảnh nào.")) }
            OutlineBtn("Xóa", Modifier.weight(0.6f)) { Samples.clear(ctx) }
        }
        OutlineBtn("Sao chép ghi chú mẫu", Modifier.fillMaxWidth()) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SK Light", Samples.notes(ctx)))
            Notice.show(ctx, L.tr("Đã sao chép"))
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlineBtn(if (S.screenOn.value) "Dừng đọc" else "Bắt đầu đọc", Modifier.weight(1f)) {
                if (S.screenOn.value) S.screenOn.value = false
                else { S.screenUntil = System.currentTimeMillis() + 300_000; S.screenLines.clear(); S.screenOn.value = true }
            }
            OutlineBtn("Sao chép để gửi", Modifier.weight(1f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("SK Light", "SK Light ${S.VER}, chữ trên màn hình (${S.screenPkg.value}):\n" + S.screenLines.joinToString("\n")))
                Notice.show(ctx, L.tr("Đã sao chép ${S.screenLines.size} dòng."))
            }
        }
    }
}

// ===================== TRANG CÀI ĐẶT =====================
@Composable
fun SettingsPage(onPick: () -> Unit) { SettingsDevice(onPick); MyBoxesCard(); if (S.connected.value || S.dev.value) WarrantyCard(); if (S.txt.value && S.connected.value && Act.ok.value) { TxCarCard(); TxBoxCard() }; if ((S.connected.value && Act.ok.value) || S.dev.value) DriveCard(); SettingsFeatures() }

@Composable
fun SettingsDevice(onPick: () -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Bluetooth, null, tint = Pink, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            T("Thông tin thiết bị", 16, FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        Kv("Trạng thái kết nối", S.conn.value)
        Kv("Tên thiết bị", if (S.devName.value.isEmpty()) "—" else S.devName.value)
        Kv("ID thiết bị", if (S.savedMac.isEmpty()) "—" else S.savedMac)
        if (X.rfModel.isNotEmpty()) Kv("Phiên bản hộp", X.rfModel)
        if (X.canModel.isNotEmpty()) Kv("Phiên bản CAN", X.canModel)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn("Ngắt kết nối", Icons.Filled.BluetoothDisabled, Color(0xFFF44336), Modifier.weight(1f)) { S.userOff = true; S.ble.disconnect() }
            FillBtn("Chọn lại", Icons.Filled.BluetoothSearching, Color(0xFFFE9700), Modifier.weight(1f), onPick)
        }
    }
}

@Composable
fun SettingsFeatures() {
    val ctx = LocalContext.current
    Card {
        SetTitle(Icons.Filled.PhoneAndroid, "Ứng dụng")
        Feature(Icons.Outlined.Palette, "Cài đặt giao diện", "") { S.subPage.intValue = 1 }
        Feature(Icons.Filled.Language, "Cài đặt ngôn ngữ", L.NAMES[L.cur.intValue]) { S.subPage.intValue = 2 }
        Feature(Icons.Filled.MenuBook, "Cẩm nang sử dụng", "") { S.subPage.intValue = 12 }
        Feature(Icons.Filled.RecordVoiceOver, "Lời chào", "") { S.subPage.intValue = 18 }
        RunModeRow()
    }
    // 14/12/2026: Kiểm tra lỗi cho người dùng thật, luôn hiện (cả khi chưa nối / chưa kích hoạt: bước 1 của trang chỉ cách sửa)
    val inst = (S.connected.value && Act.ok.value) || S.dev.value
    if (inst || !S.txt.value) Card {
        SetTitle(Icons.Filled.Build, "Lắp đặt")
        if (inst) {
        // Chức năng gốc xe chưa kiểm chứng xong trên xe thật nhưng chủ dự án yêu cầu luôn hiện (sẽ hoàn thiện sau)
        // 1.4.208: hộp ATW / RCH có Chức năng gốc xe riêng (thẻ ngay trên trang Cài đặt); trang này là của hộp Pocket Link
        if (!S.commonBox() && !S.txt.value) Feature(Icons.Filled.DirectionsCar, "Đèn thích ứng môi trường", "") { S.subPage.intValue = 9 }
        Feature(Icons.Filled.Mic, "Trợ lý SK Light (AI)", "") { S.subPage.intValue = 4 }
        if (!S.txt.value) Feature(Icons.Filled.ArrowForward, "Hướng ánh sáng chạy", "") { S.subPage.intValue = 6 }
        Feature(Icons.Filled.Build, "Cài đặt nhà máy", "") { S.subPage.intValue = 8 }
        }
        // 14/12/2026 (chủ dự án): Kiểm tra lỗi ra bản chính thức, nằm ở Lắp đặt
        if (!S.txt.value) Feature(Icons.Filled.BugReport, "Kiểm tra lỗi", "Phần mềm, thử đèn, chụp ảnh") { S.subPage.intValue = 19 }
    }
    // mọi trang thử nghiệm gom vào một chỗ, chỉ có ở chế độ nghiên cứu (chạm 7 lần vào dòng phiên bản)
    if (S.dev.value) Card {
        Feature(Icons.Filled.Science, "Khu kiểm tra", "Chẩn đoán, ghi khung, thử hộp") { S.subPage.intValue = 20 }
    }
    Card {
        if (BuildConfig.PLAY) Feature(Icons.Filled.SystemUpdate, "Phiên bản", "Đang dùng ${S.VER} · cập nhật qua CH Play") {}
        else Feature(Icons.Filled.SystemUpdate, "Kiểm tra cập nhật", if (Updater.checking.value) "Đang kiểm tra…" else if (Updater.info.value != null) "Có bản mới ${Updater.info.value?.name}" else "Đang dùng ${S.VER}") { Updater.check(ctx, true) }
    }
    // chạm 7 lần liên tiếp vào dòng phiên bản để bật / tắt chế độ nghiên cứu (hiện thẻ Kiểm tra và công cụ nghiên cứu)
    var taps by remember { mutableIntStateOf(0) }
    var askPw by remember { mutableStateOf(false) }
    var pw by remember { mutableStateOf("") }
    var pwErr by remember { mutableStateOf(false) }
    T(if (S.dev.value) "SK Light ${S.VER} · chế độ nghiên cứu" else "SK Light ${S.VER}", 12, color = Grey, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().clickable(
        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null
    ) {
        taps++
        if (taps >= 7) {
            taps = 0
            if (S.dev.value) { S.dev.value = false; Notice.show(ctx, L.tr("Đã tắt chế độ nghiên cứu.")) } else { pw = ""; pwErr = false; askPw = true }
        }
    }.padding(vertical = 8.dp))
    if (askPw) androidx.compose.material3.AlertDialog(
        onDismissRequest = { askPw = false },
        title = { T("Chế độ nghiên cứu", 16, FontWeight.ExtraBold) },
        text = {
            Column {
                T("Nhập mật khẩu để bật.", 13, color = Grey)
                Spacer(Modifier.height(8.dp))
                T(if (pw.isEmpty()) "–" else "●".repeat(pw.length), 22, FontWeight.ExtraBold, color = if (pwErr) androidx.compose.ui.graphics.Color(0xFFE53935) else Pink, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                for (row in listOf("123", "456", "789", "C0<")) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (ch in row) {
                            Box(Modifier.weight(1f).padding(vertical = 3.dp).height(40.dp).clip(RoundedCornerShape(10.dp)).background(ChipBg).clickable {
                                pwErr = false
                                when (ch) { 'C' -> pw = ""; '<' -> pw = pw.dropLast(1); else -> if (pw.length < 12) pw += ch }
                            }, contentAlignment = Alignment.Center) { T(if (ch == '<') "⌫" else ch.toString(), 16, FontWeight.Bold) }
                        }
                    }
                }
                if (pwErr) T("Mật khẩu chưa đúng.", 12, color = androidx.compose.ui.graphics.Color(0xFFE53935))
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                if (pw == "00000") { S.dev.value = true; askPw = false; Notice.show(ctx, L.tr("Đã bật chế độ nghiên cứu.")) } else pwErr = true
            }) { T("Mở", 14, FontWeight.Bold, color = Pink) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { askPw = false }) { T("Hủy", 14, color = Grey) } }
    )
}

@Composable
fun SetTitle(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Pink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        T(text, 16, FontWeight.Bold)
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
fun Kv(k: String, v: String) {
    Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        T(k, 13, modifier = Modifier.weight(1f))
        T(v, 13, FontWeight.SemiBold)
    }
}


@Composable
fun Feature(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = if (sub.isEmpty()) 60.dp else 76.dp).clickable(onClick = onClick).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = SubTxt, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { T(title, 16); if (sub.isNotEmpty()) T(sub, 13, color = SubTxt) }
        Icon(Icons.Filled.ChevronRight, null, tint = SubTxt, modifier = Modifier.size(20.dp))
    }
}

