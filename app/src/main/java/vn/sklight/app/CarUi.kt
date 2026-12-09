package vn.sklight.app

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * SK Light trên Android Auto (1.4.165, chủ dự án chọn "Cách 2: app tự vẽ, hiện hết" 30/11/2026).
 * Khai là app dẫn đường để Android Auto cấp một bề mặt tự vẽ (giống bản đồ): vẽ 15 màu, độ sáng, đủ chế độ lên đó.
 * Điện thoại vẫn giữ kết nối Bluetooth với hộp (S / BleLed như app trên điện thoại); ở đây chỉ gọi lại đúng các hàm của app.
 * Chỉ cài ngoài được (UnknownAuto), CH Play không duyệt kiểu này.
 */
class SkCarService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(sessionInfo: SessionInfo): Session = SkCarSession()
}

class SkCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        S.init(carContext.applicationContext)
        try { S.autoConnect() } catch (_: Exception) {}
        // Bản CH Play (res/values car_templates = true ở flavor play): Google không duyệt app tự vẽ, dùng mẫu lưới / danh sách của Android Auto (loại IOT).
        if (carContext.resources.getBoolean(R.bool.car_templates)) return CarHome(carContext)
        val r = CarPanel(carContext)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) { r.release() }
        })
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(r)
        return CarMain(carContext, r)
    }
}

class CarMain(c: CarContext, private val r: CarPanel) : Screen(c) {
    override fun onGetTemplate(): Template {
        val top = ActionStrip.Builder()
            .addAction(Action.Builder().setTitle(L.tr("Hộp và nhóm")).setOnClickListener { screenManager.push(CarBoxes(carContext)) }.build())
            .build()
        // Phải có Action.PAN thì Android Auto mới gửi chạm / vuốt về app.
        val map = ActionStrip.Builder().addAction(Action.PAN).build()
        return NavigationTemplate.Builder().setActionStrip(top).setMapActionStrip(map).build()
    }
}

/** Chế độ của hộp đang nối, dùng chung cho cả hai kiểu màn hình Android Auto. */
object CarModes {
    class Item(val name: String, val sel: Boolean, val f: () -> Unit)
    class Sec(val name: String, val rows: List<Pair<String, List<Item>>>)
    fun txt() = S.txt.value && S.connected.value
    fun sections(say: (String) -> Unit = {}): List<Sec> =
        if (txt()) TX_SECTIONS.map { (t, rows) -> Sec(t.removePrefix("Chế độ ").replaceFirstChar { it.uppercase() }, rows.map { (lab, items) -> lab to items.map { (n, c) -> Item(n, Tx.mode.value == c) { Tx.setMode(c); say(n) } } }) }
        else Effects.groups.map { g -> Sec(g.name.lowercase().replaceFirstChar { it.uppercase() }, listOf("" to g.items.map { e -> Item(e.name, S.mode.intValue == e.id) { S.pickEffect(e); say(e.name) } })) }
    fun bri9(): Int = if (txt()) Tx.bri[Tx.zone.intValue].coerceIn(0, 9) else Math.round(S.bri[S.zone.intValue] * 9 / 100f).coerceIn(0, 9)
    fun setBri(n: Int) { val x = n.coerceIn(1, 9); if (txt()) Tx.bright(x) else S.setBright((x * 100 / 9).coerceIn(1, 100)) }
    fun curCol(): Int = (if (txt()) Tx.col[Tx.zone.intValue] else S.col[S.zone.intValue]) and 0xFFFFFF
}

// ===================== Bản CH Play: mẫu của Android Auto (Cách 1) =====================
private val PINK_I = 0xFFE5007E.toInt()

