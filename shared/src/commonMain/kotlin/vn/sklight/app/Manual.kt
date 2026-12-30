package vn.sklight.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import org.jetbrains.compose.resources.painterResource
import vn.sklight.app.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// ===================== CẨM NANG SỬ DỤNG =====================
// Bản gọn: 8 mục, mỗi mục một ảnh đánh số bước (dọc/ngang), tối đa 4 bước, phần "Xem thêm" gập sẵn.
// Số thứ tự mục được dùng ở Voice.kt (mục Giọng nói = 5). Đổi thứ tự thì sửa theo.

@Composable
private fun QuickCard(i: Int, q: Quick, open: Boolean, toggle: () -> Unit) {
    val land = LocalWindowInfo.current.containerSize.let { it.width > it.height }
    var more by remember { mutableStateOf(false) }
    Card {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(if (open) Pink else Pink.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                T("${i + 1}", 14, FontWeight.Bold, if (open) androidx.compose.ui.graphics.Color.White else Pink)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { T(q.title, 15, FontWeight.Bold); T(q.sub, 12, color = Grey) }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = SubTxt, modifier = Modifier.size(22.dp))
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            if (q.d != null && q.n != null) {
                Image(
                    painterResource(if (land) q.n else q.d), q.title,
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(BorderStroke(1.dp, Grey.copy(alpha = 0.35f)), RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.FillWidth
                )
                Spacer(Modifier.height(8.dp))
            }
            q.steps.forEachIndexed { k, s ->
                Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(Pink), contentAlignment = Alignment.Center) {
                        T("${k + 1}", 12, FontWeight.Bold, androidx.compose.ui.graphics.Color.White)
                    }
                    Spacer(Modifier.width(8.dp))
                    T(s, 14, modifier = Modifier.weight(1f))
                }
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Pink.copy(alpha = 0.08f)).padding(10.dp)) { T(q.note, 13, color = SubTxt) }
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { more = !more }, verticalAlignment = Alignment.CenterVertically) {
                T(if (more) "Thu gọn" else "Xem thêm", 13, FontWeight.Bold, Pink, Modifier.weight(1f))
                Icon(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Pink, modifier = Modifier.size(20.dp))
            }
            if (more) {
                for (l in q.more) Row(Modifier.padding(bottom = 7.dp)) {
                    T("•", 13, FontWeight.Bold, Pink, Modifier.width(14.dp))
                    T(l, 13, color = SubTxt, modifier = Modifier.weight(1f))
                }
                if (q.cmds) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Divider(4.dp, 6.dp); DongRieng.cauLenh() }
            }
        }
    }
}

@Composable
fun ManualPage() {
    var open by S.manualOpen
    val muc = remember { mucCamNang(laIphone, Cong.ban == Ban.CH_PLAY) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BackRow(0, "Cài đặt")
        Card {
            GroupTitle(Icons.Filled.MenuBook, "Cẩm nang sử dụng", 16)
            Spacer(Modifier.height(6.dp))
            T("Chạm một mục để mở. Viết theo bản SK Light ${S.VER}.", 12, color = Grey)
        }
        muc.forEachIndexed { i, q -> QuickCard(i, q, open == i) { open = if (open == i) -1 else i } }
    }
}
