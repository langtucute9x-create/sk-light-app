package vn.sklight.driver

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Số cuộn từng chữ số: khi giá trị đổi, chỉ chữ số nào khác mới cuộn.
 * Ý tưởng chuyển động tham khảo kho Lucian UX/UI Prompt #098 (MIT License (c) 2026 Seokwoooo, https://lucianlabs.dev/uxui-prompt/). Viết lại cho Canvas.
 */
class Roll(private val n: Int) {
    private val pos = FloatArray(n)
    private val alpha = FloatArray(n)
    private var last = 0L

    /** Vẽ [value] (null = trống) bắt đầu tại x, đường chân chữ [base]. Trả về bề rộng đã dùng. */
    fun draw(cv: Canvas, p: Paint, value: Int?, x: Float, base: Float): Float {
        val s = (value?.toString() ?: "").padStart(n, ' ').takeLast(n)
        val colW = p.measureText("0")
        val lineH = p.textSize * 0.92f
        val a0 = p.alpha
        // theo thời gian thật, xong trong khoảng 0,2 giây: màn xe vẽ chậm thì số cũng không bị chồng lên nhau lâu
        val now = SystemClock.uptimeMillis(); val e = 1f - Math.exp(-(now - last).coerceIn(0L, 500L) / 60.0).toFloat(); last = now
        var cx = x
        for (i in 0 until n) {
            val ch = s[i]
            val target = if (ch == ' ') 0f else (ch - '0').toFloat()
            pos[i] += (target - pos[i]) * e
            if (abs(target - pos[i]) < 0.04f) pos[i] = target
            alpha[i] += ((if (ch == ' ') 0f else 1f) - alpha[i]) * e
            if (alpha[i] > 0.03f) {
                val f = pos[i] - floor(pos[i])
                val d0 = floor(pos[i]).toInt().coerceIn(0, 9)
                cv.save()
                cv.clipRect(cx, base - p.textSize * 0.84f, cx + colW, base + p.textSize * 0.08f)
                p.alpha = (a0 * alpha[i]).toInt()
                cv.drawText(d0.toString(), cx, base - f * lineH, p)
                if (f > 0.01f) cv.drawText(((d0 + 1) % 10).toString(), cx, base + (1f - f) * lineH, p)
                cv.restore()
            }
            cx += colW * alpha[i]
        }
        p.alpha = a0
        return cx - x
    }
}

/**
 * Màn Lái xe (0.7.0): hình camera, hành lang làn đổi màu theo mức, khung ngắm quanh vật phía trước; phủ màu cả màn khi gần (cam) / quá gần (đỏ),
 * băng chữ cảnh báo giữa trên, biển giới hạn tốc độ góc trái (từ SK Light hoặc chọn tay), nút tròn góc phải (Cân chỉnh, Chuyến đi, Cài đặt) và
 * ba thẻ: Tốc độ (chạm số để chọn tay giới hạn), Xe phía trước (số mét, thước có vạch tối thiểu), Khoảng cách tối thiểu (chỉnh mức báo).
 * Màn ngang (0.8.1): hai ô nhỏ ở hai góc đáy, tốc độ bên trái, xe phía trước bên phải, chừa trống giữa đáy cho đường và thảm xanh; chạm biển để chọn tay giới hạn. Màn dọc / khung hẹp (chia đôi với bản đồ): hình ở trên, ba thẻ xếp dưới, tự thu nhỏ cho vừa.
 */
@SuppressLint("ViewConstructor")
class DriveView(c: Context, private val onCalib: () -> Unit, private val onSettings: () -> Unit, private val onTrip: () -> Unit = {}) : View(c) {
    @Volatile private var f: Frame? = null
    @Volatile var note = "Đang mở camera…"
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val dst = RectF()
    private val aLead = RectF()
    private var hasLead = false
    private val bigRoll = Roll(3)
    private var shownD = -1f
    private val spdRoll = Roll(3)
    private var barA = 0f
    private var toastA = 0f
    private var dangerA = 0f
    private var tintA = 0f
    private var tintCol = Ui.AMBER
    private var pressed = 0
    private val muot = LaiMuot()
    private val lanMuot = LanMuot(); private val khop = KhopVach(); private var khopHinh = -1L
    /** 1 = thảm và hành lang cũ có viền sáng; 0 = đang nhận làn thì bỏ viền, để trên đường chỉ còn vạch làn là nét rõ. */
    private var vien = 1f; private var vienLuc = 0L
    /** Góc vô lăng lúc này: hỏi thẳng mỗi lần vẽ, không chờ khung hình camera (0.8.2). Bản thử thay bằng góc ghi từ log. */
    var layLai: () -> Float = { Link.steer() }
    private var chonDen = 0L          // hàng số chọn giới hạn mở tới lúc này
    private var canChinh = 0; private var canTu = 0L          // nhắc cân chỉnh: loại đang nhắc, hiện từ lúc nào

    /** Vùng chạm: mã việc 1 cân chỉnh, 2 cài đặt, 3 chuyến đi, 4 mở hàng chọn giới hạn, 1000 + số = chọn giới hạn, 200 nhạy hơn, 201 ít nhạy hơn. */
    private val hitR = ArrayList<RectF>()
    private val hitA = ArrayList<Int>()
    private val pool = ArrayList<RectF>()
    private fun hit(l: Float, t: Float, r: Float, b: Float, a: Int): RectF {
        val i = hitR.size
        val rc = if (i < pool.size) pool[i] else RectF().also { pool.add(it) }
        rc.set(l, t, r, b); hitR.add(rc); hitA.add(a); return rc
    }

    private val redraw = Runnable { invalidate() }
    /** Hẹn vẽ lại MỘT lần (hủy lần hẹn trước) để không dồn lệnh vẽ. */
    private fun again(ms: Long) { removeCallbacks(redraw); postDelayed(redraw, ms) }

    fun show(fr: Frame) { f = fr; postInvalidateOnAnimation() }

