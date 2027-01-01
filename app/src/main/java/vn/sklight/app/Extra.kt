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
