package vn.sklight.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs

/**
 * Biển giới hạn tốc độ nổi trên ứng dụng khác. Chỉ hiện khi giới hạn đang lấy từ bản đồ mở (OpenStreetMap), tức là không có app bản đồ nào
 * đang hiện biển (không mở bản đồ, hoặc Google Maps không có biển), để thay cho biển của app bản đồ. Trong SK Light thì hình Mô phỏng đã có biển.
 * Chỉ để tham khảo nên không đổi màu khi chạy quá (1.4.268). SK Driver đang mở thì ẩn vì SK Driver đã có biển riêng. Kéo được sang chỗ khác; kéo xuống ô dấu X rồi thả là tắt (1.4.276, bật lại ở thẻ Tra giới hạn tốc độ theo vị trí). Cần quyền hiển thị trên ứng dụng khác (cùng quyền với nút nổi).
 */
@SuppressLint("StaticFieldLeak", "ClickableViewAccessibility")
object LimitSign {
    private var view: SignView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var bin: ThungX? = null
    private var px = -1; private var py = -1          // vị trí người dùng đã kéo tới (giữ trong lần chạy này)
    /** Vùng biển đang chiếm trên màn hình: bộ quét biển của ScreenReader bỏ qua vùng này, kẻo đọc lại chính biển của app. */
    @Volatile var rect: Rect? = null

    private class SignView(c: Context) : View(c) {
        var n = 0
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(cv: Canvas) {
            val s = minOf(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f
            if (n <= 0) {      // 1.4.182: bản đồ mở chưa có số cho đoạn này → biển xám ghi chữ, không để trống
                p.style = Paint.Style.FILL; p.color = 0xE6FFFFFF.toInt(); cv.drawCircle(cx, cy, s * 0.48f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.07f; p.color = 0xFF9AA0AC.toInt(); cv.drawCircle(cx, cy, s * 0.43f, p)
                p.style = Paint.Style.FILL; p.color = 0xFF333333.toInt(); p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
                p.textSize = s * 0.15f
                cv.drawText(L.tr("Chưa có"), cx, cy - s * 0.04f, p); cv.drawText(L.tr("dữ liệu"), cx, cy + s * 0.15f, p)
                return
            }
            p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt(); cv.drawCircle(cx, cy, s * 0.48f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.11f; p.color = 0xFFE53935.toInt(); cv.drawCircle(cx, cy, s * 0.42f, p)
            p.style = Paint.Style.FILL; p.color = 0xFF111111.toInt()
            p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER; p.textSize = s * (if (n >= 100) 0.34f else 0.42f)
            cv.drawText(n.toString(), cx, cy - (p.descent() + p.ascent()) / 2f, p)
        }
    }

    /** Gọi trên luồng chính mỗi khi giới hạn, tốc độ hoặc trạng thái màn hình app đổi. */
    fun sync() {
        try {
            val c = SA.app.applicationContext
            val lim = S.speedLimit.intValue
            val want = SA.bienNoi.value && S.limitOsm.value && ((Limit.source == 2 && lim > 0) || S.limitNoData.value) && !S.uiStarted && !DriverLink.showing() && Settings.canDrawOverlays(c)
            if (!want) { hide(); return }
            val v = view
            if (v != null) { if (v.n != lim) { v.n = lim; v.invalidate() }; return }
            val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val d = c.resources.displayMetrics.density
            val size = (64 * d).toInt()
            val l = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
            l.gravity = Gravity.TOP or Gravity.START
            l.x = if (px >= 0) px else (16 * d).toInt(); l.y = if (py >= 0) py else (110 * d).toInt()
            val nv = SignView(c).apply { n = lim }
            var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
            val x = ThungX(c); bin = x
            nv.setOnTouchListener { _, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = l.x; sy = l.y; moved = false }
                    MotionEvent.ACTION_MOVE -> if (moved || abs(e.rawX - dx) > 8 * d || abs(e.rawY - dy) > 8 * d) {
                        moved = true
                        l.x = sx + (e.rawX - dx).toInt(); l.y = sy + (e.rawY - dy).toInt(); px = l.x; py = l.y
                        try { wm.updateViewLayout(nv, l) } catch (_: Exception) {}
                        mark(l, size); x.keo(e.rawX, e.rawY)
                    }
                    MotionEvent.ACTION_UP -> if (x.tha(e.rawX, e.rawY) && moved) {
                        px = -1; py = -1; SA.bienNoi.value = false; S.saveSettings(); hide()
                        Notice.show(c, L.tr("Đã tắt biển tốc độ nổi. Bật lại ở trang Dẫn đường."), true)
                    }
                    MotionEvent.ACTION_CANCEL -> x.cat()
                }
                true
            }
            wm.addView(nv, l)
            view = nv; lp = l; mark(l, size)
        } catch (_: Exception) { hide() }
    }

    private fun mark(l: WindowManager.LayoutParams, size: Int) { val m = size / 2; rect = Rect(l.x - m, l.y - m, l.x + size + m, l.y + size + m) }

    fun hide() {
        bin?.cat(); bin = null
        val v = view ?: return
        try { (SA.app.applicationContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
        view = null; lp = null; rect = null
    }
}