/** Ảnh tròn tự vẽ cho ô lưới: nền màu + ký hiệu (không cần tệp ảnh). */
private fun dot(c: CarContext, bg: Int, sym: String = "", ring: Boolean = false): androidx.car.app.model.CarIcon {
    val n = 128
    val b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
    val cv = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = RadialGradient(n * 0.35f, n * 0.3f, n * 0.75f, intArrayOf(0xFFFFFFFF.toInt(), bg or 0xFF000000.toInt(), 0xFF000000.toInt()), floatArrayOf(0f, 0.5f, 1.2f), Shader.TileMode.CLAMP)
    cv.drawCircle(n / 2f, n / 2f, n * (if (ring) 0.40f else 0.46f), p); p.shader = null
    if (ring) { p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.color = 0xFFFFFFFF.toInt(); cv.drawCircle(n / 2f, n / 2f, n * 0.46f, p); p.style = Paint.Style.FILL }
    if (sym.isNotEmpty()) { p.color = 0xFFFFFFFF.toInt(); p.textSize = n * 0.42f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER; cv.drawText(sym, n / 2f, n / 2f + n * 0.15f, p) }
    return androidx.car.app.model.CarIcon.Builder(androidx.core.graphics.drawable.IconCompat.createWithBitmap(b)).build()
}
private fun limit(c: CarContext, type: Int, def: Int) = try { c.getCarService(androidx.car.app.constraints.ConstraintManager::class.java).getContentLimit(type) } catch (_: Exception) { def }
private fun later(s: Screen) { Handler(Looper.getMainLooper()).postDelayed({ try { s.invalidate() } catch (_: Exception) {} }, 450) }
private fun toast(c: CarContext, t: String) { try { androidx.car.app.CarToast.makeText(c, L.tr(t), androidx.car.app.CarToast.LENGTH_SHORT).show() } catch (_: Exception) {} }

class CarHome(c: CarContext) : Screen(c) {
    override fun onGetTemplate(): Template {
        val g = Group.groups.getOrNull(Group.active.intValue)
        val who = g?.name ?: Group.byMac(S.savedMac)?.let { Group.short(it) } ?: S.devName.value.ifBlank { "SK Light" }
        val strip = ActionStrip.Builder().addAction(Action.Builder().setTitle(L.tr("Hộp và nhóm")).setOnClickListener { screenManager.push(CarBoxes(carContext)) }.build()).build()
        if (!S.connected.value || (!Act.ok.value && !S.dev.value)) {
            val msg = if (!S.connected.value) "Điện thoại đang nối lại hộp đèn. Bấm \"Hộp và nhóm\" ở trên để chọn hộp khác." else "Hộp này chưa kích hoạt. Mở SK Light trên điện thoại để nhập mã kích hoạt."
            Handler(Looper.getMainLooper()).postDelayed({ try { invalidate() } catch (_: Exception) {} }, 3000)
            return androidx.car.app.model.MessageTemplate.Builder(L.tr(msg)).setTitle(who).setHeaderAction(Action.APP_ICON)
                .addAction(Action.Builder().setTitle(L.tr("Hộp và nhóm")).setOnClickListener { screenManager.push(CarBoxes(carContext)) }.build())
                .addAction(Action.Builder().setTitle(L.tr("Dùng thử (Demo)")).setOnClickListener { Demo.start(carContext.applicationContext); invalidate() }.build()).build()
        }
        val b = CarModes.bri9()
        val items = androidx.car.app.model.ItemList.Builder()
        fun add(t: String, sub: String, icon: androidx.car.app.model.CarIcon, f: () -> Unit) =
            items.addItem(androidx.car.app.model.GridItem.Builder().setTitle(L.tr(t)).setText(L.tr(sub)).setImage(icon, androidx.car.app.model.GridItem.IMAGE_TYPE_LARGE).setOnClickListener(f).build())
        add(if (S.on.value) "Đang bật" else "Đang tắt", if (S.on.value) "Chạm để tắt" else "Chạm để bật", dot(carContext, if (S.on.value) PINK_I else 0x3A3D45, "⏻")) {
            S.setPower(!S.on.value); toast(carContext, if (S.on.value) "Đã bật đèn" else "Đã tắt đèn"); later(this)
        }
        add("Sáng hơn", "$b / 9", dot(carContext, 0xFFB300, "+")) { CarModes.setBri(b + 1); toast(carContext, "Độ sáng ${minOf(9, b + 1)} / 9"); later(this) }
        add("Tối hơn", "$b / 9", dot(carContext, 0x5B6070, "−")) { CarModes.setBri(b - 1); toast(carContext, "Độ sáng ${maxOf(1, b - 1)} / 9"); later(this) }
        add("Màu", "15 màu", dot(carContext, CarModes.curCol())) { screenManager.push(CarColors(carContext)) }
        add("Chế độ", CarModes.sections().flatMap { it.rows.flatMap { r -> r.second } }.firstOrNull { it.sel }?.name ?: L.tr("Chọn chế độ"), dot(carContext, 0x6A3DE8, "≋")) { screenManager.push(CarSecs(carContext)) }
        return androidx.car.app.model.GridTemplate.Builder().setTitle(who + if (g != null) " · ${Group.count}/${g.macs.size}" else "")
            .setHeaderAction(Action.APP_ICON).setActionStrip(strip).setSingleList(items.build()).build()
    }
}

