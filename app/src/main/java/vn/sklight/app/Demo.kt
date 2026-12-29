package vn.sklight.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Chế độ demo (1.4.215): dùng thử app khi không có hộp đèn SK, kể cả trên Android Auto.
 * Lý do: Google Play từ chối bản 277 (09/12/2026) vì người duyệt không có hộp đèn nên không vào được app.
 * Bật demo thì app coi như đã nối một hộp Pocket Link đã kích hoạt; mọi lệnh Bluetooth bị bỏ (BleLed.put),
 * không tự nối hộp thật. Đèn được mô phỏng bằng thanh màu trong app (DemoCard).
 */
object Demo {
    val on = mutableStateOf(false)
    const val NAME = "SK Light Demo"
    private fun sp(c: Context) = c.getSharedPreferences("demo", Context.MODE_PRIVATE)

    /** Gọi cuối S.init: lần trước đang demo thì vào lại demo (để mở Android Auto vẫn thấy). */
    fun restore(c: Context) { if (sp(c).getBoolean("on", false)) start(c) }

    fun start(c: Context) {
        try { if (Group.active.intValue >= 0) Group.stop() } catch (_: Exception) {}
        try { S.ble.disconnect() } catch (_: Exception) {}
        on.value = true
        S.userOff = true                       // không tự nối hộp thật khi đang demo
        S.txt.value = false; S.isCzh.value = false
        S.devName.value = NAME
        S.conn.value = "Chế độ demo"
        Act.ok.value = true
        S.connected.value = true
        S.blk = Upg.demoBlk(); S.blkVer.intValue++      // 1.4.266
        sp(c).edit().putBoolean("on", true).apply()
    }

    fun stop(c: Context, reconnect: Boolean = true) {
        on.value = false
        sp(c).edit().putBoolean("on", false).apply()
        S.connected.value = false
        Act.ok.value = Act.master.value.isNotEmpty() && Act.masterLeft.longValue != 0L
        S.blk = null; S.blkVer.intValue++
        S.devName.value = ""
        S.conn.value = "Chưa kết nối"
        S.userOff = false
        if (reconnect) try { S.autoConnect() } catch (_: Exception) {}
    }

    fun modeName(): String = Effects.groups.flatMap { it.items }.firstOrNull { it.id == S.mode.intValue }?.name ?: ""
}

/** Thẻ demo ở đầu trang Đèn: thanh đèn mô phỏng theo bật / tắt, màu, độ sáng, chế độ đang chọn + nút thoát. */
@Composable
fun DemoCard() {
    if (!Demo.on.value) return
    val rgb = CarModes.curCol()
    val b = (S.bri[S.zone.intValue].coerceIn(0, 100)) / 100f
    val lit = S.on.value
    val c = Color(0xFF000000.toInt() or rgb)
    Card {
        T("Chế độ demo", 15, FontWeight.Bold)
        T("Không có hộp đèn thật. Thanh dưới đây mô phỏng dải đèn trong xe theo nút bật / tắt, màu, độ sáng và chế độ bạn chọn. Android Auto cũng dùng được.", 12, color = Grey)
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(13.dp))
                .background(Color(0xFF15161B))
        ) {
            if (lit) Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(13.dp)).background(
                    Brush.horizontalGradient(listOf(c.copy(alpha = 0.25f * (0.3f + 0.7f * b)), c.copy(alpha = 0.3f + 0.7f * b), c.copy(alpha = 0.25f * (0.3f + 0.7f * b))))
                )
            )
        }
        Spacer(Modifier.height(6.dp))
        val m = Demo.modeName()
        T((if (lit) L.tr("Đang bật") else L.tr("Đang tắt")) + " · " + L.tr("Độ sáng") + " ${S.bri[S.zone.intValue]}%" + if (m.isNotEmpty()) " · " + L.tr(m) else "", 12, color = Grey)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlineBtn("Thoát chế độ demo", Modifier.fillMaxWidth()) { Demo.stop(S.app) }
        }
    }
}
