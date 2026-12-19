package vn.sklight.car.car

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZoneId
import kotlinx.coroutines.delay
import vn.sklight.car.core.Destination
import vn.sklight.car.core.VideoCfg
import vn.sklight.car.core.dinhDangGio
import vn.sklight.car.core.dinhDangNgay
import vn.sklight.car.core.laBanDem

private val Navy = Color(0xFF0B1220)
private val Card = Color(0xFF151F33)
private val Accent = Color(0xFFFFB020)
private val Muted = Color(0xFF9AA8C0)
private val Green = Color(0xFF3DDC84)
private val AccentDim = Color(0x33FFB020)

private fun glyph(d: Destination) = when (d) {
    Destination.HOME -> "\u2302"       // ⌂
    Destination.BAN_DO -> "\uD83D\uDDFA" // 🗺
    Destination.NHAC -> "\u266A"       // ♪
    Destination.SK_LIGHT -> "\uD83D\uDCA1" // 💡
    Destination.SK_DRIVER -> "\uD83D\uDEE1" // 🛡
    Destination.GIONG_NOI -> "\uD83C\uDFA4" // 🎤
}

/**
 * Chủ của launcher: giữ đích đang chọn, nhịp đồng hồ mỗi giây, cờ ngày/đêm theo giao diện điện thoại.
 * `CarPresentation` đặt composable này vào màn hình ảo; chạm thật từ xe được bơm vào cây Compose
 * nên bấm ô dock sẽ cập nhật đích ngay trong đây.
 */
@Composable
internal fun LauncherHost(cfg: VideoCfg) {
    var dangChon by remember { mutableStateOf(Destination.HOME) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { nowMs = System.currentTimeMillis(); delay(1000) } }
    val banDem = laBanDem(LocalConfiguration.current.uiMode)
    LauncherScreen(cfg, banDem, dangChon, nowMs) { dangChon = it }
}

/** Khung launcher SK: dock trái + thanh trên + vùng nội dung. Vẽ trọn trong một cây Compose. */
@Composable
internal fun LauncherScreen(
    cfg: VideoCfg,
    banDem: Boolean,
    dangChon: Destination,
    nowMs: Long,
    onChon: (Destination) -> Unit,
) {
    Row(Modifier.fillMaxSize().background(Navy)) {
        Dock(dangChon, onChon)
        Column(Modifier.fillMaxSize()) {
            TopBar(nowMs, banDem)
            Box(Modifier.fillMaxSize()) {
                when (dangChon) {
                    Destination.HOME -> HomeScreen(cfg, nowMs)
                    else -> PlaceholderScreen(dangChon)
                }
            }
        }
    }
}

@Composable
private fun Dock(dangChon: Destination, onChon: (Destination) -> Unit) {
    Column(Modifier.width(96.dp).fillMaxHeight().background(Card)) {
        for (d in Destination.values()) {
            val chon = d == dangChon
            Column(
                Modifier.fillMaxWidth().weight(1f)
                    .background(if (chon) AccentDim else Color.Transparent)
                    .clickable { onChon(d) }
                    .padding(4.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(glyph(d), fontSize = 24.sp, color = if (chon) Accent else Muted)
                Text(
                    d.nhan, fontSize = 11.sp, maxLines = 1,
                    color = if (chon) Accent else Muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun TopBar(nowMs: Long, banDem: Boolean) {
    val z = ZoneId.systemDefault()
    Row(
        Modifier.fillMaxWidth().height(56.dp).background(Card).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(dinhDangGio(nowMs, z), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("  ${dinhDangNgay(nowMs, z)}", color = Muted, fontSize = 14.sp)
        Box(Modifier.weight(1f))
        Text(if (banDem) "\uD83C\uDF19 Đêm" else "\u2600 Ngày", color = Muted, fontSize = 14.sp)
    }
}

@Composable
private fun HomeScreen(cfg: VideoCfg, nowMs: Long) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("SK", color = Accent, fontSize = 72.sp, fontWeight = FontWeight.Bold)
        Text(dinhDangGio(nowMs, ZoneId.systemDefault()), color = Color.White, fontSize = 56.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(10.dp).height(10.dp).background(Green))
            Text("  Đang chiếu  ·  ${cfg.width}x${cfg.height}", color = Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun PlaceholderScreen(d: Destination) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(d.nhan, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
        Text("Đang phát triển", color = Accent, fontSize = 18.sp)
        Text("Nội dung mục này sẽ có ở lát sau.", color = Muted, fontSize = 13.sp)
    }
}