    override fun onDraw(cv: Canvas) {
        val W = width.toFloat(); val H = height.toFloat()
        hitR.clear(); hitA.clear()
        // Màn dọc (điện thoại cầm đứng) hoặc khung hẹp (chia đôi màn với bản đồ): hình camera ở phần trên, thẻ nằm dưới hình, cỡ chữ tính theo bề ngang.
        val port = H > W * 1.15f
        val u = if (port) W / 460f else H / 720f
        val imgH = if (port) min(W * 0.75f, H * 0.42f) else H
        val t = (SystemClock.uptimeMillis() % 120000L) / 1000f
        // Hình đứng quá 2,5 giây (mất luồng Wi-Fi, đổi nguồn hình): không vẽ khung hình cũ kèm số mét cũ nữa, báo rõ là đang mất hình.
        val stale = Engine.frames == 0L || SystemClock.elapsedRealtime() - Engine.lastFrameAt > 2500
        val fr = if (stale) null else f
        p.style = Paint.Style.FILL; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.LEFT; p.alpha = 255
        if (fr == null) {
            p.color = Ui.WHITE; p.textSize = 22f * u; p.textAlign = Paint.Align.CENTER
            val msg = if (f != null && note.startsWith("Đã nhận")) "Mất hình từ camera. Đang chờ nối lại…" else note
            // xuống dòng theo bề ngang màn hình (màn dọc / màn gập trước đây bị cắt chữ)
            val lines = ArrayList<String>(); var cur = ""
            for (w in msg.split(' ')) { val t2 = if (cur.isEmpty()) w else "$cur $w"; if (p.measureText(t2) > W * 0.9f && cur.isNotEmpty()) { lines.add(cur); cur = w } else cur = t2 }
            if (cur.isNotEmpty()) lines.add(cur)
            val lh = p.textSize * 1.35f
            for ((i, l) in lines.withIndex()) cv.drawText(l, W / 2f, H / 2f - lh * (lines.size - 1) / 2f + lh * i, p)
            p.textAlign = Paint.Align.LEFT
            drawButtons(cv, u, W, port)
            again(700)
            return
        }
        again(1200) // để phát hiện hình đứng dù không còn khung hình mới gọi vẽ lại
        val bw = fr.bmp.width.toFloat(); val bh = fr.bmp.height.toFloat()
        val k = max(W / bw, imgH / bh) // phủ kín vùng hình, cắt bớt phần thừa
        val ox = (W - bw * k) / 2f; val oy = (imgH - bh * k) / 2f
        dst.set(ox, oy, ox + bw * k, oy + bh * k)
        p.isFilterBitmap = true
        cv.save(); cv.clipRect(0f, 0f, W, imgH)
        val hinh = Engine.hinh?.takeIf { it.width == fr.bmp.width && it.height == fr.bmp.height } ?: fr.bmp          // hình mới nhất của camera, không chờ nhận diện
        cv.drawBitmap(hinh, null, dst, p)
        fun X(x: Float) = ox + x * k
        fun Y(y: Float) = oy + y * k
        val col = Ui.levelColor(fr.level)
        val lead = fr.lead

        // ---- hành lang làn: từ mép dưới hình tới vật phía trước (không có vật thì tới gần chân trời)
        val nearB = bh - fr.hy
        val farB = if (lead != null) (lead.r.bottom - fr.hy).coerceIn(4f, nearB) else min(8f, nearB)
        // 0.8.0: có góc vô lăng thì uốn hành lang theo đường xe sẽ đi; làm mượt để không giật giữa hai lần nhận tín hiệu
        muot.toi(if (fr.rev) Float.NaN else layLai(), fr.speed, SystemClock.uptimeMillis())
        val cong = muot.cong; val ro = muot.ro
        val ll = SystemClock.elapsedRealtime(); lanMuot.toi(if (fr.rev) null else LanMay.ket, ll)          // 0.9.0: vạch làn nhận bằng mô hình
        soiVach(hinh, fr, bw, bh, ll)
        vien += ((if (LanMay.hien) 0f else 1f) - vien) * (1f - kotlin.math.exp(-(ll - vienLuc).coerceIn(0L, 200L) / 700f)); vienLuc = ll
        val roL = lanMuot.ro(0); val roR = lanMuot.ro(1); val bao = fr.level == 2 || fr.level == 3
        val lan = if (bao) 1f - min(roL, roR) else (1f - ro) * (1f - lanMuot.nhuong)          // đã có đường dẫn thì hành lang nhường chỗ, trừ khi đang cảnh báo gần
        if (lan < 0.03f) Unit
        else if (nearB > farB && cong != 0f) drawCong(cv, fr, cong, lan, col, nearB, farB, t, u, ox, oy, k)
        else if (nearB > farB) {
            fun quad(b0: Float, b1: Float) {
                path.rewind()
                path.moveTo(X(fr.vpx - fr.laneK * b0), Y(fr.hy + b0)); path.lineTo(X(fr.vpx + fr.laneK * b0), Y(fr.hy + b0))
                path.lineTo(X(fr.vpx + fr.laneK * b1), Y(fr.hy + b1)); path.lineTo(X(fr.vpx - fr.laneK * b1), Y(fr.hy + b1)); path.close()
                cv.drawPath(path, p)
            }
            p.color = col; p.alpha = (0x47 * lan).toInt()
            quad(farB, nearB)
            // dải sáng chạy về phía trước, đúng phối cảnh (mỗi 6 m một dải dài 2,5 m)
            p.alpha = (0x55 * lan).toInt()
            val dNear = fr.hf / nearB; val dFar = fr.hf / farB
            var d = dNear + (t * 9f) % 6f
            while (d < dFar) { quad(fr.hf / min(d + 2.5f, dFar), fr.hf / d); d += 6f }
            p.alpha = (255 * lan * (if (bao) 1f else vien)).toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 5f * u; p.strokeCap = Paint.Cap.ROUND
            cv.drawLine(X(fr.vpx - fr.laneK * farB), Y(fr.hy + farB), X(fr.vpx - fr.laneK * nearB), Y(fr.hy + nearB), p)
            cv.drawLine(X(fr.vpx + fr.laneK * farB), Y(fr.hy + farB), X(fr.vpx + fr.laneK * nearB), Y(fr.hy + nearB), p)
            p.style = Paint.Style.FILL
        }

        drawLan(cv, fr, roL, roR, if (bao) col else 0, bw, bh, ox, oy, k, u)
        if (nearB > 8f) drawVach(cv, fr, cong, ro, t, u, ox, oy, k)

        // ---- các vật khác: khung mảnh
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * u; p.color = 0x66FFFFFF
        // ô "nhìn xa": bốn góc mảnh để biết app đang soi kỹ vùng nào
        fr.tele?.let { r ->
            val g = 14f * u
            val l = X(r.left); val t2 = Y(r.top); val rr = X(r.right); val bb = Y(r.bottom)
            cv.drawLine(l, t2, l + g, t2, p); cv.drawLine(l, t2, l, t2 + g, p); cv.drawLine(rr, t2, rr - g, t2, p); cv.drawLine(rr, t2, rr, t2 + g, p)
            cv.drawLine(l, bb, l + g, bb, p); cv.drawLine(l, bb, l, bb - g, p); cv.drawLine(rr, bb, rr - g, bb, p); cv.drawLine(rr, bb, rr, bb - g, p)
        }
        for (b in fr.boxes) if (b !== lead) cv.drawRoundRect(X(b.r.left), Y(b.r.top), X(b.r.right), Y(b.r.bottom), 6f * u, 6f * u, p)

        // ---- vật dẫn đầu: khung ngắm 4 góc, nhãn, tam giác
        if (lead != null) {
            if (!hasLead) aLead.set(lead.r) else {
                aLead.left += (lead.r.left - aLead.left) * 0.3f; aLead.top += (lead.r.top - aLead.top) * 0.3f
                aLead.right += (lead.r.right - aLead.right) * 0.3f; aLead.bottom += (lead.r.bottom - aLead.bottom) * 0.3f
            }
            hasLead = true
            val pulse = 1f + 0.04f * sin(t * 5.2f)
            val cxm = X(aLead.centerX()); val cym = Y(aLead.centerY())
            val hw = (aLead.width() * k / 2f + 8f * u) * pulse; val hh = (aLead.height() * k / 2f + 8f * u) * pulse
            val l = cxm - hw; val r = cxm + hw; val tp = cym - hh; val bt = cym + hh
            val cl = min(hw, hh) * 0.5f
            p.color = col; p.strokeWidth = 4f * u; p.strokeCap = Paint.Cap.ROUND
            path.rewind()
            path.moveTo(l, tp + cl); path.lineTo(l, tp); path.lineTo(l + cl, tp)
            path.moveTo(r - cl, tp); path.lineTo(r, tp); path.lineTo(r, tp + cl)
            path.moveTo(r, bt - cl); path.lineTo(r, bt); path.lineTo(r - cl, bt)
            path.moveTo(l + cl, bt); path.lineTo(l, bt); path.lineTo(l, bt - cl)
            cv.drawPath(path, p)
            p.style = Paint.Style.FILL
            // nhãn: tên vật + số mét
            p.textSize = 15f * u; p.textAlign = Paint.Align.CENTER
            val tag = Kind.label(lead.name) + " · " + (soMet(fr) ?: 0) + " m"
            val tw = p.measureText(tag) + 22f * u
            cv.drawRoundRect(cxm - tw / 2f, tp - 36f * u, cxm + tw / 2f, tp - 8f * u, 14f * u, 14f * u, p)
            p.color = 0xFF111111.toInt(); cv.drawText(tag, cxm, tp - 17f * u, p)
            // tam giác vàng nhún dưới chân vật
            val ts = (aLead.width() * k * 0.3f).coerceIn(18f * u, 40f * u); val ty = bt + 4f * u + 3f * u * sin(t * 6f)
            p.color = Ui.AMBER
            path.rewind(); path.moveTo(cxm, ty); path.lineTo(cxm + ts / 2f, ty + ts * 0.75f); path.lineTo(cxm - ts / 2f, ty + ts * 0.75f); path.close()
            cv.drawPath(path, p)
            p.textAlign = Paint.Align.LEFT
        } else hasLead = false
        p.style = Paint.Style.FILL
        cv.restore()

        // ---- phủ màu cả màn: cam khi gần, đỏ khi quá gần (nhạt dần khi hết)
        val want = if (fr.level == 3) 1f else if (fr.level == 2) 0.6f else 0f
        if (fr.level == 3) tintCol = 0xFFE61E19.toInt() else if (fr.level == 2) tintCol = 0xFFFF9620.toInt()
        tintA += (want - tintA) * 0.15f
        if (tintA > 0.02f) { p.color = tintCol; p.alpha = (0x60 * tintA).toInt().coerceIn(0, 255); cv.drawRect(0f, 0f, W, H, p); p.alpha = 255 }

        // ---- viền đỏ nháy khi quá gần
        dangerA += ((if (fr.level == 3) 1f else 0f) - dangerA) * 0.2f
        if (dangerA > 0.02f) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 24f * u; p.color = 0xFFF0564F.toInt()
            p.alpha = (255 * dangerA * (0.6f + 0.4f * sin(t * 9f))).toInt().coerceIn(0, 255)
            cv.drawRect(0f, 0f, W, H, p)
            p.style = Paint.Style.FILL; p.alpha = 255
        }

