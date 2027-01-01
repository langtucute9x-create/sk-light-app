package vn.sklight.app

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/** Bảng màu, phông và cỡ chữ chung cho cả app. */
@Composable
fun GiaoDien(noiDung: @Composable () -> Unit) {
    val scheme = if (Theme.dark) darkColorScheme(primary = Pink, surface = CardBg, surfaceContainerHigh = CardBg, onSurface = Txt, onSurfaceVariant = SubTxt)
    else lightColorScheme(primary = Pink)
    // Nhiều màn hình ô tô đặt cỡ chữ hệ thống rất lớn (1,3–1,6 lần) làm chữ tràn khỏi ô. App có mục "Cỡ chữ" riêng nên chỉ nhận tối đa 1,15 lần từ máy.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1.15f))) { MaterialTheme(colorScheme = scheme, content = noiDung) }
}

/** Một trang của menu: cách xếp ở màn dọc và ở màn ngang ([ngang] nhận bề rộng cột trái và bề rộng dùng được, dp). */
class TrangRieng(val doc: @Composable () -> Unit, val ngang: @Composable ColumnScope.(Dp, Float) -> Unit)

/** Chỗ cắm những phần mỗi máy có riêng. iPhone để trống phần nào thì phần đó ẩn hẳn. */
class PhanRieng(
    val trangDanDuong: TrangRieng? = null,
    val trangTrangThai: TrangRieng? = null,
    /** Lúc này có hiện trang Trạng thái xe không. */
    val coTrangThai: () -> Boolean = { true },
    val trangCaiDat: TrangRieng? = null,
    val trangSkDriver: TrangRieng? = null,
    val nutMic: (@Composable (Int) -> Unit)? = null,
    val nutChiaDoi: (@Composable (Int) -> Unit)? = null,
    /** Màn hình chờ; tham số: đang ở màn ngang. */
    val manCho: (@Composable (Boolean) -> Unit)? = null,
    /** Các dòng báo trên cùng: có bản mới, thiếu quyền. */
    val bangTren: @Composable (Modifier) -> Unit = {},
    val hangNhom: @Composable (Modifier) -> Unit = {},
    /** Đang chạy một nhóm hộp: hàng nhóm hiện ở mọi trang. */
    val nhomDangChay: () -> Boolean = { false },
    val bangGiong: @Composable (Modifier) -> Unit = {},
    /** Lớp nằm trên các trang: chọn app chia đôi, bảng giọng nói. */
    val lopTren: @Composable BoxScope.() -> Unit = {},
    /** Đã nối hộp nhưng máy này còn phải nhập mã hoặc điền thông tin bảo hành. */
    val canNhapMa: () -> Boolean = { false },
    val trangNhapMa: @Composable () -> Unit = {},
    /** Trang con không được tự đóng khi mất kết nối (đang nạp phần mềm hộp). */
    val giuTrang: (Int) -> Boolean = { false },
)

fun cacMuc(r: PhanRieng): List<MucMenu> = listOfNotNull(
    MucMenu(0, "Đèn", Icons.Outlined.Lightbulb),
    MucMenu(1, "Chào mừng", Icons.Filled.PanTool),
    if (r.trangDanDuong != null) MucMenu(2, "Dẫn đường", Icons.Filled.Navigation) else null,
    if (r.trangTrangThai != null && r.coTrangThai()) MucMenu(5, "Trạng thái xe", Icons.Filled.DirectionsCar) else null,
    if (r.trangCaiDat != null) MucMenu(3, "Cài đặt", Icons.Filled.Settings) else null,
    if (r.trangSkDriver != null) MucMenu(4, "Khoảng cách", Icons.Filled.DirectionsCar) else null,
)

/** Trang kế bên khi vuốt: [buoc] 1 = sang phải, -1 = sang trái; hết trang thì đứng yên. */
fun trangKe(muc: List<MucMenu>, tab: Int, buoc: Int): Int {
    val i = muc.indexOfFirst { it.so == tab }
    return if (i < 0) muc[0].so else muc[(i + buoc).coerceIn(0, muc.size - 1)].so
}

/** Bề rộng (dp) bị tai thỏ iPhone chiếm khi nằm ngang: phải trừ đi thì số cột mới đúng. Android tính theo cả màn hình như cũ. */
@Composable
private fun leTaiTho(): Int {
    if (!laIphone) return 0
    val d = LocalDensity.current; val w = WindowInsets.safeDrawing; val h = LocalLayoutDirection.current
    return ((w.getLeft(d, h) + w.getRight(d, h)) / d.density).toInt()
}

