package vn.sklight.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt
import vn.sklight.app.res.*

/** Những dòng trong trang Cài đặt chỉ một máy có. Để trống thì không hiện gì. */
object DongRieng {
    /** Cuối thẻ Ứng dụng: luôn chạy nền, biểu tượng micro. */
    var ungDung: @Composable () -> Unit = {}
    var nghienCuu: @Composable () -> Unit = {}
    /** Khu kiểm tra: mục Ghi lịch sử xe. */
    var ghiXe: @Composable () -> Unit = {}
    /** Thẻ kiểm tra bản mới. */
    var capNhat: @Composable () -> Unit = {}
    /** Danh sách câu lệnh giọng nói trong Cẩm nang. */
    var cauLenh: @Composable () -> Unit = {}
}

// ===================== CÀI ĐẶT =====================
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
    Card {
        SetTitle(if (laIphone) Icons.Filled.PhoneIphone else Icons.Filled.PhoneAndroid, "Ứng dụng")
        Feature(Icons.Outlined.Palette, "Cài đặt giao diện", "") { S.subPage.intValue = 1 }
        Feature(Icons.Filled.Language, "Cài đặt ngôn ngữ", L.NAMES[L.cur.intValue]) { S.subPage.intValue = 2 }
        Feature(Icons.Filled.MenuBook, "Cẩm nang sử dụng", "") { S.subPage.intValue = 12 }
        if (Cong.coTrang(18)) Feature(Icons.Filled.RecordVoiceOver, "Lời chào", "") { S.subPage.intValue = 18 }
        DongRieng.ungDung()
    }
    // 14/12/2026: Kiểm tra lỗi cho người dùng thật, luôn hiện (cả khi chưa nối / chưa kích hoạt: bước 1 của trang chỉ cách sửa)
    val inst = (S.connected.value && Cong.daKichHoat()) || S.dev.value
    if (inst || (!S.txt.value && Cong.coTrang(19))) Card {
        SetTitle(Icons.Filled.Build, "Lắp đặt")
        if (inst) {
        // Chức năng gốc xe chưa kiểm chứng xong trên xe thật nhưng chủ dự án yêu cầu luôn hiện (sẽ hoàn thiện sau)
        // 1.4.208: hộp ATW / RCH có Chức năng gốc xe riêng (thẻ ngay trên trang Cài đặt); trang này là của hộp Pocket Link
        if (!S.commonBox() && !S.txt.value) Feature(Icons.Filled.DirectionsCar, "Đèn thích ứng môi trường", "") { S.subPage.intValue = 9 }
        if (Cong.coTrang(4)) Feature(Icons.Filled.Mic, "Trợ lý SK Light (AI)", "") { S.subPage.intValue = 4 }
        if (!S.txt.value) Feature(Icons.Filled.ArrowForward, "Hướng ánh sáng chạy", "") { S.subPage.intValue = 6 }
        Feature(Icons.Filled.Build, "Cài đặt nhà máy", "") { S.subPage.intValue = 8 }
        }
        if (inst && !Cong.coTrang(4) && !S.txt.value) Feature(Icons.Filled.RecordVoiceOver, "Bạn đồng hành giọng nói", "") { S.subPage.intValue = 27 }
        if (inst && (!Cong.coTrang(20) || laIphone && !S.dev.value)) Feature(Icons.Filled.Info, "Thông tin chẩn đoán", "") { S.subPage.intValue = 10 }
        // 14/12/2026 (chủ dự án): Kiểm tra lỗi ra bản chính thức, nằm ở Lắp đặt
        if (!S.txt.value && Cong.coTrang(19)) Feature(Icons.Filled.BugReport, "Kiểm tra lỗi", "Phần mềm, thử đèn, chụp ảnh") { S.subPage.intValue = 19 }
    }
    // mọi trang thử nghiệm gom vào một chỗ, chỉ có ở chế độ nghiên cứu (chạm 7 lần vào dòng phiên bản)
    if (S.dev.value) Card {
        Feature(Icons.Filled.Science, "Khu kiểm tra", "Chẩn đoán, ghi khung, thử hộp") { S.subPage.intValue = 20 }
        DongRieng.nghienCuu()
    }
    DongRieng.capNhat()
    // chạm 7 lần liên tiếp vào dòng phiên bản để bật / tắt chế độ nghiên cứu (hiện thẻ Kiểm tra và công cụ nghiên cứu)
    var taps by remember { mutableIntStateOf(0) }
    var askPw by remember { mutableStateOf(false) }
    var pw by remember { mutableStateOf("") }
    var pwErr by remember { mutableStateOf(false) }
    T(if (S.dev.value) "SK Light ${S.VER} · chế độ nghiên cứu" else "SK Light ${S.VER}", 12, color = Grey, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().clickable(
        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null
    ) {
        if (Cong.dungMatKhau != null) taps++
        if (taps >= 7) {
            taps = 0
            if (S.dev.value) { S.dev.value = false; Notice.show(L.tr("Đã tắt chế độ nghiên cứu.")) } else { pw = ""; pwErr = false; askPw = true }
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
                if (Cong.dungMatKhau?.invoke(pw.trim()) == true) { S.dev.value = true; askPw = false; Notice.show(L.tr("Đã bật chế độ nghiên cứu.")) } else pwErr = true
            }) { T("Mở", 14, FontWeight.Bold, color = Pink) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { askPw = false }) { T("Hủy", 14, color = Grey) } }
    )
}

