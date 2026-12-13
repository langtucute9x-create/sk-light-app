package vn.sklight.driver

import android.annotation.SuppressLint
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 0.7.0: màn Chuyến đi. Chuyến đang chạy (hoặc chuyến vừa xong) ở trên: thời gian lái, quãng đường, số lần gần / quá gần / quá tốc độ,
 * dải tỉ lệ thời gian giữ đủ khoảng cách, danh sách cảnh báo theo giờ. Dưới là các chuyến đã lưu (tối đa 20), chạm để xem.
 */
@SuppressLint("ViewConstructor")
class TripScreen(private val act: MainActivity, onDrive: () -> Unit) : LinearLayout(act) {
    private val d = { v: Float -> Ui.dp(act, v) }
    private val body = LinearLayout(act).apply { orientation = VERTICAL }
    private var pick = -1   // -1 = chuyến đang chạy / gần nhất; i = chuyến đã lưu thứ i
    private val hm = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dm = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
    private val tick = object : Runnable {
        override fun run() { if (visibility != VISIBLE) return; if (pick < 0) render(); postDelayed(this, 5000) }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(Ui.BLACK)
        setPadding(d(22f), d(16f), d(22f), 0)
        val head = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.pill(act, "Lái xe") { onDrive() }, LayoutParams(-2, d(52f)))
        head.addView(Ui.text(act, "Chuyến đi", 26f, Ui.WHITE, true), LayoutParams(0, -2, 1f).apply { leftMargin = d(16f) })
        addView(head)
        val sv = ScrollView(act).apply { isVerticalScrollBarEnabled = false; addView(body) }
        addView(sv, LayoutParams(-1, 0, 1f))
    }

    /** Gọi mỗi lần mở màn: về chuyến hiện tại và cập nhật đều mỗi 5 giây. */
    fun sync() { pick = -1; render(); removeCallbacks(tick); postDelayed(tick, 5000) }

    private fun big(v: String, unit: String, sub: String, color: Int = Ui.WHITE): LinearLayout {
        val c = Ui.card(act)
        val row = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.BOTTOM }
        row.addView(Ui.text(act, v, 36f, color, true))
        if (unit.isNotEmpty()) row.addView(Ui.text(act, " $unit", 16f, Ui.MUTED), LayoutParams(-2, -2).apply { bottomMargin = d(6f) })
        c.addView(row); c.addView(Ui.text(act, sub, 13f, Ui.MUTED))
        return c
    }

    private fun render() {
        body.removeAllViews()
        val saved = Trip.saved()
        val cur = Trip.current()
        val r: TripRec? = if (pick >= 0) saved.getOrNull(pick) else cur ?: saved.firstOrNull()
        val title = when {
            r == null -> "Chưa có chuyến nào. Chuyến tự bắt đầu khi xe chạy trên 10 km/h (cần GPS và hình camera)."
            pick < 0 && cur != null -> "Chuyến đang chạy · từ ${hm.format(Date(r.start))}"
            else -> "Chuyến ${dm.format(Date(r.start))} – ${hm.format(Date(r.end))}"
        }
        body.addView(Ui.text(act, title, 15f, Ui.MUTED), LayoutParams(-1, -2).apply { topMargin = d(14f) })
        if (r != null) {
            val grid = LinearLayout(act).apply { orientation = HORIZONTAL }
            val cells = listOf(
                big((r.driveMs / 60000L).toString(), "phút", "Thời gian lái"),
                big(String.format(Locale("vi"), "%.1f", r.distM / 1000.0), "km", "Quãng đường (GPS)"),
                big(r.nNear.toString(), "", "Lần xe trước gần", Ui.AMBER),
                big(r.nClose.toString(), "", "Lần quá gần · ${r.nOver} quá tốc độ", Ui.RED))
            for ((i, c) in cells.withIndex()) grid.addView(c, LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = d(10f) })
            body.addView(grid, LayoutParams(-1, -2).apply { topMargin = d(10f) })

            // tỉ lệ thời gian theo mức (chỉ lúc có xe phía trước)
            val tot = (r.msLevel[1] + r.msLevel[2] + r.msLevel[3]).coerceAtLeast(1L)
            val bar = Ui.card(act)
            bar.addView(Ui.text(act, "Thời gian giữ đủ khoảng cách (lúc có xe phía trước)", 14f, Ui.MUTED))
            val strip = LinearLayout(act).apply { orientation = HORIZONTAL }
            val cols = intArrayOf(Ui.GREEN, Ui.AMBER, Ui.RED)
            for (k in 1..3) if (r.msLevel[k] > 0) strip.addView(android.view.View(act).apply { setBackgroundColor(cols[k - 1]) }, LayoutParams(0, d(16f), r.msLevel[k].toFloat()))
            if (r.msLevel[1] + r.msLevel[2] + r.msLevel[3] == 0L) strip.addView(android.view.View(act).apply { setBackgroundColor(0x2EFFFFFF) }, LayoutParams(0, d(16f), 1f))
            bar.addView(strip, LayoutParams(-1, d(16f)).apply { topMargin = d(10f); bottomMargin = d(8f) })
            fun pct(k: Int) = (r.msLevel[k] * 100f / tot).roundToInt()
            bar.addView(Ui.text(act, "${pct(1)}% an toàn · ${pct(2)}% gần · ${pct(3)}% quá gần", 14f, Ui.GRAY))
            body.addView(bar, LayoutParams(-1, -2).apply { topMargin = d(10f) })

            val log = Ui.card(act)
            log.addView(Ui.text(act, "Cảnh báo trong chuyến", 14f, Ui.MUTED))
            if (r.events.isEmpty()) log.addView(Ui.text(act, "Không có cảnh báo nào.", 15f, Ui.WHITE), LayoutParams(-1, -2).apply { topMargin = d(8f) })
            for (e in r.events.asReversed().take(60)) log.addView(row(e))
            body.addView(log, LayoutParams(-1, -2).apply { topMargin = d(10f) })
        }

        if (saved.isNotEmpty()) {
            body.addView(Ui.text(act, "Các chuyến đã lưu", 15f, Ui.GREEN, true), LayoutParams(-1, -2).apply { topMargin = d(18f) })
            for ((i, s) in saved.withIndex()) {
                val b = Ui.pill(act, "${dm.format(Date(s.start))} · ${s.driveMs / 60000L} phút · ${String.format(Locale("vi"), "%.1f", s.distM / 1000.0)} km · ${s.nNear + s.nClose + s.nOver} cảnh báo", i == pick) { pick = i; render() }
                b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                body.addView(b, LayoutParams(-1, d(48f)).apply { topMargin = d(8f) })
            }
            if (pick >= 0) body.addView(Ui.pill(act, "Về chuyến hiện tại") { pick = -1; render() }, LayoutParams(-2, d(48f)).apply { topMargin = d(12f) })
        }
        body.addView(Ui.text(act, "Chỉ tính lúc chạy trên 10 km/h và có hình camera. Đứng yên quá 5 phút thì chuyến kết thúc; chuyến dưới 1 phút không lưu.", 12f, Ui.MUTED),
            LayoutParams(-1, -2).apply { topMargin = d(14f); bottomMargin = d(20f) })
    }

    private fun row(e: TripEvent): LinearLayout {
        val r = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(10f), 0, d(10f)) }
        r.addView(Ui.text(act, hm.format(Date(e.at)), 14f, Ui.MUTED), LayoutParams(d(56f), -2))
        val dot = TextView(act).apply { background = Ui.bg(if (e.type == 3) Ui.RED else Ui.AMBER, d(6f).toFloat()) }
        r.addView(dot, LayoutParams(d(12f), d(12f)).apply { rightMargin = d(14f) })
        val col = LinearLayout(act).apply { orientation = VERTICAL }
        val kmh = e.kmh.roundToInt(); val m = e.dist.roundToInt()
        when (e.type) {
            3 -> { col.addView(Ui.text(act, "Quá gần", 16f, Ui.WHITE, true)); col.addView(Ui.text(act, "Xe phía trước $m m ở $kmh km/h", 13f, Ui.MUTED)) }
            2 -> { col.addView(Ui.text(act, "Chú ý xe phía trước", 16f, Ui.WHITE, true)); col.addView(Ui.text(act, "$m m ở $kmh km/h", 13f, Ui.MUTED)) }
            else -> { col.addView(Ui.text(act, "Quá tốc độ", 16f, Ui.WHITE, true)); col.addView(Ui.text(act, "$kmh km/h, giới hạn ${e.limit}", 13f, Ui.MUTED)) }
        }
        r.addView(col, LayoutParams(0, -2, 1f))
        return r
    }
}
