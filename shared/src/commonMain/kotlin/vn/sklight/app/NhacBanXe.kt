package vn.sklight.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Nhắc khi bản CH Play (cho điện thoại) đang chạy trên màn hình xe. [daTat] = người dùng đã bấm đóng. */
fun canNhacBanXe(ban: Ban, laManXe: Boolean, daTat: Boolean): Boolean = ban == Ban.CH_PLAY && laManXe && !daTat

/** Không ghi đường dẫn tải: CH Play không cho app chỉ sang nơi cài khác. */
@Composable
fun NhacBanXe(modifier: Modifier = Modifier) {
    var daTat by remember { mutableStateOf(may.kho("sklight").co("nhacBanXe")) }
    if (!canNhacBanXe(Cong.ban, S.isCar.value, daTat)) return
    val sh = RoundedCornerShape(Theme.r(8))
    Row(modifier.fillMaxWidth().clip(sh).background(Pink.copy(alpha = 0.12f)).border(1.dp, Pink, sh).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        T("Bản này dành cho điện thoại. Màn hình xe có bản riêng, hãy liên hệ nơi lắp đèn.", 12, FontWeight.SemiBold, modifier = Modifier.weight(1f))
        T("Đóng", 12, FontWeight.Bold, color = Pink, modifier = Modifier.clickable { daTat = true; may.kho("sklight").ghi { dat("nhacBanXe", true) } }.padding(horizontal = 10.dp, vertical = 8.dp))
    }
}
