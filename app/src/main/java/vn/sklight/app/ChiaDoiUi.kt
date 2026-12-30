package vn.sklight.app

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap

// ===================== HỘP CHỌN HỘP ĐÈN + HỘP CHỌN APP CHIA ĐÔI (mẫu A, chủ dự án chọn 24/11) =====================

@Composable
private fun appIcon(pkg: String): ImageBitmap? {
    val ctx = LocalContext.current
    return remember(pkg) { try { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() } catch (_: Exception) { null } }
}

/** Mẫu A: xem trước chia đôi + hàng app (dùng khi máy chưa tự hiện danh sách app đang mở). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitPicker() {
    if (!Split.picking.value) return
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val allowed = remember(tick) { Split.usageAllowed(ctx) }
    var all by remember { mutableStateOf(false) }
    val list = remember(all, allowed, tick) { Split.apps(ctx, allowed && !all) }
    var sel by remember { mutableStateOf<Split.App?>(null) }
    val cur = sel ?: list.firstOrNull()
    ModalBottomSheet(onDismissRequest = { Split.picking.value = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = CardBg) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 22.dp).verticalScroll(rememberScrollState())) {
            T("Chia đôi màn hình", 19, FontWeight.ExtraBold)
            T("Chọn app sẽ nằm cạnh SK Light", 12, color = Grey)
            Spacer(Modifier.height(12.dp))
            // xem trước: SK Light một nửa, app đã chọn nửa kia
            Row(Modifier.fillMaxWidth().height(70.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(Theme.r(10))).background(tint(0.16f)), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lightbulb, null, tint = Pink, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); T("SK Light", 13, FontWeight.Bold, AccentText)
                }
                Row(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(Theme.r(10))).background(ChipBg).border(1.dp, Bd, RoundedCornerShape(Theme.r(10))).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    val ic = cur?.let { appIcon(it.pkg) }
                    if (ic != null) Image(ic, null, Modifier.size(24.dp)) else Icon(Icons.Filled.Apps, null, tint = Grey, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    T(cur?.name ?: "Chọn app", 13, FontWeight.Bold, maxLines = 1)
                }
            }
            Spacer(Modifier.height(14.dp))
            T(if (allowed && !all) "Đang mở gần đây" else "Ứng dụng", 13, FontWeight.Bold, SubTxt)
            Spacer(Modifier.height(8.dp))
            if (list.isEmpty()) T("Không tìm thấy app nào.", 13, color = Grey)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.pkg }) { a ->
                    val on = a.pkg == cur?.pkg
                    Column(Modifier.width(74.dp).clip(RoundedCornerShape(Theme.r(10))).clickable { sel = a }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(54.dp).clip(RoundedCornerShape(Theme.r(14))).border(if (on) 2.dp else 0.dp, if (on) Pink else Color.Transparent, RoundedCornerShape(Theme.r(14))).padding(5.dp), contentAlignment = Alignment.Center) {
                            val ic = appIcon(a.pkg)
                            if (ic != null) Image(ic, a.name, Modifier.fillMaxSize()) else Icon(Icons.Filled.Apps, a.name, tint = Grey)
                        }
                        Spacer(Modifier.height(4.dp))
                        T(a.name, 11, if (on) FontWeight.Bold else FontWeight.Normal, if (on) Txt else SubTxt, align = TextAlign.Center, maxLines = 2)
                    }
                }
            }
            if (!allowed && !BuildConfig.PLAY) {          // bản CH Play không có quyền xem mức sử dụng
                Spacer(Modifier.height(10.dp))
                Hint("Để chỉ hiện app đang mở, cho SK Light quyền xem mức sử dụng ứng dụng. Bật Hỗ trợ tiếp cận thì máy tự hiện danh sách app đang mở.", 12)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineBtn("Cho phép xem app đang mở", Modifier.weight(1.6f)) {
                        try { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                    }
                    OutlineBtn("Kiểm tra lại", Modifier.weight(1f)) { tick++ }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (allowed) Box(Modifier.clip(RoundedCornerShape(Theme.r(8))).clickable { all = !all; sel = null }.padding(8.dp)) {
                    T(if (all) "Chỉ hiện app đang mở" else "Hiện mọi ứng dụng", 13, FontWeight.SemiBold, SubTxt)
                }
                Spacer(Modifier.weight(1f))
                FillBtn("Chia đôi", Icons.Filled.VerticalSplit, Pink, Modifier.widthIn(min = 140.dp)) { cur?.let { Split.open(ctx, it.pkg) } }
            }
        }
    }
}
