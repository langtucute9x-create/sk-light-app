package vn.sklight.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import java.util.Calendar

/**
 * Bảng điều khiển tự vẽ trên Android Auto (bản cài file), giao diện "kính neon" chủ dự án duyệt qua demo 08/12/2026:
 * dòng trên (hộp, nguồn, Trợ lý AI, Dịu đêm, Màn hình chờ), hàng bối cảnh, cột trái (khu vực, độ sáng, 15 màu),
 * cột phải (chế độ Pocket Link hoặc ATW / RCH), và màn hình chờ của riêng màn hình xe.
 * Mọi số đo trong tệp này là "đơn vị thiết kế": vùng vẽ cao tối thiểu 660, rộng tối thiểu 860 đơn vị; [u] đổi sang điểm ảnh.
 */
class CarPanel(private val cc: CarContext) : SurfaceCallback {
    private val h = Handler(Looper.getMainLooper())
    private val sp = cc.getSharedPreferences("sk", Context.MODE_PRIVATE)
    private var surf: SurfaceContainer? = null
    private var area = Rect()
    private var stable = Rect()                          // vùng không bao giờ bị nút của Android Auto che: bố cục bám theo vùng này để không nhảy khi nút hiện / ẩn
    private var dp = 1f                                  // dp → px của màn hình xe
    private var u = 1f                                   // đơn vị thiết kế → px
    private var LW = 1180f; private var LH = 720f        // kích thước vùng vẽ theo đơn vị thiết kế
    private var sec = 0                                  // nhóm chế độ đang xem
    private var scroll = 0f; private var maxScroll = 0f  // cuộn dọc danh sách chế độ
    private var subScroll = 0f; private var maxSub = 0f  // cuộn ngang hàng kiểu con
    private var toast = ""; private var toastAt = 0L
    private var lastSig = ""
    private var idle = false
    private var lastTouch = System.currentTimeMillis()
    // Màn hình chờ dùng chung cài đặt với điện thoại (S.idleOn, S.idleDelay, S.idleStyle, S.idleBg): đổi bên nào bên kia theo.
    // Bố cục chỉ điện thoại mới có thì lấy kiểu gần nhất: Vòng tốc độ -> Tốc độ lớn, Đồng hồ 2,5D -> Đồng hồ kim; nền "Ảnh của tôi" -> Theo màu đèn.
    private val layout: Int get() = when (val st = S.idleStyle.intValue) { 5 -> 2; 9 -> 3; 3 -> 1; else -> STYLE_OF.indexOf(st).coerceAtLeast(0) }
    private val bg: Int get() = S.idleBg.intValue.let { if (it in BGS.indices) it else 0 }
    private var txSceneSig = ""; private var txScene = -1
    private var songAt = 0L
    private class Hit(val r: RectF, val f: () -> Unit)
    private val hits = ArrayList<Hit>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private val path = Path()
    private val fReg: Typeface = font("bevietnam_500", Typeface.DEFAULT)
    private val fBold: Typeface = font("bevietnam_700", Typeface.DEFAULT_BOLD)
    private fun font(ten: String, def: Typeface) = try { Typeface.createFromAsset(cc.assets, "${TAI_NGUYEN}font/$ten.ttf") } catch (_: Exception) { def }

