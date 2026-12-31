package vn.sklight.app

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

/** Ô dấu X ở giữa cạnh dưới màn hình, hiện lúc đang kéo một hình nổi: thả hình vào đây là tắt hình đó. Dùng chung cho nút nổi và biển tốc độ nổi. */
internal class ThungX(private val c: Context, private val coChu: Float = 24f) {
    private val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val d = c.resources.displayMetrics.density
    private var o: TextView? = null
    private var gan = false
    private fun nen(nong: Boolean) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (nong) 0xFFF44336.toInt() else 0xCC15161C.toInt()); setStroke((2 * d).toInt(), Color.WHITE) }

    /** Ngón tay đang ở ([x], [y]) trên màn hình: hiện ô nếu chưa có, đỏ và to lên khi đã tới gần. */
    fun keo(x: Float, y: Float) {
        if (o == null) {
            val v = TextView(c).apply { text = "\u2715"; gravity = Gravity.CENTER; textSize = coChu / NHO; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; background = nen(false); scaleX = NHO; scaleY = NHO }
            val l = WindowManager.LayoutParams((TO * d).toInt(), (TO * d).toInt(), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; this.y = (30 * d).toInt() }
            try { wm.addView(v, l); o = v } catch (_: Exception) { return }
        }
        val n = trung(x, y)
        if (n != gan) { gan = n; o?.apply { background = nen(n); scaleX = if (n) 1f else NHO; scaleY = if (n) 1f else NHO } }
    }

    private fun trung(x: Float, y: Float): Boolean {
        val v = o ?: return false
        if (v.width == 0) return false          // ô vừa thêm, chưa có chỗ
        val p = IntArray(2); v.getLocationOnScreen(p)          // chỗ thật trên màn hình, đúng cả khi máy có thanh điều hướng
        val s = v.scaleX          // đang phóng to thì góc trên trái lệch ra ngoài
        return gan(x, y, p[0] + v.width * s / 2f, p[1] + v.height * s / 2f, d)
    }

    /** Ngón tay vừa thả: cất ô, trả về true nếu thả trúng ô. */
    fun tha(x: Float, y: Float): Boolean { val t = trung(x, y); cat(); return t }
    fun cat() { val v = o ?: return; o = null; gan = false; try { wm.removeView(v) } catch (_: Exception) {} }

    companion object {
        private const val TO = 77          // cửa sổ to bằng ô lúc phóng to, kẻo ô bị cắt mép; bình thường thu lại còn 64
        private const val NHO = 64f / TO
        fun gan(x: Float, y: Float, ox: Float, oy: Float, d: Float) = abs(x - ox) < 76 * d && abs(y - oy) < 84 * d
    }
}
