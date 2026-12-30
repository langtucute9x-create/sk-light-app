package vn.sklight.app

import androidx.compose.ui.text.style.TextAlign

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt



@Composable
fun BoxTestPage() {
    X.ver.intValue
    DisposableEffect(Unit) { onDispose { S.stopFlash() } }
    BackRow(20, "Khu kiểm tra")
    Card {
        GroupTitle(Icons.Filled.BluetoothSearching, "Thử hộp phụ", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Chạm một hộp phụ: đèn của hộp đó nháy, thợ nhìn xem hộp gắn ở cửa nào. Chạm lần nữa để bỏ chọn.", 12)
        Spacer(Modifier.height(10.dp))
        Grid((1..S.nBox().coerceAtLeast(1)).toList(), 2, 8.dp) { n, m ->
            val on = S.pickBox.intValue == n
            val p = S.boxPos[n - 1]
            val where = S.posName(p)
            Chip("Hộp phụ $n · $where", on, m, 52.dp, 12) {
                if (!S.connected.value) Notice.show(SA.app, L.tr("Chưa kết nối hộp đèn.")) else S.flashBox(n)
            }
        }
        Spacer(Modifier.height(8.dp))
        T(if (S.pickBox.intValue in 1..4) "Hộp phụ ${S.pickBox.intValue} đang được chọn để nháy." else "Chưa chọn hộp nào.", 12, FontWeight.SemiBold, SubTxt)
    }
}

/** Trang Nâng cấp phần mềm CAN (tệp .upg) cho hộp Pocket Link. 14/12/2026: chủ dự án cho đưa ra bản chính thức (Cài đặt > Lắp đặt). */
@Composable
fun UpgradePage() {
    val ctx = LocalContext.current
    var kind by remember { mutableIntStateOf(0) }                 // 0 CAN, 1 RF
    var logOpen by remember { mutableStateOf(true) }
    var ask by remember { mutableStateOf(false) }
    var radarAsk by remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Iap.busy) { view.keepScreenOn = Iap.busy; onDispose { view.keepScreenOn = false } }
    // app chưa đọc được loại xe thì hỏi lại ngay khi mở trang, để nạp xong còn đặt lại được (thử máy thật 23/12/2026)
    LaunchedEffect(S.connected.value) { if (S.connected.value && X.carCur < 0 && !S.commonBox() && !S.txt.value && !Iap.active()) S.ble.send(Protocol.query(0x0F)) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri: android.net.Uri? ->
        if (uri != null) {
            val name = try {
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && i >= 0) c.getString(i) else uri.lastPathSegment ?: ""
                } ?: (uri.lastPathSegment ?: "")
            } catch (e: Exception) { uri.lastPathSegment ?: "" }
            val data = try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (e: Exception) { null }
            if (data == null || data.size > 4 * 1024 * 1024) { Iap.setFile(name, null); Notice.show(ctx, L.tr("Không đọc được tệp này.")) } else Iap.setFile(name, data)
        }
    }
    val can = kind == 0 && !S.commonBox()
    val upg = Iap.fileName.lowercase().endsWith(".upg")
    BackRow(8, "Cài đặt nhà máy")
    Card {
        GroupTitle(Icons.Filled.SystemUpdate, "Nâng cấp phần mềm", 16)
        Spacer(Modifier.height(10.dp))
        T("Loại nâng cấp", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (!S.commonBox()) Chip("Nâng cấp CAN", kind == 0, Modifier.weight(1f), 44.dp, 13) { if (!Iap.busy) kind = 0 }
            if (S.dev.value || S.commonBox()) Chip("Nâng cấp RF", kind == 1 || S.commonBox(), Modifier.weight(1f), 44.dp, 13) { if (!Iap.busy) kind = 1 }
        }
    }
    Card {
        GroupTitle(Icons.Filled.Info, "Thông tin thiết bị", 16)
        Spacer(Modifier.height(6.dp))
        DeviceInfoRows()
        if (can) { Spacer(Modifier.height(6.dp)); OutlineBtn("Đọc phiên bản CAN", Modifier.fillMaxWidth()) { if (!Iap.busy) Iap.askVersions() } }
    }
    Card {
        GroupTitle(Icons.Filled.Folder, "Tệp nâng cấp", 16)
        Spacer(Modifier.height(10.dp))
        FillBtn("Chọn tệp", Icons.Filled.Folder, Pink, Modifier.fillMaxWidth()) { if (!Iap.busy) try { pick.launch(arrayOf("*/*")) } catch (e: Exception) { Notice.show(ctx, L.tr("Máy không có trình chọn file.")) } }
        if (Iap.fileName.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Kv("Đã chọn", Iap.fileName) }
        if (can && Iap.fileName.isNotEmpty() && !upg) Hint("Nâng cấp CAN cần tệp đuôi .upg.", 11)
    }
    if (can) Card {
        GroupTitle(Icons.Filled.CloudDownload, "Firmware trên máy chủ", 16)
        Spacer(Modifier.height(6.dp))
        val off = FwUpdate.offer.value
        val have = FwUpdate.known(X.mac)
        Kv("Bản dựng đã biết của hộp", if (have > 0) "$have" else "Chưa rõ")
        if (off != null) {
            Kv("Bản mới", "${off.name} (bản dựng ${off.build})")
            if (off.notes.isNotBlank()) Hint(off.notes, 11)
            Spacer(Modifier.height(6.dp))
            val p = FwUpdate.progress.intValue
            FillBtn(if (p in 0..100) "Đang tải… $p%" else "Tải bản ${off.name}", Icons.Filled.CloudDownload, Pink, Modifier.fillMaxWidth()) { if (!Iap.busy && S.speedKmh.floatValue < 3f) FwUpdate.download() }
            if (FwUpdate.msg.value.isNotEmpty()) { Spacer(Modifier.height(6.dp)); T(FwUpdate.msg.value, 12, color = Pink) }
        } else FwUpdate.loaded?.let { if (Iap.fileName == it.id + ".upg") Kv("Đã tải sẵn", "${it.name} (bản dựng ${it.build})") }
        Spacer(Modifier.height(6.dp))
        OutlineBtn(if (FwUpdate.checking.value) "Đang kiểm tra…" else "Kiểm tra firmware mới", Modifier.fillMaxWidth()) { FwUpdate.fetch(true) }
        Spacer(Modifier.height(4.dp))
        Hint("App chỉ đưa ra bản đúng Mã CAN của hộp và kiểm tra tệp trước khi nạp. Tải xong vẫn phải bấm Bắt đầu nâng cấp bên dưới.", 11)
    }
    Card {
        if (can) {
            if (S.dev.value) SwitchRow("Nạp kiểu cũ (chậm)", "Mặc định app nạp nhanh. Chỉ bật mục này khi nạp nhanh bị lỗi giữa chừng, rồi nạp lại (khoảng 12 phút).", !Iap.fast) { if (!Iap.busy) Iap.fast = !it }
            if (Iap.busy) OutlineBtn("Dừng", Modifier.fillMaxWidth()) { Iap.cancel() }
            else Chip("Bắt đầu nâng cấp", S.connected.value && Iap.hasFile() && upg, Modifier.fillMaxWidth(), 48.dp, 14) {
                if (!S.connected.value) Notice.show(ctx, L.tr("Chưa kết nối hộp đèn."))
                else if (!Iap.hasFile() || !upg) Notice.show(ctx, L.tr("Hãy chọn tệp .upg trước."))
                else if (S.speedKmh.floatValue >= 3f) Notice.show(ctx, L.tr("Xe đang chạy. Dừng xe rồi mới nạp."))
                // 1.4.263: tệp hỏng, thân lẻ byte hoặc khác dòng hộp thì không cho nạp; chế độ nghiên cứu vẫn nạp được nhưng thấy cảnh báo trong hộp hỏi
                else if (!S.dev.value && Iap.fileProblem() != null) { val p = Iap.fileProblem() ?: ""; Iap.status = "Không nạp tệp này: $p"; Notice.show(ctx, p) }
                else if (S.blk == null || S.blkBit(0, 0x04)) radarAsk = true      // app SK Ambient Light bắt tắt công tắc radar trước khi nạp
                else ask = true
            }
            if (Iap.progress.intValue >= 0) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(ChipBg)) {
                    Box(Modifier.fillMaxWidth(Iap.progress.intValue / 100f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Pink))
                }
            }
            if (Iap.status.isNotEmpty()) { Spacer(Modifier.height(8.dp)); T(Iap.status, 13, FontWeight.SemiBold) }
            Spacer(Modifier.height(6.dp))
            Hint("Trong lúc nạp: giữ app mở, không tắt máy xe, không ngắt Bluetooth. App kiểm tệp trước khi nạp (tệp hỏng, thân lẻ byte, khác dòng hộp thì không cho nạp); khi app chưa đọc được Mã CAN của hộp thì phải tự kiểm tên tệp khớp chữ cái dòng (T, U…).", 11)
            Spacer(Modifier.height(6.dp))
            Hint("Nạp xong app tự ngắt rồi nối lại hộp sau khoảng 15 giây. Không cần thoát trang hay nối lại Bluetooth bằng tay.", 11)
        } else {
            Chip("Bắt đầu nâng cấp", false, Modifier.fillMaxWidth(), 48.dp, 14) { Notice.show(ctx, L.tr("Chưa làm được nâng cấp RF trong app này.")) }
            Spacer(Modifier.height(6.dp))
            Hint("Nâng cấp RF (tệp .ufw của chip Bluetooth) cần bộ thư viện riêng của hãng chip, app này chưa có. Dùng app cũ cho việc này.", 11)
        }
    }
    Card {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable { logOpen = !logOpen }, verticalAlignment = Alignment.CenterVertically) {
            T("Nhật ký nâng cấp", 15, FontWeight.Bold, modifier = Modifier.weight(1f))
            T(if (logOpen) "Thu gọn" else "Mở rộng", 13, FontWeight.SemiBold, Pink)
        }
        if (logOpen) {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().heightIn(min = 140.dp).clip(RoundedCornerShape(Theme.r(8))).background(Color(0xFF202020)).padding(12.dp)) {
                if (Iap.log.isEmpty()) T("Chưa có nhật ký", 13, color = Color(0xFF6CC070))
                for (l in Iap.log.take(60)) T(l, 12, color = Color(0xFF6CC070))
            }
            Spacer(Modifier.height(8.dp))
            OutlineBtn("Sao chép nhật ký", Modifier.fillMaxWidth()) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("iap", "SK Light ${S.VER}, nâng cấp CAN (mới nhất ở trên):\n" + Iap.log.joinToString("\n")))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
        }
    }
    if (radarAsk) AlertDialog(
        onDismissRequest = { radarAsk = false },
        title = { T("Tắt Cảnh báo radar trước khi nạp", 16, FontWeight.ExtraBold) },
        text = {
            Column {
                T(if (S.blk == null) "Chưa đọc được cài đặt Đèn thích ứng môi trường của hộp, nên chưa biết công tắc Cảnh báo radar đang bật hay tắt." else "Công tắc Cảnh báo radar trong Đèn thích ứng môi trường đang bật.", 13, FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                T("App SK Ambient Light yêu cầu tắt công tắc này rồi mới cho nạp. Hãy tắt, nạp xong thì bật lại.", 13, color = Grey)
            }
        },
        confirmButton = { TextButton(onClick = { radarAsk = false; S.subPage.intValue = 9 }) { T("Tới Đèn thích ứng môi trường", 14, FontWeight.Bold, color = Pink) } },
        dismissButton = { TextButton(onClick = { radarAsk = false; ask = true }) { T("Vẫn nạp", 14, color = Grey) } }
    )
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { T("Nạp phần mềm CAN vào hộp?", 16, FontWeight.ExtraBold) },
        text = {
            Column {
                T("Tệp: ${Iap.fileName}", 13, FontWeight.Bold)
                if (X.canModel.isNotEmpty()) T("Mã CAN của hộp: ${X.canModel}", 13)
                Iap.fileProblem()?.let { Spacer(Modifier.height(8.dp)); T("CẢNH BÁO: $it", 13, FontWeight.Bold, Color(0xFFF44336)) }
                Spacer(Modifier.height(8.dp))
                T("Nạp sai tệp hoặc mất điện giữa chừng có thể làm hộp không chạy được. Chỉ nạp khi chắc tệp đúng loại hộp, xe đang cấp điện ổn định và điện thoại ở gần hộp.", 13, color = Grey)
            }
        },
        confirmButton = { TextButton(onClick = { ask = false; Iap.start() }) { T("Nạp", 14, FontWeight.Bold, color = Pink) } },
        dismissButton = { TextButton(onClick = { ask = false }) { T("Hủy", 14, color = Grey) } }
    )
}