/** Tự dịu đèn ban đêm. [chonGio] = mở bảng chọn giờ của máy: (phút đang đặt, việc làm khi chọn xong). */
@Composable
fun NightRows(chonGio: (Int, (Int) -> Unit) -> Unit) {
    SwitchRow("Tự dịu đèn ban đêm", "", S.nightOn.value) {
        S.nightOn.value = it; S.saveSettings(); Night.tick()
    }
    if (S.nightOn.value) {
        S.placeVer.intValue                       // đọc để vẽ lại khi có vị trí
        if (!laIphone) listOf("Theo giờ mặt trời lặn và mọc (tự tính theo vị trí)", "Theo giờ tự đặt").forEachIndexed { i, label ->
            val on = S.nightMode.intValue == i
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { S.nightMode.intValue = i; S.saveSettings(); Night.tick() }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp).border(2.dp, if (on) Pink else Grey, CircleShape), contentAlignment = Alignment.Center) {
                    if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(Pink))
                }
                Spacer(Modifier.width(10.dp))
                T(label, 13, if (on) FontWeight.Bold else FontWeight.Medium)
            }
        }
        if (S.nightMode.intValue == 1 || laIphone) {
            fun ask(cur: Int, set: (Int) -> Unit) = chonGio(cur) { set(it); S.saveSettings(); Night.tick() }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                OutlineBtn("Từ ${Night.hm(S.nightFrom.intValue)}", Modifier.weight(1f)) { ask(S.nightFrom.intValue) { S.nightFrom.intValue = it } }
                OutlineBtn("Đến ${Night.hm(S.nightTo.intValue)}", Modifier.weight(1f)) { ask(S.nightTo.intValue) { S.nightTo.intValue = it } }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
            T("Độ sáng ban đêm", 14, FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Box(Modifier.height(27.dp).widthIn(min = 52.dp).clip(RoundedCornerShape(Theme.r(6))).background(tint(0.2f)).border(1.dp, tint(0.6f), RoundedCornerShape(Theme.r(6))).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                T("${S.nightBri.intValue}%", 14, FontWeight.ExtraBold, AccentText)
            }
        }
        SkSlider((S.nightBri.intValue - 5) / 95f, { Night.setLevel(5 + (it * 19).roundToInt() * 5) }, Pink, tint(0.2f), Pink,
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp), 8.dp, 21.dp)
        val w = Night.window()
        val noPlace = !laIphone && S.nightMode.intValue == 0 && Night.sunToday() == null
        T(
            (if (noPlace) "Chưa có vị trí của máy, tạm dùng giờ tự đặt: " else "Hôm nay dịu đèn ") + "từ ${Night.hm(w.first)} đến ${Night.hm(w.second)}. Mức sáng ban đêm đặt riêng ở thanh bên dưới, không đổi theo thanh độ sáng ở trang Đèn.",
            11, color = Grey, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
        )
    }
}

