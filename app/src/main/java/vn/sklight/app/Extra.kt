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
