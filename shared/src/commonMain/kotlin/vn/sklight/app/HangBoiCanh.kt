package vn.sklight.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import vn.sklight.app.res.*

private val DeepPink: Color get() = AccentText
private val RAINBOW_DOT = listOf(Color(0xFFFE2B48), Color(0xFFFED119), Color(0xFF40E01E), Color(0xFF1AF4EA), Color(0xFF4E78FF), Color(0xFF8A01FF))

fun sceneBrush(sc: Scene): Brush = if (sc.rainbow) Brush.horizontalGradient(RAINBOW_DOT) else SolidColor(rgbColor(sc.c1))

// ===================== BỐI CẢNH YÊU THÍCH =====================
/** Hàng bối cảnh ở đầu trang Đèn: "Thêm" để lưu cài đặt đang dùng và xóa bớt; chạm để dùng; giữ lâu để đổi tên, cập nhật, xóa. */
@Composable
fun SceneRow() {
    var manage by remember { mutableStateOf(false) }
    var edit by remember { mutableIntStateOf(-1) }
    val all = Scenes.all()
    val scScroll = rememberScrollState()
    var scW by remember { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().onSizeChanged { scW = it.width }.horizontalScroll(scScroll).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(CardBg).border(1.dp, Pink, RoundedCornerShape(22.dp))
                .clickable { manage = true }.padding(start = 10.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Add, "Thêm hoặc xóa bối cảnh yêu thích", tint = DeepPink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            T("Thêm", 13, FontWeight.Bold, DeepPink)
        }
        all.forEachIndexed { i, sc ->
            val on = S.sceneSel.intValue == i
            val tap by rememberUpdatedState({ Scenes.apply(i) })
            val hold by rememberUpdatedState({ edit = i })
            Row(
                Modifier.height(44.dp).arc3d(scScroll) { scW }.tilt3d().clip(RoundedCornerShape(22.dp)).background(if (on) tint(0.12f) else ChipBg)
                    .border(1.dp, if (on) Pink else Bd, RoundedCornerShape(22.dp))
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { hold() }, onTap = { tap() }) }
                    .padding(start = 10.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(sceneBrush(sc)).border(1.dp, Color(0x26172032), CircleShape))
                Spacer(Modifier.width(8.dp))
                T(sc.name, 13, if (on) FontWeight.ExtraBold else FontWeight.SemiBold)
            }
        }
    }
    if (manage) {
        var name by remember { mutableStateOf("") }
        val full = all.size >= Scenes.MAX
        androidx.compose.ui.window.Dialog(onDismissRequest = { manage = false }) {
            val sh = RoundedCornerShape(26.dp)
            Column(Modifier.fillMaxWidth().clip(sh).background(CardBg).border(1.dp, Bd, sh).padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("Bối cảnh yêu thích", 19, FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Box(Modifier.size(40.dp).clip(CircleShape).background(ChipBg).clickable { manage = false }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, "Đóng", tint = SubTxt, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(18.dp)).background(ChipBg).border(1.dp, Bd, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.text.BasicTextField(
                        name, { name = it.take(18) }, singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Txt, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Pink),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (name.isEmpty()) T("Tên bối cảnh, ví dụ: Đi làm", 14, color = Grey); inner() } }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(18.dp)).background(if (full) Grey else Pink).clickable { if (!full && Scenes.saveCurrent(name)) name = "" },
                    contentAlignment = Alignment.Center
                ) { T(if (full) "Đã đủ ${Scenes.MAX} bối cảnh, xóa bớt để thêm" else "Lưu cài đặt đang dùng", 14, FontWeight.Bold, Color.White) }
                Spacer(Modifier.height(18.dp))
                T("Đang có", 12, FontWeight.Bold, SubTxt)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (all.isEmpty()) T("Chưa có bối cảnh nào.", 13, color = Grey)
                    all.forEachIndexed { i, sc ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(ChipBg).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(22.dp).clip(CircleShape).background(sceneBrush(sc)).border(1.dp, Color(0x26FFFFFF), CircleShape))
                            Spacer(Modifier.width(12.dp))
                            T(sc.name, 15, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Box(Modifier.size(40.dp).clip(CircleShape).clickable { Scenes.delete(i) }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Close, "Xóa bối cảnh ${sc.name}", tint = Grey, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(16.dp)).clickable { Scenes.restore() }, contentAlignment = Alignment.Center) {
                    T("Khôi phục 5 bối cảnh có sẵn", 13, FontWeight.Bold, Pink)
                }
            }
        }
    }
    val cur = all.getOrNull(edit)
    if (cur != null) {
        var name by remember(edit) { mutableStateOf(cur.name) }
        AlertDialog(
            onDismissRequest = { edit = -1 },
            confirmButton = { TextButton(onClick = { Scenes.rename(edit, name); edit = -1 }) { T("Lưu tên", 14, FontWeight.Bold, Pink) } },
            dismissButton = { TextButton(onClick = { edit = -1 }) { T("Đóng", 14, FontWeight.Bold) } },
            title = { T("Bối cảnh: ${cur.name}", 17, FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it.take(18) }, singleLine = true)
                    OutlineBtn("Cập nhật theo cài đặt đang dùng", Modifier.fillMaxWidth()) { Scenes.update(edit); edit = -1 }
                    OutlineBtn("Xóa bối cảnh này", Modifier.fillMaxWidth()) { Scenes.delete(edit); edit = -1 }
                }
            }
        )
    }
}

// ===================== LOGO =====================
/** Logo SK ở cuối mỗi trang (màn dọc). */
@Composable
fun LogoFooter() {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
        Image(painterResource(Res.drawable.sk_logo), "SK Ambient Light", Modifier.height(34.dp).alpha(0.95f).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { Cong.chamLogo() }, contentScale = ContentScale.Fit)
    }
}