// ===================== CÀI ĐẶT TRÊN IPHONE =====================
/** Bảng chọn giờ, [cur] là số phút từ 0 giờ. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChonGio(cur: Int, dong: () -> Unit, xong: (Int) -> Unit) {
    val t = rememberTimePickerState(cur / 60, cur % 60, true)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = dong,
        text = { TimePicker(t) },
        confirmButton = { TextButton(onClick = { dong(); xong(t.hour * 60 + t.minute) }) { T("Xong", 14, FontWeight.Bold, color = Pink) } },
        dismissButton = { TextButton(onClick = dong) { T("Hủy", 14, color = Grey) } }
    )
}

@Composable
private fun CotTrai(chonHop: () -> Unit) {
    SettingsDevice(chonHop); MyBoxesCard()
    if (S.connected.value || S.dev.value) WarrantyCard()
    if (S.txt.value && S.connected.value && Act.ok.value) { TxCarCard(); TxBoxCard() }
    if (S.connected.value && !canNhapMa()) Card {
        var hoi by remember { mutableStateOf<Pair<Int, (Int) -> Unit>?>(null) }
        GroupTitle(Icons.Filled.DirectionsCar, "Khi lái xe", 16)
        Spacer(Modifier.height(4.dp))
        NightRows { cur, xong -> hoi = cur to xong }
        hoi?.let { (cur, xong) -> ChonGio(cur, { hoi = null }, xong) }
    }
}

/** Các trang của Khu kiểm tra trên iPhone, chỉ mở ở chế độ nghiên cứu. Trả về false thì trang này không thuộc khu đó hoặc chưa được mở. */
@Composable
private fun trangNghienCuu(p: Int): Boolean {
    if (!S.dev.value) return false
    when (p) { 3 -> CustomTestPage(); 16 -> BoxTestPage(); 20 -> TestHubPage(); 21 -> RxLogPage(); else -> return false }
    return true
}

/** Trang Cài đặt và các trang con của iPhone. Trang nào iPhone chưa có thì không có mục dẫn tới. */
fun trangCaiDatIphone(chonHop: () -> Unit) = TrangRieng({
    when (val p = S.subPage.intValue) {
        0 -> { CotTrai(chonHop); SettingsFeatures() }
        1 -> AppearancePage()
        2 -> LanguagePage()
        4 -> VoicePage()
        13 -> ActivationPage(false)
        17 -> UpgradePage()
        19 -> FaultCheckPage()
        else -> if (!trangNghienCuu(p) && !trangConChung(p)) LaunchedEffect(p) { S.subPage.intValue = 0 }
    }
}, { w, _ ->
    when (val p = S.subPage.intValue) {
        0 -> TwoCol(w, { CotTrai(chonHop) }, { SettingsFeatures() })
        1 -> TwoCol(w, { AppearanceTheme() }, { AppearanceMenu() })
        2 -> WideSub { LanguagePage() }
        4 -> WideSub { VoicePage() }
        13 -> WideOne { ActivationPage(false) }
        17 -> WideSub { UpgradePage() }
        19 -> WideSub { FaultCheckPage() }
        else -> WideSub { if (!trangConChung(p)) LaunchedEffect(p) { S.subPage.intValue = 0 } }
    }
})

/** iPhone: chưa cho app dùng Bluetooth hoặc đang tắt Bluetooth thì nhắc ở đầu trang, có nút mở đúng trang Cài đặt của SK Light. */
@Composable
fun NhacBluetooth(modifier: Modifier) {
    val bt = S.ble.btState
    if (bt != 2 && bt != 3 || Demo.on.value) return
    val do_ = Color(0xFFE53935); val sh = RoundedCornerShape(Theme.r(8))
    Row(
        modifier.fillMaxWidth().clip(sh).background(do_.copy(alpha = 0.14f)).border(1.dp, do_, sh).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Filled.BluetoothDisabled, null, tint = do_, modifier = Modifier.size(18.dp))
        T(if (bt == 3) "SK Light chưa được phép dùng Bluetooth" else "Bật Bluetooth trong Cài đặt của máy, rồi bấm tìm lại.", 12, FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (bt == 3) Box(Modifier.clip(RoundedCornerShape(Theme.r(6))).background(do_).clickable { may.moTrang("app-settings:") }.padding(horizontal = 12.dp, vertical = 7.dp)) { T("Cấp lại", 12, FontWeight.Bold, Color.White) }
    }
}
