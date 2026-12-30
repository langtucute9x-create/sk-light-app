package vn.sklight.app

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Nút quay lại trang Cài đặt, dùng ở đầu các trang con. */
@Composable
fun BackToSettings() {
    Row(
        Modifier.height(44.dp).block(false, RoundedCornerShape(Theme.r(8)), CardBg).clickable { S.subPage.intValue = 0 }.padding(start = 10.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.ArrowBack, null, tint = Txt, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        T("Cài đặt", 13, FontWeight.Bold)
    }
}

// ===================== CÀI ĐẶT NGÔN NGỮ =====================
@Composable
fun LanguagePage() {
    BackToSettings()
    Card {
        GroupTitle(Icons.Filled.Language, "Ngôn ngữ", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Chọn ngôn ngữ hiển thị của app.", 12)
        Spacer(Modifier.height(6.dp))
        L.NAMES.forEachIndexed { i, name ->
            val on = L.cur.intValue == i
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { L.set(i); S.saveSettings() }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp).border(2.dp, if (on) Pink else Grey, CircleShape), contentAlignment = Alignment.Center) {
                    if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(Pink))
                }
                Spacer(Modifier.width(12.dp))
                T(L.FLAGS[i], 22)
                Spacer(Modifier.width(10.dp))
                T(name, 15, if (on) FontWeight.Bold else FontWeight.Medium)
            }
        }
        if (L.cur.intValue != 0 && Cong.coTrang(4)) {
            Spacer(Modifier.height(6.dp))
            Hint("Ra lệnh bằng giọng nói hiện chỉ có khi dùng tiếng Việt.", 11)
        }
    }
}
