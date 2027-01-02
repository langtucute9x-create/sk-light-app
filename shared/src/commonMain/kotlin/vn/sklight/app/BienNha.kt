package vn.sklight.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen

/** Chỗ các biển tốc độ do chính SK Light đang vẽ trên màn hình, để bộ đọc màn hình bỏ qua. */
object BienNha { val vung = HashMap<Any, IntArray>() }

/** Gắn vào mỗi biển tốc độ app tự vẽ. */
@Composable
fun danhDauBien(): Modifier {
    val k = remember { Any() }
    DisposableEffect(k) { onDispose { BienNha.vung.remove(k) } }
    return Modifier.onGloballyPositioned { val p = it.positionOnScreen(); BienNha.vung[k] = intArrayOf(p.x.toInt(), p.y.toInt(), p.x.toInt() + it.size.width, p.y.toInt() + it.size.height) }
}
