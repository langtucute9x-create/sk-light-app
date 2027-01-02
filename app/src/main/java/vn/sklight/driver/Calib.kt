package vn.sklight.driver

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Hình camera thu vừa khung, vẽ vạch chân trời, hai mép làn, điểm kéo và số đo của vật phía trước. */
@SuppressLint("ViewConstructor")
class CalibView(c: Context, private val cfg: Cfg, private val onDrag: () -> Unit) : View(c) {
    @Volatile var f: Frame? = null
    var dragOn = false
    @Volatile var autoBox: RectF? = null   // ô tô con đang dùng để tự căn
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dst = RectF()
    private var k = 1f
    private var lx = 0f
    private var ly = 0f

    override fun onDraw(cv: Canvas) {
        val fr = f
        val dm = resources.displayMetrics.density
        p.style = Paint.Style.FILL; p.typeface = Typeface.DEFAULT_BOLD
        if (fr == null) { p.color = Ui.WHITE; p.textSize = 16f * dm; p.textAlign = Paint.Align.CENTER; cv.drawText("Đang mở camera…", width / 2f, height / 2f, p); return }
        val bw = fr.bmp.width.toFloat(); val bh = fr.bmp.height.toFloat()
        k = min(width / bw, height / bh)
        val ox = (width - bw * k) / 2f; val oy = (height - bh * k) / 2f
        dst.set(ox, oy, ox + bw * k, oy + bh * k)
        val hinh = Engine.hinh?.takeIf { it.width == fr.bmp.width && it.height == fr.bmp.height } ?: fr.bmp          // hình mới nhất của camera, không chờ nhận diện
        p.isFilterBitmap = true; cv.drawBitmap(hinh, null, dst, p)
        // dùng thông số đang chỉnh (không chờ khung hình sau) để kéo thấy ngay
        val hy = cfg.horizon * bh; val vpx = bw / 2f + cfg.vx * bw; val lk = cfg.laneK
        fun X(x: Float) = ox + x * k
        fun Y(y: Float) = oy + y * k
        cv.save(); cv.clipRect(dst)
        // hai mép làn
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 4f * dm; p.color = Ui.GREEN
        val nb = bh - hy
        if (nb > 6f) for (s in floatArrayOf(-1f, 1f)) cv.drawLine(X(vpx + s * lk * 6f), Y(hy + 6f), X(vpx + s * lk * nb), Y(hy + nb), p)
        // vạch chân trời
        p.strokeWidth = 2f * dm; p.color = 0xFFFFD60A.toInt()
        cv.drawLine(dst.left, Y(hy), dst.right, Y(hy), p)
        // vật phía trước và số đo
        val l = fr.lead
        if (l != null) {
            p.strokeWidth = 3f * dm; p.color = Ui.levelColor(fr.level)
            cv.drawRoundRect(X(l.r.left), Y(l.r.top), X(l.r.right), Y(l.r.bottom), 6f * dm, 6f * dm, p)
            p.style = Paint.Style.FILL; p.textSize = 18f * dm; p.textAlign = Paint.Align.CENTER
            val s = "Đo được " + "%.1f".format(fr.dist).replace('.', ',') + " m"
            val tw = p.measureText(s) + 20f * dm; val cx = X(l.r.centerX()); val ty = (Y(l.r.top) - 10f * dm).coerceAtLeast(dst.top + 34f * dm)
            p.color = 0xE618181A.toInt(); cv.drawRoundRect(cx - tw / 2f, ty - 26f * dm, cx + tw / 2f, ty + 6f * dm, 16f * dm, 16f * dm, p)
            p.color = Ui.GREEN; cv.drawText(s, cx, ty - 4f * dm, p)
        }
        val ab = autoBox
        if (ab != null) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 4f * dm; p.color = 0xFFFFD60A.toInt()
            cv.drawRoundRect(X(ab.left), Y(ab.top), X(ab.right), Y(ab.bottom), 6f * dm, 6f * dm, p)
        }
        // điểm kéo ở chỗ hai mép gặp nhau
        if (dragOn) {
            p.style = Paint.Style.FILL; p.color = 0x77000000; cv.drawCircle(X(vpx), Y(hy), 20f * dm, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f * dm; p.color = 0xFFFFD60A.toInt(); cv.drawCircle(X(vpx), Y(hy), 20f * dm, p)
            p.style = Paint.Style.FILL; cv.drawCircle(X(vpx), Y(hy), 5f * dm, p)
        }
        cv.restore()
        p.style = Paint.Style.FILL
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val fr = f
        if (!dragOn || fr == null) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lx = e.x; ly = e.y }
            MotionEvent.ACTION_MOVE -> {
                // kéo ở đâu cũng được: điểm gặp nhau dịch theo ngón tay
                cfg.vx = (cfg.vx + (e.x - lx) / (fr.bmp.width * k)).coerceIn(-0.2f, 0.2f)
                cfg.horizon = (cfg.horizon + (e.y - ly) / (fr.bmp.height * k)).coerceIn(0.2f, 0.8f)
                lx = e.x; ly = e.y; onDrag(); invalidate()
            }
        }
        return true
    }
}