        // ---- biển giới hạn tốc độ góc trái trên
        val sr = (if (port) 38f else 46f) * u
        drawSign(cv, fr, u, 22f * u + sr, 22f * u + sr, sr, t)

        // ---- các ô số
        if (!port) {
            val ch = 112f * u; val y0 = H - 20f * u - ch
            drawSpeedBox(cv, fr, 20f * u, y0, 236f * u, ch, u)
            drawDistBox(cv, fr, col, W - 20f * u - 340f * u, y0 - 28f * u, 340f * u, ch + 28f * u, u)
            hit(16f * u, 16f * u, 28f * u + 2f * sr, 50f * u + 2f * sr, 4)
        } else {
            val need = 3f * 186f + 2f * 10f + 14f
            val cu = u * min(1f, (H - imgH - 10f * u) / (need * u))   // khung hẹp (chia đôi bản đồ): thu nhỏ cho vừa
            val x = 14f * u; val cw = W - 28f * u; var y = imgH + 14f * cu
            drawDistCard(cv, fr, col, x, y, cw, 186f * cu, cu); y += 196f * cu
            drawSpeedCard(cv, fr, x, y, cw, 186f * cu, cu); y += 196f * cu
            drawMinCard(cv, fr, x, y, cw, 186f * cu, cu)
        }