/** 15 màu, chia trang theo giới hạn ô của xe (khi xe chạy thường chỉ còn khoảng 6 ô). */
class CarColors(c: CarContext, private val page: Int = 0) : Screen(c) {
    override fun onGetTemplate(): Template {
        val max = limit(carContext, androidx.car.app.constraints.ConstraintManager.CONTENT_LIMIT_TYPE_GRID, 6).coerceAtLeast(2)
        val per = if (PAL.size - page * (max - 1) <= max) max else max - 1
        val start = page * (max - 1)
        val list = androidx.car.app.model.ItemList.Builder()
        val cur = CarModes.curCol()
        PAL.drop(start).take(per).forEachIndexed { i, col ->
            list.addItem(androidx.car.app.model.GridItem.Builder().setTitle(L.tr("Màu") + " ${start + i + 1}").setImage(dot(carContext, col, ring = col == cur), androidx.car.app.model.GridItem.IMAGE_TYPE_LARGE)
                .setOnClickListener { S.setColor(col); toast(carContext, "Đã đổi màu"); later(this) }.build())
        }
        if (start + per < PAL.size) list.addItem(androidx.car.app.model.GridItem.Builder().setTitle(L.tr("Xem thêm")).setImage(dot(carContext, 0x3A3D45, "›"), androidx.car.app.model.GridItem.IMAGE_TYPE_LARGE)
            .setOnClickListener { screenManager.push(CarColors(carContext, page + 1)) }.build())
        return androidx.car.app.model.GridTemplate.Builder().setTitle(L.tr("Màu")).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/** Nhóm chế độ của hộp đang nối. */
class CarSecs(c: CarContext) : Screen(c) {
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        val secs = CarModes.sections()
        val max = limit(carContext, androidx.car.app.constraints.ConstraintManager.CONTENT_LIMIT_TYPE_LIST, 6)
        secs.take(max).forEachIndexed { i, sc ->
            val n = sc.rows.sumOf { it.second.size }
            val on = sc.rows.flatMap { it.second }.firstOrNull { it.sel }?.name
            list.addItem(Row.Builder().setTitle(L.tr(sc.name)).addText("$n " + L.tr("chế độ") + if (on != null) " · $on" else "").setBrowsable(true)
                .setOnClickListener { screenManager.push(CarModeList(carContext, i)) }.build())
        }
        return ListTemplate.Builder().setTitle(L.tr("Chế độ")).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/** Các chế độ trong một nhóm, chia trang theo giới hạn dòng của xe. */
class CarModeList(c: CarContext, private val sec: Int, private val page: Int = 0) : Screen(c) {
    override fun onGetTemplate(): Template {
        val sc = CarModes.sections { toast(carContext, it) }.getOrNull(sec)
        val all = sc?.rows?.flatMap { (lab, items) -> items.map { (if (lab.isNotEmpty() && sc.rows.size > 1) "$lab · " else "") to it } } ?: emptyList()
        val max = limit(carContext, androidx.car.app.constraints.ConstraintManager.CONTENT_LIMIT_TYPE_LIST, 6).coerceAtLeast(2)
        val per = if (all.size - page * (max - 1) <= max) max else max - 1
        val start = page * (max - 1)
        val list = ItemList.Builder()
        all.drop(start).take(per).forEach { (pre, it) ->
            list.addItem(Row.Builder().setTitle(L.tr(pre) + L.tr(it.name)).apply { if (it.sel) addText(L.tr("Đang dùng")) }.setOnClickListener { it.f(); later(this) }.build())
        }
        if (start + per < all.size) list.addItem(Row.Builder().setTitle(L.tr("Xem thêm")).setBrowsable(true).setOnClickListener { screenManager.push(CarModeList(carContext, sec, page + 1)) }.build())
        list.setNoItemsMessage(L.tr("Chưa có chế độ"))
        return ListTemplate.Builder().setTitle(L.tr(sc?.name ?: "Chế độ")).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/** Danh sách nhóm và hộp đã kích hoạt trên máy (giống hàng ô chọn nhanh ở trang Đèn). */
class CarBoxes(c: CarContext) : Screen(c) {
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        val grouped = Group.groups.flatMap { it.macs }.map { it.uppercase() }.toSet()
        var n = 0
        Group.groups.forEachIndexed { i, g ->
            if (n >= 6 || Group.mixed(g)) return@forEachIndexed
            val act = Group.active.intValue == i
            list.addItem(Row.Builder().setTitle(g.name).addText(L.tr("Nhóm") + " · ${g.macs.size} " + L.tr("hộp") + if (act) " · " + L.tr("Đang dùng") else "")
                .setOnClickListener { if (!act) Group.useGroup(i); screenManager.pop() }.build()); n++
        }
        for (b in Group.boxes) {
            if (n >= 6) break
            if (grouped.contains(b.mac.uppercase()) || !Act.boxOk(b.mac)) continue
            val act = Group.active.intValue < 0 && b.mac.equals(S.savedMac, true)
            list.addItem(Row.Builder().setTitle(Group.title(b)).addText(b.type + if (act) " · " + L.tr("Đang dùng") else "")
                .setOnClickListener { if (!act || !S.connected.value) Group.useBox(b.mac); screenManager.pop() }.build()); n++
        }
        list.setNoItemsMessage(L.tr("Chưa có hộp nào. Nối hộp trên điện thoại trước."))
        return ListTemplate.Builder().setTitle(L.tr("Hộp và nhóm")).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/** Vẽ bảng điều khiển lên bề mặt xe và nhận chạm. */
class CarPanel(private val cc: CarContext) : SurfaceCallback {
    private val h = Handler(Looper.getMainLooper())
    private var surf: SurfaceContainer? = null
    private var area = Rect()
    private var k = 1f                                   // dp → px
    private var sec = 0                                  // nhóm chế độ đang xem
    private var scroll = 0f                              // cuộn cột chế độ
    private var maxScroll = 0f
    private var toast = ""; private var toastAt = 0L
    private var lastSig = ""
    private class Hit(val r: RectF, val f: () -> Unit)
    private val hits = ArrayList<Hit>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val PINK = 0xFFE5007E.toInt()

    private val tick = object : Runnable {
        override fun run() { val s = sig(); if (s != lastSig) draw(); h.postDelayed(this, 400) }
    }

    override fun onSurfaceAvailable(c: SurfaceContainer) {
        surf = c; k = c.dpi / 160f
        if (area.isEmpty) area = Rect(0, 0, c.width, c.height)
        draw(); h.removeCallbacks(tick); h.postDelayed(tick, 400)
    }
    override fun onSurfaceDestroyed(c: SurfaceContainer) { surf = null; h.removeCallbacks(tick) }
    override fun onVisibleAreaChanged(r: Rect) { area = Rect(r); draw() }
    override fun onStableAreaChanged(r: Rect) {}
    override fun onScroll(dx: Float, dy: Float) { scroll = (scroll + dy).coerceIn(0f, maxScroll); draw() }
    override fun onClick(x: Float, y: Float) {
        for (i in hits.indices.reversed()) if (hits[i].r.contains(x, y)) { try { hits[i].f() } catch (_: Exception) {}; break }
        draw(); h.postDelayed({ draw() }, 300)
    }
    fun release() { h.removeCallbacks(tick); surf = null }

    private fun say(t: String) { toast = L.tr(t); toastAt = System.currentTimeMillis(); h.postDelayed({ draw() }, 1700) }

    // ---------- trạng thái ----------
    private fun bri9() = CarModes.bri9()
    private fun curCol() = CarModes.curCol()
    private fun sig() = listOf(S.connected.value, S.on.value, S.txt.value, bri9(), curCol(), Tx.mode.value, S.mode.intValue, Act.ok.value, S.devName.value, Group.active.intValue, Group.count, sec, scroll, toastAt).joinToString("|")

    private fun sections() = CarModes.sections { say(it) }
    private fun setBri(n: Int) { CarModes.setBri(n); say("Độ sáng $n / 9") }

    // ---------- vẽ ----------
    private fun d(v: Float) = v * k
    private fun text(cv: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, center: Boolean = false, maxW: Float = 0f) {
        p.shader = null; p.style = Paint.Style.FILL; p.color = color; p.textSize = d(size)
        p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        p.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
        var t = L.tr(s)
        if (maxW > 0f) while (t.length > 2 && p.measureText(t) > maxW) t = t.dropLast(2) + "…"
        cv.drawText(t, x, y, p)
    }
    private fun box(cv: Canvas, r: RectF, color: Int, rad: Float = 12f) { p.shader = null; p.style = Paint.Style.FILL; p.color = color; cv.drawRoundRect(r, d(rad), d(rad), p) }
    private fun hit(r: RectF, f: () -> Unit) { hits.add(Hit(RectF(r), f)) }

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
        cv.drawColor(0xFF000000.toInt())
        val a = if (area.isEmpty) Rect(0, 0, cv.width, cv.height) else area
        val pad = d(14f)
        val L0 = a.left + pad; val T0 = a.top + pad; val R0 = a.right - pad; val B0 = a.bottom - pad
        // dòng trên: hộp đang dùng + trạng thái
        val g = Group.groups.getOrNull(Group.active.intValue)
        val who = g?.name ?: Group.byMac(S.savedMac)?.let { Group.short(it) } ?: S.devName.value.ifBlank { "SK Light" }
        val st = when {
            !S.connected.value -> "Chưa kết nối"
            g != null -> "${Group.count}/${g.macs.size} " + L.tr("hộp")
            else -> "Đã kết nối"
        }
        text(cv, who, L0, T0 + d(20f), 20f, 0xFFFFFFFF.toInt(), true, maxW = (R0 - L0) * 0.6f)
        text(cv, st, L0, T0 + d(40f), 13f, if (S.connected.value) 0xFF7BE495.toInt() else 0xFFA9ADB9.toInt())
        val top = T0 + d(54f)
        if (!S.connected.value || (!Act.ok.value && !S.dev.value)) {
            val msg = if (!S.connected.value) "Điện thoại đang nối lại hộp đèn. Bấm \"Hộp và nhóm\" ở trên để chọn hộp khác."
            else "Hộp này chưa kích hoạt. Mở SK Light trên điện thoại để nhập mã kích hoạt."
            text(cv, msg, L0, top + d(30f), 16f, 0xFFE9EAF0.toInt(), maxW = R0 - L0)
            drawToast(cv, a); return
        }
        val leftW = (R0 - L0) * 0.38f
        val lp = RectF(L0, top, L0 + leftW, B0)
        val rp = RectF(lp.right + d(12f), top, R0, B0)
        box(cv, lp, 0xFF121317.toInt(), 16f); box(cv, rp, 0xFF121317.toInt(), 16f)
        // ---- cột trái: nguồn, độ sáng, 15 màu ----
        val ip = d(12f)
        var y = lp.top + ip
        val pw = RectF(lp.left + ip, y, lp.right - ip, y + d(46f))
        box(cv, pw, if (S.on.value) PINK else 0xFF2A2D35.toInt(), 14f)
        text(cv, if (S.on.value) "Đang bật · chạm để tắt" else "Đang tắt · chạm để bật", pw.centerX(), pw.centerY() + d(6f), 15f, 0xFFFFFFFF.toInt(), true, true)
        hit(pw) { S.setPower(!S.on.value); say(if (S.on.value) "Đã bật đèn" else "Đã tắt đèn") }
        y = pw.bottom + d(12f)
        val b = bri9()
        text(cv, L.tr("Độ sáng") + " $b / 9", lp.left + ip, y + d(14f), 13f, 0xFFA9ADB9.toInt())
        y += d(22f)
        val sw = (lp.width() - 2 * ip - 8 * d(4f)) / 9f
        for (n in 1..9) {
            val r = RectF(lp.left + ip + (n - 1) * (sw + d(4f)), y, lp.left + ip + (n - 1) * (sw + d(4f)) + sw, y + d(34f))
            box(cv, r, if (n <= b) PINK else 0xFF2A2D35.toInt(), 8f)
            text(cv, "$n", r.centerX(), r.centerY() + d(5f), 13f, 0xFFFFFFFF.toInt(), center = true)
            hit(r) { setBri(n) }
        }
        y += d(46f)
        text(cv, "Màu", lp.left + ip, y + d(14f), 13f, 0xFFA9ADB9.toInt())
        y += d(22f)
        val cols = 5
        val cell = (lp.width() - 2 * ip) / cols
        val rad = minOf(cell * 0.38f, (lp.bottom - ip - y) / 6f)
        val cur = curCol()
        PAL.forEachIndexed { i, col ->
            val cx = lp.left + ip + cell * (i % cols) + cell / 2; val cy = y + rad + (i / cols) * (rad * 2 + d(10f))
            if (cy + rad > lp.bottom) return@forEachIndexed
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(cx - rad * 0.35f, cy - rad * 0.4f, rad * 1.5f, intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt() or col, 0xFF000000.toInt()), floatArrayOf(0f, 0.45f, 1.1f), Shader.TileMode.CLAMP)
            cv.drawCircle(cx, cy, rad, p); p.shader = null
            if (col == cur) { p.style = Paint.Style.STROKE; p.strokeWidth = d(3f); p.color = 0xFFFFFFFF.toInt(); cv.drawCircle(cx, cy, rad + d(4f), p); p.style = Paint.Style.FILL }
            hit(RectF(cx - rad - d(4f), cy - rad - d(4f), cx + rad + d(4f), cy + rad + d(4f))) { S.setColor(col); say("Đã đổi màu") }
        }
        // ---- cột phải: nhóm chế độ + đủ chế độ ----
        val secs = sections()
        if (sec >= secs.size) sec = 0
        var x = rp.left + ip; y = rp.top + ip
        for ((i, sc) in secs.withIndex()) {
            p.textSize = d(14f); p.typeface = Typeface.DEFAULT_BOLD
            val w = p.measureText(L.tr(sc.name)) + d(24f)
            if (x + w > rp.right - ip) { x = rp.left + ip; y += d(42f) }
            val r = RectF(x, y, x + w, y + d(36f))
            box(cv, r, if (i == sec) 0xFFFFFFFF.toInt() else 0xFF23252C.toInt(), 18f)
            text(cv, sc.name, r.centerX(), r.centerY() + d(5f), 14f, if (i == sec) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), true, true)
            hit(r) { sec = i; scroll = 0f }
            x = r.right + d(8f)
        }
        val listTop = y + d(46f)
        cv.save(); cv.clipRect(rp.left, listTop, rp.right, rp.bottom - d(4f))
        var yy = listTop - scroll
        val labW = if (secs[sec].rows.any { it.first.isNotEmpty() }) d(84f) else 0f
        val chipsL = rp.left + ip + labW
        val avail = rp.right - ip - chipsL
        val per = maxOf(2, (avail / d(120f)).toInt())
        val cw = (avail - (per - 1) * d(8f)) / per
        for ((lab, items) in secs[sec].rows) {
            if (lab.isNotEmpty()) text(cv, lab, rp.left + ip, yy + d(24f), 13f, 0xFFA9ADB9.toInt(), maxW = labW - d(6f))
            items.chunked(per).forEach { row ->
                row.forEachIndexed { j, it ->
                    val r = RectF(chipsL + j * (cw + d(8f)), yy, chipsL + j * (cw + d(8f)) + cw, yy + d(40f))
                    box(cv, r, if (it.sel) PINK else 0xFF23252C.toInt(), 10f)
                    text(cv, it.name, r.centerX(), r.centerY() + d(5f), 13f, 0xFFFFFFFF.toInt(), center = true, maxW = cw - d(8f))
                    if (r.bottom > listTop && r.top < rp.bottom) hit(RectF(r.left, maxOf(r.top, listTop), r.right, minOf(r.bottom, rp.bottom)), it.f)
                }
                yy += d(48f)
            }
            yy += d(6f)
        }
        cv.restore()
        maxScroll = maxOf(0f, yy + scroll - (rp.bottom - d(4f)))
        if (maxScroll > 0f) text(cv, if (scroll < maxScroll) "Vuốt lên để xem thêm" else "", rp.centerX(), rp.bottom - d(8f), 11f, 0xFF8A8F9C.toInt(), center = true)
        drawToast(cv, a)
    }

    private fun drawToast(cv: Canvas, a: Rect) {
        if (toast.isEmpty() || System.currentTimeMillis() - toastAt > 1600) return
        p.textSize = d(14f); p.typeface = Typeface.DEFAULT
        val w = p.measureText(toast) + d(36f)
        val r = RectF(a.exactCenterX() - w / 2, a.bottom - d(60f), a.exactCenterX() + w / 2, a.bottom - d(22f))
        box(cv, r, 0xEE2A2D35.toInt(), 19f)
        text(cv, toast, r.centerX(), r.centerY() + d(5f), 14f, 0xFFFFFFFF.toInt(), center = true)
    }
}
