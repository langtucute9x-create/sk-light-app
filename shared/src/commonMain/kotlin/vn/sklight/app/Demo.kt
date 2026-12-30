package vn.sklight.app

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


/** Thẻ demo ở đầu trang Đèn: thanh đèn mô phỏng theo bật / tắt, màu, độ sáng, chế độ đang chọn + nút thoát. */
@Composable
fun DemoCard() {
    if (!Demo.on.value) return
    val rgb = (if (S.txt.value && S.connected.value) Tx.col[Tx.zone.intValue] else S.col[S.zone.intValue]) and 0xFFFFFF
    val b = (S.bri[S.zone.intValue].coerceIn(0, 100)) / 100f
    val lit = S.on.value
    val c = Color(0xFF000000.toInt() or rgb)
    Card {
        T("Chế độ demo", 15, FontWeight.Bold)
        T(if (laIphone) "Không có hộp đèn thật. Thanh dưới đây mô phỏng dải đèn trong xe theo nút bật / tắt, màu, độ sáng và chế độ bạn chọn." else "Không có hộp đèn thật. Thanh dưới đây mô phỏng dải đèn trong xe theo nút bật / tắt, màu, độ sáng và chế độ bạn chọn. Android Auto cũng dùng được.", 12, color = Grey)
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
            OutlineBtn("Thoát chế độ demo", Modifier.fillMaxWidth()) { Demo.stop() }
        }
    }
}
