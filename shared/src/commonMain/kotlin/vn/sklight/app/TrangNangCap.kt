package vn.sklight.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Trình chọn tệp của máy: nhận việc cần làm khi chọn xong (tên tệp, nội dung hoặc null khi đọc không được), trả về hàm mở trình chọn. */
var chonTep: @Composable ((String, ByteArray?) -> Unit) -> (() -> Unit) = { {} }

/** Trang Nâng cấp phần mềm CAN (tệp .upg) cho hộp Pocket Link. 14/12/2026: chủ dự án cho đưa ra bản chính thức (Cài đặt > Lắp đặt). */
@Composable
fun UpgradePage() {
    var kind by remember { mutableIntStateOf(if (NapRf.hopChiRf()) 1 else 0) }                 // 0 CAN, 1 RF
    var logOpen by remember { mutableStateOf(true) }
    var ask by remember { mutableStateOf(false) }
    var radarAsk by remember { mutableStateOf(false) }
    var rfAsk by remember { mutableStateOf(false) }
    val dangNap = Iap.busy || NapRf.busy
    DisposableEffect(dangNap) { may.giuManSang(dangNap); onDispose { may.giuManSang(false) } }
    // app chưa đọc được loại xe thì hỏi lại ngay khi mở trang, để nạp xong còn đặt lại được (thử máy thật 23/12/2026)
    LaunchedEffect(S.connected.value) { if (S.connected.value && X.carCur < 0 && !S.commonBox() && !S.txt.value && !Iap.active()) S.ble.send(Protocol.query(0x0F)) }
    val pick = chonTep { ten, data ->
        if (data == null || data.size > 4 * 1024 * 1024) { Iap.setFile(ten, null); Notice.show(L.tr("Không đọc được tệp này.")) } else Iap.setFile(ten, data)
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
            if (!S.commonBox()) Chip("Nâng cấp CAN", kind == 0, Modifier.weight(1f), 44.dp, 13) { if (!Iap.busy && !NapRf.busy) kind = 0 }
            if (S.dev.value || S.commonBox()) Chip("Nâng cấp RF", kind == 1 || S.commonBox(), Modifier.weight(1f), 44.dp, 13) { if (!Iap.busy && !NapRf.busy) kind = 1 }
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
        FillBtn("Chọn tệp", Icons.Filled.Folder, Pink, Modifier.fillMaxWidth()) { if (!Iap.busy && !NapRf.busy) pick() }
        if (Iap.fileName.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Kv("Đã chọn", Iap.fileName) }
        if (can && Iap.fileName.isNotEmpty() && !upg) Hint("Nâng cấp CAN cần tệp đuôi .upg.", 11)
        if (!can && Iap.fileName.isNotEmpty() && !NapRf.laUfw(Iap.fileName)) Hint("Nâng cấp RF cần tệp đuôi .ufw.", 11)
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
                if (!S.connected.value) Notice.show(L.tr("Chưa kết nối hộp đèn."))
                else if (!Iap.hasFile() || !upg) Notice.show(L.tr("Hãy chọn tệp .upg trước."))
                else if (S.speedKmh.floatValue >= 3f) Notice.show(L.tr("Xe đang chạy. Dừng xe rồi mới nạp."))
                // 1.4.263: tệp hỏng, thân lẻ byte hoặc khác dòng hộp thì không cho nạp; chế độ nghiên cứu vẫn nạp được nhưng thấy cảnh báo trong hộp hỏi
                else if (!S.dev.value && Iap.fileProblem() != null) { val p = Iap.fileProblem() ?: ""; Iap.status = "Không nạp tệp này: $p"; Notice.show(p) }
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
            if (!NapRf.busy) Chip("Bắt đầu nâng cấp", NapRf.chan() == null, Modifier.fillMaxWidth(), 48.dp, 14) { val p = NapRf.chan(); if (p != null) Notice.show(L.tr(p)) else rfAsk = true }
            if (NapRf.progress.intValue >= 0) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(ChipBg)) {
                    Box(Modifier.fillMaxWidth(NapRf.progress.intValue / 100f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Pink))
                }
            }
            if (NapRf.status.isNotEmpty()) { Spacer(Modifier.height(8.dp)); T(NapRf.status, 13, FontWeight.SemiBold) }
            Spacer(Modifier.height(6.dp))
            if (NapRf.batDau != null) {
                Hint("Đang thử nghiệm, chưa nạp trên hộp thật. Chỉ nạp vào hộp dùng để thử.", 11)
                Spacer(Modifier.height(6.dp))
                Hint("Trong lúc nạp: giữ app mở, để điện thoại sát hộp, không tắt nguồn hộp, không tắt Bluetooth. Giữa chừng hộp tự khởi động lại một lần, app tự tìm lại hộp rồi nạp tiếp.", 11)
            } else Hint("Nâng cấp RF (tệp .ufw của chip Bluetooth) cần bộ thư viện riêng của hãng chip, app này chưa có. Dùng app cũ cho việc này.", 11)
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
                may.saoChep("iap", "SK Light ${S.VER}, nâng cấp (mới nhất ở trên):\n" + Iap.log.joinToString("\n"))
                Notice.show(L.tr("Đã sao chép"))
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
    if (rfAsk) AlertDialog(
        onDismissRequest = { rfAsk = false },
        title = { T("Nạp phần mềm RF vào hộp?", 16, FontWeight.ExtraBold) },
        text = {
            Column {
                T("Tệp: ${Iap.fileName}", 13, FontWeight.Bold)
                if (X.rfModel.isNotEmpty()) T("Mã RF của hộp: ${X.rfModel}", 13)
                Spacer(Modifier.height(8.dp))
                T("Nạp sai tệp hoặc mất điện giữa chừng có thể làm hộp mất Bluetooth. Chỉ nạp khi chắc tệp đúng loại hộp, hộp đang được cấp điện ổn định và điện thoại để sát hộp.", 13, color = Grey)
            }
        },
        confirmButton = { TextButton(onClick = { rfAsk = false; if (NapRf.chan() == null) NapRf.batDau?.invoke() }) { T("Nạp", 14, FontWeight.Bold, color = Pink) } },
        dismissButton = { TextButton(onClick = { rfAsk = false }) { T("Hủy", 14, color = Grey) } }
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