/** Các trang kiểm tra / thử nghiệm, chỉ có ở chế độ nghiên cứu. */
val TEST_PAGES = intArrayOf(3, 10, 16, 20, 21, 22, 23, 26)

// ===================== KHU KIỂM TRA (chỉ chế độ nghiên cứu) =====================
@Composable
fun TestHubPage() {
    BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.Science, "Khu kiểm tra", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Mọi trang thử nghiệm, đo đạc của kỹ thuật gom ở đây. Chỉ hiện ở chế độ nghiên cứu.", 12)
    }
    Card {
        SetTitle(Icons.Filled.Info, "Đọc từ hộp")
        Feature(Icons.Filled.Speed, "Trạng thái xe trực tiếp", "Tốc độ, số, cửa, dây an toàn. Cần firmware MG5 v5j trở lên") { S.subPage.intValue = 23 }
        Feature(Icons.Filled.Info, "Thông tin chẩn đoán", "ACC, đèn xe, cảnh báo đang chạy") { S.subPage.intValue = 10 }
        if (!S.commonBox()) Feature(Icons.Filled.Receipt, "Ghi lịch sử xe", if (GhiXe.on) "Đang ghi ${GhiXe.count} dòng" else "Khóa, mở khóa, cửa, lệnh chào. Gửi file") { S.subPage.intValue = 26 }
        Feature(Icons.Filled.Receipt, "Nhật ký khung và ghi dài trên xe", if (X.recOn) "Đang ghi ${X.recCount} dòng" else "") { S.subPage.intValue = 21 }
    }
    Card {
        SetTitle(Icons.Filled.Science, "Thử")
        Feature(Icons.Filled.BluetoothSearching, "Thử hộp phụ", "") { S.subPage.intValue = 16 }
        Feature(Icons.Filled.Science, "Thử chế độ tự tạo", "") { S.subPage.intValue = 3 }
        Feature(Icons.Filled.Navigation, "Đọc app dẫn đường", "Thông báo, chữ trên màn hình, ảnh mẫu") { S.subPage.intValue = 22 }
    }
}