/** Hình minh họa: nhìn từ bên hông (xe mình, xe phía trước, khoảng cách) và nhìn từ camera (xe nằm giữa làn). */
class GuideView(c: Context, private val gap: () -> Float, private val front: () -> Float) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun car(cv: Canvas, x: Float, ground: Float, w: Float, body: Int, cam: Boolean) {
        val h = w * 0.34f; val wr = w * 0.09f
        p.style = Paint.Style.FILL; p.color = body
        cv.drawRoundRect(x, ground - wr - h * 0.55f, x + w, ground - wr, h * 0.12f, h * 0.12f, p)
        val roof = Path().apply { moveTo(x + w * 0.22f, ground - wr - h * 0.55f); lineTo(x + w * 0.32f, ground - wr - h); lineTo(x + w * 0.72f, ground - wr - h); lineTo(x + w * 0.84f, ground - wr - h * 0.55f); close() }
        cv.drawPath(roof, p)
        p.color = 0xFF0A0A0B.toInt()
        cv.drawCircle(x + w * 0.22f, ground - wr, wr, p); cv.drawCircle(x + w * 0.78f, ground - wr, wr, p)
        if (cam) { p.color = 0xFFFFD60A.toInt(); cv.drawCircle(x + w * 0.70f, ground - wr - h * 0.92f, wr * 0.55f, p) }
    }
    override fun onDraw(cv: Canvas) {
        val dm = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        val sh = h * 0.56f; val ground = sh * 0.9f
        p.typeface = Typeface.DEFAULT_BOLD
        // nhìn bên hông
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * dm; p.color = 0x66FFFFFF
        cv.drawLine(0f, ground, w, ground, p)
        val cw = w * 0.27f
        val ownX = w * 0.04f; val leadX = w * 0.69f
        car(cv, ownX, ground, cw, 0xFFB9BCC2.toInt(), true)
        car(cv, leadX, ground, cw, 0xFF5E626A.toInt(), false)
        val ownFront = ownX + cw; val y = ground - cw * 0.34f - 14f * dm
        // mũi tên khoảng cách: đầu xe mình tới đuôi xe trước
        p.color = Ui.GREEN; p.strokeWidth = 3f * dm
        cv.drawLine(ownFront, y, leadX, y, p)
        cv.drawLine(ownFront, y - 7f * dm, ownFront, y + 7f * dm, p); cv.drawLine(leadX, y - 7f * dm, leadX, y + 7f * dm, p)
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 17f * dm
        cv.drawText("đúng " + "%.0f".format(gap()) + " m", (ownFront + leadX) / 2f, y - 8f * dm, p)
        p.textSize = 11f * dm; p.color = Ui.MUTED
        cv.drawText("Camera (chấm vàng) cách đầu xe " + "%.1f".format(front()).replace('.', ',') + " m", w / 2f, sh + 12f * dm, p)
        // nhìn từ camera
        val top = sh + 20f * dm; val bw = w * 0.5f; val bx = (w - bw) / 2f; val bh = h - top - 2f * dm
        p.style = Paint.Style.FILL; p.color = 0xFF161618.toInt(); cv.drawRoundRect(bx, top, bx + bw, top + bh, 8f * dm, 8f * dm, p)
        cv.save(); cv.clipRect(bx, top, bx + bw, top + bh)
        val vx = bx + bw / 2f; val vy = top + bh * 0.3f
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f * dm; p.color = Ui.GREEN
        cv.drawLine(vx, vy, bx + bw * 0.02f, top + bh, p); cv.drawLine(vx, vy, bx + bw * 0.98f, top + bh, p)
        p.color = 0x55FFD60A; p.strokeWidth = 1.5f * dm; cv.drawLine(bx, vy, bx + bw, vy, p)
        val rw = bw * 0.2f; val ry = top + bh * 0.52f
        p.style = Paint.Style.FILL; p.color = 0xFF5E626A.toInt(); cv.drawRoundRect(vx - rw / 2f, ry - rw * 0.7f, vx + rw / 2f, ry, 5f * dm, 5f * dm, p)
        p.color = 0xFFFF453A.toInt(); cv.drawRect(vx - rw * 0.46f, ry - rw * 0.42f, vx - rw * 0.3f, ry - rw * 0.3f, p); cv.drawRect(vx + rw * 0.3f, ry - rw * 0.42f, vx + rw * 0.46f, ry - rw * 0.3f, p)
        cv.restore()
        p.color = Ui.WHITE; p.textSize = 12f * dm; p.textAlign = Paint.Align.LEFT
        cv.drawText("Hình camera thấy:", 4f * dm, top + 16f * dm, p)
        cv.drawText("đuôi xe nằm giữa hai vạch làn", 4f * dm, top + 32f * dm, p)
        cv.drawText("xe mình đứng yên, bánh thẳng", 4f * dm, top + 48f * dm, p)
    }
    override fun onMeasure(wSpec: Int, hSpec: Int) { setMeasuredDimension(MeasureSpec.getSize(wSpec), Ui.dp(context, 200f)) }
}

