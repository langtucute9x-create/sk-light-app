package vn.sklight.app

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/** Công tắc Luôn chạy nền. Tắt (mặc định, điện thoại): chạy nền nhưng mất kết nối hộp quá 1 phút thì dừng. Bật (màn hình xe / Android box): chạy nền liên tục. */
@Composable
fun RunModeRow() {
    if (!co(TinhNang.CHAY_NEN_BAT_MAY)) return
    val ctx = LocalContext.current
    // màn hình xe / Android box (máy không có pin): luôn chạy nền, không hiện công tắc
    if (S.isCar.value) { T("Máy này là màn hình xe / Android box nên app luôn chạy nền.", 12, color = Grey); return }
    SwitchRow("Luôn chạy nền", "", SA.alwaysBg.value) {
        SA.alwaysBg.value = it; S.saveSettings(); SA.syncService(ctx); if (it) S.autoConnect()
    }
}

/** Ô gõ mã, biển số: bảo bàn phím đừng bỏ dấu. Bàn phím tiếng Việt (Telex, VNI) tự ghép "AX" thành "Ã", "DD" thành "Đ"
 *  nên mã bị mất chữ. TYPE_NULL: bàn phím gửi thẳng từng phím. Không dùng kiểu mật khẩu vì máy OPPO che đen màn khi chụp. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PhimTho(content: @Composable () -> Unit) = InterceptPlatformTextInput({ req, next ->
    next.startInputMethod(object : PlatformTextInputMethodRequest {
        override fun createInputConnection(outAttributes: EditorInfo): InputConnection = req.createInputConnection(outAttributes).also {
            outAttributes.inputType = InputType.TYPE_NULL
        }
    })
}, content)
