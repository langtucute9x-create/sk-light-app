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
        SA.init(this)
        KhoiDong.moTay(this)
        Greet.onAppOpen(applicationContext)
        if (savedInstanceState == null) DriverLink.autoOpen(this)        // bật "Tự mở SK Driver": mỗi lần mở app gọi một lần
        setContent {
            GiaoDien { Root() }
        }
    }

    /** Đang hiện màn hình báo lỗi của lần mở trước: không chạy các phần khác của app. */
    private var crashShown = false

    override fun onStart() { super.onStart(); if (crashShown) return; S.uiStarted = true; LimitSign.sync(); Gps.start(this); S.autoConnect(); SA.syncService(this); rebindListener(this) }
    override fun onStop() {
        if (!crashShown) {
            S.uiStarted = false; LimitSign.sync()
            // Bật cảnh báo quá tốc độ và app còn chạy nền thì GPS chạy tiếp (tốc độ lấy từ GPS của máy, không đọc số trên app bản đồ)
            if (!(KeepService.alive && S.bgGps())) Gps.stop()
            SA.syncService(this)
        }
        super.onStop()
    }
    override fun onResume() { super.onResume(); if (crashShown) return; PlusLink.start(this); Split.inSplit.value = isInMultiWindowMode; S.appVisible = true; S.lastTouch = System.currentTimeMillis(); FloatButton.sync(this)
        // vừa bấm mic ở màn hình nổi: nghe ngay khi app mở lên
        if (SA.pendingMic) { SA.pendingMic = false; if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) Voice.start(this) else Notice.show(this, L.tr("SK Light chưa có quyền micro. Bấm nút micro trong app để cấp quyền.")) }
    }
    override fun onPause() { if (!crashShown) { S.appVisible = false; Voice.close(); FloatButton.sync(this) }; super.onPause() }
}