/** Toàn bộ khung app: menu, nền, các trang, bảng chọn hộp đèn, dòng thông báo. [rongDp] x [caoDp] = cỡ màn hình. */
@Composable
fun KhungApp(rieng: PhanRieng, ngang: Boolean, rongDp: Int, caoDp: Int, tabDau: Int = 0) {
    var tab by remember { mutableIntStateOf(tabDau) }
    InfoBtn.on = tab == 1
    var pickDev by remember { mutableStateOf(false) }
    val muc by remember(rieng) { derivedStateOf(structuralEqualityPolicy()) { cacMuc(rieng) } }
    // đang xem trang xe mà đổi sang hộp không có CAN (hoặc mất kết nối): trang biến mất khỏi menu thì về trang Đèn
    LaunchedEffect(muc) { if (muc.none { it.so == tab }) tab = 0 }
    val frame = Modifier.fillMaxSize().appBg().then(if (laIphone) Modifier.safeDrawingPadding() else Modifier.systemBarsPadding())
    LaunchedEffect(S.pickNow.value) { if (S.pickNow.value) { S.pickNow.value = false; S.ble.scan(); pickDev = true } }
    // đã nối hộp đèn mà máy chưa kích hoạt: ba trang điều khiển nhường chỗ cho trang nhập mã, Cài đặt vẫn mở được
    // Lệnh 724: mã đúng nhưng chưa điền thông tin khách thì bảng thông tin hiện thay trang điều khiển tới khi điền hoặc bấm Bỏ qua
    val nhapMa = rieng.canNhapMa()
    val lock = S.connected.value && nhapMa && !S.dev.value
    // chưa nối hộp đèn: chỉ còn Cài đặt cơ bản, để người ngoài không xem được tính năng của app
    val gated = (!S.connected.value || nhapMa) && !S.dev.value          // chưa nối hộp hoặc chưa nhập mã kích hoạt
    val unplugged = !S.connected.value && !S.dev.value   // chế độ nghiên cứu mở hết, kể cả khi chưa nối hộp
    LaunchedEffect(S.subPage.intValue) { if (S.subPage.intValue == 13 && tab != 3) tab = 3 }
    // lệnh giọng nói "mở trang …": chuyển trang rồi xóa yêu cầu
    LaunchedEffect(S.goTab.intValue) { val g = S.goTab.intValue; if (g in 0..3) { if (muc.any { it.so == g }) tab = g; S.goTab.intValue = -1 } }
    LaunchedEffect(gated, S.subPage.intValue) { if (gated && S.subPage.intValue !in intArrayOf(0, 1, 2, 12, 13, 19) && !(S.dev.value && S.subPage.intValue == 11) && !rieng.giuTrang(S.subPage.intValue)) S.subPage.intValue = 0 }      // 1.4.263: đang nạp thì giữ trang Nâng cấp
    CompositionLocalProvider(LocalCompact provides ngang, LocalCaoMan provides caoDp) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); S.lastTouch = gio() } }
    }.pointerInput(muc) {
        // vuốt trái / phải ở vùng trống để chuyển trang menu (1.4.108). Thanh trượt, hàng bối cảnh, vòng màu tự xử lý thao tác kéo của mình nên không bị ảnh hưởng.
        var sum = 0f
        detectHorizontalDragGestures(
            onDragStart = { sum = 0f }, onDragCancel = { sum = 0f },
            onDragEnd = {
                if (!S.idleShow.value && S.subPage.intValue == 0 && kotlin.math.abs(sum) > 70.dp.toPx()) tab = trangKe(muc, tab, if (sum < 0) 1 else -1)
                sum = 0f
            }
        ) { _, dx -> sum += dx }
    }) {
    if (S.idleShow.value && rieng.manCho != null) rieng.manCho.invoke(ngang) else
    if (ngang) {
        // màn ngang (màn hình ô tô): nội dung chia hai cột cuộn riêng; menu nằm trên (mặc định) hoặc thành cột bên trái (chọn ở Cài đặt giao diện)
        val topMenu = S.menuTop.value
        val low = caoDp < 420              // màn xe thấp: hàng menu trên nhỏ lại cho đỡ tốn chỗ
        val roomy = caoDp >= 520
        val mid = !roomy && caoDp >= 430
        val sideW = if (topMenu) 0 else if (roomy) 70 else if (mid) 64 else 54
        val avail = rongDp - leTaiTho() - 24 - (if (topMenu) 0 else sideW + 12)
        val leftW = (avail * 0.43f).coerceIn(346f, 392f)
        val cols = if (avail - leftW - 12f >= 470f) 4 else 3
        val body: @Composable ColumnScope.() -> Unit = {
            rieng.bangTren(Modifier)
            if (tab == 0 || rieng.nhomDangChay()) rieng.hangNhom(Modifier)
            if (!gated) Strip()
            if (!gated) rieng.bangGiong(Modifier)
            key(tab, S.subPage.intValue, lock) {
              androidx.compose.runtime.CompositionLocalProvider(LocalScrollKey provides (if (S.subPage.intValue == 0) "t$tab" else null)) {
                if (unplugged && tab != 3) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Column(Modifier.widthIn(max = 460.dp).fillMaxWidth()) { PlugCard() } }
                else if (lock && tab != 3) WideOne { rieng.trangNhapMa() }
                else if (S.txt.value && S.connected.value && tab == 0) TwoCol(leftW.dp, { PlugCard(); TxMain(); TxEffects(cols.coerceAtMost(3)) }, { TxModes(if (cols >= 4) 4 else 3) })
                else if (S.txt.value && S.connected.value && tab == 1) WideOne { TxWelcome() }
                else when (tab) {
                    0 -> TwoCol(leftW.dp, { PlugCard(); SceneRow(); LedMain(); EffectTuneCard() }, { LedEffects(cols, false) })
                    1 -> TwoCol(leftW.dp, { WelcomeTop() }, { WelcomeDiagram() })
                    2 -> rieng.trangDanDuong?.ngang?.invoke(this, leftW.dp, avail.toFloat())
                    4 -> rieng.trangSkDriver?.ngang?.invoke(this, leftW.dp, avail.toFloat())
                    5 -> rieng.trangTrangThai?.ngang?.invoke(this, leftW.dp, avail.toFloat())
                    else -> rieng.trangCaiDat?.ngang?.invoke(this, leftW.dp, avail.toFloat())
                }
              }
            }
        }
        if (topMenu) Column(frame.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Menu trên: logo, nguồn, các trang (có tên), nút mở màn hình chờ, nút mic to ở góc phải
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LogoMark(if (low) 34.dp else 42.dp)
                PowerBtn(if (low) 42 else 52)
                Tabs(tab, muc, Modifier.weight(1f), if (low) 38 else 46, true) { tab = it; S.subPage.intValue = 0 }
                rieng.nutChiaDoi?.invoke(if (low) 42 else 52)
                if (!gated && rieng.manCho != null) IdleBtn(if (low) 42 else 52)
                if (L.cur.intValue == 0 && !gated) rieng.nutMic?.invoke(if (low) 46 else 60)
            }
            body()
        } else Row(frame.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Menu trái: nguồn ở trên cùng, các trang, nút mở màn hình chờ; nút mic to ở góc dưới, logo nhỏ dưới cùng
            Column(Modifier.width(sideW.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PowerBtn(if (roomy) 56 else 46)
                TabsV(tab, muc, roomy) { tab = it; S.subPage.intValue = 0 }
                if (roomy || mid) { rieng.nutChiaDoi?.invoke(if (roomy) 56 else 46); if (!gated && rieng.manCho != null) IdleBtn(if (roomy) 56 else 46) }
                Spacer(Modifier.weight(1f))
                if (L.cur.intValue == 0 && !gated) rieng.nutMic?.invoke(if (roomy) 66 else if (mid) 60 else 46)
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
                Tabs(tab, muc, Modifier.weight(1f), 30) { tab = it; S.subPage.intValue = 0 }
                if (L.cur.intValue == 0 && !gated && rieng.nutMic != null) { Spacer(Modifier.width(6.dp)); rieng.nutMic.invoke(36) }
            }
            // chấm nhỏ ở góc trên phải: xanh = đã kết nối Bluetooth với hộp đèn, xám = chưa
            Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp).size(8.dp).clip(CircleShape).background(if (S.connected.value) OkGreen else Color(0xFFB8BCC6)))
            }
            rieng.bangTren(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp))
            if (tab == 0 || rieng.nhomDangChay()) rieng.hangNhom(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
            if (!gated) Strip(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
            if (!gated) rieng.bangGiong(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
            Column(
                Modifier.weight(1f).verticalScroll(if (S.subPage.intValue == 0) ScrollMem.get("p$tab") else remember(tab, S.subPage.intValue) { ScrollState(cuonDau) }).padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (unplugged && tab != 3) PlugCard()
                else if (lock && tab != 3) rieng.trangNhapMa()
                else if (S.txt.value && S.connected.value && tab == 0) { PlugCard(); TxMain(); TxModes(); TxEffects(2) }
                else if (S.txt.value && S.connected.value && tab == 1) TxWelcome()
                else when (tab) {
                    0 -> LedPage()
                    1 -> { WelcomeTop(); WelcomeDiagram() }
                    2 -> rieng.trangDanDuong?.doc?.invoke()
                    4 -> rieng.trangSkDriver?.doc?.invoke()
                    5 -> rieng.trangTrangThai?.doc?.invoke()
                    else -> rieng.trangCaiDat?.doc?.invoke()
                }
                LogoFooter()
            }
        }
    }
    rieng.lopTren(this)
    NoticeHost(Modifier.align(Alignment.BottomCenter))
    Splash()
    }
    }
    if (pickDev) DevDialog { pickDev = false }
}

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

/** Chỗ cuộn lúc mở trang, chỉ dùng khi chụp ảnh kiểm tra. */
var cuonDau = 0

/** Nhớ vị trí cuộn của các trang chính để quay lại từ trang con không bị về đầu trang. */
object ScrollMem {
    private val m = HashMap<String, ScrollState>()
    fun get(k: String): ScrollState = m.getOrPut(k) { ScrollState(cuonDau) }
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
