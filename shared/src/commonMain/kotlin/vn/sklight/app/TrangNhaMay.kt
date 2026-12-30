package vn.sklight.app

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import kotlinx.coroutines.delay

/** Chưa đọc được cài đặt thì không gửi mò: hỏi lại hộp và báo cho người dùng. */
internal fun need() {
    S.refreshBlocks()
    Notice.show(L.tr("Chưa đọc được cài đặt từ hộp. Kiểm tra kết nối rồi thử lại."))
}

/** Các trang con cả hai máy đều có. Trả về false nếu [sp] là trang riêng của máy. */
@Composable
fun trangConChung(sp: Int): Boolean {
    when (sp) {
        5 -> PairPage()
        6 -> FlowPage()
        7 -> WelcomeColorPage()
        8 -> if (S.txt.value) TxFactoryPage() else FactoryPage()
        9 -> CarFuncPage()
        10 -> DiagPage()
        11 -> if (S.txt.value) TxCarPage() else CarModelPage()
        12 -> ManualPage()
        23 -> LiveCarPage()
        24 -> CarStatusPage(true)
        27 -> { BackRow(0, "Cài đặt"); BoxVoiceCard() }
        else -> return false
    }
    return true
}

// ===================== CÀI ĐẶT NHÀ MÁY =====================
/** 22/12/2026 (anh Sơn): thông tin hộp đầy đủ chỉ hiện trong Cài đặt nhà máy (và trang Nâng cấp), thẻ ngoài Cài đặt chỉ còn kết nối + tên. */
@Composable
fun DeviceInfoRows() {
    X.ver.intValue
    Kv("Trạng thái kết nối", Upg.connLine(Demo.on.value, if (S.connected.value) "Đã kết nối" else "Chưa kết nối"))
    Kv("Tên thiết bị", S.devName.value.ifEmpty { "—" })
    Kv("ID thiết bị", S.savedMac.ifEmpty { "—" })
    if (X.rfModel.isNotEmpty()) Kv("Phiên bản hộp", X.rfModel)
    if (!S.commonBox() && X.canModel.isNotEmpty()) Kv("Phiên bản CAN", X.canModel)
    if (!S.commonBox() && S.connected.value) Kv("Phần mềm hộp", X.fwText())
    for ((ten, ban) in Cong.banHop()) Kv(ten, ban)
    if (!S.commonBox()) Kv("Mẫu xe đang chọn", X.carName(X.carCur))
}

@Composable
fun FactoryPage() {
    X.ver.intValue; S.blkVer.intValue
    var reset by remember { mutableIntStateOf(0) }      // 0 không, 1 hỏi lần một, 2 hỏi lần hai
    BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.Build, "Cài đặt nhà máy", 16)
        Spacer(Modifier.height(6.dp))
        // Theo app gốc: bit 6 của b1 khối 0D = bản hộp ảo ảnh, 0 "Thể thao" (sport), 1 "Ánh sáng" (light & shadow).
        T("Phiên bản hộp ảo ảnh", 15, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            val known = S.fac != null
            Chip("Thể thao", known && X.facBits(0, 0x40) == 0, Modifier.weight(1f), 44.dp, 13) { if (!X.setFac(0, 0x40, 0)) need() }
            Chip("Ánh sáng", known && X.facBits(0, 0x40) != 0, Modifier.weight(1f), 44.dp, 13) { if (!X.setFac(0, 0x40, 0x40)) need() }
        }
    }
    Card {
        GroupTitle(Icons.Filled.Info, "Thông tin thiết bị", 16)
        Spacer(Modifier.height(6.dp))
        DeviceInfoRows()
    }
    Card {
        if (!S.commonBox()) Feature(Icons.Filled.DirectionsCar, "Chọn loại xe", if (X.carCur >= 0 && X.cars.isNotEmpty()) X.carName(X.carCur) else "") { S.subPage.intValue = 11 }
        Feature(Icons.Filled.BluetoothSearching, "Ghép nối hộp phụ", "") { S.subPage.intValue = 5 }
        // 14/12/2026 (chủ dự án): Nâng cấp phần mềm hộp nằm trong Cài đặt nhà máy. Chỉ hộp Pocket Link (trang này không mở cho ATW / RCH)
        if (!S.commonBox() && Cong.coTrang(17)) Feature(Icons.Filled.SystemUpdate, "Nâng cấp phần mềm hộp", "") { S.subPage.intValue = 17 }
        // 18/12/2026 (chủ dự án): bảng đồng hồ xe chuyển thành bố cục màn hình chờ "Mô phỏng xe 3D" (Cài đặt giao diện), không còn mục ở đây
    }
    Card {
        T("Đặt lại", 15, FontWeight.Bold)
        Feature(Icons.Filled.Refresh, "Khôi phục cài đặt gốc", "") {
            if (!S.connected.value) Notice.show(L.tr("Chưa kết nối hộp đèn.")) else reset = 1
        }
        if (X.resetState != 0) T(when (X.resetState) { 2 -> "Hộp báo đã khôi phục xong."; 3 -> "Hộp chưa trả lời sau 15 giây. Kiểm tra kết nối rồi xem lại cài đặt của hộp."; else -> "Đã gửi lệnh khôi phục, đang chờ hộp trả lời…" }, 12, FontWeight.SemiBold, SubTxt)
    }
    if (reset == 1) AlertDialog(
        onDismissRequest = { reset = 0 },
        title = { Text(L.tr("Khôi phục cài đặt gốc?")) },
        text = { Text(L.tr("Hộp sẽ xóa hết cài đặt: hộp phụ đã ghép, vị trí cửa, số LED, loại xe, chào mừng. Phải cài lại từ đầu.")) },
        confirmButton = { TextButton({ reset = 2 }) { Text(L.tr("Tiếp tục")) } },
        dismissButton = { TextButton({ reset = 0 }) { Text(L.tr("Hủy")) } }
    )
    if (reset == 2) AlertDialog(
        onDismissRequest = { reset = 0 },
        title = { Text(L.tr("Chắc chắn khôi phục?")) },
        text = { Text(L.tr("Không hoàn tác được. Giữ nguyên nguồn điện của hộp cho tới khi xong.")) },
        confirmButton = { TextButton({ reset = 0; X.factoryReset() }) { Text(L.tr("Khôi phục")) } },
        dismissButton = { TextButton({ reset = 0 }) { Text(L.tr("Hủy")) } }
    )
}

