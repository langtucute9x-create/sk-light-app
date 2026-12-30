package vn.sklight.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.min

@Composable
fun SetTitle(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Pink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        T(text, 16, FontWeight.Bold)
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
fun Kv(k: String, v: String) {
    Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        T(k, 13, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        // 23/12/2026: giá trị dài (vd "Nguyên bản nhà cung cấp…") chiếm hết hàng làm tên bị xuống dòng từng chữ; giới hạn để giá trị tự xuống dòng
        T(v, 13, FontWeight.SemiBold, align = TextAlign.End, modifier = Modifier.widthIn(max = 210.dp))
    }
}

@Composable
fun Feature(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = if (sub.isEmpty()) 60.dp else 76.dp).clickable(onClick = onClick).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = SubTxt, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { T(title, 16); if (sub.isNotEmpty()) T(sub, 13, color = SubTxt) }
        Icon(Icons.Filled.ChevronRight, null, tint = SubTxt, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun BackRow(to: Int, label: String) {
    Row(
        Modifier.height(44.dp).block(false, RoundedCornerShape(Theme.r(8)), CardBg).clickable { S.subPage.intValue = to }.padding(start = 10.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.ArrowBack, null, tint = Txt, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        T(label, 13, FontWeight.Bold)
    }
}