        drawBanner(cv, fr, u, W, port, sr)
        drawChips(cv, fr, u, W, port, imgH)
        drawButtons(cv, u, W, port)
        drawCalibNote(cv, fr, u, W, if (port) imgH - 56f * u else 22f * u)
        if (!port && SystemClock.uptimeMillis() < chonDen) drawPick(cv, fr, 40f * u + 2f * sr, 22f * u + sr, u)
        postInvalidateOnAnimation() // giữ hiệu ứng chạy đều giữa hai khung hình camera
    }

    /** Điểm trên mặt đường: [truoc] mét trước camera, mép [mep] mét. laneK ứng với nửa làn 1,75 m nên đổi mét ra điểm ảnh theo nó. */
    private fun diem(fr: Frame, cong: Float, mep: Float, truoc: Float, ox: Float, oy: Float, k: Float, out: FloatArray): Boolean {
        val x = DuongLai.ngang(cong, mep, truoc) ?: return false
        val b = fr.hf / truoc
        out[0] = ox + (fr.vpx + fr.laneK * b * x / 1.75f) * k; out[1] = oy + (fr.hy + b) * k; return true
    }
    private val q = FloatArray(2)
    /** Nối các điểm của một mép từ [d0] tới [d1] mét vào [path]; trả về khoảng cách xa nhất còn vẽ được. */
    private fun mep(fr: Frame, cong: Float, m: Float, d0: Float, d1: Float, ox: Float, oy: Float, k: Float) {
        for (i in 0..36) {
            val d = d0 * Math.pow((d1 / d0).toDouble(), i / 36.0).toFloat()          // dày ở gần, thưa ở xa
            if (!diem(fr, cong, m, d, ox, oy, k, q)) return
            if (i == 0) path.moveTo(q[0], q[1]) else path.lineTo(q[0], q[1])
        }
    }
    /** Chỗ xa nhất cả hai mép còn vẽ được: vào cua gắt thì đường quay ngang ra khỏi hình. */
    private fun xaNhat(cong: Float, m: Float, d1: Float): Float { var d = d1; while (d > 0.5f && (DuongLai.ngang(cong, m, d) == null || DuongLai.ngang(cong, -m, d) == null)) d *= 0.95f; return d }

    /** Hành lang uốn theo góc vô lăng, màu theo mức cảnh báo, dải sáng chạy như hành lang thẳng. */
    private fun drawCong(cv: Canvas, fr: Frame, cong: Float, lan: Float, col: Int, nearB: Float, farB: Float, t: Float, u: Float, ox: Float, oy: Float, k: Float) {
        val m = 1.75f; val d0 = fr.hf / nearB; val d1 = xaNhat(cong, m, min(fr.hf / farB, 45f)); if (d1 <= d0) return          // xa hơn 45 m thì góc lái lúc này không còn nói được gì
        fun dai(a: Float, b: Float) {
            path.rewind(); var dau = true
            for (s in 0..1) for (i in 0..14) {          // mép trái đi ra, mép phải đi về
                val e = if (s == 0) i / 14f else 1f - i / 14f
                val d = a * Math.pow((b / a).toDouble(), e.toDouble()).toFloat()
                if (diem(fr, cong, if (s == 0) -m else m, d, ox, oy, k, q)) { if (dau) path.moveTo(q[0], q[1]) else path.lineTo(q[0], q[1]); dau = false }
            }
            path.close(); cv.drawPath(path, p)
        }
        p.style = Paint.Style.FILL; p.color = col; p.alpha = (0x47 * lan).toInt(); dai(d0, d1)
        p.alpha = (0x55 * lan).toInt(); var d = d0 + (t * 9f) % 6f
        while (d < d1) { dai(d, min(d + 2.5f, d1)); d += 6f }
        p.alpha = (255 * lan * (if (fr.level >= 2) 1f else vien)).toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 5f * u; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        path.rewind(); mep(fr, cong, -m, d0, d1, ox, oy, k); mep(fr, cong, m, d0, d1, ox, oy, k); cv.drawPath(path, p)
        p.style = Paint.Style.FILL
    }

    private val q2 = FloatArray(2); private val lD = FloatArray(45); private val lX = FloatArray(45); private val lY = FloatArray(45); private val lXa = floatArrayOf(75f, 75f)
    /**
     * 0.9.0: hai dải xanh nằm trên vạch của làn đang đi, rộng 14 cm thật nên tự to ở gần, nhỏ ở xa; mép mềm, tan dần ở xa. [bao] khác 0: đang báo gần / quá gần, tô màu đó giữa hai vạch
     * tới xe phía trước.
     */
    private fun drawLan(cv: Canvas, fr: Frame, roL: Float, roR: Float, bao: Int, bw: Float, bh: Float, ox: Float, oy: Float, k: Float, u: Float) {
        if (roL <= 0f && roR <= 0f) return
        val c = LanMay.cam; val gan = 2.5f; val xa = 75f; val N = 44; val to = c.f * bw * k          // điểm ảnh màn hình cho 1 mét ở cách 1 mét
        p.shader = null; p.style = Paint.Style.FILL; p.color = Ui.WHITE; p.alpha = 255
        fun ve(cot: Int, hang: Int) { var ni = 0
            for (h in 1..hang) for (i in 1 until cot) { val n = h * cot + i; val a = (n - cot - 1).toShort(); val b = (n - cot).toShort(); val d = (n - 1).toShort(); vI[ni++] = a; vI[ni++] = b; vI[ni++] = d; vI[ni++] = b; vI[ni++] = n.toShort(); vI[ni++] = d }
            cv.drawVertices(Canvas.VertexMode.TRIANGLES, 2 * (hang + 1) * cot, vD, 0, null, 0, vM, 0, vI, 0, ni, p) }
        fun ngang(s: Int, d: Float) = lanMuot.ngang(s, d) + khop.them(s, d)          // 0.9.2: đã kéo về nét sơn
        fun x(i: Int, d1: Float) = gan * Math.pow((d1 / gan).toDouble(), i / N.toDouble()).toFloat()
        val m = min(roL, roR)
        if (bao != 0 && m > 0.03f) {
            val d1 = (fr.lead?.let { fr.dist + Engine.cfg.front } ?: 30f).coerceIn(gan + 1f, xa)
            for (i in 0..N) for (s in 0..1) { val d = x(i, d1); c.chieu(ngang(s, d), lanMuot.cao(s, d), d, bw, bh, q2); val n = 2 * i + s; vD[2 * n] = ox + q2[0] * k; vD[2 * n + 1] = oy + q2[1] * k; vM[n] = mo(bao, 0.34f * m) }
            ve(2, N)
        }
        val xe = fr.boxes.filter { it.kind < 3 }.map { b -> val g = 0.06f * b.r.width(); floatArrayOf(b.r.left + g, b.r.top, b.r.right - g, b.r.bottom) }
        for (s in 0..1) { val r = if (s == 0) roL else roR; if (r < 0.02f) { lXa[s] = xa; continue }
            for (i in 0..N) { val d = x(i, xa); c.chieu(ngang(s, d), lanMuot.cao(s, d), d, bw, bh, q2); lD[i] = d; lX[i] = q2[0]; lY[i] = q2[1] }
            lXa[s] *= Math.pow((max(toiXe(lD, lX, lY, xe, xa), 5f) / lXa[s]).toDouble(), 0.12).toFloat(); val het = lXa[s]          // dừng trước xe, dời êm vì khung xe nhấp nháy
            for (i in 0..N) { val d = x(i, xa); val tan = min((het - d) / (het * 0.45f), (d - gan) / 1.5f).coerceIn(0f, 1f); val y = ngang(s, d); val z = lanMuot.cao(s, d); c.chieu(y, z, d, bw, bh, q2)
                val px = ox + q2[0] * k; val py = oy + q2[1] * k; val nua = max(0.07f * to / d, 1.3f * u); val mem = nua + max(0.05f * to / d, 1.2f * u)
                for (j in 0..3) { val n = 4 * i + j; vD[2 * n] = px + (when (j) { 0 -> -mem; 1 -> -nua; 2 -> nua; else -> mem }); vD[2 * n + 1] = py; vM[n] = mo(0xFF28E146.toInt(), if (j == 0 || j == 3) 0f else 0.92f * r * tan) } }
            ve(4, N)
        }
    }

    private val SANG = floatArrayOf(0.46f, 0.28f, 0.17f, 0.13f, 0.17f, 0.28f, 0.46f)
    private val TEN_NGANG = floatArrayOf(-0.46f, -0.23f, 0f, 0.23f, 0.46f); private val TEN_DAI = floatArrayOf(0f, 0.21f, 0.42f, 0.21f, 0f)
    private val vD = FloatArray(4000); private val vM = IntArray(4000); private val vI = ShortArray(12000)
    private fun tron(a: Int, b: Int, t: Float): Int {
        val e = t.coerceIn(0f, 1f)
        fun c(d: Int): Int { val x = (a shr d) and 255; val y = (b shr d) and 255; return (x + (y - x) * e).toInt() shl d }
        return c(24) or c(16) or c(8) or c(0)
    }
    private fun mo(m: Int, a: Float) = (m and 0xFFFFFF) or ((255 * a.coerceIn(0f, 1f)).toInt() shl 24)

    /**
     * Tấm lưới nằm bẹp trên mặt đường, uốn theo đường xe đi: [cot] là các vị trí ngang (mét), [hang] số hàng từ [s0] tới [s1] mét. Bề ngang tính bằng mét nên tự to ở gần, nhỏ ở xa;
     * màu cho từng đỉnh nên chỗ sáng chuyển sang chỗ tối êm, không có viền cứng. [lech]: cột nào nhô lên trước bao nhiêu mét (đầu mũi tên).
     */
    private inline fun luoi(cv: Canvas, fr: Frame, cong: Float, cot: FloatArray, s0: Float, s1: Float, hang: Int, ox: Float, oy: Float, k: Float, lech: FloatArray? = null, mau: (Float, Int) -> Int) {
        var n = 0; var ni = 0; val w = cot.size
        for (h in 0..hang) { val e = h / hang.toFloat(); val s = s0 + (s1 - s0) * e * (0.45f + 0.55f * e)          // hàng dày ở gần
            for (c in 0 until w) {
                DuongLai.theo(cong, cot[c], s + (lech?.get(c) ?: 0f), q); val b = fr.hf / max(q[1], 0.6f)
                vD[2 * n] = ox + (fr.vpx + fr.laneK * b * q[0] / 1.75f) * k; vD[2 * n + 1] = oy + (fr.hy + b) * k; vM[n] = mau(s, c)
                if (h > 0 && c > 0) { val a = (n - w - 1).toShort(); val b1 = (n - w).toShort(); val c1 = (n - 1).toShort(); vI[ni++] = a; vI[ni++] = b1; vI[ni++] = c1; vI[ni++] = b1; vI[ni++] = n.toShort(); vI[ni++] = c1 }
                n++
            }
        }
        p.shader = null; p.style = Paint.Style.FILL; p.color = Ui.WHITE; p.alpha = 255
        cv.drawVertices(Canvas.VertexMode.TRIANGLES, 2 * n, vD, 0, null, 0, vM, 0, vI, 0, ni, p)
    }
    /** Vệt sáng dọc đường: lõi sáng ở giữa, quầng tan dần hai bên. */
    private inline fun vet(cv: Canvas, fr: Frame, cong: Float, tam: Float, loi: Float, quang: Float, s0: Float, s1: Float, ox: Float, oy: Float, k: Float, ro: (Float) -> Float, mau: (Float) -> Int) {
        val cot = floatArrayOf(tam - quang, tam - loi * 1.5f, tam - loi, tam, tam + loi, tam + loi * 1.5f, tam + quang)
        luoi(cv, fr, cong, cot, s0, s1, 36, ox, oy, k) { s, c -> val m = mau(s); val r = ro(s)
            when (c) { 0, 6 -> mo(m, 0f); 1, 5 -> mo(m, 0.38f * r); 2, 4 -> mo(tron(m, -1, 0.25f), r); else -> mo(tron(m, -1, 0.6f), r) } }
    }

    /** 0.9.2: mỗi hình mới của camera thì soi nét sơn một lần trên đúng hình đang vẽ. */
    private fun soiVach(hinh: android.graphics.Bitmap, fr: Frame, bw: Float, bh: Float, ms: Long) {
        if (khopHinh == Engine.frames) return; khopHinh = Engine.frames
        if (hinh.isRecycled || hinh.config == android.graphics.Bitmap.Config.HARDWARE) return
        khop.soi(bw.toInt(), bh.toInt(), LanMay.cam, ms, lanMuot::ro, lanMuot::ngang, lanMuot::cao, fr.boxes.map { floatArrayOf(it.r.left, it.r.top, it.r.right, it.r.bottom) }) { x0, y, n, ra -> hinh.getPixels(ra, 0, n, x0, y, n, 1) }
    }

    /** Đường dẫn theo góc vô lăng (0.8.0): vùng thân xe sẽ quét qua, tính tới khoảng 11 mét trước camera. */
    private fun drawVach(cv: Canvas, fr: Frame, cong: Float, ro: Float, t: Float, u: Float, ox: Float, oy: Float, k: Float) {
        if (ro < 0.03f) return
        val m = DuongLai.NUA_XE; val ac = abs(cong); val cs = DuongLai.CAM_TOI_CAU_SAU
        val hep = if (ac < 1e-5f) 1e5f else 1f / ac - m - 0.35f          // bán kính nhỏ nhất trong tấm lưới
        val s0 = if (ac < 1e-5f) cs + 0.9f else kotlin.math.asin(min(0.95f, (cs + 0.9f) / hep)) / ac
        val s1 = if (ac < 1e-5f) cs + 11f else min(cs + 11f, 1.4f / ac); if (s1 - s0 < 0.5f) return
        fun tan(s: Float): Float { val e = ((s1 - s) / (s1 - s0) / 0.65f).coerceIn(0f, 1f); return ro * e * e * (3f - 2f * e) }          // tan dần về phía xa
        fun mau(s: Float) = tron(0xFF1FE3C2.toInt(), 0xFF3B9BFF.toInt(), (s - cs - 2f) / 7f)          // xanh ngọc ở gần, xanh dương ở xa
        val rong = floatArrayOf(-m, -m * 0.75f, -m * 0.4f, 0f, m * 0.4f, m * 0.75f, m)
        // thảm: sáng hơn ở hai mép, giữa trong để vẫn thấy đường
        luoi(cv, fr, cong, rong, s0, s1, 30, ox, oy, k) { s, c -> mo(mau(s), (0.13f + (SANG[c] - 0.13f) * vien) * tan(s)) }
        if (vien > 0.03f) for (x in floatArrayOf(-m, m)) vet(cv, fr, cong, x, 0.045f, 0.30f, s0, s1, ox, oy, k, { tan(it) * vien }, { mau(it) })
        val buoc = 1.9f; var s = s0 + (t * 1.6f) % buoc          // mũi tên chạy theo hướng xe sẽ đi
        while (s < s1 - 1f) {
            val r = tan(s) * ((s - s0) / 0.8f).coerceIn(0f, 1f)
            luoi(cv, fr, cong, TEN_NGANG, s, s + 0.26f, 2, ox, oy, k, TEN_DAI) { z, _ -> mo(tron(mau(z), -1, 0.55f), 0.85f * r) }
            s += buoc
        }
    }

    /** Biển tròn viền đỏ. Chưa có giới hạn: vòng xám, dấu gạch. Quá tốc độ: nháy. Dưới biển ghi nguồn (SK Light / chọn tay). */
    private fun drawSign(cv: Canvas, fr: Frame, u: Float, cx: Float, cy: Float, r: Float, t: Float) {
        val has = fr.limit > 0
        val blink = if (fr.over) 0.55f + 0.45f * sin(t * 10f) else 1f
        p.style = Paint.Style.FILL; p.color = if (has) Ui.WHITE else 0xE0141416.toInt(); p.alpha = (255 * blink).toInt().coerceIn(0, 255)
        cv.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.22f; p.color = if (has) 0xFFE1261C.toInt() else 0x66FFFFFF; p.alpha = (255 * blink).toInt().coerceIn(0, 255)
        cv.drawCircle(cx, cy, r - p.strokeWidth / 2f, p)
        p.style = Paint.Style.FILL; p.alpha = 255; p.textAlign = Paint.Align.CENTER
        p.color = if (has) 0xFF111111.toInt() else Ui.MUTED
        val s = if (has) fr.limit.toString() else "—"
        p.textSize = r * (if (s.length >= 3) 0.62f else 0.78f)
        cv.drawText(s, cx, cy + p.textSize * 0.36f, p)
        val lb = when (fr.limSrc) { 1 -> "SK Light"; 2 -> "Chọn tay"; 3 -> "Tham khảo"; else -> "Chưa có biển" }
        p.textSize = 12f * u; p.color = Ui.GRAY
        val lw = p.measureText(lb) + 16f * u
        p.color = 0xB3000000.toInt(); cv.drawRoundRect(cx - lw / 2f, cy + r + 6f * u, cx + lw / 2f, cy + r + 26f * u, 10f * u, 10f * u, p)
        p.color = Ui.GRAY; cv.drawText(lb, cx, cy + r + 21f * u, p)
        p.textAlign = Paint.Align.LEFT
    }

    private fun panel(cv: Canvas, x: Float, y: Float, w: Float, h: Float, cu: Float, stroke: Int) {
        p.style = Paint.Style.FILL; p.color = Ui.PANEL; cv.drawRoundRect(x, y, x + w, y + h, 20f * cu, 20f * cu, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = (if (stroke == 0x33FFFFFF) 1f else 2f) * cu; p.color = stroke
        cv.drawRoundRect(x, y, x + w, y + h, 20f * cu, 20f * cu, p); p.style = Paint.Style.FILL
    }

    private fun turnName(t: Int) = when (t) { 1 -> "XI NHAN TRÁI"; 2 -> "XI NHAN PHẢI"; 3 -> "ĐÈN KHẨN CẤP"; else -> "" }

    /** Màn ngang, góc trái đáy: tốc độ, dòng dưới là số lùi / xi nhan / giới hạn. */
    private fun drawSpeedBox(cv: Canvas, fr: Frame, x: Float, y: Float, w: Float, h: Float, u: Float) {
        panel(cv, x, y, w, h, u, if (fr.over) Ui.RED else 0x33FFFFFF)
        val px = x + 18f * u; val base = y + 68f * u
        p.textSize = 66f * u; p.color = if (fr.over) Ui.RED else Ui.WHITE
        val nx = if (fr.speed < 0f) { cv.drawText("—", px, base, p); px + p.measureText("—") } else px + spdRoll.draw(cv, p, fr.speed.roundToInt().coerceIn(0, 999), px, base)
        p.textSize = 20f * u; p.color = Ui.GRAY; cv.drawText(if (fr.speed < 0f) "chờ GPS" else "km/h", nx + 8f * u, base, p)
        val s = if (fr.over) "QUÁ GIỚI HẠN ${fr.limit}" else if (fr.rev) "ĐANG LÙI" else turnName(fr.turn).ifEmpty { if (fr.spdCar) "Tốc độ xe" else "Tốc độ GPS" }
        p.textSize = 16f * u; p.color = if (fr.over) Ui.RED else if (fr.rev || fr.turn != 0) Ui.AMBER else Ui.MUTED; cv.drawText(s, px, y + 95f * u, p)
    }

    /** Màn ngang, góc phải đáy: số mét tới xe phía trước, trạng thái, mức tối thiểu và thước (vạch trắng giữa = tối thiểu). */
    private fun drawDistBox(cv: Canvas, fr: Frame, col: Int, x: Float, y: Float, w: Float, h: Float, u: Float) {
        panel(cv, x, y, w, h, u, if (fr.level == 2 || fr.level == 3) col else 0x33FFFFFF)
        val px = x + 18f * u; val base = y + 68f * u; val right = x + w - 18f * u
        val d = soMet(fr); val hasMin = fr.minD > 0f
        p.textSize = 66f * u; p.color = if (d == null) Ui.MUTED else col
        val nx = if (d == null) { cv.drawText("—", px, base, p); px + p.measureText("—") } else px + bigRoll.draw(cv, p, d, px, base)
        p.textSize = 20f * u; p.color = Ui.GRAY; cv.drawText("m", nx + 8f * u, base, p)
        p.textAlign = Paint.Align.RIGHT
        val s = if (fr.rev) "Đang lùi" else if (d == null) "Đường trống" else if (fr.som) "Áp sát nhanh" else when (fr.level) { 1 -> "An toàn"; 2 -> "Hơi gần"; 3 -> "Quá gần"; else -> Kind.label(fr.lead!!.name) }
        p.textSize = 22f * u; p.color = if (d == null) Ui.GRAY else col; cv.drawText(s, right, y + 38f * u, p)
        p.textSize = 16f * u; p.color = Ui.MUTED
        cv.drawText(if (hasMin) "tối thiểu ${fr.minD.roundToInt()} m" else if (fr.speed < 0f) "chờ tốc độ" else "báo từ ${fr.startKmh} km/h", right, base, p)
        p.textAlign = Paint.Align.LEFT
        thuoc(cv, fr, d, col, px, y + 88f * u, right - px, u)
        // 0.8.5: chênh lệch tốc độ và tốc độ xe trước
        val (a, b) = chenh(fr); p.textSize = 17f * u
        if (a != null) { p.color = mauChenh(); cv.drawText(a, px, y + 126f * u, p) }
        if (b != null) { p.color = Ui.GRAY; p.textAlign = Paint.Align.RIGHT; cv.drawText(b, right, y + 126f * u, p); p.textAlign = Paint.Align.LEFT }
    }

    /** Hàng số chọn tay giới hạn, mở ra cạnh biển khi chạm biển, tự đóng sau 6 giây. */
    private fun drawPick(cv: Canvas, fr: Frame, x: Float, cy: Float, u: Float) {
        val vals = intArrayOf(40, 50, 60, 70, 80, 90, 100, 120); val d = 58f * u; val gap = 6f * u
        panel(cv, x, cy - d / 2f - 10f * u, vals.size * (d + gap) - gap + 20f * u, d + 20f * u, u, 0x33FFFFFF)
        p.textSize = 20f * u; p.textAlign = Paint.Align.CENTER
        for ((i, v) in vals.withIndex()) {
            val r = hit(x + 10f * u + i * (d + gap), cy - d / 2f, x + 10f * u + i * (d + gap) + d, cy + d / 2f, 1000 + v)
            val man = v == fr.limit && fr.limSrc == 2
            p.style = Paint.Style.FILL; p.color = if (man) Ui.WHITE else if (pressed == 1000 + v) 0xFF4A4A4E.toInt() else 0xFF2A2A2D.toInt(); cv.drawOval(r, p)
            p.color = if (man) Ui.BLACK else Ui.WHITE; cv.drawText(v.toString(), r.centerX(), r.centerY() + 7f * u, p)
        }
        p.textAlign = Paint.Align.LEFT
    }

    /** Số mét đang hiện; chỉ đổi khi lệch từ 1 m (hoặc 4% với vật ở xa) so với số đang hiện, để chữ số không cuộn liên tục. */
    private fun soMet(fr: Frame): Int? {
        if (fr.lead == null) shownD = -1f else if (shownD < 0f || abs(fr.dist - shownD) >= max(1f, shownD * 0.04f)) shownD = fr.dist
        return if (fr.lead != null) shownD.roundToInt().coerceIn(0, 999) else null
    }

    private var toiHien = Float.NaN; private var toiLuc = 0L; private var toiXe: Frame? = null
    /** Chữ chênh lệch tốc độ và tốc độ xe trước, làm mượt để số không nhảy; mất số đo dưới 1 giây thì giữ số cũ. Người, động vật thì không ghi "xe trước". */
    private fun chenh(fr: Frame): Pair<String?, String?> {
        val now = SystemClock.uptimeMillis()
        if (fr.lead == null) toiHien = Float.NaN
        else if (fr !== toiXe) { if (!fr.toi.isNaN()) { toiHien = if (toiHien.isNaN()) fr.toi else toiHien + (fr.toi - toiHien) * 0.35f; toiLuc = now } else if (now - toiLuc > 1000) toiHien = Float.NaN }
        toiXe = fr
        return chuChenh(toiHien) to (if (fr.lead != null && fr.lead.kind < 3) kmhXeTruoc(fr.speed, toiHien)?.let { "xe trước $it km/h" } else null)
    }
    private fun mauChenh() = if (toiHien * 3.6f >= 10f) Ui.AMBER else Ui.WHITE

    /** Thước 0..2 lần mức tối thiểu, vạch trắng giữa = tối thiểu. */
    private fun thuoc(cv: Canvas, fr: Frame, d: Int?, col: Int, px: Float, by: Float, bwid: Float, cu: Float) {
        val hasMin = fr.minD > 0f; val scale = if (hasMin) fr.minD * 2f else 60f
        barA += ((if (d != null) (fr.dist / scale).coerceIn(0f, 1f) else 0f) - barA) * 0.15f
        p.color = 0x2EFFFFFF; cv.drawRoundRect(px, by, px + bwid, by + 10f * cu, 5f * cu, 5f * cu, p)
        p.color = col; cv.drawRoundRect(px, by, px + bwid * barA, by + 10f * cu, 5f * cu, 5f * cu, p)
        if (hasMin) { p.color = Ui.WHITE; cv.drawRoundRect(px + bwid / 2f - 1.5f * cu, by - 6f * cu, px + bwid / 2f + 1.5f * cu, by + 16f * cu, 2f * cu, 2f * cu, p) }
    }

    /** Nhãn nhỏ đầu thẻ. */
    private fun label(cv: Canvas, s: String, x: Float, y: Float, cu: Float, color: Int = Ui.MUTED) {
        p.textSize = 13f * cu; p.color = color; p.letterSpacing = 0.08f; cv.drawText(s, x, y, p); p.letterSpacing = 0f
    }

    /** Thẻ Tốc độ: số GPS lớn, giới hạn đang dùng, hàng số chạm để chọn tay giới hạn. */
    private fun drawSpeedCard(cv: Canvas, fr: Frame, x: Float, y: Float, w: Float, h: Float, cu: Float) {
        panel(cv, x, y, w, h, cu, if (fr.over) Ui.RED else 0x33FFFFFF)
        val px = x + 18f * cu; val inner = w - 36f * cu
        val tn = turnName(fr.turn).let { if (it.isEmpty()) "" else " · $it" }
        label(cv, (if (fr.spdCar) "TỐC ĐỘ · XE" else "TỐC ĐỘ · GPS") + (if (fr.rev) " · SỐ R" else "") + tn, px, y + 30f * cu, cu)
        val base = y + 96f * cu
        p.textSize = 64f * cu; p.color = if (fr.over) Ui.RED else Ui.WHITE
        var nx = px
        if (fr.speed < 0f) { cv.drawText("—", px, base, p); nx += p.measureText("—") } else nx += spdRoll.draw(cv, p, fr.speed.roundToInt().coerceIn(0, 999), px, base)
        p.typeface = Typeface.DEFAULT; p.textSize = 18f * cu; p.color = Ui.MUTED
        cv.drawText(if (fr.speed < 0f) "chờ GPS" else "km/h", nx + 8f * cu, base, p)
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.RIGHT; p.textSize = 15f * cu; p.color = if (fr.over) Ui.RED else Ui.MUTED
        cv.drawText(if (fr.limit > 0) (if (fr.over) "QUÁ " else "giới hạn ") + fr.limit else "chưa có giới hạn", x + w - 18f * cu, base, p)
        p.textAlign = Paint.Align.LEFT
        // hàng số chọn tay: khung hẹp thì bớt số
        val all = intArrayOf(40, 50, 60, 70, 80, 90, 120)
        val few = intArrayOf(50, 60, 70, 80)
        val gap = 6f * cu
        val vals = if ((inner - 6f * gap) / 7f < 44f * cu) few else all
        val bw = (inner - (vals.size - 1) * gap) / vals.size; val by = y + 118f * cu; val bh = 46f * cu
        p.textSize = 15f * cu; p.textAlign = Paint.Align.CENTER
        for ((i, v) in vals.withIndex()) {
            val bx = px + i * (bw + gap)
            val sel = v == fr.limit
            val man = sel && fr.limSrc == 2
            val r = hit(bx, by, bx + bw, by + bh, 1000 + v)
            p.style = Paint.Style.FILL; p.color = if (man) Ui.WHITE else if (pressed == 1000 + v) 0xFF3A3A3D.toInt() else 0xFF1B1B1D.toInt()
            cv.drawRoundRect(r, bh / 2f, bh / 2f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = (if (sel && !man) 2f else 1f) * cu; p.color = if (sel && !man) Ui.GREEN else 0x4DFFFFFF
            cv.drawRoundRect(r, bh / 2f, bh / 2f, p)
            p.style = Paint.Style.FILL; p.color = if (man) Ui.BLACK else Ui.WHITE
            cv.drawText(v.toString(), r.centerX(), r.centerY() + 5f * cu, p)
        }
        p.textAlign = Paint.Align.LEFT
    }

    /** Thẻ Xe phía trước: nhãn trạng thái, số mét lớn cuộn kèm sai số, thước 0..2 lần mức tối thiểu (vạch trắng giữa = tối thiểu). */
    private fun drawDistCard(cv: Canvas, fr: Frame, col: Int, x: Float, y: Float, w: Float, h: Float, cu: Float) {
        panel(cv, x, y, w, h, cu, if (fr.level == 2 || fr.level == 3) col else 0x33FFFFFF)
        val px = x + 18f * cu; val bwid = w - 36f * cu
        val hasMin = fr.minD > 0f
        val lb = if (fr.som) "ĐANG ÁP SÁT NHANH" else when (fr.level) {
            0 -> if (fr.rev) "ĐANG LÙI · TẠM DỪNG CẢNH BÁO" else "KHÔNG CÓ VẬT PHÍA TRƯỚC"; 1 -> "AN TOÀN"; 2 -> "GẦN MỨC TỐI THIỂU"; 3 -> "GẦN HƠN QUY ĐỊNH"
            else -> if (fr.speed < 0f) "CHƯA CÓ TỐC ĐỘ GPS" else "CHƯA ĐỦ TỐC ĐỘ CẢNH BÁO"
        }
        label(cv, lb, px, y + 30f * cu, cu, col)
        val base = y + 100f * cu
        p.textSize = 76f * cu; p.color = col
        val d = soMet(fr)
        var nx = px + bigRoll.draw(cv, p, d, px, base)
        if (d == null) { cv.drawText("—", px, base, p); nx = px + p.measureText("—") }
        p.typeface = Typeface.DEFAULT; p.textSize = 26f * cu; p.color = Ui.WHITE
        cv.drawText("m", nx + 8f * cu, base, p)
        if (d != null) { val mw = p.measureText("m"); p.textSize = 17f * cu; p.color = Ui.MUTED; cv.drawText("±" + fr.err.roundToInt(), nx + 16f * cu + mw, base, p) }
        p.typeface = Typeface.DEFAULT_BOLD
        if (fr.lead != null) { p.textAlign = Paint.Align.RIGHT; p.textSize = 15f * cu; p.color = Ui.MUTED; cv.drawText(Kind.label(fr.lead.name), x + w - 18f * cu, y + 30f * cu, p); p.textAlign = Paint.Align.LEFT }
        val (a, b) = chenh(fr); p.textAlign = Paint.Align.RIGHT; p.textSize = 17f * cu
        if (a != null) { p.color = mauChenh(); cv.drawText(a, x + w - 18f * cu, base - 24f * cu, p) }
        if (b != null) { p.color = Ui.GRAY; cv.drawText(b, x + w - 18f * cu, base, p) }
        p.textAlign = Paint.Align.LEFT
        val scale = if (hasMin) fr.minD * 2f else 60f
        val by = y + 126f * cu
        thuoc(cv, fr, d, col, px, by, bwid, cu)
        p.textSize = 14f * cu; p.color = Ui.MUTED
        cv.drawText("0", px, by + 40f * cu, p)
        p.textAlign = Paint.Align.RIGHT; cv.drawText(scale.roundToInt().toString() + " m", px + bwid, by + 40f * cu, p)
        p.textAlign = Paint.Align.CENTER; p.color = col
        val gap = if (d == null) "Đường trống" else if (!hasMin) "Chưa cảnh báo" else if (fr.dist >= fr.minD) "Dư " + (fr.dist - fr.minD).roundToInt() + " m" else "Thiếu " + (fr.minD - fr.dist).roundToInt() + " m"
        cv.drawText(gap, px + bwid / 2f, by + 40f * cu, p)
        p.textAlign = Paint.Align.LEFT
    }

    /** Thẻ Khoảng cách tối thiểu: số mét theo Thông tư 38/2024 (hoặc theo số giây), hàng chỉnh mức báo "Gần": sớm / tiêu chuẩn / muộn. */
    private fun drawMinCard(cv: Canvas, fr: Frame, x: Float, y: Float, w: Float, h: Float, cu: Float) {
        panel(cv, x, y, w, h, cu, 0x33FFFFFF)
        val px = x + 18f * cu
        val law = Engine.cfg.gapMode == 0 && fr.speed >= 59.5f
        label(cv, if (law) "TỐI THIỂU · TT 38/2024" else "TỐI THIỂU · ${fmtSec(Engine.cfg.gapSec)} GIÂY", px, y + 30f * cu, cu)
        val base = y + 96f * cu
        p.color = Ui.WHITE
        if (fr.minD > 0f) {
            p.textSize = 64f * cu; val s = fr.minD.roundToInt().toString(); cv.drawText(s, px, base, p)
            val nx = px + p.measureText(s)
            p.typeface = Typeface.DEFAULT; p.textSize = 18f * cu; p.color = Ui.MUTED; cv.drawText("m", nx + 8f * cu, base, p); p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = Paint.Align.RIGHT; p.textSize = 15f * cu; cv.drawText("ở " + fr.speed.roundToInt() + " km/h", x + w - 18f * cu, base, p); p.textAlign = Paint.Align.LEFT
        } else {
            p.textSize = 26f * cu; cv.drawText(if (fr.speed < 0f) "— chờ GPS" else "— dưới ${fr.startKmh} km/h", px, base, p)
        }
        // ‹ Báo tiêu chuẩn ›
        val by = y + 118f * cu; val bh = 46f * cu; val bwid = w - 36f * cu
        val l = hit(px, by, px + bh, by + bh, 200); val r = hit(px + bwid - bh, by, px + bwid, by + bh, 201)
        for ((i, rc) in listOf(l, r).withIndex()) {
            val en = if (i == 0) fr.sens > 0 else fr.sens < 2
            p.style = Paint.Style.FILL; p.color = if (pressed == 200 + i) 0xFF3A3A3D.toInt() else 0xFF1B1B1D.toInt(); cv.drawRoundRect(rc, bh / 2f, bh / 2f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * cu; p.color = 0x4DFFFFFF; cv.drawRoundRect(rc, bh / 2f, bh / 2f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f * cu; p.strokeCap = Paint.Cap.ROUND; p.color = if (en) Ui.WHITE else 0x55FFFFFF
            val cx = rc.centerX(); val cy = rc.centerY(); val a = 7f * cu; val dx = if (i == 0) a * 0.6f else -a * 0.6f
            cv.drawLine(cx + dx, cy - a, cx - dx, cy, p); cv.drawLine(cx - dx, cy, cx + dx, cy + a, p)
            p.style = Paint.Style.FILL
        }
        p.textAlign = Paint.Align.CENTER; p.textSize = 16f * cu; p.color = Ui.WHITE
        cv.drawText("Báo " + arrayOf("sớm", "tiêu chuẩn", "muộn")[fr.sens.coerceIn(0, 2)], px + bwid / 2f, by + bh / 2f + 6f * cu, p)
        p.textAlign = Paint.Align.LEFT
    }

    private fun fmtSec(s: Float) = if (abs(s - s.roundToInt()) < 0.05f) s.roundToInt().toString() else String.format("%.1f", s).replace('.', ',')

    /** Băng cảnh báo giữa trên (thay thông báo trượt cũ): tiêu đề lớn + một dòng giải thích. Quá gần > gần > quá tốc độ. */
    private fun drawBanner(cv: Canvas, fr: Frame, u: Float, W: Float, port: Boolean, sr: Float) {
        val lv = fr.level
        val show = lv == 2 || lv == 3 || fr.over
        toastA += ((if (show) 1f else 0f) - toastA) * 0.18f
        if (toastA < 0.02f || !show) return
        val dm = fr.dist.roundToInt(); val mm = fr.minD.roundToInt()
        val (title, sub, c) = when {
            fr.som -> Triple(if (lv == 3) (when (fr.lead?.kind) { 3 -> "CÓ NGƯỜI PHÍA TRƯỚC"; 4 -> "CÓ ĐỘNG VẬT PHÍA TRƯỚC"; else -> "PHANH!" }) else "Chú ý xe phía trước", "Đang áp sát nhanh, còn $dm m", if (lv == 3) Ui.RED else Ui.AMBER)
            lv == 3 -> Triple(when (fr.lead?.kind) { 3 -> "CÓ NGƯỜI PHÍA TRƯỚC"; 4 -> "CÓ ĐỘNG VẬT PHÍA TRƯỚC"; else -> "PHANH!" }, "Xe phía trước $dm m, dưới mức $mm m", Ui.RED)
            lv == 2 -> Triple("Chú ý xe phía trước", "Còn $dm m, tối thiểu $mm m", Ui.AMBER)
            else -> Triple("Quá tốc độ", "Đang chạy ${fr.speed.roundToInt()} km/h, giới hạn ${fr.limit}", Ui.AMBER)
        }
        // màn ngang: giữa hai cụm góc (biển bên trái, nút bên phải); màn dọc: hàng riêng dưới biển
        val maxW = if (port) W - 28f * u else W - 2f * (30f * u + 3f * 56f * u + 20f * u)
        val h = (if (port) 66f else 78f) * u
        val top = if (port) 22f * u + 2f * sr + 34f * u else 22f * u
        p.textSize = (if (port) 22f else 28f) * u
        var tw = p.measureText(title)
        p.textSize = 15f * u; tw = max(tw, p.measureText(sub))
        var w = tw + 96f * u
        val sc = if (w > maxW) maxW / w else 1f
        w = min(w, maxW)
        val y = top - (h + top) * (1f - toastA)
        val l = W / 2f - w / 2f
        p.style = Paint.Style.FILL; p.color = 0xEB0A0A0B.toInt(); cv.drawRoundRect(l, y, l + w, y + h, 18f * u, 18f * u, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * u; p.color = c; cv.drawRoundRect(l, y, l + w, y + h, 18f * u, 18f * u, p)
        p.style = Paint.Style.FILL
        // tam giác cảnh báo
        val ts = 34f * u * sc; val tx = l + 20f * u; val ty = y + h / 2f
        path.rewind(); path.moveTo(tx + ts / 2f, ty - ts * 0.45f); path.lineTo(tx + ts, ty + ts * 0.42f); path.lineTo(tx, ty + ts * 0.42f); path.close()
        p.color = c; cv.drawPath(path, p)
        p.color = 0xFF111111.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 3f * u * sc; p.strokeCap = Paint.Cap.ROUND
        cv.drawLine(tx + ts / 2f, ty - ts * 0.15f, tx + ts / 2f, ty + ts * 0.12f, p); cv.drawPoint(tx + ts / 2f, ty + ts * 0.28f, p)
        p.style = Paint.Style.FILL
        val txx = tx + ts + 16f * u
        p.color = Ui.WHITE; p.textSize = (if (port) 22f else 28f) * u * sc; cv.drawText(title, txx, y + h * 0.48f, p)
        p.typeface = Typeface.DEFAULT; p.textSize = 15f * u * sc; p.color = Ui.GRAY; cv.drawText(sub, txx, y + h * 0.80f, p); p.typeface = Typeface.DEFAULT_BOLD
    }

    /** Một dòng trạng thái: SK Light và tốc độ xử lý (chấm toả sóng, ý tưởng: Lucian #186). Màn ngang: dưới cụm nút; màn dọc: đáy hình. Tên nguồn hình xem trong Cài đặt. */
    private fun drawChips(cv: Canvas, fr: Frame, u: Float, W: Float, port: Boolean, imgH: Float) {
        val h = 30f * u; val right = W - (if (port) 14f else 24f) * u; val y = if (port) imgH - h - 10f * u else 22f * u + 56f * u + 10f * u
        val lk = if (!Link.enabled) 0 else if (!Link.installed) 1 else if (Link.sending) 2 else 3
        val s = "SK Light " + arrayOf("đang tắt", "chưa cài", "đã nối", "đang chờ")[lk] + " · hình " + Engine.camFps.roundToInt() + "/s, nhận diện " + fr.fps.roundToInt() + "/s" + (if (LanMay.hien) ", làn " + LanMay.fps.roundToInt() + "/s" else "") + (if (fr.hot) " · máy nóng" else "")
        p.textSize = 13f * u; val l = right - p.measureText(s) - 40f * u
        p.style = Paint.Style.FILL; p.color = 0xB3141416.toInt(); cv.drawRoundRect(l, y, right, y + h, h / 2f, h / 2f, p)
        p.color = if (fr.hot) Ui.AMBER else Ui.WHITE; cv.drawText(s, l + 28f * u, y + h / 2f + 4.5f * u, p)
        val cy = y + h / 2f; val cx = l + 16f * u
        val ph = (SystemClock.uptimeMillis() % 1600L) / 1600f
        p.color = if (lk == 2) Ui.GREEN else Ui.MUTED
        if (lk == 2) { p.alpha = (200 * (1f - ph)).toInt(); cv.drawCircle(cx, cy, 4.5f * u * (1f + 2f * ph), p) }
        p.alpha = 255; cv.drawCircle(cx, cy, 4.5f * u, p)
    }

    /** Nhắc cân chỉnh lại khi số mét theo chân trời lệch nhiều so với số mét theo bề ngang ô tô (xem Engine). Hiện 10 giây rồi thu thành chấm vàng trên nút Cân chỉnh. */
    private fun drawCalibNote(cv: Canvas, fr: Frame, u: Float, W: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        if (fr.calib != canChinh) { canChinh = fr.calib; canTu = now }
        if (fr.calib == 0 || toastA > 0.02f || (fr.calib != 3 && now - canTu > 10000)) return
        val s = if (fr.calib == 3) "Máy này không chạy được bộ nhận diện: chỉ xem được hình, không có cảnh báo" else if (fr.calib == 1) "Cần cân chỉnh lại: số mét đang báo XA hơn thực tế" else "Cần cân chỉnh lại: số mét đang báo GẦN hơn thực tế"
        p.textSize = 16f * u; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD
        var w = p.measureText(s) + 44f * u
        val maxW = if (height > W * 1.15f) W - 20f * u else W - 2f * 230f * u
        if (w > maxW) { p.textSize *= (maxW - 44f * u) / (w - 44f * u); w = maxW }
        val h = 44f * u
        p.style = Paint.Style.FILL; p.color = Ui.AMBER; cv.drawRoundRect(W / 2f - w / 2f, y, W / 2f + w / 2f, y + h, h / 2f, h / 2f, p)
        p.color = 0xFF1A1200.toInt(); cv.drawText(s, W / 2f, y + h / 2f + 6f * u, p)
        p.textAlign = Paint.Align.LEFT
    }

    /** Ba nút tròn góc phải trên: Cân chỉnh (ống ngắm), Chuyến đi (cột), Cài đặt (bánh răng). */
    private fun drawButtons(cv: Canvas, u: Float, W: Float, port: Boolean) {
        val d = (if (port) 48f else 56f) * u; val gap = 10f * u; val y = 22f * u
        var right = W - (if (port) 14f else 24f) * u
        for (a in intArrayOf(2, 3, 1)) {
            val r = hit(right - d, y, right, y + d, a)
            p.style = Paint.Style.FILL; p.color = if (pressed == a) 0xFF3A3A3D.toInt() else 0xE0141416.toInt(); cv.drawOval(r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * u; p.color = 0x55FFFFFF; cv.drawOval(r, p)
            p.strokeWidth = 2.2f * u; p.color = Ui.WHITE; p.strokeCap = Paint.Cap.ROUND
            val cx = r.centerX(); val cy = r.centerY(); val s = d * 0.22f
            when (a) {
                1 -> { cv.drawCircle(cx, cy, s * 0.85f, p); cv.drawLine(cx, cy - s * 1.45f, cx, cy - s * 0.5f, p); cv.drawLine(cx, cy + s * 0.5f, cx, cy + s * 1.45f, p); cv.drawLine(cx - s * 1.45f, cy, cx - s * 0.5f, cy, p); cv.drawLine(cx + s * 0.5f, cy, cx + s * 1.45f, cy, p) }
                3 -> { cv.drawLine(cx - s, cy + s, cx - s, cy - s * 0.1f, p); cv.drawLine(cx, cy + s, cx, cy - s, p); cv.drawLine(cx + s, cy + s, cx + s, cy + s * 0.35f, p) }
                else -> { cv.drawCircle(cx, cy, s * 0.45f, p); for (i in 0 until 8) { val ang = Math.PI * i / 4; val c0 = Math.cos(ang).toFloat(); val s0 = Math.sin(ang).toFloat(); cv.drawLine(cx + c0 * s * 0.9f, cy + s0 * s * 0.9f, cx + c0 * s * 1.3f, cy + s0 * s * 1.3f, p) }; cv.drawCircle(cx, cy, s * 0.9f, p) }
            }
            p.style = Paint.Style.FILL
            if (a == 1 && canChinh != 0) { p.color = Ui.AMBER; cv.drawCircle(r.right - 8f * u, r.top + 8f * u, 7f * u, p) }
            right -= d + gap
        }
    }

    /** Việc của vùng chạm tại (x, y); 0 = không trúng. */
    private fun actionAt(x: Float, y: Float): Int { for (i in hitR.indices.reversed()) if (hitR[i].contains(x, y)) return hitA[i]; return 0 }

    /** Làm việc nhẹ ngay (chọn giới hạn, đổi mức báo). Trả về màn cần mở: 1 cân chỉnh, 2 cài đặt, 3 chuyến đi; -1 không mở màn nào. */
    private fun perform(a: Int): Int {
        when {
            a >= 1000 -> { Engine.tapLimit(a - 1000); if (chonDen > 0) chonDen = SystemClock.uptimeMillis() + 1500 }
            a == 4 -> chonDen = SystemClock.uptimeMillis().let { if (it < chonDen) 0 else it + 6000 }
            a == 200 -> Engine.setSens(Engine.cfg.sens - 1)
            a == 201 -> Engine.setSens(Engine.cfg.sens + 1)
            a in 1..3 -> return a
        }
        return -1
    }

    /** Điểm chạm trên hình chiếu sang SK Light: làm việc nhẹ ngay; trả về màn cần mở trong SK Driver (1 cân chỉnh, 2 cài đặt, 3 chuyến đi) hoặc -1. */
    fun hitAt(x: Float, y: Float): Int { val a = actionAt(x, y); return if (a == 0) -1 else perform(a) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val a = actionAt(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = a; invalidate(); return a != 0 }
            MotionEvent.ACTION_UP -> {
                val was = pressed; pressed = 0; invalidate()
                if (was != 0 && was == a) when (perform(a)) { 1 -> onCalib(); 2 -> onSettings(); 3 -> onTrip() }
            }
            MotionEvent.ACTION_CANCEL -> { pressed = 0; invalidate() }
        }
        return true
    }
}