// ===================== GHÉP NỐI HỘP PHỤ =====================
@Composable
fun PairPage() {
    X.ver.intValue
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(X.pairing) {
        // chỉ đếm giờ, không hỏi khối 03 mỗi giây (1.4.166: hỏi liên tục làm hộp không ghép được, app gốc chỉ chờ hộp tự báo)
        while (X.pairing && X.pairLeft > 0) { delay(1000); X.pairLeft-- }
        if (X.pairing) { X.pairing = false; X.pairMsg = Upg.pairEnd(X.pairOk.size, true); S.ble.send(Protocol.query(0x0D)) }
    }
    BackRow(8, "Cài đặt nhà máy")
    Card {
        GroupTitle(Icons.Filled.BluetoothSearching, "Ghép nối hộp phụ", 16)
        Spacer(Modifier.height(8.dp))
        val n = X.pairOk.size
        val dots = if (n > 0 || X.pairing) n else ((S.fac?.get(1) ?: 0) and 0x0F)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PairRadar(X.pairing, dots.coerceIn(0, 4), Modifier.size(104.dp))      // radar chỉ vẽ tối đa 4 chấm
            Column(Modifier.weight(1f)) {
                Kv("Số hộp phụ của xe", if (S.fac == null) "—" else "${S.fac!![1] and 0x0F}")
                if (n > 0) Kv("Hộp vừa ghép được", X.pairOk.sorted().joinToString(", "))
                Kv("Trạng thái", if (X.pairing) L.tr(X.pairMsg.ifEmpty { "Đang ghép…" }) + " · ${X.pairLeft}s" else L.tr(X.pairMsg.ifEmpty { "Chưa ghép" }))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn(if (X.pairing) "Thôi chờ" else "Bắt đầu ghép nối", Icons.Filled.BluetoothSearching, if (X.pairing) Color(0xFFF44336) else Pink, Modifier.weight(1f)) {
                if (X.pairing) X.stopPair() else X.startPair()
            }
            FillBtn("Xóa hộp phụ", Icons.Filled.Delete, Color(0xFFF44336), Modifier.weight(1f)) { confirm = true }
        }
        Spacer(Modifier.height(8.dp))
        Hint("Bật nguồn hộp phụ cần ghép rồi bấm Bắt đầu. Đèn nháy trắng đỏ là hộp đang ghép; ghép được thì đèn thôi nháy và app tự dừng. Xóa hộp phụ: đèn nháy trắng đỏ, xóa xong đèn đứng màu đỏ.", 12)
    }
    Card {
        GroupTitle(Icons.Filled.Tune, "Số lượng hộp phụ", 16)
        Spacer(Modifier.height(10.dp))
        val cur = (S.fac?.get(1) ?: -1) and 0x0F
        Grid(listOf(0, 1, 2, 3, 4, 5, 6), 7) { v, m -> Chip("$v", S.fac != null && cur == v, m, 44.dp, 14) { if (!X.setFac(1, 0x0F, v)) need() } }
        Spacer(Modifier.height(8.dp))
        Hint("Xe 4 cửa đặt 4. Xe MPV 6 cửa đặt 6: sơ đồ xe ở trang Chào mừng sẽ có thêm cửa đuôi trái và đuôi phải để gán hộp phụ.", 12)
    }
    Card {
        GroupTitle(Icons.Filled.DirectionsCar, "Vị trí các hộp phụ", 16)
        Spacer(Modifier.height(6.dp))
        for (i in 0 until S.nBox()) {
            val p = S.boxPos[i]
            Kv("Hộp phụ ${i + 1}", S.posName(p, "Theo hộp"))
        }
        Spacer(Modifier.height(6.dp))
        Hint("Vị trí cửa đã học được lưu trong hộp điều khiển. Cài lại app hoặc đổi điện thoại thì hộp vẫn chạy đúng như đã học, app chỉ hiện \"Theo hộp\" vì không đọc lại được. Chỉ gán lại (tab Chào mừng, chạm hộp phụ trên sơ đồ xe) khi muốn đổi.", 12)
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(L.tr("Xóa hộp phụ?")) },
        text = { Text(L.tr("Tất cả hộp phụ đã ghép sẽ bị xóa khỏi hộp chính, phải ghép lại từ đầu.")) },
        confirmButton = { TextButton({ confirm = false; X.clearBoxes() }) { Text(L.tr("Xóa")) } },
        dismissButton = { TextButton({ confirm = false }) { Text(L.tr("Hủy")) } }
    )
}