/**
 * Màn Cân chỉnh 5 bước: nguồn hình, tốc độ xử lý, căn làn và chân trời, độ cao camera, thử với xe đỗ.
 * Bố cục các bước tham khảo kho Lucian UX/UI Prompt #042 (MIT License (c) 2026 Seokwoooo, https://lucianlabs.dev/uxui-prompt/). Viết lại bằng View.
 */
@SuppressLint("ViewConstructor")
class CalibScreen(private val act: MainActivity, private val onExit: () -> Unit) : LinearLayout(act) {
    private lateinit var panelV: View
    private var portNow: Boolean? = null
    private val cfg = act.cfg
    private var n = 3
    private val view = CalibView(act, cfg) { syncBars() }
    private val dots = ArrayList<TextView>()
    private val stepTxt = Ui.text(act, "", 14f, Ui.MUTED)
    private val title = Ui.text(act, "", 22f, Ui.WHITE, true)
    private val desc = Ui.text(act, "", 14f, 0xFFC9CCD1.toInt())
    private val body = FrameLayout(act)
    private val pages = ArrayList<View>()
    private val live2 = Ui.text(act, "Đang đo…", 20f, Ui.GREEN, true)
    private val live2b = Ui.text(act, "", 14f, Ui.MUTED)
    private val lvl = Ui.text(act, "", 14f, Ui.MUTED)
    private val autoTxt = Ui.text(act, "", 13f, Ui.MUTED)
    private val frontTxt = Ui.text(act, "", 20f, Ui.WHITE, true)
    private val live5 = Ui.text(act, "Chưa thấy xe phía trước", 20f, Ui.GREEN, true)
    private val khopNhac = Ui.text(act, "", 13f, Ui.AMBER)
    private var cuoi5 = -1f; private var gap5 = 5f          // bước 5: số mét đang hiện, số mét thật người dùng chọn
    private val back = Ui.pill(act, "Quay lại") { if (n > 1) { thoiDo(); n--; render() } }
    private val next = Ui.pill(act, "Tiếp tục", true) { thoiDo(); if (n < 5) { n++; render() } else onExit() }
    private var barH: SeekBar? = null
    private var barV: SeekBar? = null
    private var barL: SeekBar? = null
    private var barC: SeekBar? = null
    private var lblH: TextView? = null
    private var lblV: TextView? = null
    private var lblL: TextView? = null
    private var lblC: TextView? = null
    private var syncing = false
    // tự căn bằng xe phía trước
    private var autoMode = false
    private var gapM = 5f
    private var collecting = false
    private val smp = ArrayList<FloatArray>()   // mỗi mẫu: đáy, bề ngang, tâm ngang, rộng hình, cao hình
    private val autoStat = Ui.text(act, "Chưa thấy ô tô con phía trước", 14f, Ui.MUTED, true)
    private val autoFront = Ui.text(act, "", 18f, Ui.WHITE, true)
    private val autoRes = Ui.text(act, "", 13f, Ui.GREEN)
    private val khopBtn: android.widget.TextView = Ui.pill(act, "Khớp số đo", true) { startCollect() }
    private val khopRes = Ui.text(act, "", 13f, Ui.MUTED)
    private val goBtn = Ui.pill(act, "Căn ngay", true) { startCollect() }
    private lateinit var autoPage: View
    private val guide = GuideView(act, { gapM }, { cfg.front })