    private companion object {
        const val PINK = 0xFFE5007E.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val INK2 = 0xFFB4B0CC.toInt()
        const val GLASS = 0x14FFFFFF
        const val LINE = 0x26FFFFFF
        val LAYOUTS = listOf("Đồng hồ + tốc độ", "Chỉ đồng hồ", "Tốc độ lớn", "Đồng hồ kim", "Số lật", "Dẫn đường", "Nhạc đang phát", "Tối giản")
        val BGS = listOf("Theo màu đèn", "Đen", "Đêm sao", "Hoàng hôn", "Lưới neon", "Cực quang")
        const val MINIMAL = 7
        val STYLE_OF = intArrayOf(0, 1, 2, 4, 10, 6, 7, 8)     // bố cục trên xe -> mã IDLE_STYLES của điện thoại
        // Bối cảnh trên hộp ATW / RCH: màu và độ sáng như bối cảnh có sẵn, chế độ đi kèm chủ dự án chốt 08/12/2026
        val TX_SCENE_MODE = mapOf("Ảo diệu" to "<1E00>", "Ban đêm" to "<0800>", "Thư giãn" to "<0802>", "Đón khách" to "<1E06>", "Mơ màng" to "<1E03>")
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            if (!idle && ready() && S.voiceState.intValue == 0 && S.idleOn.value && S.carSpeed() >= 10 && now - lastTouch > S.idleDelay.intValue * 1000L) idle = true   // cùng điều kiện với điện thoại
            if (idle && layout == 6 && now - songAt > 3000) { songAt = now; try { Media.refresh(cc) } catch (_: Exception) {} }
            val s = sig(); if (s != lastSig) draw()
            h.postDelayed(this, 400)
        }
    }

    override fun onSurfaceAvailable(c: SurfaceContainer) {
        surf = c; dp = c.dpi / 160f
        if (area.isEmpty) area = Rect(0, 0, c.width, c.height)
        lastTouch = System.currentTimeMillis()
        draw(); h.removeCallbacks(tick); h.postDelayed(tick, 400)
    }
    override fun onSurfaceDestroyed(c: SurfaceContainer) { surf = null; h.removeCallbacks(tick) }
    override fun onVisibleAreaChanged(r: Rect) { area = Rect(r); draw() }
    override fun onStableAreaChanged(r: Rect) { stable = Rect(r); draw() }
    override fun onScroll(dx: Float, dy: Float) {
        lastTouch = System.currentTimeMillis()
        if (idle) return
        if (Math.abs(dx) > Math.abs(dy)) subScroll = (subScroll + dx / u).coerceIn(0f, maxSub)
        else scroll = (scroll + dy / u).coerceIn(0f, maxScroll)
        draw()
    }
    override fun onClick(x: Float, y: Float) {
        lastTouch = System.currentTimeMillis()
        val a = cur
        val lx = (x - a.left) / u; val ly = (y - a.top) / u
        var done = false
        for (i in hits.indices.reversed()) if (hits[i].r.contains(lx, ly)) { try { hits[i].f() } catch (_: Exception) {}; done = true; break }
        if (!done && idle) idle = false                    // màn hình chờ: chạm chỗ trống là về trang điều khiển
        draw(); h.postDelayed({ draw() }, 300)
    }
    private var cur = Rect()                               // vùng đang vẽ, dùng lại khi đổi toạ độ chạm
    private var indent = 0f                                // chỗ chừa cho nút "Hộp và nhóm" ở đầu dòng trên (đơn vị thiết kế)
    private fun box(): Rect = if (!stable.isEmpty) stable else area
    fun release() { h.removeCallbacks(tick); surf = null }

    private fun say(t: String) { toast = L.tr(t); toastAt = System.currentTimeMillis(); h.postDelayed({ draw() }, 1700) }

    // ---------- trạng thái ----------
    private fun txt() = CarModes.txt()
    private fun ready() = S.connected.value && Act.canControl()
    private fun zone() = if (txt()) Tx.zone.intValue else S.czone.intValue
    private fun colOf(z: Int) = (if (txt()) Tx.col[z] else S.col[z]) and 0xFFFFFF
    private fun bri9() = if (txt()) Tx.bri[Tx.zone.intValue].coerceIn(0, 9) else Math.round(S.bri[S.zone.intValue] * 9 / 100f).coerceIn(0, 9)
    private fun over() = Upg.quaGioiHan(Limit.source, S.speedLimit.intValue, S.carSpeed())
    private fun nightOn() = if (txt()) Tx.night.value else S.nightOn.value
    private fun sig(): String {
        val now = System.currentTimeMillis()
        return listOf(S.connected.value, S.on.value, S.txt.value, bri9(), zone(), colOf(0), colOf(1), colOf(2), Tx.mode.value, S.mode.intValue,
            S.sub.getOrNull(S.mode.intValue) ?: 0, Act.ok.value, Act.gate.value, S.devName.value, Group.active.intValue, Group.count, S.sceneSel.intValue, Scenes.list.size,
            nightOn(), Tx.rgbSpeed.intValue, Tx.flowSpeed.intValue, Tx.flowDir.intValue, Tx.fx.intValue, sec, scroll, subScroll, toastAt, now - toastAt > 1600,
            S.voiceState.intValue, S.voiceTick.intValue, S.voiceHeard.value, S.voiceMsg.value, idle,
            if (idle) "${now / (if (over()) 500 else 1000)}|${S.carSpeed()}|${S.speedLimit.intValue}|${S.navOn.value}|${S.navDist.intValue}|${S.navDir.value}|${S.song.value}|$layout|$bg" else ""
        ).joinToString("|")
    }

    private fun setZone(z: Int) {
        if (txt()) { Tx.zone.intValue = z; S.czone.intValue = z; S.col[z] = Tx.col[z]; if (z != 0 && !Tx.split.value) Tx.setSplit(true) }   // như trang Đèn của hộp ATW / RCH
        else { S.setColorZone(z); S.setZoneSel(z) }
        say(listOf("Cả hai khu vực", "Khu 1", "Khu 2")[z])
    }
    private fun setBri(n: Int) { val x = n.coerceIn(1, 9); CarModes.setBri(x); say(L.tr("Độ sáng") + " $x / 9") }
    private fun toggleNight() {
        if (txt()) { Tx.setNight(!Tx.night.value); say(if (Tx.night.value) "Giảm nửa độ sáng ban đêm: bật" else "Giảm nửa độ sáng ban đêm: tắt") }
        else { S.nightOn.value = !S.nightOn.value; S.saveSettings(); Night.tick(); say(if (S.nightOn.value) "Tự dịu đèn ban đêm: bật" else "Tự dịu đèn ban đêm: tắt") }
    }
    private fun voice() {
        val ok = try { cc.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED } catch (_: Exception) { false }
        if (!ok) { say("Mở SK Light trên điện thoại để cấp quyền micro trước."); return }
        try { Voice.mic(cc.applicationContext) } catch (_: Exception) { say("Chưa mở được Trợ lý AI.") }
    }
    private fun mediaKey(code: Int) {
        try {
            val am = cc.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        } catch (_: Exception) {}
        h.postDelayed({ try { Media.refresh(cc) } catch (_: Exception) {}; draw() }, 700)
    }
    private fun beat() {
        if (txt()) { Tx.setMode("<0801>"); say("Đã bật Theo nhạc") }
        else Effects.byId(19)?.let { S.pickEffect(it); say("Đã bật Nhịp nhạc") }
    }

    // ---------- bối cảnh ----------
    private class Sc(val name: String, val col: Int, val sel: Boolean, val f: () -> Unit)
    private fun txSig() = "${Tx.mode.value}|${Tx.col[0]}|${Tx.bri[0]}|${Tx.zone.intValue}"
    private fun applyTx(i: Int, name: String, col: Int, bri: Int, mode: String) {
        if (!S.on.value) S.setPower(true)
        Tx.zone.intValue = 0; S.czone.intValue = 0
        Tx.color(col); Tx.bright(bri.coerceIn(1, 9)); if (mode.isNotEmpty()) Tx.setMode(mode)
        txScene = i; txSceneSig = txSig()
        say(L.tr("Bối cảnh") + " " + L.tr(name))
    }
    private fun txMine(): List<String>? = sp.getString("carTxMine", null)?.split("|")?.takeIf { it.size == 3 }
    private fun scenes(): List<Sc> {
        if (!txt()) return Scenes.list.mapIndexed { i, s -> Sc(s.name, s.c1, S.sceneSel.intValue == i) { Scenes.apply(i); say(L.tr("Bối cảnh") + " " + L.tr(s.name)) } }
        if (txScene >= 0 && txSig() != txSceneSig) txScene = -1
        val l = ArrayList<Sc>()
        Scenes.presets.forEachIndexed { i, s ->
            val m = TX_SCENE_MODE[s.name] ?: return@forEachIndexed
            l.add(Sc(s.name, s.c1, txScene == i) { applyTx(i, s.name, s.c1, Math.round(s.bri * 9 / 100f), m) })
        }
        txMine()?.let { m -> l.add(Sc("Của tôi", m[0].toIntOrNull() ?: 0xFFFFFF, txScene == 99) { applyTx(99, "Của tôi", m[0].toIntOrNull() ?: 0xFFFFFF, m[1].toIntOrNull() ?: 9, m[2]) }) }
        return l
    }
    private fun saveScene() {
        if (txt()) {
            sp.edit().putString("carTxMine", "${Tx.col[Tx.zone.intValue]}|${Tx.bri[Tx.zone.intValue]}|${Tx.mode.value}").apply()
            say("Đã lưu vào Của tôi")
        } else say(if (Scenes.saveCurrent("")) "Đã lưu bối cảnh yêu thích" else "Đã đủ ${Scenes.MAX} bối cảnh. Xóa bớt trên điện thoại trước.")
    }

    // ---------- chế độ ----------
    private class Md(val name: String, val sel: Boolean, val dot: Int, val note: String, val f: () -> Unit)
    private class Sec(val name: String, val rows: List<Pair<String, List<Md>>>)
    private fun secName(t: String) = t.lowercase().removePrefix("chế độ ").replaceFirstChar { it.uppercase() }
    private fun sections(): List<Sec> =
        if (txt()) TX_SECTIONS.map { (t, rows) ->
            val sn = secName(t)
            Sec(sn, rows.map { (lab, items) -> (if (rows.size == 1) "" else lab) to items.map { (n, c) -> Md(n, Tx.mode.value == c, 0, "") { Tx.setMode(c); say(sn + (if (rows.size == 1) "" else " · " + L.tr(lab)) + " · " + L.tr(n)) } } })
        } else Effects.groups.map { g ->
            Sec(secName(g.name), listOf("" to g.items.map { e ->
                Md(e.name, S.mode.intValue == e.id, e.color.toArgb(), if (e.subs.isEmpty()) "" else "${e.subs.size} " + L.tr("kiểu")) { S.pickEffect(e); subScroll = 0f; say(e.name) }
            }))
        }
    private fun modeLabel(): String {
        if (txt()) {
            for ((t, rows) in TX_SECTIONS) for ((lab, items) in rows) for ((n, c) in items) if (c == Tx.mode.value) return secName(t) + (if (rows.size == 1) "" else " · " + L.tr(lab)) + " · " + L.tr(n)
            return L.tr("Chưa chọn")
        }
        val e = Effects.byId(S.mode.intValue) ?: return ""
        return L.tr(e.name) + if (e.subs.isEmpty()) "" else " · " + L.tr(e.subs.getOrElse(S.sub[e.id]) { e.subs[0] })
    }
    /** Hàng chỉnh nhanh dưới thẻ nhóm: kiểu con (Pocket Link) hoặc tốc độ, kiểu chuyển, hướng chạy (ATW / RCH). kind: 0 chữ, 1 ô chọn, 2 số, 3 nút bước. */
    private class Sb(val t: String, val kind: Int, val sel: Boolean = false, val f: (() -> Unit)? = null)
    private fun subRow(): List<Sb> {
        val l = ArrayList<Sb>()
        if (!txt()) {
            val e = Effects.byId(S.mode.intValue) ?: return l
            if (e.subs.isEmpty()) return l
            l.add(Sb("Kiểu", 0))
            e.subs.forEachIndexed { i, n -> l.add(Sb(n, 1, S.sub[e.id] == i) { S.pickSub(e, i); say(L.tr(e.name) + " · " + L.tr(n)) }) }
            return l
        }
        fun step(lab: String, v: Int, max: Int, set: (Int) -> Unit) {
            l.add(Sb(lab, 0)); l.add(Sb("−", 3) { set(v - 1) }); l.add(Sb("$v / $max", 2)); l.add(Sb("+", 3) { set(v + 1) })
        }
        when (sec) {
            1 -> step("Tốc độ đổi màu", Tx.rgbSpeed.intValue, 10) { Tx.setRgbSpeed(it); say(L.tr("Tốc độ đổi màu") + " ${Tx.rgbSpeed.intValue} / 10") }
            2 -> { l.add(Sb("Kiểu chuyển", 0)); for (n in 1..6) l.add(Sb("0$n", 1, Tx.fx.intValue == n) { Tx.setFx(n); say(L.tr("Kiểu chuyển hiệu ứng") + " 0$n") }) }
            3 -> {
                l.add(Sb("Hướng", 0))
                l.add(Sb("Thuận", 1, Tx.flowDir.intValue == 0) { Tx.setFlowDir(0); say("Hướng chạy: thuận") })
                l.add(Sb("Ngược", 1, Tx.flowDir.intValue == 1) { Tx.setFlowDir(1); say("Hướng chạy: ngược") })
                step("Tốc độ", Tx.flowSpeed.intValue, 5) { Tx.setFlowSpeed(it); say(L.tr("Tốc độ chạy") + " ${Tx.flowSpeed.intValue} / 5") }
            }
        }
        return l
    }

    // ---------- công cụ vẽ ----------
    private fun fill(color: Int) { p.shader = null; p.style = Paint.Style.FILL; p.color = color }
    private fun rr(cv: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) { fill(color); rf.set(l, t, r, b); cv.drawRoundRect(rf, rad, rad, p) }
    private fun ring(cv: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int, w: Float = 1.5f) {
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = color
        rf.set(l + w / 2, t + w / 2, r - w / 2, b - w / 2); cv.drawRoundRect(rf, rad, rad, p); p.style = Paint.Style.FILL
    }
    private fun glass(cv: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float) { rr(cv, l, t, r, b, rad, GLASS); ring(cv, l, t, r, b, rad, LINE) }
    private fun pink(cv: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, c1: Int = 0xFFFF3AA8.toInt(), c2: Int = PINK, edge: Int = 0xFFFF8CC9.toInt()) {
        p.style = Paint.Style.FILL; p.color = WHITE
        p.shader = LinearGradient(0f, t, 0f, b, c1, c2, Shader.TileMode.CLAMP)
        rf.set(l, t, r, b); cv.drawRoundRect(rf, rad, rad, p); p.shader = null
        ring(cv, l, t, r, b, rad, edge)
    }
    private fun width(s: String, size: Float, bold: Boolean = false): Float { p.textSize = size; p.typeface = if (bold) fBold else fReg; return p.measureText(L.tr(s)) }
    /** Vẽ chữ căn giữa theo chiều dọc quanh [cy]. align: 0 trái, 1 giữa, 2 phải. */
    private fun tx(cv: Canvas, s: String, x: Float, cy: Float, size: Float, color: Int, bold: Boolean = false, align: Int = 0, maxW: Float = 0f) {
        fill(color); p.textSize = size; p.typeface = if (bold) fBold else fReg
        p.textAlign = when (align) { 1 -> Paint.Align.CENTER; 2 -> Paint.Align.RIGHT; else -> Paint.Align.LEFT }
        var t = L.tr(s)
        if (maxW > 0f) while (t.length > 2 && p.measureText(t) > maxW) t = t.dropLast(2) + "…"
        cv.drawText(t, x, cy + size * 0.36f, p)
    }
    private fun hit(l: Float, t: Float, r: Float, b: Float, f: () -> Unit) { hits.add(Hit(RectF(l, t, r, b), f)) }
    private fun chip(cv: Canvas, l: Float, t: Float, r: Float, b: Float, label: String, sel: Boolean, size: Float = 19f, rad: Float = 16f, f: () -> Unit) {
        if (sel) pink(cv, l, t, r, b, rad) else { rr(cv, l, t, r, b, rad, 0x12FFFFFF); ring(cv, l, t, r, b, rad, 0x1AFFFFFF) }
        tx(cv, label, (l + r) / 2, (t + b) / 2, size, WHITE, sel, 1, r - l - 16f)
        hit(l, t, r, b, f)
    }
    private fun pill(cv: Canvas, l: Float, t: Float, r: Float, b: Float, label: String, on: Boolean = false, size: Float = 20f, f: () -> Unit) {
        rr(cv, l, t, r, b, (b - t) / 2, if (on) 0x33E5007E else 0x12FFFFFF); ring(cv, l, t, r, b, (b - t) / 2, if (on) PINK else 0x40FFFFFF)
        tx(cv, label, (l + r) / 2, (t + b) / 2, size, WHITE, true, 1, r - l - 20f)
        hit(l, t, r, b, f)
    }
    private fun orb(cv: Canvas, cx: Float, cy: Float, rad: Float, col: Int, sel: Boolean) {
        p.style = Paint.Style.FILL; p.color = WHITE
        p.shader = RadialGradient(cx - rad * 0.35f, cy - rad * 0.4f, rad * 1.5f, intArrayOf(WHITE, 0xFF000000.toInt() or col, 0xFF000000.toInt()), floatArrayOf(0f, 0.45f, 1.1f), Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, rad, p); p.shader = null
        if (sel) { p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = WHITE; cv.drawCircle(cx, cy, rad + 6f, p); p.style = Paint.Style.FILL }
    }
    private fun glow(cv: Canvas, cx: Float, cy: Float, rad: Float, col: Int, alpha: Int) {
        p.style = Paint.Style.FILL; p.color = WHITE
        p.shader = RadialGradient(cx, cy, rad, (alpha.coerceIn(0, 255) shl 24) or (col and 0xFFFFFF), col and 0xFFFFFF, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, rad, p); p.shader = null
    }
    private fun mic(cv: Canvas, cx: Float, cy: Float, s: Float) {
        p.shader = null; p.color = WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.11f; p.strokeCap = Paint.Cap.ROUND
        rf.set(cx - s * 0.16f, cy - s * 0.5f, cx + s * 0.16f, cy + s * 0.12f); cv.drawRoundRect(rf, s * 0.16f, s * 0.16f, p)
        rf.set(cx - s * 0.34f, cy - s * 0.38f, cx + s * 0.34f, cy + s * 0.3f); cv.drawArc(rf, 0f, 180f, false, p)
        cv.drawLine(cx, cy + s * 0.3f, cx, cy + s * 0.5f, p)
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
    }
    private fun aiButton(cv: Canvas, l: Float, t: Float, r: Float, b: Float) {
        pink(cv, l, t, r, b, (b - t) / 2, 0xFF9B6BFF.toInt(), 0xFF5B34D6.toInt(), 0xFFC4A8FF.toInt())
        val label = (r - l) > (b - t) * 1.8f
        if (label) { mic(cv, l + (b - t) * 0.55f, (t + b) / 2, (b - t) * 0.46f); tx(cv, "Trợ lý AI", l + (b - t) * 0.95f, (t + b) / 2, (b - t) * 0.3f, WHITE, true, 0, r - l - (b - t) * 1.1f) }
        else mic(cv, (l + r) / 2, (t + b) / 2, (b - t) * 0.46f)
        hit(l, t, r, b) { voice() }
    }

    @Synchronized
    private fun draw() {
        val c = surf ?: return
        val s = c.surface ?: return
        if (!s.isValid) return
        lastSig = sig()
        val cv = try { s.lockCanvas(null) } catch (_: Exception) { null } ?: return
        try { paint(cv) } catch (_: Exception) {} finally { try { s.unlockCanvasAndPost(cv) } catch (_: Exception) {} }
    }

    private fun paint(cv: Canvas) {
        hits.clear()
        p.style = Paint.Style.FILL; p.color = WHITE; p.shader = LinearGradient(0f, 0f, cv.width.toFloat(), cv.height.toFloat(), 0xFF120E26.toInt(), 0xFF07060F.toInt(), Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, cv.width.toFloat(), cv.height.toFloat(), p); p.shader = null     // nền phủ cả bề mặt, kể cả phần nằm dưới nút của Android Auto
        val a = Rect(if (box().isEmpty) Rect(0, 0, cv.width, cv.height) else box())
        // Toàn màn hình: Android Auto đặt nút "Hộp và nhóm" ở góc trên trái và đẩy cả vùng ổn định sang phải.
        // Chỉ dòng trên cùng cần né nút đó, các hàng dưới dùng hết bề ngang.
        var gap = 0
        if (a.left > cv.width / 8 && a.width() > a.height()) { gap = a.left; a.left = 12 }      // vùng nhìn thấy cũng bị đẩy theo nên tính từ mép bề mặt vẽ
        cur = a
        if (a.width() < 50 || a.height() < 50) return
        u = if (a.height() > a.width() * 1.1f) a.width() / 560f else minOf(a.height() / 660f, a.width() / 860f)       // màn chia đôi của Android Auto hẹp: giữ chữ đủ lớn, bố cục tự bỏ bớt nút
        LW = a.width() / u; LH = a.height() / u
        indent = if (gap > 0) (gap - 12) / u else 0f
        cv.save(); cv.translate(a.left.toFloat(), a.top.toFloat()); cv.scale(u, u)
        if (idle && ready()) paintIdle(cv) else { idle = false; paintMain(cv) }
        paintVoice(cv); paintToast(cv)
        cv.restore()
    }

    private fun paintMain(cv: Canvas) {
        val z = zone(); val on = S.on.value; val lamp = colOf(z)
        // nền: tím đêm + quầng theo màu đèn từng khu vực
        if (ready()) {
            val k = if (on) 40 + bri9() * 10 else 18
            glow(cv, LW * 0.12f, LH * 0.95f, LH * 0.8f, colOf(if (z == 0) 0 else 1), k); glow(cv, LW * 0.95f, LH * 0.2f, LH * 0.8f, colOf(if (z == 0) 0 else 2), k)
        }
        val pad = 16f
        // ---- dòng trên ----
        val hT = pad; val hB = pad + 84f; val hc = (hT + hB) / 2
        p.style = Paint.Style.FILL; p.color = WHITE; val hL = pad + indent
        p.shader = LinearGradient(hL, hT, hL + 60f, hB, 0xFFFF2AA0.toInt(), 0xFFFF7A1A.toInt(), Shader.TileMode.CLAMP)
        cv.drawCircle(hL + 34f, hc, 30f, p); p.shader = null
        tx(cv, "SK", hL + 34f, hc, 22f, WHITE, true, 1)
        val g = Group.groups.getOrNull(Group.active.intValue)
        val who = g?.name ?: Group.byMac(S.savedMac)?.let { Group.short(it) } ?: S.devName.value.ifBlank { "SK Light" }
        val st = when {
            !S.connected.value -> "Đang nối lại"
            !ready() -> if (Act.trial.value) "Chờ thông tin bảo hành" else "Chưa kích hoạt"
            g != null -> "${Group.count}/${g.macs.size} " + L.tr("hộp đang bật")
            txt() -> L.tr("Đã kết nối") + " · " + L.tr("Hộp") + " " + Group.typeOf(S.devName.value, true)
            else -> "Đã kết nối"
        }
        val right = LW - pad                               // nút "Hộp và nhóm" của Android Auto nằm ngoài vùng ổn định, không cần chừa chỗ
        val whoL = hL + 78f
        if (!ready()) {
            tx(cv, who, whoL, hc - 15f, 28f, WHITE, true, 0, right - whoL)
            tx(cv, st, whoL, hc + 20f, 18f, 0xFFFFB86B.toInt(), false, 0, right - whoL)
            val m1 = if (!S.connected.value) "Điện thoại đang nối lại hộp đèn." else if (Act.trial.value) "Hộp này chờ điền thông tin bảo hành." else "Hộp này chưa kích hoạt."
            val m2 = if (!S.connected.value) "Bấm \"Hộp và nhóm\" để chọn hộp khác." else if (Act.trial.value) "Mở SK Light trên điện thoại để điền." else "Mở SK Light trên điện thoại để nhập mã kích hoạt."
            glass(cv, pad, hB + 20f, LW - pad, hB + 170f, 24f)
            tx(cv, m1, LW / 2, hB + 72f, 26f, WHITE, true, 1, LW - 2 * pad - 40f)
            tx(cv, m2, LW / 2, hB + 118f, 22f, INK2, false, 1, LW - 2 * pad - 40f)
            return
        }
        // nút từ phải sang: Màn hình chờ, Dịu đêm, Trợ lý AI, nguồn. Màn hẹp thì bỏ bớt chữ để tên hộp còn chỗ.
        var room = right - whoL - (84f + 10f + 84f + 10f)   // chỗ còn lại cho tên hộp sau nút nguồn + mic tối thiểu
        val wAi = if (room - 112f >= 200f) { room -= 112f; 196f } else 84f
        val wNight = if (room - 154f >= 200f) { room -= 154f; 144f } else 0f
        val wIdle = if (room - 186f >= 200f) { room -= 186f; 176f } else 0f
        var x = right
        if (wIdle > 0f) { pill(cv, x - wIdle, hT + 10f, x, hB - 10f, "Màn hình chờ") { idle = true }; x -= wIdle + 10f }
        if (wNight > 0f) { pill(cv, x - wNight, hT + 10f, x, hB - 10f, "Dịu đêm", nightOn()) { toggleNight() }; x -= wNight + 10f }
        aiButton(cv, x - wAi, hT, x, hB); x -= wAi + 10f
        val pw = x - 84f
        if (on) pink(cv, pw, hT, x, hB, 42f) else { rr(cv, pw, hT, x, hB, 42f, 0xFF2A2740.toInt()); ring(cv, pw, hT, x, hB, 42f, 0x40FFFFFF) }
        p.shader = null; p.color = WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.strokeCap = Paint.Cap.ROUND
        rf.set(pw + 26f, hT + 28f, x - 26f, hB - 24f); cv.drawArc(rf, -55f, 290f, false, p); cv.drawLine(pw + 42f, hT + 20f, pw + 42f, hT + 42f, p)
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
        hit(pw, hT, x, hB) { S.setPower(!S.on.value); say(if (S.on.value) "Đã bật đèn" else "Đã tắt đèn") }
        x = pw - 12f
        tx(cv, who, whoL, hc - 15f, 28f, WHITE, true, 0, x - whoL)
        tx(cv, st, whoL, hc + 20f, 18f, 0xFF7BE495.toInt(), false, 0, x - whoL)

        // ---- hàng bối cảnh ----
        val sT = hB + 12f; val sB = sT + 72f
        val scs = scenes()
        val saveW = 112f
        val n = minOf(scs.size, maxOf(1, ((LW - 2 * pad - saveW) / 158f).toInt()))
        val cw = (LW - 2 * pad - saveW - n * 8f) / maxOf(1, n)
        scs.take(n).forEachIndexed { i, sc ->
            val l = pad + i * (cw + 8f); val r = l + cw
            if (sc.sel) pink(cv, l, sT, r, sB, 20f) else glass(cv, l, sT, r, sB, 20f)
            val tw = minOf(width(sc.name, 21f, true), cw - 56f)
            val sx = (l + r) / 2 - (tw + 30f) / 2
            fill(0xFF000000.toInt() or sc.col); cv.drawCircle(sx + 10f, (sT + sB) / 2, 10f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = WHITE; cv.drawCircle(sx + 10f, (sT + sB) / 2, 10f, p); p.style = Paint.Style.FILL
            tx(cv, sc.name, sx + 30f, (sT + sB) / 2, 21f, WHITE, true, 0, cw - 56f)
            hit(l, sT, r, sB, sc.f)
        }
        ring(cv, LW - pad - saveW, sT, LW - pad, sB, 20f, 0x55FFFFFF)
        tx(cv, "+ Lưu", LW - pad - saveW / 2, (sT + sB) / 2, 20f, INK2, true, 1)
        hit(LW - pad - saveW, sT, LW - pad, sB) { saveScene() }

        // ---- hai thẻ chính ----
        val mT = sB + 12f; val mB = LH - pad
        val tall = LH > LW * 1.1f                          // ô dọc hẹp của Android Auto: xếp hai thẻ chồng lên nhau
        val lw = if (tall) LW - 2 * pad else (LW - 2 * pad - 12f) * 0.4f
        val lL = pad; val lR = lL + lw
        val lB = if (tall) minOf(mT + 450f, mT + (mB - mT) * 0.58f) else mB
        val rL = if (tall) pad else lR + 12f; val rR = LW - pad
        val rT = if (tall) lB + 12f else mT
        glass(cv, lL, mT, lR, lB, 26f); glass(cv, rL, rT, rR, mB, 26f)
        val ip = 14f
        // thẻ trái: khu vực
        var y = mT + ip
        rr(cv, lL + ip, y, lR - ip, y + 68f, 20f, 0x4D000000)
        val zn = listOf("Cả hai", "Khu 1", "Khu 2")
        val zw = (lw - 2 * ip - 8f) / 3f
        for (i in 0..2) {
            val l = lL + ip + 4f + i * zw; val r = l + zw
            if (i == z) rr(cv, l, y + 4f, r, y + 64f, 16f, WHITE)
            tx(cv, zn[i], (l + r) / 2, y + 27f, 20f, if (i == z) 0xFF0B0A1A.toInt() else INK2, i == z, 1, zw - 10f)
            rr(cv, (l + r) / 2 - 13f, y + 46f, (l + r) / 2 + 13f, y + 52f, 3f, 0xFF000000.toInt() or colOf(i))
            hit(l, y, r, y + 68f) { setZone(i) }
        }
        y += 68f + 6f
        val b = bri9()
        tx(cv, L.tr("Độ sáng") + " · " + L.tr(zn[z]), lL + ip, y + 17f, 19f, INK2)
        tx(cv, "$b / 9", lR - ip, y + 17f, 20f, WHITE, true, 2)
        y += 36f
        val bh = minOf(72f, maxOf(56f, (lB - y) * 0.2f))
        val sbw = if (lw < 400f) 56f else 72f
        chipBtn(cv, lL + ip, y, lL + ip + sbw, y + bh, "−") { setBri(b - 1) }
        chipBtn(cv, lR - ip - sbw, y, lR - ip, y + bh, "+") { setBri(b + 1) }
        val bl = lL + ip + sbw + 10f; val br = lR - ip - sbw - 10f
        val sw = (br - bl - 8 * 6f) / 9f
        for (i in 1..9) {
            val l = bl + (i - 1) * (sw + 6f)
            val lit = i <= b && on
            rr(cv, l, y, l + sw, y + bh, 8f, if (lit) 0xFF000000.toInt() or lamp else 0x1FFFFFFF)
            hit(l - 3f, y, l + sw + 3f, y + bh) { setBri(i) }
        }
        y += bh + 8f
        val ci = PAL.indexOf(lamp)
        tx(cv, L.tr("Màu") + " · " + L.tr(zn[z]), lL + ip, y + 17f, 19f, INK2)
        tx(cv, if (ci >= 0) L.tr("Màu") + " ${ci + 1}" else L.tr("Màu tự chọn"), lR - ip, y + 17f, 20f, WHITE, true, 2)
        y += 36f
        val cols = 5; val rowsN = 3
        val cellW = (lw - 2 * ip) / cols; val cellH = (lB - ip - y) / rowsN
        val rad = minOf(cellW, cellH) * 0.36f
        PAL.forEachIndexed { i, col ->
            val cx = lL + ip + cellW * (i % cols) + cellW / 2; val cy = y + cellH * (i / cols) + cellH / 2
            orb(cv, cx, cy, rad, col, col == lamp)
            hit(cx - cellW / 2, cy - cellH / 2, cx + cellW / 2, cy + cellH / 2) { S.setColor(col); say("Đã đổi màu") }
        }

        // thẻ phải: chế độ
        val secs = sections()
        if (sec >= secs.size) { sec = 0; scroll = 0f }
        y = rT + ip
        tx(cv, "Chế độ", rL + ip, y + 17f, 19f, INK2)
        tx(cv, modeLabel(), rR - ip, y + 17f, 20f, WHITE, true, 2, rR - rL - 2 * ip - 90f)
        y += 36f
        // thẻ nhóm: chia đều nếu không đủ chỗ
        val avail = rR - rL - 2 * ip
        val want = secs.map { width(it.name, 20f, true) + 30f }
        val total = want.sum() + (secs.size - 1) * 8f
        val k = if (total > avail) (avail - (secs.size - 1) * 8f) / want.sum() else 1f
        x = rL + ip
        secs.forEachIndexed { i, sc ->
            val w = want[i] * k
            rr(cv, x, y, x + w, y + 60f, 30f, if (i == sec) WHITE else 0x14FFFFFF)
            tx(cv, sc.name, x + w / 2, y + 30f, 20f * minOf(1f, k + 0.08f), if (i == sec) 0xFF0B0A1A.toInt() else WHITE, true, 1, w - 12f)
            hit(x, y, x + w, y + 60f) { sec = i; scroll = 0f; subScroll = 0f }
            x += w + 8f
        }
        y += 60f + 8f
        // hàng chỉnh nhanh (vuốt ngang nếu dài)
        val sb = subRow()
        if (sb.isNotEmpty()) {
            rr(cv, rL + ip, y, rR - ip, y + 64f, 18f, 0x4D000000)
            cv.save(); cv.clipRect(rL + ip + 4f, y, rR - ip - 4f, y + 64f)
            var sx = rL + ip + 10f - subScroll
            val cl = rL + ip; val cr = rR - ip
            for (it in sb) when (it.kind) {
                0 -> { tx(cv, it.t, sx + 4f, y + 32f, 17f, INK2); sx += width(it.t, 17f) + 16f }
                2 -> { tx(cv, it.t, sx + 40f, y + 32f, 20f, WHITE, true, 1); sx += 86f }
                else -> {
                    val w = if (it.kind == 3) 56f else width(it.t, 18f, it.sel) + 32f
                    if (it.sel) rr(cv, sx, y + 6f, sx + w, y + 58f, 14f, PINK) else rr(cv, sx, y + 6f, sx + w, y + 58f, 14f, 0x14FFFFFF)
                    tx(cv, it.t, sx + w / 2, y + 32f, if (it.kind == 3) 28f else 18f, WHITE, it.sel || it.kind == 3, 1)
                    val f = it.f
                    if (f != null && sx + w > cl && sx < cr) hit(maxOf(sx, cl), y, minOf(sx + w, cr), y + 64f, f)
                    sx += w + 8f
                }
            }
            cv.restore()
            maxSub = maxOf(0f, sx + subScroll - (rR - ip - 10f))
            if (subScroll > maxSub) subScroll = maxSub
            y += 64f + 8f
        } else { maxSub = 0f; subScroll = 0f }
        // danh sách chế độ
        val listTop = y; val listBot = mB - 6f
        cv.save(); cv.clipRect(rL, listTop, rR, listBot)
        var yy = listTop - scroll
        val cur = secs[sec]
        val labW = if (cur.rows.any { it.first.isNotEmpty() }) 112f else 0f
        val chipsL = rL + ip + labW
        val aw = rR - ip - chipsL
        val grid = labW == 0f
        val per = maxOf(2, (aw / (if (grid) 215f else 158f)).toInt())
        val cw2 = (aw - (per - 1) * 8f) / per
        val ch = if (grid) 72f else 66f
        for ((lab, items) in cur.rows) {
            if (lab.isNotEmpty()) tx(cv, lab, rL + ip, yy + ch / 2, 19f, INK2, true, 0, labW - 8f)
            items.chunked(per).forEach { row ->
                row.forEachIndexed { j, it ->
                    val l = chipsL + j * (cw2 + 8f); val r = l + cw2
                    if (yy + ch > listTop && yy < listBot) {
                        if (it.sel) pink(cv, l, yy, r, yy + ch, 16f) else { rr(cv, l, yy, r, yy + ch, 16f, 0x12FFFFFF); ring(cv, l, yy, r, yy + ch, 16f, 0x1AFFFFFF) }
                        if (grid) {
                            fill(if (it.dot != 0) it.dot else PINK); cv.drawCircle(l + 20f, yy + ch / 2, 6f, p)
                            val nw = if (it.note.isEmpty()) 0f else width(it.note, 15f) + 10f
                            tx(cv, it.name, l + 36f, yy + ch / 2, 20f, WHITE, it.sel, 0, cw2 - 48f - nw)
                            if (it.note.isNotEmpty()) tx(cv, it.note, r - 12f, yy + ch / 2, 15f, if (it.sel) WHITE else INK2, false, 2)
                        } else tx(cv, it.name, (l + r) / 2, yy + ch / 2, 19f, WHITE, it.sel, 1, cw2 - 14f)
                        hit(l, maxOf(yy, listTop), r, minOf(yy + ch, listBot), it.f)
                    }
                }
                yy += ch + 8f
            }
            yy += 4f
        }
        cv.restore()
        maxScroll = maxOf(0f, yy + scroll - listBot)
        if (scroll > maxScroll) scroll = maxScroll
        if (maxScroll > 0f) {                              // thanh báo còn nội dung phía dưới
            val th = listBot - listTop; val bar = maxOf(40f, th * th / (th + maxScroll))
            val by = listTop + (th - bar) * (scroll / maxScroll)
            rr(cv, rR - 7f, by, rR - 3f, by + bar, 2f, 0x66FFFFFF)
        }
    }
    private fun chipBtn(cv: Canvas, l: Float, t: Float, r: Float, b: Float, label: String, f: () -> Unit) {
        rr(cv, l, t, r, b, 16f, 0xFF2A2740.toInt()); ring(cv, l, t, r, b, 16f, 0x33FFFFFF)
        tx(cv, label, (l + r) / 2, (t + b) / 2, 34f, WHITE, true, 1); hit(l, t, r, b, f)
    }

    // ---------- màn hình chờ ----------
    private fun paintIdle(cv: Canvas) {
        val cal = Calendar.getInstance()
        val hh = cal.get(Calendar.HOUR_OF_DAY); val mm = cal.get(Calendar.MINUTE); val ss = cal.get(Calendar.SECOND)
        val time = "$hh:" + mm.toString().padStart(2, '0')
        val days = listOf("Chủ nhật", "Thứ hai", "Thứ ba", "Thứ tư", "Thứ năm", "Thứ sáu", "Thứ bảy")
        val date = L.tr(days[cal.get(Calendar.DAY_OF_WEEK) - 1]) + ", " + cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0') + "/" + (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val min = layout == MINIMAL
        val lamp = colOf(zone()); val spd = S.carSpeed(); val lim = S.speedLimit.intValue
        // nền
        val E = 3000f                                      // nền phủ rộng ra ngoài vùng ổn định
        fill(0xFF000000.toInt()); cv.drawRect(-E, -E, LW + E, LH + E, p)
        if (!min) when (bg) {
            0 -> { glow(cv, LW * 0.2f, LH * 1.0f, LH * 1.0f, colOf(if (zone() == 0) 0 else 1), 120); glow(cv, LW * 0.85f, 0f, LH * 0.9f, colOf(if (zone() == 0) 0 else 2), 90) }
            2 -> {
                p.style = Paint.Style.FILL; p.color = WHITE; p.shader = LinearGradient(0f, 0f, 0f, LH, 0xFF050818.toInt(), 0xFF101A3A.toInt(), Shader.TileMode.CLAMP); cv.drawRect(-E, -E, LW + E, LH + E, p); p.shader = null
                var s = 7L
                for (i in 0 until 80) { s = (s * 9301 + 49297) % 233280; val ax = s / 233280f; s = (s * 9301 + 49297) % 233280; val ay = s / 233280f
                    fill(((80 + (i * 37) % 170) shl 24) or 0xFFFFFF); cv.drawCircle(ax * LW, ay * LH, 1.2f + (i % 3) * 0.7f, p) }
            }
            3 -> { p.style = Paint.Style.FILL; p.color = WHITE; p.shader = LinearGradient(0f, 0f, 0f, LH, intArrayOf(0xFF150C2E.toInt(), 0xFF6A2456.toInt(), 0xFFE8672E.toInt()), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP); cv.drawRect(-E, -E, LW + E, LH + E, p); p.shader = null }
            4 -> {
                fill(0xFF0A0618.toInt()); cv.drawRect(-E, -E, LW + E, LH + E, p)
                p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.color = 0x33FF2AA0
                var gx = 0f; while (gx < LW) { cv.drawLine(gx, 0f, gx, LH, p); gx += 64f }
                var gy = 0f; while (gy < LH) { cv.drawLine(0f, gy, LW, gy, p); gy += 64f }
                p.style = Paint.Style.FILL; glow(cv, LW / 2, LH, LH * 0.8f, 0xFF2AA0, 90)
            }
            5 -> { fill(0xFF03060F.toInt()); cv.drawRect(-E, -E, LW + E, LH + E, p); glow(cv, LW * 0.25f, LH * 0.2f, LH * 0.9f, 0x25E68A, 110); glow(cv, LW * 0.7f, LH * 0.35f, LH * 0.8f, 0x2AD4FF, 90); glow(cv, LW * 0.5f, LH * 0.9f, LH * 0.7f, 0x8E5CFF, 80) }
        }
        val pad = 22f
        // dòng trên: biển tốc độ, ngày, các nút
        var x = pad + indent
        if (lim > 0 && !min) {
            fill(WHITE); cv.drawCircle(x + 38f, pad + 38f, 38f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.color = 0xFFE4002B.toInt(); cv.drawCircle(x + 38f, pad + 38f, 33f, p); p.style = Paint.Style.FILL
            tx(cv, "$lim", x + 38f, pad + 38f, 30f, 0xFF000000.toInt(), true, 1); x += 92f
        }
        val dim = if (min) 0x66FFFFFF else WHITE
        val tall = LH > LW * 1.1f; val short = LW < 1000f
        var rx = LW - pad
        val tops = listOf<Pair<String, () -> Unit>>(
            L.tr(if (short) "Điều khiển" else "Về trang điều khiển") to { idle = false },
            ((if (short) "" else L.tr("Bố cục") + ": ") + L.tr(LAYOUTS[layout])) to { S.idleStyle.intValue = STYLE_OF[(layout + 1) % LAYOUTS.size]; S.saveSettings() },
            ((if (short) "" else L.tr("Nền") + ": ") + L.tr(BGS[bg])) to { S.idleBg.intValue = (bg + 1) % BGS.size; S.saveSettings() })
        val ts = if (tall) 16f else 18f
        for ((t, f) in tops) {
            val w = width(t, ts, true) + 32f
            if (rx - w < x) continue
            rr(cv, rx - w, pad, rx, pad + 60f, 30f, 0x33000000); ring(cv, rx - w, pad, rx, pad + 60f, 30f, if (min) 0x33FFFFFF else 0x66FFFFFF)
            tx(cv, t, rx - w / 2, pad + 30f, ts, dim, true, 1); hit(rx - w, pad - 6f, rx, pad + 66f, f)
            rx -= w + 8f
        }
        val dateBelow = x + width(date, 24f) + 12f > rx      // không đủ chỗ cạnh các nút thì ngày xuống dòng dưới
        if (!min) { if (dateBelow) tx(cv, date, LW / 2, pad + 92f, 22f, 0xCCFFFFFF.toInt(), false, 1) else tx(cv, date, x, pad + 30f, 24f, 0xCCFFFFFF.toInt()) }
        // giữa màn
        val cT = if (dateBelow) 140f else 110f; val cB = LH - 120f; val cy = (cT + cB) / 2; val cx = LW / 2
        val big = if (tall) minOf(210f, LW * 0.3f) else minOf(210f, (cB - cT) * 0.5f, LW * 0.2f)
        val ax = if (tall) cx else LW * 0.3f; val ay = if (tall) cy - (cB - cT) * 0.22f else cy      // vị trí khối trái (màn dọc: khối trên)
        val bx2 = if (tall) cx else LW * 0.75f; val by2 = if (tall) cy + (cB - cT) * 0.24f else cy    // khối phải (màn dọc: khối dưới)
        val side = !tall && LW >= 1000f                    // đủ rộng để thêm tốc độ + giờ bên phải ở bố cục Dẫn đường, Nhạc
        fun speed(x0: Float, y0: Float, size: Float) {
            tx(cv, "$spd", x0, y0 - size * 0.12f, size, if (over()) 0xFFFF4D5E.toInt() else WHITE, true, 1)
            tx(cv, "km/h", x0, y0 + size * 0.52f, size * 0.2f, INK2, false, 1)
        }
        when (layout) {
            0 -> { tx(cv, time, ax, ay, big, WHITE, true, 1); speed(bx2, by2, big * 0.8f) }
            1 -> tx(cv, time, cx, cy, big * 1.25f, WHITE, true, 1)
            2 -> speed(cx, cy, big * 1.35f)
            3 -> {
                val r = minOf(200f, (cB - cT) * (if (tall) 0.24f else 0.48f), LW * 0.2f * (if (tall) 2f else 1f)); val dx = ax
                p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = 0x66FFFFFF; cv.drawCircle(dx, ay, r, p)
                p.color = WHITE; p.strokeCap = Paint.Cap.ROUND
                for (i in 0 until 12) { val an = Math.toRadians(i * 30.0); val s1 = Math.sin(an).toFloat(); val c1 = Math.cos(an).toFloat()
                    p.strokeWidth = if (i % 3 == 0) 5f else 2.5f; cv.drawLine(dx + s1 * r * 0.86f, ay - c1 * r * 0.86f, dx + s1 * r * 0.95f, ay - c1 * r * 0.95f, p) }
                fun hand(deg: Float, len: Float, w: Float, col: Int) { val an = Math.toRadians(deg.toDouble()); p.strokeWidth = w; p.color = col
                    cv.drawLine(dx, ay, dx + Math.sin(an).toFloat() * r * len, ay - Math.cos(an).toFloat() * r * len, p) }
                hand((hh % 12) * 30f + mm / 2f, 0.5f, 9f, WHITE); hand(mm * 6f, 0.76f, 6f, WHITE); hand(ss * 6f, 0.84f, 2.5f, PINK)
                p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT; fill(PINK); cv.drawCircle(dx, ay, 8f, p)
                speed(bx2, by2, big * 0.8f)
            }
            4 -> {
                val s = hh.toString().padStart(2, '0') + mm.toString().padStart(2, '0')
                val w = minOf(170f, (LW - 200f) / 4.6f); val hgt = minOf(240f, cB - cT - 20f); var fx = cx - (4 * w + 3 * 14f + 40f) / 2
                for (i in 0..3) {
                    if (i == 2) { tx(cv, ":", fx + 12f, cy - 8f, hgt * 0.55f, WHITE, true, 1); fx += 40f }
                    rr(cv, fx, cy - hgt / 2, fx + w, cy + hgt / 2, 22f, 0xFF17152B.toInt()); ring(cv, fx, cy - hgt / 2, fx + w, cy + hgt / 2, 22f, 0x33FFFFFF)
                    tx(cv, s[i].toString(), fx + w / 2, cy, hgt * 0.68f, WHITE, true, 1)
                    fill(0xFF05040C.toInt()); cv.drawRect(fx, cy - 2f, fx + w, cy + 2f, p)
                    fx += w + 14f
                }
            }
            5 -> {
                if (S.navOn.value) {
                    val s = minOf(150f, (cB - cT) * 0.4f, LW * 0.16f); val nx = pad + 20f + s * 0.75f
                    rr(cv, nx - s * 0.75f, cy - s * 0.75f, nx + s * 0.75f, cy + s * 0.75f, 34f, 0xFF1AA05A.toInt())
                    arrow(cv, nx, cy, s, S.navDir.value)
                    val d = S.navDist.intValue
                    val tl = nx + s * 0.75f + 30f; val tw = (if (side) LW * 0.66f else LW - pad) - tl
                    tx(cv, if (d < 0) "" else if (d >= 1000) String.format("%.1f km", d / 1000f) else "$d m", tl, cy - 62f, 84f, WHITE, true, 0, tw)
                    tx(cv, dirName(S.navDir.value), tl, cy + 20f, 40f, WHITE, true, 0, tw)
                    tx(cv, S.navStreet.value, tl, cy + 72f, 26f, INK2, false, 0, tw)
                    if (side) { speed(LW * 0.83f, cy - 30f, big * 0.6f); tx(cv, time, LW * 0.83f, cy + big * 0.55f, 54f, WHITE, true, 1) }
                } else {
                    tx(cv, time, ax, ay - 40f, big * 0.7f, WHITE, true, 1)
                    tx(cv, "Chưa có chỉ đường.", ax, ay + big * 0.38f, 22f, INK2, false, 1, (if (tall) LW else LW * 0.56f) - 2 * pad)
                    speed(bx2, by2, big * 0.8f)
                }
            }
            6 -> {
                val song = S.song.value
                val tl = pad + 40f; val tw = (if (side) LW * 0.6f else LW - pad) - tl
                val parts = song.split(" · ")
                tx(cv, if (song.isEmpty()) "Chưa phát nhạc" else parts[0], tl, cy - 90f, 52f, WHITE, true, 0, tw)
                tx(cv, parts.getOrNull(1) ?: "", tl, cy - 34f, 26f, INK2, false, 0, tw)
                var bx = tl; val by = cy + 20f
                fun btn(code: Int, kind: Int, w: Float) {
                    if (kind == 1) pink(cv, bx, by, bx + w, by + 84f, 42f) else { rr(cv, bx, by, bx + w, by + 84f, 42f, 0x1FFFFFFF); ring(cv, bx, by, bx + w, by + 84f, 42f, 0x40FFFFFF) }
                    media(cv, bx + w / 2, by + 42f, kind); val c = code; hit(bx, by, bx + w, by + 84f) { mediaKey(c) }; bx += w + 12f
                }
                btn(KeyEvent.KEYCODE_MEDIA_PREVIOUS, 0, 84f); btn(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 1, 100f); btn(KeyEvent.KEYCODE_MEDIA_NEXT, 2, 84f)
                val bw = width("Bật Nhịp nhạc", 20f, true) + 44f
                if (bx + 6f + bw > LW - pad) { bx = tl; pill(cv, bx, by + 96f, bx + bw, by + 160f, if (txt()) "Bật Theo nhạc" else "Bật Nhịp nhạc") { beat() } }
                else pill(cv, bx + 6f, by + 10f, bx + 6f + bw, by + 74f, if (txt()) "Bật Theo nhạc" else "Bật Nhịp nhạc") { beat() }
                if (side) { speed(LW * 0.82f, cy - 40f, big * 0.6f); tx(cv, time, LW * 0.82f, cy + big * 0.5f, 54f, WHITE, true, 1) }
            }
            else -> { tx(cv, time, cx, cy - 20f, big * 1.1f, 0xD9FFFFFF.toInt(), true, 1); tx(cv, date, cx, cy + big * 0.62f, 26f, 0x99FFFFFF.toInt(), false, 1) }
        }
        // dòng dưới: bối cảnh nhanh + Trợ lý AI
        val bT = LH - pad - 72f; val bB = LH - pad
        if (min) tx(cv, "Chạm để về trang điều khiển", cx, bT + 36f, 20f, 0x66FFFFFF, false, 1)
        else {
            tx(cv, "SK AMBIENT LIGHT", cx, bT - 22f, 15f, 0x80FFFFFF.toInt(), true, 1)
            val aiW = if (tall) 84f else 210f
            var sx = pad
            for (sc in scenes()) {
                val w = width(sc.name, 19f, true) + 62f
                if (sx + w > LW - pad - aiW - 12f) break
                rr(cv, sx, bT + 6f, sx + w, bB - 6f, 30f, if (sc.sel) 0x55E5007E else 0x33000000); ring(cv, sx, bT + 6f, sx + w, bB - 6f, 30f, if (sc.sel) PINK else 0x55FFFFFF)
                fill(0xFF000000.toInt() or sc.col); cv.drawCircle(sx + 26f, (bT + bB) / 2, 9f, p)
                tx(cv, sc.name, sx + 44f, (bT + bB) / 2, 19f, WHITE, true)
                hit(sx, bT, sx + w, bB, sc.f); sx += w + 8f
            }
            aiButton(cv, LW - pad - aiW, bT, LW - pad, bB)
        }
        if (over() && (System.currentTimeMillis() / 500) % 2 == 0L) ring(cv, 0f, 0f, LW, LH, 0f, 0xFFFF1F3D.toInt(), 14f)   // quá tốc độ: viền nháy đỏ
    }
    private fun dirName(d: String) = when (d) { "L" -> "Rẽ trái"; "R" -> "Rẽ phải"; "S" -> "Đi thẳng"; "U" -> "Quay đầu"; "O" -> "Vào vòng xuyến"; "A" -> "Đến nơi"; else -> "Theo chỉ dẫn" }
    private fun arrow(cv: Canvas, cx: Float, cy: Float, s: Float, d: String) {
        p.shader = null; p.color = WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.13f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        path.reset()
        val k = if (d == "L" || d == "U") -1f else 1f
        when (d) {
            "L", "R" -> { path.moveTo(cx - k * s * 0.3f, cy + s * 0.5f); path.lineTo(cx - k * s * 0.3f, cy - s * 0.05f); path.quadTo(cx - k * s * 0.3f, cy - s * 0.25f, cx - k * s * 0.1f, cy - s * 0.25f); path.lineTo(cx + k * s * 0.4f, cy - s * 0.25f)
                path.moveTo(cx + k * s * 0.18f, cy - s * 0.47f); path.lineTo(cx + k * s * 0.4f, cy - s * 0.25f); path.lineTo(cx + k * s * 0.18f, cy - s * 0.03f) }
            "U" -> { path.moveTo(cx + s * 0.28f, cy + s * 0.5f); path.lineTo(cx + s * 0.28f, cy - s * 0.15f); path.quadTo(cx + s * 0.28f, cy - s * 0.45f, cx, cy - s * 0.45f); path.quadTo(cx - s * 0.28f, cy - s * 0.45f, cx - s * 0.28f, cy - s * 0.15f); path.lineTo(cx - s * 0.28f, cy + s * 0.3f)
                path.moveTo(cx - s * 0.48f, cy + s * 0.1f); path.lineTo(cx - s * 0.28f, cy + s * 0.3f); path.lineTo(cx - s * 0.08f, cy + s * 0.1f) }
            "O" -> { cv.drawCircle(cx, cy, s * 0.3f, p); path.moveTo(cx, cy - s * 0.3f); path.lineTo(cx, cy - s * 0.55f) }
            "A" -> { path.moveTo(cx - s * 0.3f, cy); path.lineTo(cx - s * 0.08f, cy + s * 0.24f); path.lineTo(cx + s * 0.34f, cy - s * 0.26f) }
            else -> { path.moveTo(cx, cy + s * 0.5f); path.lineTo(cx, cy - s * 0.45f); path.moveTo(cx - s * 0.24f, cy - s * 0.2f); path.lineTo(cx, cy - s * 0.45f); path.lineTo(cx + s * 0.24f, cy - s * 0.2f) }
        }
        cv.drawPath(path, p)
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT; p.strokeJoin = Paint.Join.MITER
    }
    /** Ký hiệu nút nhạc: 0 bài trước, 1 phát / tạm dừng, 2 bài sau. */
    private fun media(cv: Canvas, cx: Float, cy: Float, kind: Int) {
        fill(WHITE); path.reset()
        when (kind) {
            1 -> { path.moveTo(cx - 10f, cy - 16f); path.lineTo(cx + 12f, cy); path.lineTo(cx - 10f, cy + 16f); path.close()
                cv.drawPath(path, p); cv.drawRect(cx + 16f, cy - 14f, cx + 21f, cy + 14f, p); return }
            0 -> { cv.drawRect(cx - 16f, cy - 14f, cx - 11f, cy + 14f, p); path.moveTo(cx + 14f, cy - 14f); path.lineTo(cx - 8f, cy); path.lineTo(cx + 14f, cy + 14f); path.close() }
            else -> { cv.drawRect(cx + 11f, cy - 14f, cx + 16f, cy + 14f, p); path.moveTo(cx - 14f, cy - 14f); path.lineTo(cx + 8f, cy); path.lineTo(cx - 14f, cy + 14f); path.close() }
        }
        cv.drawPath(path, p)
    }

    // ---------- Trợ lý AI + thông báo ----------
    private fun paintVoice(cv: Canvas) {
        val st = S.voiceState.intValue
        if (st == 0) return
        fill(0xB3000000.toInt()); cv.drawRect(-3000f, -3000f, LW + 3000f, LH + 3000f, p)
        hit(-3000f, -3000f, LW + 3000f, LH + 3000f) {}                              // chặn chạm xuống lớp dưới
        val w = minOf(820f, LW - 80f); val l = (LW - w) / 2; val t = LH / 2 - 170f; val b = LH / 2 + 170f
        rr(cv, l, t, l + w, b, 30f, 0xFF17152B.toInt()); ring(cv, l, t, l + w, b, 30f, 0x55FFFFFF)
        tx(cv, "Trợ lý AI", l + 30f, t + 44f, 28f, WHITE, true)
        tx(cv, if (st == 1) "Đang nghe…" else "", l + w - 30f, t + 44f, 20f, 0xFFC4A8FF.toInt(), true, 2)
        val heard = S.voiceHeard.value; val msg = S.voiceMsg.value
        if (heard.isNotEmpty()) tx(cv, "“$heard”", l + 30f, t + 110f, 26f, WHITE, false, 0, w - 60f)
        if (msg.isNotEmpty()) tx(cv, msg, l + 30f, t + 160f, 22f, INK2, false, 0, w - 60f)
        if (heard.isEmpty() && msg.isEmpty() && st != 1) tx(cv, "Bấm Nói tiếp rồi nói câu lệnh, ví dụ: đổi sang màu đỏ.", l + 30f, t + 130f, 22f, INK2, false, 0, w - 60f)
        val bw = (w - 60f - 12f) / 2
        pink(cv, l + 30f, b - 104f, l + 30f + bw, b - 28f, 38f, 0xFF9B6BFF.toInt(), 0xFF5B34D6.toInt(), 0xFFC4A8FF.toInt())
        tx(cv, "Nói tiếp", l + 30f + bw / 2, b - 66f, 24f, WHITE, true, 1); hit(l + 30f, b - 104f, l + 30f + bw, b - 28f) { voice() }
        pill(cv, l + 42f + bw, b - 104f, l + w - 30f, b - 28f, "Đóng", size = 24f) { try { Voice.close() } catch (_: Exception) {}; S.voiceState.intValue = 0 }
    }

    private fun paintToast(cv: Canvas) {
        if (toast.isEmpty() || System.currentTimeMillis() - toastAt > 1600) return
        val w = minOf(width(toast, 22f) + 56f, LW - 60f)
        val b = LH - 34f
        rr(cv, LW / 2 - w / 2, b - 60f, LW / 2 + w / 2, b, 30f, 0xF02A2740.toInt()); ring(cv, LW / 2 - w / 2, b - 60f, LW / 2 + w / 2, b, 30f, 0x55FFFFFF)
        tx(cv, toast, LW / 2, b - 30f, 22f, WHITE, false, 1, w - 30f)
    }
}
