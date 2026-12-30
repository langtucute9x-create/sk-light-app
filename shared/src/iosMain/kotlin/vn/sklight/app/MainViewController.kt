package vn.sklight.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.coroutines.MainScope
import platform.Foundation.NSBundle
import platform.UIKit.UIViewController
import vn.sklight.app.res.*

private val COLORS = listOf("Đỏ" to 0xFF0000, "Xanh lá" to 0x00FF00, "Xanh dương" to 0x0000FF, "Vàng" to 0xFFFF00, "Tím" to 0xFF00FF, "Trắng" to 0xFFFFFF)

private object Box1 { val link by lazy { IosBleLink() }; val session by lazy { BoxSession(link, MainScope()) } }

fun MainViewController(): UIViewController { may = MayIos(); S.nap(); S.appVisible = true; Notice.winFocus = true; S.chay(Box1.session); return giaoDien() }

private fun giaoDien(): UIViewController = ComposeUIViewController { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFF2DAA))) { Surface(Modifier.fillMaxSize()) { TryScreen() } } }

/** Màn hình tạm để thử Bluetooth với hộp thật, chưa phải giao diện SK Light. */
@Composable
private fun TryScreen() {
    val link = Box1.link; val s = Box1.session
    val bt by link.state.collectAsState(); val found by link.found.collectAsState(); val on by link.connected.collectAsState()
    val text by link.textBox.collectAsState(); val err by link.error.collectAsState()
    var pick by remember { mutableStateOf<BoxDev?>(null) }
    var bri by remember { mutableStateOf(100f) }
    val ver = remember { (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String) ?: "?" }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(org.jetbrains.compose.resources.painterResource(Res.drawable.sk_mark), null, Modifier.width(52.dp)); Spacer(Modifier.width(10.dp))
            Column { T("SK Light", 24, androidx.compose.ui.text.font.FontWeight.Bold); Text("Phiên bản $ver · bản thử Bluetooth", style = MaterialTheme.typography.bodySmall) }
        }
        Text(when (bt) {
            BtState.ON -> when { on -> "Đã nối ${pick?.name ?: "hộp đèn"}"; pick != null -> "Đang nối ${pick?.name}…"; else -> "Bluetooth đang bật. Bấm Tìm hộp." }
            BtState.OFF -> "Bluetooth đang tắt. Bật Bluetooth trong Cài đặt."
            BtState.NO_PERMISSION -> "SK Light chưa có quyền Bluetooth. Vào Cài đặt › SK Light, bật Bluetooth."
            BtState.UNSUPPORTED -> "Máy này không có Bluetooth."
            BtState.UNKNOWN -> "Đang kiểm tra Bluetooth…"
        })
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (pick == null) {
            Button({ s.scan() }, enabled = bt == BtState.ON) { Text("Tìm hộp") }
            found.forEach { d -> OutlinedButton({ pick = d; s.connect(d.id) }, Modifier.fillMaxWidth()) { Text("${d.name}  (${d.rssi} dBm)") } }
        } else OutlinedButton({ pick = null; s.disconnect() }) { Text("Ngắt hộp") }
        if (on && text) Text("Hộp ATW / RCH")
        if (on) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Button({ S.setPower(true) }) { Text("Bật đèn") }; OutlinedButton({ S.setPower(false) }) { Text("Tắt đèn") } }
            Text("Độ sáng ${bri.toInt()}%")
            Slider(bri, { bri = it; S.setBright(it.toInt()) }, valueRange = 0f..100f)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                COLORS.forEach { (n, c) -> Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF000000 or c.toLong())).semantics { contentDescription = n }.clickable { S.setColor(c) }) }
            }
        }
    }
}
