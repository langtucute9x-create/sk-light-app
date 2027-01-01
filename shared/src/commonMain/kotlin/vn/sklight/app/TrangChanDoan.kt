package vn.sklight.app

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// ===================== THÔNG TIN CHẨN ĐOÁN =====================
@Composable
fun DiagPage() {
    var busy by remember { mutableStateOf(false) }
    var asked by remember { mutableIntStateOf(0) }
    fun read() {
        if (!S.connected.value) { Notice.show(L.tr("Chưa kết nối hộp đèn.")); return }
        busy = true; asked++; X.readDiag()
    }
    var auto by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (S.connected.value) read() }      // mở trang là tự đọc
    LaunchedEffect(asked) { if (asked > 0) { delay(5000); busy = false } }   // hộp U-13 gửi trọn trang mất khoảng 3–4 giây
    // Đọc lại mỗi 6 giây để xem ACC, đèn xe, cảnh báo đang chạy thay đổi theo xe (chỉ dùng lệnh chẩn đoán có sẵn, không lệnh mới).
    LaunchedEffect(auto) { while (auto) { delay(6000); if (S.connected.value) { asked++; X.readDiag(keep = true) } } }
    if (Cong.coTrang(20) && S.dev.value) BackRow(20, "Khu kiểm tra") else BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.Info, "Thông tin chẩn đoán", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Chỉ đọc. Thông tin do hộp gửi về, sao chép gửi cho kỹ thuật khi cần.", 12)
        Spacer(Modifier.height(10.dp))
        Kv("Kết nối", if (S.connected.value) (S.devName.value.ifEmpty { "Đã kết nối" }) else "Chưa kết nối")
        if (X.rfModel.isNotEmpty()) Kv("Mã điều khiển", X.rfModel)
        if (X.canModel.isNotEmpty()) Kv("Mã CAN", X.canModel)
        if (X.canModel.isNotEmpty() && S.connected.value) Kv("Phần mềm hộp", X.fwText())
        Kv("Phiên bản app", S.VER)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn(if (busy) "Đang đọc…" else "Đọc dữ liệu", Icons.Filled.Refresh, Pink, Modifier.weight(1f)) { read() }
            FillBtn("Sao chép", Icons.Filled.ContentCopy, Color(0xFFFE9700), Modifier.weight(1f)) {
                may.saoChep("diag", (listOf("SK Light ${S.VER} · ${S.devName.value}") + X.diag + listOf("--- khung thô ---") + X.diagRaw).joinToString("\n"))
                Notice.show(L.tr("Đã sao chép"))
            }
        }
        Spacer(Modifier.height(6.dp))
        SwitchRow("Tự đọc lại mỗi 6 giây", "Xem ACC, đèn xe và cảnh báo hộp đang chạy thay đổi khi thao tác trên xe. Hộp chụp trạng thái lúc được hỏi nên chậm vài giây.", auto) { auto = it }
        Spacer(Modifier.height(10.dp))
        if (X.diag.isNotEmpty()) X.diag.forEachIndexed { k, l -> T("${k + 1}. $l", 12, color = Txt) }
        else if (X.diagRaw.isNotEmpty()) T("Đã nhận ${X.diagRaw.size} khung nhưng chưa đọc được chữ. Bấm Sao chép để gửi.", 13, color = SubTxt)
        else if (busy) T("Đang chờ hộp trả lời…", 13, color = SubTxt)
        else if (asked > 0) T("Hộp không trả lời sau 3 giây. Có thể hộp này không hỗ trợ lệnh chẩn đoán, hoặc kết nối đang yếu. Thử đọc lại.", 13, color = SubTxt)
        else T("Chưa có dữ liệu.", 13, color = SubTxt)
    }
    X.ver.intValue; S.blkVer.intValue
    // ---- trạng thái kết nối (1.4.181, như thẻ "Trạng thái kết nối" của app gốc: Bluetooth, thời gian kết nối, cường độ tín hiệu) ----
    var now by remember { mutableLongStateOf(gio()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = gio() } }
    Card {
        GroupTitle(Icons.Filled.BluetoothSearching, "Trạng thái kết nối", 16)
        Spacer(Modifier.height(6.dp))
        Kv("Bluetooth của máy", if (S.ble.btState == 0) "Đang bật" else "Đang tắt")
        Kv("Trạng thái", S.conn.value)
        Kv("Tên hộp", S.devName.value.ifEmpty { "—" })
        Kv("ID hộp", S.savedMac.ifEmpty { "—" })
        val up = if (S.connected.value && S.ble.connAt > 0) (now - S.ble.connAt) / 1000 else -1
        Kv("Thời gian kết nối", if (up < 0) "—" else if (up >= 3600) "${up / 3600} giờ ${hai((up / 60 % 60).toInt())} phút" else "${up / 60} phút ${hai((up % 60).toInt())} giây")
        val r = S.rssi.intValue
        Kv("Cường độ tín hiệu", if (r == 0) "Chưa đo" else "$r dBm · " + L.tr(when { r >= -50 -> "Tín hiệu rất mạnh"; r >= -60 -> "Tín hiệu mạnh"; r >= -70 -> "Tín hiệu tốt"; r >= -80 -> "Tín hiệu bình thường"; else -> "Tín hiệu yếu" }))
        if (laIphone) Kv("Lần chạy nền gần nhất", ChayNen.ketQua().ifEmpty { "Chưa đo" })
        Spacer(Modifier.height(8.dp))
        OutlineBtn(L.tr("Đo sóng Bluetooth"), Modifier.fillMaxWidth()) {
            if (!S.connected.value) Notice.show(L.tr("Chưa kết nối hộp đèn.")) else if (!S.ble.doSong()) Notice.show(L.tr("Máy chưa đo được sóng, thử lại sau."))
        }
        Hint("Sóng yếu (dưới −80 dBm) dễ làm rớt kết nối, chuyển hộp chậm: đặt màn hình / điện thoại gần hộp hơn hoặc đổi chỗ dây ăng-ten của hộp.", 11)
    }
    Card {
        GroupTitle(Icons.Filled.Tune, "Tổng quan hộp", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Lấy từ những gì app đã đọc được, không gửi lệnh mới.", 12)
        Spacer(Modifier.height(6.dp))
        for ((k, v) in X.overview()) Kv(k, v)
    }
    Card {
        GroupTitle(Icons.Filled.Send, "Báo cáo kỹ thuật", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Gộp tổng quan, chẩn đoán và các lần chụp trạng thái thành một bản để gửi.", 12)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn("Gửi", Icons.Filled.Send, Pink, Modifier.weight(1f)) {
                may.chiaSe(X.report())
            }
            FillBtn("Sao chép", Icons.Filled.ContentCopy, Color(0xFFFE9700), Modifier.weight(1f)) {
                may.saoChep("report", X.report())
                Notice.show(L.tr("Đã sao chép"))
            }
        }
    }
}
