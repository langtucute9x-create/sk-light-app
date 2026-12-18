package vn.sklight.car.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.sklight.car.BuildConfig
import vn.sklight.car.car.CarService
import vn.sklight.car.core.Certs
import vn.sklight.car.core.ConnStatus
import vn.sklight.car.core.SessionLog
import vn.sklight.car.core.SessionStatus

private val Navy = Color(0xFF0B1220)
private val Card = Color(0xFF151F33)
private val Accent = Color(0xFFFFB020)
private val Muted = Color(0xFF9AA8C0)

/** Nhãn tiếng Việt cho từng trạng thái phiên. */
fun statusLabel(s: SessionStatus): String = when (s.status) {
    ConnStatus.WAITING -> "Chờ cắm xe"
    ConnStatus.HANDSHAKE -> "Đang bắt tay với xe"
    ConnStatus.STREAMING -> "Đang chiếu"
    ConnStatus.DISCONNECTED -> "Mất kết nối"
    ConnStatus.ERROR -> "Lỗi" + (s.errorStep?.let { " ở bước $it" } ?: "")
}

private fun statusColor(s: ConnStatus) = when (s) {
    ConnStatus.WAITING -> Muted
    ConnStatus.HANDSHAKE -> Accent
    ConnStatus.STREAMING -> Color(0xFF3DDC84)
    ConnStatus.DISCONNECTED -> Color(0xFFFF8A4C)
    ConnStatus.ERROR -> Color(0xFFFF5252)
}

@Composable
fun StatusScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sessions by remember { mutableStateOf(SessionLog.recent()) }
    var certMsg by remember { mutableStateOf<String?>(null) }
    var certBusy by remember { mutableStateOf(false) }
    var benchHost by remember { mutableStateOf("") }

    // Làm mới nhật ký mỗi giây (đủ cho màn gỡ lỗi, không cần luồng sự kiện).
    LaunchedEffect(Unit) {
        while (true) { sessions = SessionLog.recent(); delay(1000) }
    }
    val status = SessionStatus.from(sessions.lastOrNull())

    Column(
        Modifier.fillMaxSize().background(Navy).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("SK CarPlay", color = Accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Chiếu màn hình điện thoại lên xe qua cáp USB", color = Muted, fontSize = 13.sp)

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(12.dp).clip(CircleShape).background(statusColor(status.status)))
                Spacer(Modifier.size(10.dp))
                Text(statusLabel(status), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            status.videoConfig?.let {
                Spacer(Modifier.height(8.dp))
                Text("Cấu hình hình: $it", color = Muted, fontSize = 14.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = !certBusy,
                onClick = {
                    certBusy = true; certMsg = "Đang tải chứng chỉ..."
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { runCatching { Certs.ensure(ctx) }.getOrDefault(false) }
                        certMsg = if (ok) "Đã có chứng chỉ hợp lệ" else "Tải chứng chỉ thất bại, kiểm tra mạng rồi thử lại"
                        certBusy = false
                    }
                },
            ) { Text("Tải chứng chỉ") }
            OutlinedButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("SK CarPlay log", SessionLog.dump()))
                certMsg = "Đã chép nhật ký"
            }) { Text("Chép nhật ký", color = Accent) }
        }
        certMsg?.let { Text(it, color = Muted, fontSize = 13.sp) }

        if (BuildConfig.BENCH) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).padding(16.dp)) {
                Text("Thử bàn (DHU)", color = Accent, fontWeight = FontWeight.SemiBold)
                Text(
                    "Để trống: điện thoại nghe cổng ${CarService.BENCH_PORT}, chạy " +
                        "adb forward tcp:${CarService.BENCH_PORT} tcp:${CarService.BENCH_PORT} rồi mở DHU. " +
                        "Hoặc nhập địa chỉ máy chạy trình giả đầu xe để điện thoại chủ động nối.",
                    color = Muted, fontSize = 12.sp,
                )
                OutlinedTextField(
                    value = benchHost, onValueChange = { benchHost = it },
                    label = { Text("Địa chỉ máy (tuỳ chọn)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                Button(onClick = {
                    ctx.startForegroundService(
                        Intent(ctx, CarService::class.java)
                            .putExtra(CarService.EXTRA_BENCH, true)
                            .putExtra(CarService.EXTRA_BENCH_HOST, benchHost.trim())
                    )
                }) { Text("Thử bàn (DHU)") }
            }
        }

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).padding(16.dp)) {
            Text("Nếu cắm cáp mà không hiện hộp chọn ứng dụng", color = Color.White, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Vào Cài đặt > Ứng dụng > Android Auto > Mở theo mặc định > Xoá mặc định, " +
                    "rồi rút và cắm lại cáp, chọn SK CarPlay.",
                color = Muted, fontSize = 13.sp,
            )
        }

        Text("Nhật ký gần nhất", color = Color.White, fontWeight = FontWeight.SemiBold)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black).padding(12.dp)) {
            if (sessions.isEmpty()) {
                Text("Chưa có phiên nào.", color = Muted, fontSize = 12.sp)
            } else {
                sessions.takeLast(3).reversed().forEach {
                    Text(it, color = Color(0xFFCFD8E8), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}
