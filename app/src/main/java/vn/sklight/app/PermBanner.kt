package vn.sklight.app

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// ===================== BÁO MẤT QUYỀN ĐỌC CHỈ ĐƯỜNG (1.4.182, chủ dự án duyệt 01/12/2026) =====================
// Máy hay tự thu hồi quyền đọc thông báo / Hỗ trợ tiếp cận sau khi cập nhật hệ thống hoặc dọn RAM: cảnh báo rẽ âm thầm ngừng chạy.
// Thanh đỏ dưới menu khi anh đang bật cảnh báo dẫn đường mà quyền bị tắt; nút "Cấp lại" mở đúng trang cài đặt. "Để sau" ẩn tới lần mở app sau.
// Không hiện khi xe đang chạy (≥ 10 km/h) để khỏi gây rối lúc lái.
object PermWatch {
    val notif = mutableStateOf(true)
    val acc = mutableStateOf(true)
    val later = mutableStateOf(false)
    private fun accDeclared(c: Context) = Acc.available() && try { c.packageManager.getServiceInfo(ComponentName(c, ScreenReader::class.java), 0); true } catch (_: Exception) { false }
    fun check(c: Context) {
        notif.value = (Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: "").contains(c.packageName)
        acc.value = !accDeclared(c) || Acc.on(c)
    }
    /** Có cảnh báo dẫn đường nào đang bật (cần đọc app bản đồ). */
    fun navUsed() = S.warnOn.value || S.speedWarn.value || S.camWarn.value || S.redCamWarn.value || S.banWarn.value || S.limitChgWarn.value
}

@Composable
fun PermBanner(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { while (true) { PermWatch.check(ctx); delay(3000) } }
    if (PermWatch.later.value || !PermWatch.navUsed()) return
    if (S.speedKmh.floatValue >= 10f) return
    val noNotif = !PermWatch.notif.value
    val noAcc = !PermWatch.acc.value && SA.screenAuto.value
    if (!noNotif && !noAcc) return
    val sh = RoundedCornerShape(Theme.r(8))
    Row(
        modifier.fillMaxWidth().clip(sh).background(Color(0xFFE53935).copy(alpha = 0.14f)).border(1.dp, Color(0xFFE53935), sh).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Filled.Warning, null, tint = Color(0xFFE53935), modifier = Modifier.size(18.dp))
        T(
            L.tr(if (noNotif && noAcc) "Máy đã tắt quyền đọc thông báo và Hỗ trợ tiếp cận: cảnh báo rẽ, quá tốc độ đang không chạy."
            else if (noNotif && !co(TinhNang.QUA_TOC_DO_BIEN)) "Máy đã tắt quyền đọc thông báo: cảnh báo rẽ đang không chạy."
            else if (noNotif) "Máy đã tắt quyền đọc thông báo: cảnh báo rẽ, quá tốc độ đang không chạy."
            else "Máy đã tắt quyền Hỗ trợ tiếp cận: không tự đọc được Gofa và app bản đồ."), 12, FontWeight.SemiBold, modifier = Modifier.weight(1f)
        )
        Box(Modifier.clip(RoundedCornerShape(Theme.r(6))).background(Color(0xFFE53935)).clickable {
            Setup.open(ctx, if (noNotif) Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS else Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }.padding(horizontal = 12.dp, vertical = 7.dp)) { T(L.tr("Cấp lại"), 12, FontWeight.Bold, Color.White) }
        T(L.tr("Để sau"), 12, color = Grey, modifier = Modifier.clickable { PermWatch.later.value = true }.padding(4.dp))
    }
}