    private val T = listOf(
        "Chọn nguồn hình" to "Đổi nguồn hình trong Cài đặt: camera sau của điện thoại (gắn ngang trên kính lái), camera hành trình Wi-Fi hoặc camera màn hình xe.",
        "Kiểm tra tốc độ xử lý" to "Xử lý càng nhanh, số mét cập nhật càng kịp. Có thể thử GPU; máy không hợp thì app tự quay về CPU.",
        "Căn làn và chân trời" to "Kéo trên hình (hoặc ba thanh dưới) đến khi hai mép xanh trùng hai vạch làn. Chỗ hai mép gặp nhau là chân trời.",
        "Nhập độ cao camera" to "Đo từ mặt đường lên ống kính. Xe con thường 110 đến 140 cm, xe gầm cao hơn.",
        "Thử với xe đỗ phía trước" to "Đỗ xe sau một ô tô con. Dùng thước dây đo từ đầu xe mình tới đuôi xe đó, chọn đúng số mét bên dưới rồi bấm Khớp số đo."
    )

    init {
        orientation = HORIZONTAL
        setBackgroundColor(Ui.BLACK)
        val d = { v: Float -> Ui.dp(act, v) }
        val panel = LinearLayout(act).apply {
            orientation = VERTICAL
            background = Ui.bg(0xFF0A0A0B.toInt(), d(24f).toFloat(), Ui.LINE, d(1f))
            setPadding(d(18f), d(12f), d(18f), d(10f))
        }
        // đầu bảng: 5 vòng tròn bước + chữ "bước n / 5" trên cùng một hàng (màn điện thoại nằm ngang rất thấp)
        val row = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        for (i in 1..5) {
            val t = Ui.text(act, i.toString(), 14f, Ui.WHITE, true).apply { gravity = Gravity.CENTER; setOnClickListener { n = i; render() } }
            dots.add(t); row.addView(t, LayoutParams(d(36f), d(36f)).apply { rightMargin = d(8f) })
        }
        row.addView(stepTxt, LayoutParams(-2, -2).apply { leftMargin = d(6f) })
        panel.addView(row)
        // phần giữa cuộn được để không bị cắt trên màn thấp
        val mid = LinearLayout(act).apply { orientation = VERTICAL }
        mid.addView(title, LayoutParams(-1, -2).apply { topMargin = d(8f) })
        mid.addView(desc, LayoutParams(-1, -2).apply { topMargin = d(2f) })
        mid.addView(body, LayoutParams(-1, -2).apply { topMargin = d(6f) })
        panel.addView(ScrollView(act).apply { isVerticalScrollBarEnabled = false; addView(mid) }, LayoutParams(-1, 0, 1f))
        // 5 trang nội dung
        val srcNow = when (cfg.src) { 0 -> "Camera sau của điện thoại"; 1 -> "Camera Wi-Fi (MJPEG)"; 2 -> "Camera Wi-Fi (RTSP)"; else -> "Camera màn hình Android (uCarDvr)" }
        pages.add(col(Ui.row(act, "Đang dùng", srcNow, null), Ui.row(act, "Camera USB loại webcam", "Cần biết loại camera và màn hình trên xe", Ui.soon(act))))
        pages.add(col(live2, live2b, Ui.row(act, "Thử dùng GPU", "Thử nghiệm. Lỗi thì tự quay về CPU", Ui.switch(act, cfg.gpu) { cfg.gpu = it; act.requestRebuild() })))
        pages.add(col(
            bar("Chân trời", 20, 80, { (cfg.horizon * 100).roundToInt() }, { cfg.horizon = it / 100f }, { "$it%" }, 0),
            bar("Hướng thẳng", -200, 200, { (cfg.vx * 1000).roundToInt() }, { cfg.vx = it / 1000f }, { (if (it > 0) "+" else "") + it / 10 + "%" }, 1),
            bar("Bề rộng làn", 50, 300, { (cfg.laneK * 100).roundToInt() }, { cfg.laneK = it / 100f }, { "$it" }, 2),
            lvl,
            Ui.row(act, "Tự tinh chỉnh khi xe chạy", "Nên bật. App tự căn hướng, độ cao và thước đo theo vạch làn, mặt đường và tốc độ xe. Số đã căn tay vẫn giữ cho xe ở gần", Ui.switch(act, cfg.autoH) { cfg.autoH = it; cfg.save() }),
            autoTxt,
            Ui.pill(act, "Tự căn có hình hướng dẫn", true) { autoMode = true; collecting = false; autoRes.text = ""; render() },
            Ui.pill(act, "Căn theo xe vừa thấy") { val e = Engine.autoEst; if (e in 0.2f..0.8f) { cfg.horizon = e; cfg.save(); syncBars(); view.invalidate() } }
        ))
        pages.add(col(bar("Độ cao camera", 80, 200, { (cfg.camH * 100).roundToInt() }, { cfg.camH = it / 100f }, { "$it cm" }, 3)))
        val fm = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fm.addView(Ui.text(act, "Camera tới đầu xe", 15f, Ui.WHITE, true), LayoutParams(0, -2, 1f))
        fm.addView(Ui.pill(act, "−") { cfg.front = (cfg.front - 0.1f).coerceAtLeast(0f); cfg.save(); syncBars() }, LayoutParams(d(52f), d(48f)))
        fm.addView(frontTxt, LayoutParams(-2, -2).apply { leftMargin = d(12f); rightMargin = d(12f) })
        fm.addView(Ui.pill(act, "+") { cfg.front = (cfg.front + 0.1f).coerceAtMost(4f); cfg.save(); syncBars() }, LayoutParams(d(52f), d(48f)))
        val frontHelp = Ui.text(act, "Đo từ camera tới đầu xe (mép trước nắp ca-pô). Số mét báo ra sẽ tính từ đầu xe mình tới đuôi xe phía trước.", 12f, Ui.MUTED)
        val sm = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sm.addView(Ui.text(act, "Cách thật", 15f, Ui.WHITE, true), LayoutParams(0, -2, 1f)); sm.addView(Ui.seg(act, listOf("5 m", "8 m", "10 m"), 0) { gap5 = if (it == 0) 5f else if (it == 1) 8f else 10f }, LayoutParams(-2, -2))
        val tm = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        tm.addView(Ui.text(act, "Chỉnh tay số đo", 15f, Ui.WHITE, true), LayoutParams(0, -2, 1f))
        tm.addView(Ui.pill(act, "−") { chinhMet(-0.2f) }, LayoutParams(d(52f), d(48f)))
        tm.addView(Ui.pill(act, "+") { chinhMet(0.2f) }, LayoutParams(d(52f), d(48f)).apply { leftMargin = d(12f) })
        pages.add(col(live5, khopNhac, fm, frontHelp, sm, khopBtn, khopRes, tm))
        for (pg in pages) body.addView(pg, FrameLayout.LayoutParams(-1, -2))
        val gapSeg = Ui.seg(act, listOf("3 m", "5 m", "8 m"), 1) { gapM = if (it == 0) 3f else if (it == 1) 5f else 8f; guide.invalidate() }
        val gm = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        gm.addView(Ui.text(act, "Khoảng cách", 15f, Ui.WHITE, true), LayoutParams(0, -2, 1f)); gm.addView(gapSeg, LayoutParams(-2, -2))
        val fm2 = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fm2.addView(Ui.text(act, "Camera tới đầu xe", 15f, Ui.WHITE, true), LayoutParams(0, -2, 1f))
        fm2.addView(Ui.pill(act, "−") { cfg.front = (cfg.front - 0.1f).coerceAtLeast(0f); cfg.save(); syncBars(); guide.invalidate() }, LayoutParams(d(52f), d(48f)))
        fm2.addView(autoFront, LayoutParams(-2, -2).apply { leftMargin = d(12f); rightMargin = d(12f) })
        fm2.addView(Ui.pill(act, "+") { cfg.front = (cfg.front + 0.1f).coerceAtMost(4f); cfg.save(); syncBars(); guide.invalidate() }, LayoutParams(d(52f), d(48f)))
        val tip = Ui.text(act, "Đo bằng thước dây từ đầu xe mình tới đuôi xe phía trước (khoảng 7 bước chân là 5 m). Dùng ô tô con, đang đứng yên; mình đứng thẳng giữa làn.", 12f, Ui.MUTED)
        val btns = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        btns.addView(Ui.pill(act, "Thôi") { autoMode = false; collecting = false; render() }, LayoutParams(-2, d(48f)))
        btns.addView(View(act), LayoutParams(0, 1, 1f)); btns.addView(goBtn, LayoutParams(-2, d(48f)))
        autoPage = col(guide, gm, fm2, tip, autoStat, autoRes, btns)
        body.addView(autoPage, FrameLayout.LayoutParams(-1, -2))
        // hàng nút dưới
        val foot = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        foot.addView(Ui.pill(act, "Lái xe") { onExit() }, LayoutParams(-2, d(48f)))
        foot.addView(back, LayoutParams(-2, d(48f)).apply { leftMargin = d(10f) })
        foot.addView(View(act), LayoutParams(0, 1, 1f))
        foot.addView(next, LayoutParams(-2, d(48f)))
        panel.addView(foot, LayoutParams(-1, -2).apply { topMargin = d(8f) })
        panelV = panel
        arrange(false)
        render()
    }