@Composable
fun RxLogPage() {
    X.ver.intValue
    BackRow(20, "Khu kiểm tra")
    RxLogCard()
}

@Composable
private fun RxLogCard() {
    val ctx = LocalContext.current
    Card {
        T("Hộp gửi về (40 khung gần nhất)", 15, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        T("Bấm nút đổi chế độ trên hộp, chờ vài giây rồi bấm Sao chép nhật ký để gửi.", 12, color = SubTxt)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            OutlineBtn("Sao chép nhật ký", Modifier.weight(1.4f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("rx", "SK Light ${S.VER}, hộp gửi về (mới nhất ở trên):\n" + X.rxLog.joinToString("\n")))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
            OutlineBtn("Xóa hết", Modifier.weight(1f)) { X.rxLog.clear() }
        }
        Spacer(Modifier.height(8.dp))
        for (l in X.rxLog) T(l, 11, color = SubTxt)
    }
    Card {
        T("Ghi dài khung thô (đo trên xe)", 15, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        T("Ghi mọi khung hộp gửi về, kèm giờ tới mili giây, tối đa ${X.REC_MAX} dòng. Bấm Bắt đầu ghi, bấm nút đánh dấu ngay trước mỗi thao tác trên xe, xong thì Dừng rồi Sao chép. App chỉ ghi, không gửi thêm gì cho hộp.", 12, color = SubTxt)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (X.recOn) OutlineBtn("Dừng ghi", Modifier.weight(1f)) { X.recStop() }
            else FillBtn("Bắt đầu ghi", Icons.Filled.Refresh, Pink, Modifier.weight(1f)) { if (!S.connected.value) Notice.show(ctx, L.tr("Chưa kết nối hộp đèn.")) else X.recStart() }
            OutlineBtn("Sao chép bản ghi", Modifier.weight(1f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("rec", "SK Light ${S.VER}, ghi dài khung thô (cũ nhất ở trên), Mã CAN ${X.canModel}:\n" + X.recText()))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
        }
        Spacer(Modifier.height(6.dp))
        Kv("Số dòng đã ghi", "${X.recCount}" + if (X.recCount >= X.REC_MAX) " (đầy)" else "")
        if (X.recOn) {
            Spacer(Modifier.height(6.dp))
            Grid(listOf("Nền", "Xi-nhan trái", "Xi-nhan phải", "Hazard", "Mở cửa tài", "Đóng cửa", "Số R", "Số P", "Phanh tay", "Đèn demi", "ACC bật", "ACC tắt"), 3) { name, m -> Chip(name, false, m, 40.dp, 12) { X.recMark(name) } }
        }
    }
}


@Composable
fun ExtraPage(sp: Int) {
    X.ver.intValue
    // trang kiểm tra / thử nghiệm: chỉ mở ở chế độ nghiên cứu
    // (bản không có Khu kiểm tra thì trang chẩn đoán 10 mở từ mục Lắp đặt)
    if (!coTrangAndroid(sp, Cong.ban) || (sp in TEST_PAGES && !S.dev.value && co(TinhNang.KHU_KIEM_TRA))) { LaunchedEffect(sp) { S.subPage.intValue = 0 }; return }
    LaunchedEffect(sp) { if (!S.txt.value) { S.refreshBlocks(); S.ble.send(Protocol.query(0x03)) } }      // 1.4.208: không gửi lệnh hỏi của Pocket Link sang hộp ATW / RCH
    if (!trangConChung(sp)) when (sp) {
        13 -> ActivationPage(false)
        16 -> BoxTestPage()
        17 -> UpgradePage()
        18 -> GreetPage()
        19 -> FaultCheckPage()
        20 -> TestHubPage()
        21 -> RxLogPage()
        22 -> NavTestPage()
        25 -> IdleSettingsPage()
        26 -> GhiXePage()
        else -> DiagPage()
    }
}