// ===================== HƯỚNG ÁNH SÁNG CHẠY =====================
@Composable
fun FlowPage() {
    X.ver.intValue
    BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.ArrowForward, "Hướng ánh sáng chạy", 16)
        Spacer(Modifier.height(4.dp))
        val names = listOf("Bảng đồng hồ trái", "Bảng đồng hồ phải", "Cửa trước trái", "Cửa trước phải", "Cửa sau trái", "Cửa sau phải")
        for (s in 0 until 6) {
            Spacer(Modifier.height(10.dp))
            T(names[s], 14, FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                val known = S.p07 != null
                Chip("Thuận", known && !X.flow(s), Modifier.weight(1f), 44.dp, 13) { if (!X.setFlow(s, false)) need() }
                Chip("Ngược", known && X.flow(s), Modifier.weight(1f), 44.dp, 13) { if (!X.setFlow(s, true)) need() }
            }
        }
    }
}

// ===================== CHỌN LOẠI XE =====================
@Composable
fun CarModelPage() {
    X.ver.intValue
    var open by remember { mutableIntStateOf(-1) }       // hãng đang mở
    var ask by remember { mutableIntStateOf(-1) }        // (hãng << 8) | dòng đang hỏi xác nhận
    LaunchedEffect(Unit) { if (S.connected.value) X.readCars() }
    LaunchedEffect(X.carTick) { delay(1500); X.carLoading = false }      // hết 1,5 giây không có khung mới = xong, như app gốc
    BackRow(8, "Cài đặt nhà máy")
    Card {
        GroupTitle(Icons.Filled.DirectionsCar, "Chọn loại xe", 16)
        Spacer(Modifier.height(6.dp))
        Kv("Loại xe đang đặt", if (X.carCur < 0) "—" else X.carName(X.carCur))
        val series = X.cars.count { it.second == 0 }
        Kv("Danh sách", if (X.carLoading) "Đang đọc từ hộp…" else if (X.cars.isEmpty()) "Hộp chưa gửi danh sách" else "$series hãng, ${X.cars.size - series} dòng xe")
        Spacer(Modifier.height(4.dp))
        Hint("Danh sách này nằm trong hộp đang kết nối: mỗi loại hộp hỗ trợ một nhóm xe riêng. Hộp gửi tên tiếng Trung, app đổi sang tên quốc tế; tên nào còn chữ Trung thì bấm Sao chép gửi SK để bổ sung.", 12)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn("Đọc lại", Icons.Filled.Refresh, Pink, Modifier.weight(1f)) {
                if (!S.connected.value) Notice.show(L.tr("Chưa kết nối hộp đèn.")) else X.readCars()
            }
            FillBtn("Sao chép", Icons.Filled.ContentCopy, Color(0xFFFE9700), Modifier.weight(1f)) {
                val lines = X.cars.map { "${it.first}/${it.second}: ${it.third} = ${CarNames.tr(it.third)}" } + listOf("đang đặt: ${X.carCur}", "--- khung thô ---") + X.carRaw
                may.saoChep("cars", lines.joinToString("\n"))
                Notice.show(L.tr("Đã sao chép"))
            }
        }
    }
    val ids = X.cars.map { it.first }.distinct()
    if (ids.isNotEmpty()) Card {
        for ((n, sId) in ids.withIndex()) {
            if (n > 0) Divider()
            val name = X.cars.firstOrNull { it.first == sId && it.second == 0 }?.third?.ifEmpty { null }?.let { CarNames.tr(it) } ?: "Hãng $sId"
            val models = X.cars.filter { it.first == sId && it.second != 0 }
            val cur = X.carCur >= 0 && X.carCur shr 8 == sId
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable { if (models.isEmpty()) ask = sId shl 8 else open = if (open == sId) -1 else sId },
                verticalAlignment = Alignment.CenterVertically
            ) {
                T(name, 15, FontWeight.Bold, if (cur) Pink else Txt, Modifier.weight(1f))
                if (models.isNotEmpty()) Icon(if (open == sId) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = SubTxt, modifier = Modifier.size(22.dp))
                else if (cur) Icon(Icons.Filled.Check, null, tint = Pink, modifier = Modifier.size(20.dp))
            }
            if (open == sId) for (m in models) {
                val on = X.carCur == (sId shl 8) or m.second
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { ask = (sId shl 8) or m.second }.padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    T(if (m.third.isEmpty()) "Dòng ${m.second}" else CarNames.tr(m.third), 14, if (on) FontWeight.Bold else FontWeight.Normal, if (on) Pink else Txt, Modifier.weight(1f))
                    if (on) Icon(Icons.Filled.Check, null, tint = Pink, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    if (ask >= 0) AlertDialog(
        onDismissRequest = { ask = -1 },
        title = { Text(L.tr("Đặt loại xe?")) },
        text = { Text(X.carName(ask)) },
        confirmButton = { TextButton({ val k = ask; ask = -1; X.setCar(k shr 8, k and 0xFF) }) { Text(L.tr("Đặt")) } },
        dismissButton = { TextButton({ ask = -1 }) { Text(L.tr("Hủy")) } }
    )
}

// ===================== GIỌNG NÓI CỦA HỘP =====================
/** Cài đặt mô-đun giọng nói cắm trong hộp điều khiển: giọng nữ / nam, im lặng / thông báo chi tiết. */
@Composable
fun BoxVoiceCard() {
    X.ver.intValue
    LaunchedEffect(Unit) { if (S.p07 == null && S.connected.value) S.ble.send(Protocol.query(0x07)) }
    val known = S.p07 != null
    Card {
        GroupTitle(Icons.Filled.RecordVoiceOver, "Bạn đồng hành giọng nói", 16)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((male, face, label) in listOf(Triple(false, "👩", "Giọng nữ tiêu chuẩn"), Triple(true, "👨", "Giọng nam tiêu chuẩn"))) {
                val on = known && X.voiceBit(0x02) == male
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(Theme.r(10))).background(if (on) tint(0.1f) else ChipBg)
                        .border(if (on) 2.dp else 1.dp, if (on) Pink else Bd, RoundedCornerShape(Theme.r(10)))
                        .clickable { if (!X.setVoiceBit(0x02, male)) need() }.padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(face, fontSize = 30.sp)
                    Spacer(Modifier.height(4.dp))
                    T(label, 13, if (on) FontWeight.Bold else FontWeight.SemiBold, if (on) Pink else SubTxt, align = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Divider(14.dp, 12.dp)
        GroupTitle(Icons.Filled.VolumeUp, "Phương thức thông báo", 16)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Chip("Im lặng", known && !X.voiceBit(0x01), Modifier.weight(1f), 44.dp, 13) { if (!X.setVoiceBit(0x01, false)) need() }
            Chip("Thông báo chi tiết", known && X.voiceBit(0x01), Modifier.weight(1f), 44.dp, 13) { if (!X.setVoiceBit(0x01, true)) need() }
        }
        Spacer(Modifier.height(8.dp))
        T(if (!known) "Chưa đọc được cài đặt giọng nói từ hộp."
          else if (X.voiceBit(0x01)) "Thông báo chi tiết: thiết bị sẽ thông báo phản hồi và gợi ý trạng thái."
          else "Im lặng: thiết bị làm theo lệnh nhưng không nói lại.", 12, color = SubTxt)
    }
}