    /** Màn ngang: bảng bên trái, hình bên phải. Màn dọc (điện thoại cầm đứng): hình ở trên, bảng ở dưới. */
    private fun arrange(port: Boolean) {
        if (portNow == port) return
        portNow = port
        val d = { v: Float -> Ui.dp(act, v) }
        removeAllViews()
        if (port) {
            orientation = VERTICAL
            addView(view, LayoutParams(-1, 0, 36f).apply { setMargins(d(10f), d(10f), d(10f), d(8f)) })
            addView(panelV, LayoutParams(-1, 0, 64f).apply { setMargins(d(10f), 0, d(10f), d(10f)) })
        } else {
            orientation = HORIZONTAL
            addView(panelV, LayoutParams(0, -1, 44f).apply { setMargins(d(10f), d(10f), d(8f), d(10f)) })
            addView(view, LayoutParams(0, -1, 56f).apply { setMargins(0, d(10f), d(10f), d(10f)) })
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w > 0 && h > 0) post { arrange(h > w * 1.15f) }
    }

    private fun col(vararg vs: View) = LinearLayout(act).apply {
        orientation = VERTICAL
        for (v in vs) addView(v, LayoutParams(-1, if (v is android.widget.Button) Ui.dp(act, 48f) else -2).apply { topMargin = Ui.dp(act, 4f) })
    }

