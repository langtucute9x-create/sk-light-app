package vn.sklight.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

/** 1.4.272: bật / tắt biểu tượng "SK Light Mic" có sẵn trong bản APK đầy đủ. Bản CH Play không có thành phần này. */
object MicIcon {
    private fun comp(c: Context) = ComponentName(c.packageName, "vn.sklight.app.MicIconActivity")

    fun on(c: Context) = try {
        c.packageManager.getComponentEnabledSetting(comp(c)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } catch (_: Exception) { false }

    fun set(c: Context, on: Boolean): Boolean = try {
        val st = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        c.packageManager.setComponentEnabledSetting(comp(c), st, PackageManager.DONT_KILL_APP)
        true
    } catch (_: Exception) { false }
}

@Composable
fun MicIconRow() {
    if (!co(TinhNang.BIEU_TUONG_MIC)) return
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(MicIcon.on(ctx)) }
    SwitchRow("Nút SK Light Mic", "Thêm biểu tượng riêng, bấm là ra lệnh ngay. Dành cho màn hình xe, Android box.", on) {
        if (MicIcon.set(ctx, it)) {
            on = it
            Notice.show(ctx, L.tr(if (it) "Đã thêm biểu tượng SK Light Mic vào danh sách ứng dụng." else "Đã bỏ biểu tượng SK Light Mic."))
        }
    }
}