@Composable
fun Root() {
    val ctx0 = LocalContext.current
    val perms = remember {
        val l = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)      // 1.4.263: Android 12+ đòi xin kèm vị trí gần đúng
        if (Build.VERSION.SDK_INT >= 31) { l.add(Manifest.permission.BLUETOOTH_SCAN); l.add(Manifest.permission.BLUETOOTH_CONNECT) }
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        l.toTypedArray()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // lần đầu mở app: xin luôn quyền đọc thông báo + Hỗ trợ tiếp cận (phải bật trong Cài đặt máy), xong mới chọn hộp đèn
        val needSetup = !Setup.asked(ctx0) && !(Setup.notifOn(ctx0) && Setup.accOn(ctx0))
        if (S.savedMac.isEmpty()) { if (needSetup) Setup.pickAfter = true else S.pickNow.value = true } else S.autoConnect()
        if (needSetup) Setup.show.value = true
        Gps.start(ctx0); SA.syncService(ctx0)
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
    val rieng = remember { phanAndroid() }
    KhungApp(rieng, wide, cfg.screenWidthDp, cfg.screenHeightDp)
    SetupSheet(Setup.show.value) { Setup.show.value = false; if (Setup.pickAfter) { Setup.pickAfter = false; S.pickNow.value = true } }
    UpdateDialog()
    FwDialog()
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
        SwitchRow("Tự đọc khi dùng Gofa và app bản đồ", "Cho app dẫn đường không có thông báo. Chỉ đọc màn hình của app bản đồ, cần quyền Hỗ trợ tiếp cận.", SA.screenAuto.value) { SA.screenAuto.value = it; S.saveSettings() }
    }

    // ---- tra giới hạn tốc độ theo vị trí (cách 2), luôn ở cuối màn hình dẫn đường ----
    Card {
        SwitchRow("Tra giới hạn tốc độ theo vị trí", "Dùng khi không đọc được biển từ app bản đồ. Chỉ hiện biển, không nháy đèn vì có thể lấy nhầm đường bên cạnh. Cần mạng; gửi vị trí xe tới máy chủ Overpass của bên thứ ba (dữ liệu OpenStreetMap), nhiều đoạn đường chưa có dữ liệu.", S.limitOsm.value) { S.limitOsm.value = it; S.saveSettings(); SA.syncService(); if (!it) Limit.clearOsm() }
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
        Kv("Biển báo tốc độ thấy được", if (SA.signSeen.value.isEmpty()) "Chưa thấy" else SA.signSeen.value)
        if (SA.navLog.isEmpty()) T("Chưa ghi được thông báo nào.", 12, color = Grey)
        for (line in SA.navLog) {
            Box(Modifier.padding(bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(Theme.r(6))).background(ChipBg).padding(horizontal = 9.dp, vertical = 7.dp)) { T(line, 11, color = SubTxt) }
        }
        T("Thông báo thô đủ trường", 12, FontWeight.Bold, color = SubTxt)
        if (SA.navDump.isEmpty()) T("Chưa có thông báo nào từ app bản đồ (nếu đã cấp quyền đọc thông báo thì app này không đẩy thông báo).", 12, color = Grey)
        for (line in SA.navDump) {
            Box(Modifier.padding(bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(Theme.r(6))).background(ChipBg).padding(horizontal = 9.dp, vertical = 7.dp)) { T(line, 11, color = SubTxt) }
        }
        OutlineBtn("Sao chép thông báo để gửi", Modifier.fillMaxWidth()) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SK Light", "SK Light ${S.VER}, thông báo app dẫn đường:\n" + SA.navLog.joinToString("\n") + "\n--- thô đủ trường ---\n" + SA.navDump.joinToString("\n")))
            Notice.show(ctx, L.tr("Đã sao chép ${SA.navLog.size} dòng."))
        }
        Divider(12.dp, 10.dp)
        // đọc chữ trên màn hình
        T("Đọc chữ trên màn hình", 13, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Hint("Bấm Bắt đầu, mở app dẫn đường vài giây rồi quay lại đây. Chữ chỉ đọc trên máy, không gửi đi đâu, tự tắt sau 5 phút.", 12)
        Kv("Đang đọc thử", if (SA.screenOn.value) "Có" else "Không")
        Kv("Đọc được", if (SA.screenInfo.value.isEmpty()) "Chưa có" else SA.screenInfo.value)
        Kv("App đọc gần nhất", if (SA.screenPkg.value.isEmpty()) "Chưa có" else SA.screenPkg.value)
        if (SA.screenLines.isEmpty()) T("Chưa đọc được chữ nào.", 12, color = Grey)
        for (line in SA.screenLines.take(80)) {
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
            OutlineBtn(if (SA.screenOn.value) "Dừng đọc" else "Bắt đầu đọc", Modifier.weight(1f)) {
                if (SA.screenOn.value) SA.screenOn.value = false
                else { SA.screenUntil = System.currentTimeMillis() + 300_000; SA.screenLines.clear(); SA.screenOn.value = true }
            }
            OutlineBtn("Sao chép để gửi", Modifier.weight(1f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("SK Light", "SK Light ${S.VER}, chữ trên màn hình (${SA.screenPkg.value}):\n" + SA.screenLines.joinToString("\n")))
                Notice.show(ctx, L.tr("Đã sao chép ${SA.screenLines.size} dòng."))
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
        Kv("Trạng thái kết nối", Upg.connLine(Demo.on.value, S.conn.value))
        Kv("Tên thiết bị", if (S.devName.value.isEmpty()) "—" else S.devName.value)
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
        MicIconRow()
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
        ResetBoxRow()
    }
    Card {
        if (BuildConfig.PLAY) Feature(Icons.Filled.SystemUpdate, "Phiên bản", "Đang dùng ${S.VER} · cập nhật qua CH Play") { try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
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
                if (Upg.pwOk(pw.trim(), BuildConfig.DEV_HASH)) { S.dev.value = true; askPw = false; Notice.show(ctx, L.tr("Đã bật chế độ nghiên cứu.")) } else pwErr = true
            }) { T("Mở", 14, FontWeight.Bold, color = Pink) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { askPw = false }) { T("Hủy", 14, color = Grey) } }
    )
}