    /** Một thanh kéo có nhãn và số bên phải. which: 0 chân trời, 1 hướng, 2 bề rộng làn, 3 độ cao camera. */
    private fun bar(name: String, mn: Int, mx: Int, get: () -> Int, set: (Int) -> Unit, fmt: (Int) -> String, which: Int): View {
        val row = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val lbl = Ui.text(act, fmt(get()), 15f, 0xFFFFD60A.toInt(), true).apply { gravity = Gravity.END }
        val sb = SeekBar(act).apply {
            min = mn; max = mx; progress = get().coerceIn(mn, mx)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, user: Boolean) { lbl.text = fmt(v); if (user && !syncing) { set(v); view.invalidate() } }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { cfg.save() }
            })
        }
        when (which) { 0 -> { barH = sb; lblH = lbl }; 1 -> { barV = sb; lblV = lbl }; 2 -> { barL = sb; lblL = lbl }; else -> { barC = sb; lblC = lbl } }
        row.addView(Ui.text(act, name, 14f, Ui.WHITE, true), LayoutParams(Ui.dp(act, 104f), -2))
        row.addView(sb, LayoutParams(0, Ui.dp(act, 44f), 1f))
        row.addView(lbl, LayoutParams(Ui.dp(act, 64f), -2))
        return row
    }

    private fun syncBars() {
        syncing = true
        barH?.progress = (cfg.horizon * 100).roundToInt(); barV?.progress = (cfg.vx * 1000).roundToInt()
        barL?.progress = (cfg.laneK * 100).roundToInt(); barC?.progress = (cfg.camH * 100).roundToInt()
        autoFront.text = "%.1f m".format(cfg.front).replace('.', ',')
        frontTxt.text = "%.1f m".format(cfg.front).replace('.', ',')
        syncing = false
    }

    /** Gọi khi mở màn: cập nhật thanh kéo theo thông số đã lưu. */
    fun sync() { syncBars(); render() }

    private fun render() {
        stepTxt.text = "Bước $n / 5"
        title.text = if (autoMode) "Tự căn bằng xe phía trước" else T[n - 1].first
        desc.text = if (autoMode) "Đỗ xe như hình, bấm Căn ngay. App lấy chân trời, góc nhìn, hướng thẳng và làn từ chiếc xe phía trước." else T[n - 1].second
        val r = Ui.dp(act, 20f).toFloat()
        dots.forEachIndexed { i, t ->
            val s = i + 1
            t.text = if (s < n) "✓" else s.toString()
            t.background = if (s < n) Ui.bg(Ui.GREEN, r) else if (s == n) Ui.bg(Ui.WHITE, r) else Ui.bg(0xFF0A0A0B.toInt(), r, 0x66FFFFFF, Ui.dp(act, 2f))
            t.setTextColor(if (s <= n) Ui.BLACK else Ui.MUTED)
        }
        pages.forEachIndexed { i, v -> v.visibility = if (!autoMode && i == n - 1) View.VISIBLE else View.GONE }
        autoPage.visibility = if (autoMode) View.VISIBLE else View.GONE
        back.visibility = if (autoMode) View.INVISIBLE else View.VISIBLE; next.visibility = if (autoMode) View.INVISIBLE else View.VISIBLE
        if (!autoMode) view.autoBox = null
        view.dragOn = n == 3 && !autoMode
        back.alpha = if (n > 1) 1f else 0.4f
        next.text = if (n == 5) "Xong" else "Tiếp tục"
        Ui.stylePill(next, true, if (n == 5) Ui.GREEN else Ui.WHITE)
        syncBars(); view.invalidate()
    }

    /** Ô tô con rõ nhất ở giữa hình: không chạm mép, khung gần vuông, đủ to. */
    private fun pick(fr: Frame): Box? {
        val w = fr.bmp.width.toFloat(); val h = fr.bmp.height.toFloat()
        return fr.boxes.filter { b ->
            val r = b.r; val asp = r.width() / r.height().coerceAtLeast(1f)
            b.kind == 0 && b.score > 0.5f && r.width() > 40f && asp > 0.8f && asp < 1.7f && r.left > 3f && r.right < w - 3f && r.bottom < h - 3f &&
                abs(r.centerX() - w / 2f) < w * 0.3f
        }.maxByOrNull { it.r.width() * it.r.height() }
    }

    private fun thoiDo() { collecting = false; khopBtn.text = "Khớp số đo"; khopBtn.alpha = 1f; khopRes.text = "" }
    private fun resT() = if (autoMode) autoRes else khopRes
    private fun btnT() = if (autoMode) goBtn else khopBtn
    private fun startCollect() {
        if (Engine.tocDoThat() > 3f) { resT().text = "Xe đang chạy. Đỗ xe lại rồi mới căn."; resT().setTextColor(Ui.AMBER); return }
        smp.clear(); collecting = true; resT().text = ""
        btnT().text = "Đang đo…"; btnT().alpha = 0.5f
    }

    /** Bước 5: tăng giảm số mét đang hiện bằng cách đổi góc nhìn, vì số mét của ô tô con tính theo bề ngang, độ cao camera gần như không làm nó đổi. */
    private fun chinhMet(them: Float) {
        val m = cuoi5; if (m < 0f) { khopRes.text = "Chưa thấy xe phía trước nên chưa chỉnh được."; khopRes.setTextColor(Ui.AMBER); return }
        if (Engine.tocDoThat() > 3f) { khopRes.text = "Xe đang chạy. Đỗ xe lại rồi mới căn."; khopRes.setTextColor(Ui.AMBER); return }
        val cu = m + cfg.front; cfg.vfov = Rules.vfovTheoMet(cfg.vfov, cu, cu + them); cfg.save()
    }

    /** Gom đủ 12 hình thì khớp góc nhìn và chân trời theo số mét thật; giữ hướng thẳng và làn đã căn ở bước 3. */
    private fun khopFrame(fr: Frame) {
        if (!collecting) return
        val b = pick(fr)
        if (b == null) { khopRes.text = "Chưa thấy ô tô con phía trước. Xe tải, xe buýt thì chọn xe khác."; khopRes.setTextColor(Ui.AMBER); return }
        smp.add(floatArrayOf(b.r.bottom, b.r.width(), b.r.centerX(), fr.bmp.width.toFloat(), fr.bmp.height.toFloat()))
        khopRes.text = "Đang đo: ${smp.size}/12 mẫu"; khopRes.setTextColor(Ui.MUTED)
        if (smp.size < 12) return
        collecting = false; khopBtn.text = "Khớp lại"; khopBtn.alpha = 1f
        fun med(i: Int) = smp.map { it[i] }.sorted()[smp.size / 2]
        val r = Rules.calFromCar(med(0), med(1), med(2), med(3), med(4), gap5 + cfg.front, cfg.camH)
        if (r == null) { khopRes.text = "Số đo ra lạ, chưa đặt. Kiểm tra lại số mét, độ cao camera (bước 4), camera tới đầu xe."; khopRes.setTextColor(Ui.AMBER); return }
        cfg.horizon = r.horizon; cfg.vfov = r.vfov; cfg.save(); syncBars(); view.invalidate()
        khopRes.text = "Đã khớp theo ${gap5.roundToInt()} m. Số đo ở trên phải hiện gần đúng số này."; khopRes.setTextColor(Ui.GREEN)
    }

    private fun autoFrame(fr: Frame) {
        val b = pick(fr)
        view.autoBox = b?.r
        autoStat.text = if (b == null) "Chưa thấy ô tô con phía trước. Nếu là xe tải hay xe buýt thì chọn xe khác." else "Đã thấy ô tô con, khung rộng ${b.r.width().roundToInt()} điểm ảnh"
        autoStat.setTextColor(if (b == null) Ui.AMBER else Ui.GREEN)
        if (!collecting) return
        if (b != null) smp.add(floatArrayOf(b.r.bottom, b.r.width(), b.r.centerX(), fr.bmp.width.toFloat(), fr.bmp.height.toFloat()))
        autoRes.text = "Đang đo: ${smp.size}/12 mẫu"; autoRes.setTextColor(Ui.MUTED)
        if (smp.size < 12) return
        collecting = false; goBtn.text = "Căn lại"; goBtn.alpha = 1f
        fun med(i: Int) = smp.map { it[i] }.sorted()[smp.size / 2]
        val dCam = gapM + cfg.front
        val r = Rules.calFromCar(med(0), med(1), med(2), med(3), med(4), dCam, cfg.camH)
        if (r == null) {
            autoRes.text = "Số đo ra lạ, chưa đặt. Kiểm tra: đúng khoảng cách, độ cao camera (bước 4), camera tới đầu xe."; autoRes.setTextColor(Ui.AMBER); return
        }
        cfg.horizon = r.horizon; cfg.vfov = r.vfov; cfg.vx = r.vx; cfg.laneK = r.laneK; cfg.save()
        syncBars(); view.invalidate()
        autoRes.text = "Đã căn: chân trời ${(r.horizon * 100).roundToInt()}%, góc nhìn dọc ${r.vfov.roundToInt()}°, hướng ${if (r.vx >= 0) "+" else ""}${(r.vx * 100).roundToInt()}%. Xem hai vạch xanh trên hình, chỉnh thêm ở bước 3 nếu cần."
        autoRes.setTextColor(Ui.GREEN)
    }

    /** Nhận khung hình mới từ luồng phân tích. */
    fun veLai() = view.postInvalidateOnAnimation()
    fun show(fr: Frame) {
        view.f = fr; veLai()
        post {
            if (autoMode) { autoFrame(fr); return@post }
            when (n) {
                2 -> {
                    live2.text = "${fr.inferMs.roundToInt()} ms mỗi lần · ${fr.fps.roundToInt()} khung/giây"
                    live2b.text = "Đang chạy trên " + (if (fr.gpu) "GPU" else "CPU") + (if (fr.hot) " · máy đang nóng, đã giảm xử lý" else "")
                }
                3 -> {
                    autoTxt.text = LanMay.tinhCan() + "\n" + if (Engine.autoEst in 0.2f..0.8f) "Đã thấy đủ xe: chân trời ước lượng ${(Engine.autoEst * 100).roundToInt()}% (đang đặt ${(act.cfg.horizon * 100).roundToInt()}%)" else "Đã gom ${Engine.autoN}/20 mẫu ô tô. Cần thấy xe ô tô nhìn từ phía sau."
                    val a = kotlin.math.abs(act.roll)
                    if (act.cfg.src == 0) {
                        // camera điện thoại: đo độ nghiêng của chính máy
                        lvl.text = "Thăng bằng: " + (if (a < 1f) "máy đang cân" else "nghiêng " + "%.1f".format(a).replace('.', ',') + "°, chỉnh lại giá đỡ")
                        lvl.setTextColor(if (a < 1f) Ui.GREEN else Ui.AMBER)
                    } else { lvl.text = "Nhìn vạch chân trời trên hình để chỉnh camera cho cân"; lvl.setTextColor(Ui.MUTED) }
                }
                5 -> {
                    cuoi5 = if (fr.lead != null) fr.dist else -1f
                    live5.text = if (fr.lead != null) "Đo được " + "%.1f".format(fr.dist).replace('.', ',') + " m" else "Chưa thấy xe phía trước"
                    khopNhac.text = if (abs(cfg.vfov - 50f) < 0.05f && LanMay.tuCan == null) "Camera chưa căn, số mét mới là ước chừng." else ""
                    khopFrame(fr)
                }
            }
        }
    }
}
