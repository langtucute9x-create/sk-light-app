package vn.sklight.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily

/** Đang vẽ xe 3D (chỉ bản có xe 3D bật lên, xem ganPhanXe); [car3dAuto] = app tự tắt vì máy vẽ không kịp. */
val car3dOn = mutableStateOf(false)
val car3dAuto = mutableStateOf(false)

/** Chỗ đặt hình xe trong bảng đồng hồ. Android cắm xe 3D vào đây; iPhone vẽ hình xe 2D cho tới khi có xe 3D riêng. */
object XeHinh {
    var co3D = false
    var dat3D: (Boolean) -> Unit = {}
    /** Tham số: trạng thái xe, nhịp nháy, khung, hình 2D thay thế. */
    var ve: @Composable (CarView, Boolean, Modifier, @Composable () -> Unit) -> Unit = { _, _, _, hinh2D -> hinh2D() }
    /** Giây của vòng mẫu cần vẽ đứng yên khi thử giao diện, -1 = không thử. */
    var mauThu: () -> Float = { -1f }
}

/** Chiều cao màn hình (dp) mà khung app nhận được. */
val LocalCaoMan = compositionLocalOf { 800 }
/** Chữ hẹp cho số trên mặt đồng hồ. */
var phongHep: FontFamily = FontFamily.SansSerif
/** Bỏ khoảng đệm trên dưới của chữ (chỉ Android có). */
var khongDem: (TextStyle) -> TextStyle = { it }
