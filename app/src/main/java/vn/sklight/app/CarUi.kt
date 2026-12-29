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
    // 1.4.264: ký tự ⏻ không có trong phông của nhiều máy (hiện ô vuông trên Android Auto) nên tự vẽ biểu tượng nguồn
    if (sym == "⏻") { p.color = 0xFFFFFFFF.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = n * 0.07f; p.strokeCap = Paint.Cap.ROUND
        cv.drawArc(n * 0.32f, n * 0.34f, n * 0.68f, n * 0.70f, -60f, 300f, false, p); cv.drawLine(n / 2f, n * 0.28f, n / 2f, n * 0.50f, p); p.style = Paint.Style.FILL
    } else if (sym.isNotEmpty()) { p.color = 0xFFFFFFFF.toInt(); p.textSize = n * 0.42f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER; cv.drawText(sym, n / 2f, n / 2f + n * 0.15f, p) }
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
        if (!S.connected.value || !Act.canControl()) {
            val msg = if (!S.connected.value) "Điện thoại đang nối lại hộp đèn. Bấm \"Hộp và nhóm\" ở trên để chọn hộp khác." else if (Act.trial.value) "Hộp này chờ điền thông tin bảo hành. Mở SK Light trên điện thoại để điền." else "Hộp này chưa kích hoạt. Mở SK Light trên điện thoại để nhập mã kích hoạt."
            Handler(Looper.getMainLooper()).postDelayed({ try { invalidate() } catch (_: Exception) {} }, 3000)
            return androidx.car.app.model.MessageTemplate.Builder(L.tr(msg)).setTitle(who).setHeaderAction(Action.APP_ICON)
                .addAction(Action.Builder().setTitle(L.tr("Hộp và nhóm")).setOnClickListener { screenManager.push(CarBoxes(carContext)) }.build())
                // 1.4.263: máy đã có hộp thì không hiện nút Demo lúc đang nối lại (bấm nhầm là lệnh thật bị bỏ)
                .also { b -> if (S.savedMac.isEmpty()) b.addAction(Action.Builder().setTitle(L.tr("Dùng thử (Demo)")).setOnClickListener { Demo.start(carContext.applicationContext); invalidate() }.build()) }.build()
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
class CarModeList(c: CarContext, private val sec: Int, private val part: Int = -1) : Screen(c) {
    override fun onGetTemplate(): Template {
        val sc = CarModes.sections { toast(carContext, it) }.getOrNull(sec)
        val all = sc?.rows?.flatMap { (lab, items) -> items.map { (if (lab.isNotEmpty() && sc.rows.size > 1) "$lab · " else "") to it } } ?: emptyList()
        val max = limit(carContext, androidx.car.app.constraints.ConstraintManager.CONTENT_LIMIT_TYPE_LIST, 6).coerceAtLeast(2)
        val parts = Upg.carPages(all.size, max)
        val list = ItemList.Builder()
        // 1.4.263: nhóm dài thì hiện các khoảng (1 – 6, 7 – 12…) thay cho chuỗi "Xem thêm": Android Auto chỉ cho 5 màn lồng nhau
        if (part < 0 && parts.size > 1) parts.take(max).forEachIndexed { i, r ->
            list.addItem(Row.Builder().setTitle("${r.first + 1} – ${r.last + 1}")
                .addText(L.tr(all[r.first].second.name) + " … " + L.tr(all[r.last].second.name) + if (r.any { all[it].second.sel }) " · " + L.tr("Đang dùng") else "")
                .setBrowsable(true).setOnClickListener { screenManager.push(CarModeList(carContext, sec, i)) }.build())
        } else (parts.getOrNull(part.coerceAtLeast(0)) ?: IntRange.EMPTY).map { all[it] }.forEach { (pre, it) ->
            list.addItem(Row.Builder().setTitle(L.tr(pre) + L.tr(it.name)).apply { if (it.sel) addText(L.tr("Đang dùng")) }.setOnClickListener { it.f(); later(this) }.build())
        }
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

// Bảng tự vẽ của bản cài file (CarPanel) nằm ở CarPanel.kt.
