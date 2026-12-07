package vn.sklight.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Đọc màn hình của app dẫn đường không có thông báo (Gofa...).
 * - Chữ: khoảng cách tới chỗ rẽ, tên đường, tốc độ xe đọc thẳng từ giao diện app.
 * - Hình: mũi tên rẽ và biển giới hạn tốc độ là hình ảnh, nên chụp màn hình rồi cắt đúng vùng đó:
 *   mũi tên -> trái/phải bằng bộ nhận dạng sẵn có; biển -> đọc số bằng ML Kit (chạy ngay trên máy).
 * Chỉ chạy khi người dùng bật quyền Hỗ trợ tiếp cận VÀ bật "Tự đọc" (chỉ app bản đồ) hoặc bấm "Bắt đầu đọc" (thử 5 phút).
 * Mọi thứ nằm trong bộ nhớ máy, không lưu ảnh, không gửi đi đâu.
 */
class ScreenReader : AccessibilityService() {
    companion object { @Volatile var connected = false; @Volatile var inst: ScreenReader? = null }

    // 1.4.210: bỏ phím vô lăng học trong app (dùng biểu tượng "SK Light Mic" làm Ứng dụng điều hướng thay thế). Không chặn phím nào nữa.
    override fun onKeyEvent(e: android.view.KeyEvent): Boolean = false

    private class Found {
        var instr = ""; var road = ""; var spd = ""
        var arrow: Rect? = null; var sign: Rect? = null
        val descs = ArrayList<String>()
        val tops = ArrayList<Int>()        // mép trên (px) của nút chứa dòng mô tả tương ứng
        val rcs = ArrayList<Rect>()        // khung của nút đó
        var arrow2: Rect? = null           // vùng tìm thứ hai (khi chưa biết khung chữ là riêng dòng chữ hay cả dải)
        var seek = false                   // [arrow] mới là vùng tìm, phải dò hình mũi tên trắng trong đó
        var win: Rect? = null             // cửa sổ app bản đồ   // chữ mô tả theo thứ tự (Vietmap Live ghi tốc độ, km/h, giới hạn thành ba dòng liền nhau)
    }

    private val h = Handler(Looper.getMainLooper())
    private var last = 0L
    private var lastShot = 0L
    private var lastScan = 0L
    private var dirNow = '?'
    private var dirRoad = ""
    private var lastRoad = ""
    private val offRun = Runnable { navLost() }
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override fun onServiceConnected() { connected = true; inst = this; try { S.init(applicationContext) } catch (_: Exception) {}; h.removeCallbacks(poll); h.post(poll) }
    override fun onUnbind(intent: Intent?): Boolean { connected = false; inst = null; return super.onUnbind(intent) }
    override fun onDestroy() { h.removeCallbacks(poll); if (inst === this) inst = null; super.onDestroy() }
    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        try {
            if (e == null) return
            val now = System.currentTimeMillis()
            if (S.screenOn.value && now > S.screenUntil) S.screenOn.value = false
            val test = S.screenOn.value
            if (!test && !S.screenAuto.value) return
            val pkg = e.packageName?.toString() ?: return
            if (skip(pkg)) return
            if (!test && !NavListener.isMapApp(pkg)) return
            evPkgAt = now
            readNow(now)
        } catch (t: Throwable) { /* bỏ qua một lần đọc lỗi */ }
    }

    // App bản đồ không gửi sự kiện khi đồng hồ tốc độ đổi số, nên đọc thêm theo nhịp 0,5 giây khi app bản đồ đang ở trước
    private var evPkgAt = 0L
    private var spdAt = 0L
    private var idleAt = 0L
    private var txtLim = 0          // giới hạn đọc được từ CHỮ của app bản đồ (chắc hơn số đọc từ ảnh chụp)
    private var txtLimAt = 0L
    private val poll = object : Runnable {
        override fun run() {
            try {
                val now = System.currentTimeMillis()
                if (connected && (S.screenOn.value || S.screenAuto.value)) {
                    // bản đồ đứng yên không gửi sự kiện nào: vẫn tự đọc lại mỗi 2 giây (đang thử thì đọc liên tục) để thấy biển và số mới
                    if (now - evPkgAt < 15000 || S.screenOn.value || now - idleAt > 2000) { idleAt = now; readNow(now) }
                    if (spdAt > 0 && now - spdAt > 3000 && S.appSpeed.intValue >= 0) S.appSpeed.intValue = -1   // số cũ quá 3 giây: dùng tốc độ GPS
                }
            } catch (_: Throwable) {}
            h.postDelayed(this, 500)
        }
    }

    private fun readNow(now: Long) {
        try {
            if (now - last < 400) return
            last = now
            val test = S.screenOn.value
            val out = LinkedHashSet<String>()
            val f = Found()
            var shown = ""
            var mapPkg = ""
            val rects = ArrayList<Rect>()
            budget = 1500
            for (w in windows) {
                val r = w.root ?: continue
                val p = r.packageName?.toString() ?: continue
                if (skip(p)) continue
                val isMap = NavListener.isMapApp(p)
                if (!test && !isMap) continue
                if (shown.isEmpty()) shown = p
                if (isMap && mapPkg.isEmpty()) mapPkg = p
                if (isMap) { val wb = Rect(); w.getBoundsInScreen(wb); if (!wb.isEmpty) { rects.add(wb); if (f.win == null) f.win = wb } }
                if (test) out.add("=== $p ===")
                walk(r, out, if (isMap) f else null, 0)
            }
            if (test && out.isNotEmpty()) {
                S.screenPkg.value = shown
                S.screenLines.clear()
                S.screenLines.addAll(out.take(80))
            }
            if (mapPkg.isNotEmpty()) {
                if (Samples.on.value) lastDescs = f.descs.indices.joinToString(" ; ") { i -> val q = f.rcs[i]; "${f.descs[i]} @${q.left},${q.top} ${q.width()}x${q.height()}" }.take(1500)
                mapRects = rects; process(mapPkg, f, now)
            }
        } catch (t: Throwable) { /* bỏ qua một lần đọc lỗi */ }
    }

    private fun process(pkg: String, f: Found, now: Long) {
        var dist = NavParser.findDist(f.instr)
        // Vietmap Live không có mã ô như Gofa: dải chỉ đường phía trên ("50m Lý Sơn") lộ ra thành chữ mô tả. Lấy dòng khoảng cách nằm ở nửa trên
        // cửa sổ (dòng "3.7km" ở thanh dưới là quãng đường còn lại, không lấy). Hướng rẽ là hình mũi tên, chưa đọc được ở bước này.
        if (dist < 0 && pkg.contains("vietmap")) {
            val wn = f.win
            val re = Regex("^(\\d+(?:[.,]\\d+)?)\\s?(m|km)\\b\\s*(.*)$", RegexOption.IGNORE_CASE)
            for (i in f.descs.indices) {
                if (wn != null && f.tops[i] > wn.top + wn.height() * 45 / 100) continue
                val m = re.find(f.descs[i]) ?: continue
                dist = NavParser.findDist(m.groupValues[1] + " " + m.groupValues[2])
                if (dist >= 0) {
                    f.road = m.groupValues[3].trim().ifEmpty { f.descs.getOrNull(i + 1)?.takeIf { f.tops[i + 1] == f.tops[i] } ?: "" }
                    // Mũi tên rẽ là hình trắng ở đầu trái dải chỉ đường, ngay trước chữ khoảng cách. Chưa biết khung của nút chữ là riêng dòng chữ
                    // hay cả dải, nên xét cả hai: bên trái nút còn chỗ thì tìm ở đó, không thì tìm ở đầu trái của chính nút.
                    val nr = f.rcs[i]
                    if (wn != null) {
                        val rowH = minOf(nr.height(), wn.height() * 13 / 100).coerceAtLeast(24)
                        val pad = if (nr.height() <= rowH) rowH * 3 / 10 else 0
                        val y0 = nr.top - pad; val y1 = nr.top + rowH + pad
                        val inside = Rect(nr.left, y0, nr.left + rowH * 12 / 10, y1)
                        if (nr.left - wn.left >= rowH * 6 / 10) { f.arrow = Rect(maxOf(wn.left, nr.left - rowH * 2), y0, nr.left, y1); f.arrow2 = inside }
                        else f.arrow = inside
                        f.seek = true
                    }
                    break
                }
            }
        }
        // Waze (1.4.212): dải chỉ đường là hình vẽ, không lộ chữ cho dịch vụ hỗ trợ tiếp cận. Chụp màn hình rồi nhận dạng chữ ở nửa trên cửa sổ Waze.
        if (dist < 0 && pkg.contains("waze")) {
            val wn = f.win
            if (wn != null && Build.VERSION.SDK_INT >= 30 && now - wazeAt > 1200L) { wazeAt = now; wazeRead(wn) }
            if (wazeDist >= 0 && now - wazeSeen < 4000L) { dist = wazeDist; f.road = wazeRoad }
        }
        var sp = f.spd.filter { it.isDigit() }.toIntOrNull()
        // Vietmap Live: ba dòng mô tả liền nhau "tốc độ" / "km/h" / "giới hạn" (giới hạn chỉ có khi đường có biển)
        val ki = f.descs.indexOfFirst { it.equals("km/h", true) }
        if (ki > 0) {
            val v = f.descs[ki - 1].toIntOrNull()
            if (sp == null && v != null && v in 0..250) sp = v
            // kiểu "biển to, đồng hồ nhỏ" của Vietmap (1.4.183): số giới hạn có thể đứng TRƯỚC tốc độ ("100 / 45 / km/h")
            val lim = f.descs.getOrNull(ki + 1)?.toIntOrNull()?.takeIf { it in 10..140 && it % 5 == 0 }
                ?: f.descs.getOrNull(ki - 2)?.toIntOrNull()?.takeIf { it in 10..140 && it % 5 == 0 && f.tops.getOrNull(ki - 2)?.let { t -> kotlin.math.abs(t - f.tops[ki - 1]) < 400 } == true }
            if (lim != null && lim in 10..140 && lim % 5 == 0) {
                Limit.setScreen(lim)
                txtLim = lim; txtLimAt = now
            }
        }
        // thẻ báo trước của Vietmap ("Camera phạt nguội 400m", "60 200m Tốc độ giới hạn tiếp theo", "Cấm vượt 100m") nếu app lộ thành chữ mô tả
        run {
            val rows = LinkedHashMap<Int, StringBuilder>()
            for (i in f.descs.indices) rows.getOrPut(f.tops[i] / 40) { StringBuilder() }.append(' ').append(f.descs[i])
            for (r in rows.values) cardRow(r.toString(), "chữ")
        }
        if (sp != null) spdAt = now
        S.appSpeed.intValue = sp ?: -1
        if (f.sign == null && Build.VERSION.SDK_INT >= 30 && now - lastScan > 2500L) { lastScan = now; scanScreen() }
        Limit.update()
        if (dist < 0) { AlertBridge.refresh(); info(); return }
        val changed = f.road != lastRoad
        lastRoad = f.road
        if (f.road != dirRoad) dirNow = '?'          // sang đường mới: chờ đọc lại mũi tên
        pushNav(pkg, dist, f.road)
        h.removeCallbacks(offRun)
        h.postDelayed(offRun, 12000)
        if (Build.VERSION.SDK_INT >= 30 && (f.arrow != null || f.sign != null) &&
            now - lastShot > (if (changed || dirNow == '?') 600L else 2500L)) {
            lastShot = now
            shoot(pkg, f.arrow, f.sign, f.road, dist, f.seek, f.arrow2)
        }
        lastDist = dist
        info()
    }

    private var lastDist = -1
    @Volatile private var lastDescs = ""          // chữ mô tả + vị trí của app bản đồ ở lần đọc gần nhất (cho ghi chú mẫu)
    private fun sampleNote() = "đọc được: ${S.screenInfo.value}\nquét biển: ${S.ocrNote.value}\nchữ: $lastDescs"
    private var budget = 0          // số nút giao diện còn được duyệt trong một lần đọc
    private fun info() {
        S.screenInfo.value = "khoảng cách ${if (lastDist < 0) "chưa có" else "$lastDist m"}, đường \"${lastRoad}\", hướng ${dirNow}, giới hạn ${S.speedLimit.intValue}, tốc độ trên app bản đồ ${S.appSpeed.intValue} (không dùng), GPS ${S.carSpeed()}"
    }

    private fun pushNav(pkg: String, dist: Int, road: String) {
        val s = NavState()
        s.on = true; s.dir = dirNow; s.distM = dist; s.street = road; s.pkg = pkg; s.time = System.currentTimeMillis()
        AlertBridge.onNav(s)
    }

    private fun navLost() {
        Limit.clearScreen(); S.appSpeed.intValue = -1; dirNow = '?'; dirRoad = ""; lastRoad = ""
        AlertBridge.onNavOff()
    }

    private fun shoot(pkg: String, arrow: Rect?, sign: Rect?, road: String, dist: Int, seek: Boolean = false, arrow2: Rect? = null) {
        if (Build.VERSION.SDK_INT < 30) return
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                try {
                    val hb = r.hardwareBuffer
                    val bmp = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    hb.close()
                    if (bmp == null) return
                    if (seek) Samples.offer(this@ScreenReader, bmp, mapRects.firstOrNull(), "rẽ $road ${dist / 100}") { sampleNote() + "\nvùng tìm mũi tên: $arrow ; $arrow2" }
                    if (arrow != null) (if (seek) (whiteArrow(bmp, arrow) ?: arrow2?.let { whiteArrow(bmp, it) }) else crop(bmp, arrow))?.let { c ->
                        val d = NavParser.analyseIcon(Bitmap.createScaledBitmap(c, 64, 64, true), NavState())
                        if (seek && S.dev.value) S.arrowThumb.value = c        // chế độ nghiên cứu: xem app đang cắt hình nào làm mũi tên
                        if (d != '?') { dirNow = d; dirRoad = road; pushNav(pkg, dist, road); info() }
                    }
                    if (sign != null) {
                        S.ocrNote.value = "vùng biển ${sign.width()}x${sign.height()}, màn hình ${bmp.width}x${bmp.height}"
                        readSign(bmp, sign)
                    }
                } catch (t: Throwable) { /* bỏ qua */ }
            }
            override fun onFailure(code: Int) {}
        })
    }

    /**
     * Tìm hình mũi tên rẽ trong vùng [r] của dải chỉ đường Vietmap. Dải này nền tối chữ trắng ban đêm, nền sáng chữ xám đậm ban ngày,
     * nên lấy "nét" = điểm lệch sáng rõ so với màu nền (màu chiếm nhiều nhất trong vùng). Gom các cột có nét liền nhau thành từng cụm;
     * chọn cụm to nhất có dáng gần vuông (mũi tên), bỏ cụm hẹp (mép bản đồ, số 1) và cụm dài (chữ).
     */
    private fun whiteArrow(bmp: Bitmap, r: Rect): Bitmap? {
        val c = crop(bmp, r) ?: return null
        val w = c.width; val hh = c.height
        val px = IntArray(w * hh); c.getPixels(px, 0, w, 0, 0, w, hh)
        fun lum(p: Int) = (((p shr 16) and 255) * 3 + ((p shr 8) and 255) * 6 + (p and 255)) / 10
        val hist = IntArray(16); for (p in px) hist[lum(p) shr 4]++
        val bg = hist.indices.maxByOrNull { hist[it] }!! * 16 + 8
        fun ink(p: Int) = kotlin.math.abs(lum(p) - bg) > 70
        // Gom các điểm "nét" thành từng mảng liền nhau theo CẢ HAI chiều (1.4.191). Trước đây gom theo cột nên dòng chữ "Sau đó (91m)" bên dưới
        // nối mũi tên với chữ "1.1km" thành một cụm, hình cắt lẫn chữ và hướng rẽ đọc sai.
        val lab = IntArray(w * hh)            // 0 = chưa xét / không phải nét
        var best: IntArray? = null; var bestArea = 0; var bestId = 0
        val stack = IntArray(w * hh); var id = 0
        for (st in 0 until w * hh) {
            if (lab[st] != 0 || !ink(px[st])) continue
            id++
            var sp = 0; stack[sp++] = st; lab[st] = id
            var x0 = w; var x1 = -1; var y0 = hh; var y1 = -1; var n = 0
            while (sp > 0) {
                val q = stack[--sp]; val qx = q % w; val qy = q / w
                n++
                if (qx < x0) x0 = qx; if (qx > x1) x1 = qx; if (qy < y0) y0 = qy; if (qy > y1) y1 = qy
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = qx + dx; val ny = qy + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= hh) continue
                    val nq = ny * w + nx
                    if (lab[nq] == 0 && ink(px[nq])) { lab[nq] = id; stack[sp++] = nq }
                }
            }
            val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
            if (bh >= hh * 28 / 100 && bw >= hh * 28 / 100 && bw <= bh * 2 && bh <= bw * 2 && n * 4 >= bw * bh && n > bestArea) {
                bestArea = n; bestId = id; best = intArrayOf(x0, y0, x1, y1)
            }
        }
        val k = best ?: return null
        val p = 3          // chừa viền nền quanh hình, để bộ nhận hướng lấy đúng màu nền ở góc
        val bw = k[2] - k[0] + 1 + 2 * p; val bh = k[3] - k[1] + 1 + 2 * p
        // Hình sạch: chỉ giữ đúng mảng mũi tên (trắng) trên nền đen, không lẫn chữ hay nét bản đồ lọt trong khung
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        out.eraseColor(0xFF000000.toInt())
        for (y in k[1]..k[3]) for (x in k[0]..k[2]) if (lab[y * w + x] == bestId) out.setPixel(x - k[0] + p, y - k[1] + p, 0xFFFFFFFF.toInt())
        return out
    }

    private var pendV = 0
    private var pendAt = 0L
    /**
     * 1.4.213: một số mới chỉ được áp dụng khi đọc trùng ở 2 lần quét liên tiếp trong 8 giây (ngày 05/12 ghi nhận đọc nhầm 6, 70, 90 trên màn hình bản đồ).
     * Số trùng với giới hạn đang dùng từ biển trên màn hình thì làm mới ngay, không phải chờ.
     */
    private fun confirmLimit(v: Int): Boolean {
        val now = System.currentTimeMillis()
        if (Limit.source == 1 && S.speedLimit.intValue == v) { pendV = 0; return true }
        if (pendV == v && now - pendAt <= 8000L) { pendV = 0; return true }
        pendV = v; pendAt = now
        return false
    }

    /** Đọc số trên biển: thử vùng bên trong vành đỏ trước, không ra thì thử cả biển. */
    private fun readSign(bmp: Bitmap, sign: Rect, apply: Boolean = true, onHit: (() -> Unit)? = null, onMiss: (() -> Unit)? = null, onValue: ((Int) -> Unit)? = null) {
        val inner = Rect(sign.left + sign.width() * 18 / 100, sign.top + sign.height() * 18 / 100,
            sign.right - sign.width() * 18 / 100, sign.bottom - sign.height() * 18 / 100)
        val tries = listOf(inner, sign)
        fun attempt(i: Int) {
            if (i >= tries.size) { S.ocrNote.value += " · không đọc được số"; onMiss?.invoke(); return }
            val c = crop(bmp, tries[i]) ?: return attempt(i + 1)
            val k = (240f / c.height).coerceIn(1f, 4f)
            val big = Bitmap.createScaledBitmap(c, (c.width * k).toInt(), (c.height * k).toInt(), true)
            if (i == 0) S.signThumb.value = big
            recognizer.process(InputImage.fromBitmap(big, 0)).addOnSuccessListener { t ->
                // chọn số có chữ CAO nhất: kiểu biển to của Vietmap có đồng hồ tốc độ nhỏ đè lên góc biển (số tốc độ nhỏ hơn số giới hạn)
                // 1.4.213: giới hạn tốc độ ở Việt Nam luôn chia hết cho 5 (từ 10). Số lẻ như "6", "73" là đọc thiếu / nhầm chữ số nên bỏ, thử vùng khác.
                val els = t.textBlocks.flatMap { b -> b.lines.flatMap { it.elements } }
                    .mapNotNull { e -> Regex("\\d{2,3}").find(e.text)?.value?.toIntOrNull()?.takeIf { it in 10..130 && it % 5 == 0 }?.let { it to (e.boundingBox?.height() ?: 0) } }
                val v = els.maxByOrNull { it.second }?.first
                    ?: Regex("\\d{2,3}").findAll(t.text).mapNotNull { it.value.toIntOrNull() }.firstOrNull { it in 10..130 && it % 5 == 0 }
                if (v != null) {
                    if (apply) {
                        if (confirmLimit(v)) { Limit.setScreen(v); info(); S.ocrNote.value = "đọc được $v (lần ${i + 1})" }
                        else S.ocrNote.value = "thấy $v, chờ đọc lại lần nữa cho chắc"
                    }
                    onValue?.invoke(v)
                    onHit?.invoke()
                } else {
                    S.ocrNote.value += " · lần ${i + 1} thấy \"${t.text.replace('\n', ' ').take(20)}\""
                    attempt(i + 1)
                }
            }.addOnFailureListener { ex ->
                S.ocrNote.value = "lỗi đọc chữ: ${ex.javaClass.simpleName} ${ex.message?.take(60) ?: ""}"
            }
        }
        attempt(0)
    }


    @Volatile private var mapRects: List<Rect> = emptyList()      // vùng các cửa sổ của app bản đồ trên màn hình; chỉ đọc biển nằm trong đó
    private var banAt = 0L
    private var banN = 0
    private var banDone = false

    /**
     * Biển tròn viền đỏ không có số trên màn hình Vietmap (xem ảnh chủ dự án gửi 25/11): phân loại theo hình bên trong.
     * - có chấm xanh lá hoặc một chấm đỏ nhỏ (cột đèn giao thông) = camera vượt đèn đỏ;
     * - có mảng đỏ lớn (chiếc xe đỏ) = vào đường cấm vượt;
     * - còn lại (máy quay đen, chữ AI) = camera phạt nguội / AI / đo tốc độ.
     * Khoảng cách đọc từ nhãn "261m" ngay dưới biển. Ngưỡng màu đặt theo ảnh chụp, chưa thử bằng ảnh màn hình thật trên xe.
     */
    private fun classify(bmp: Bitmap, ring: Rect, knownD: Int = -1) {
        if (!(S.camWarn.value || S.redCamWarn.value || S.banWarn.value)) return
        val w = ring.width(); val hh = ring.height()
        val cx = ring.exactCenterX(); val cy = ring.exactCenterY(); val rad = minOf(w, hh) / 2f
        fun isRed(c: Int): Boolean { val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255; return r >= 110 && r - g >= 60 && r - bl >= 45 && g < 120 }
        // phải là hình tròn: 16 hướng quanh tâm đều gặp viền đỏ (biển tam giác thì không)
        var hits = 0
        for (a in 0 until 16) {
            val an = a * Math.PI / 8; var q = 0.70; var ok = false
            while (q <= 1.06 && !ok) {
                val x = (cx + Math.cos(an) * rad * q).toInt(); val y = (cy + Math.sin(an) * rad * q).toInt()
                if (x in 0 until bmp.width && y in 0 until bmp.height && isRed(bmp.getPixel(x, y))) ok = true
                q += 0.04
            }
            if (ok) hits++
        }
        if (hits < 13) { S.ocrNote.value += " · viền đỏ không tròn"; return }
        val ri = (rad * 0.62f).toInt(); var tot = 0; var green = 0; var redIn = 0; var blue = 0
        for (y in (cy - ri).toInt()..(cy + ri).toInt()) for (x in (cx - ri).toInt()..(cx + ri).toInt()) {
            if (x !in 0 until bmp.width || y !in 0 until bmp.height) continue
            if ((x - cx) * (x - cx) + (y - cy) * (y - cy) > ri * ri) continue
            val c = bmp.getPixel(x, y); val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255
            tot++
            if (g >= 110 && g - r >= 40 && g - bl >= 30) green++          // xanh lá thật; nền xanh dương của biển cấm đỗ không tính
            if (bl > 150 && r < 90 && bl - r > 90) blue++
            if (isRed(c)) redIn++
        }
        if (tot == 0) return
        val gp = green * 1000 / tot; val rp = redIn * 1000 / tot          // phần nghìn diện tích ruột biển
        // ruột xanh dương: biển cấm dừng / cấm đỗ. Chủ dự án quyết định 26/11: loại này KHÔNG báo đèn.
        if (blue * 1000 / tot >= 300) { S.ocrNote.value += " · cấm dừng đỗ (không báo đèn)"; return }
        val kind = if (rp >= 35) 6 else if (gp >= 2 || rp >= 2) 5 else 4
        // Biển nằm trên bản đồ (viên thuốc xám kèm số mét): chỉ báo camera có ruột tối và không có mảng đỏ. Biển cấm rẽ có gạch chéo đỏ, biển cấm vượt có xe đỏ
        // nên dễ nhầm; hai loại đó đã có thẻ chữ báo trước lo.
        if (knownD >= 0 && !(kind == 4 && rp < 10)) { S.ocrNote.value += " · biển trên bản đồ $knownD m: bỏ qua (không chắc là camera)"; return }
        val name = when (kind) { 6 -> "cấm vượt"; 5 -> "camera đèn đỏ"; else -> "camera" }
        fun fire(d: Int) {
            S.ocrNote.value += " · $name" + (if (d >= 0) " $d m" else " (không đọc được khoảng cách)")
            if (kind == 6) {
                if (d > 200) return
                val now = System.currentTimeMillis()
                // phải thấy 2 lần liên tiếp mới báo, đỡ nhiễu. Biển còn nằm trên màn hình (Vietmap giữ biển cấm đỗ suốt cả con phố) thì chỉ báo MỘT lần;
                // biển biến mất quá 10 giây rồi hiện lại mới tính là biển mới.
                if (now - banAt > 10000) { banN = 0; banDone = false }
                banN++; banAt = now
                if (banN >= 2 && !banDone) { banDone = true; AlertBridge.event(6) }
            } else if (d in 0..S.camDist.intValue) AlertBridge.event(kind)
        }
        if (knownD >= 0) { fire(knownD); return }
        val c = crop(bmp, Rect(ring.left - w / 2, ring.bottom, ring.right + w / 2, ring.bottom + hh * 3 / 4)) ?: run { fire(-1); return }
        val k = (120f / c.height).coerceIn(1f, 4f)
        val big = Bitmap.createScaledBitmap(c, (c.width * k).toInt(), (c.height * k).toInt(), true)
        recognizer.process(InputImage.fromBitmap(big, 0)).addOnSuccessListener { t ->
            val txt = t.text.lowercase().replace('\n', ' ')
            if (txt.contains("km")) { S.ocrNote.value += " · $name còn xa"; return@addOnSuccessListener }
            val m = Regex("(\\d{2,4})\\s*m\\b").find(txt)
            fire(m?.groupValues?.get(1)?.toIntOrNull() ?: -1)
        }.addOnFailureListener { }
    }

    /** App bản đồ không lộ biển qua giao diện (Vietmap, Google Maps...): chụp màn hình, tìm hình tròn viền đỏ rồi đọc số bên trong. */
    private fun scanScreen() {
        if (Build.VERSION.SDK_INT < 30) return
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                try {
                    val hb = r.hardwareBuffer
                    val bmp = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    hb.close()
                    if (bmp == null) return
                    // chỉ lấy biển nằm trong cửa sổ app bản đồ: màn hình còn có biển do chính SK Light vẽ (thẻ dẫn đường, mô phỏng)
                    val zone = mapRects
                    val own = LimitSign.rect          // biển nổi của chính SK Light: không đọc lại
                    readCards(bmp, zone.firstOrNull())
                    val rcs = findRedRings(bmp).filter { r -> (zone.isEmpty() || zone.any { it.contains(r.centerX(), r.centerY()) }) && own?.contains(r.centerX(), r.centerY()) != true }.take(4)
                    val byText = System.currentTimeMillis() - txtLimAt < 5000
                    val head = if (byText) "giới hạn $txtLim đọc từ chữ của app bản đồ · " else ""
                    if (rcs.isEmpty()) { S.ocrNote.value = head + "quét màn hình ${bmp.width}x${bmp.height}: không thấy biển"; return }
                    S.ocrNote.value = head + "quét màn hình: thấy ${rcs.size} biển tròn viền đỏ"
                    Samples.offer(this@ScreenReader, bmp, zone.firstOrNull(), "biển ${rcs.size} @" + rcs.joinToString(",") { "${it.left / 40}:${it.top / 40}" }) { sampleNote() }
                    // Xét lần lượt TỪNG biển: có số = biển giới hạn (chỉ lấy biển đầu tiên), không có số = camera / cấm vượt.
                    // Trước 1.4.64 đọc được biển giới hạn là dừng luôn, nên biển camera đứng cạnh không bao giờ được xét.
                    val more = S.camWarn.value || S.redCamWarn.value || S.banWarn.value
                    var gotLimit = byText          // số đọc từ ảnh có thể sai (đọc nhầm 50 thành 30 là sinh cảnh báo "giới hạn giảm" giả)
                    fun tryAt(i: Int) {
                        if (i >= rcs.size) return
                        // Biển trên bản đồ có "viên thuốc" kèm số mét bên phải (ví dụ 40 · 259m) là biển Ở PHÍA TRƯỚC, không phải giới hạn đang áp dụng
                        pillDist(bmp, rcs[i]) { d ->
                            if (d >= 0) {
                                readSign(bmp, rcs[i], apply = false, onValue = { v -> fireCard(7, d, v, "biển trên bản đồ") },
                                    onMiss = { classify(bmp, rcs[i], d); tryAt(i + 1) }, onHit = { tryAt(i + 1) })
                            } else readSign(bmp, rcs[i], apply = !gotLimit, onHit = { gotLimit = true; if (more) tryAt(i + 1) }, onMiss = { classify(bmp, rcs[i]); tryAt(i + 1) })
                        }
                    }
                    tryAt(0)
                } catch (t: Throwable) { /* bỏ qua */ }
            }
            override fun onFailure(code: Int) {}
        })
    }

    // ---- dải chỉ đường của Waze (1.4.212, ảnh chủ dự án gửi 05/12/2026): mũi tên trắng + "660 m" chữ trắng to + tên đường chữ xanh, nền đen ----
    @Volatile private var wazeDist = -1
    @Volatile private var wazeRoad = ""
    @Volatile private var wazeSeen = 0L
    private var wazeAt = 0L

    private fun wazeRead(win: Rect) {
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                try {
                    val hb = r.hardwareBuffer
                    val bmp = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    hb.close()
                    if (bmp == null) return
                    val band = Rect(win.left, win.top, win.right, win.top + win.height() * 55 / 100)
                    val c = crop(bmp, band) ?: return
                    val k = (1000f / c.width).coerceAtMost(1f)
                    val img = if (k < 1f) Bitmap.createScaledBitmap(c, (c.width * k).toInt(), (c.height * k).toInt(), true) else c
                    val sc = c.width.toFloat() / img.width          // đổi toạ độ ảnh thu nhỏ về ảnh cắt
                    recognizer.process(InputImage.fromBitmap(img, 0)).addOnSuccessListener { t ->
                        try {
                            val lines = t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }
                            // dòng khoảng cách: dòng có "số + m/km" CAO nhất (chữ to nhất của dải)
                            val dl = lines.filter { NavParser.findDist(fixUnit(it.text)) >= 0 && it.text.length <= 12 }
                                .maxByOrNull { it.boundingBox!!.height() }
                            if (dl == null) { wazeDist = -1; S.ocrNote.value = "Waze: không thấy chữ khoảng cách ở dải chỉ đường"; return@addOnSuccessListener }
                            val db = dl.boundingBox!!
                            val d = NavParser.findDist(fixUnit(dl.text))
                            // tên đường: dòng ngay dưới dòng khoảng cách, cùng cột trái, không phải số mét
                            val st = lines.filter { it !== dl && NavParser.findDist(fixUnit(it.text)) < 0 && it.boundingBox!!.top >= db.centerY() &&
                                it.boundingBox!!.top - db.bottom < db.height() * 2 && kotlin.math.abs(it.boundingBox!!.left - db.left) < db.height() * 3 }
                                .minByOrNull { it.boundingBox!!.top }
                            val road = st?.text?.replace('\n', ' ')?.trim().orEmpty().take(70)
                            wazeDist = d; wazeRoad = road; wazeSeen = System.currentTimeMillis()
                            // mũi tên rẽ: mảng trắng bên trái chữ khoảng cách (cao bằng cả hai dòng chữ)
                            val top = ((db.top - db.height() * 0.5f) * sc).toInt() + band.top
                            val bot = (((st?.boundingBox?.bottom ?: db.bottom) + db.height() * 0.3f) * sc).toInt() + band.top
                            val left = band.left
                            val right = (db.left * sc).toInt() + band.left
                            val ar = if (right - left >= (bot - top) / 2) Rect(left, top, right, bot) else null
                            if (ar != null) whiteArrow(bmp, ar)?.let { a ->
                                val dir = NavParser.analyseIcon(Bitmap.createScaledBitmap(a, 64, 64, true), NavState())
                                if (dir != '?') { dirNow = dir; dirRoad = road }
                            }
                            S.ocrNote.value = "Waze: đọc được $d m, đường \"$road\", hướng $dirNow"
                            lastRoad = road
                            pushNav("com.waze", d, road)
                            info()
                        } catch (_: Throwable) {}
                    }.addOnFailureListener { }
                } catch (t: Throwable) { /* bỏ qua */ }
            }
            override fun onFailure(code: Int) {}
        })
    }

    /** Bộ nhận dạng hay đọc "m" thành "rn"/"in", và "km" thành "krn": sửa lại trước khi tìm số mét. */
    private fun fixUnit(t: String): String = t.replace(Regex("(?<=\\d)\\s*(rn|in|nn)\\b"), " m").replace(Regex("(?<=\\d)\\s*kr[nm]\\b"), " km")

    // ---- thẻ báo trước của Vietmap Live (1.4.183, ảnh chủ dự án gửi 01/12/2026) ----
    private val cardSeen = HashMap<String, Long>()          // khoá thẻ -> lần cuối thấy; thẻ biến mất quá 20 giây rồi hiện lại mới báo lại
    private val cardFired = HashMap<String, Long>()
    private var cardAt = 0L
    private fun fold(x: String) = java.text.Normalizer.normalize(x.lowercase().replace('đ', 'd'), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ").trim()

    /** Đọc chữ ở nửa trái, phần dưới cửa sổ bản đồ (chỗ Vietmap xếp các thẻ báo trước), mỗi 5 giây một lần, chỉ khi có cảnh báo liên quan đang bật. */
    private fun readCards(bmp: Bitmap, win: Rect?) {
        if (!(S.camWarn.value || S.redCamWarn.value || S.banWarn.value || S.limitChgWarn.value)) return
        val now = System.currentTimeMillis()
        if (now - cardAt < 5000L) return
        cardAt = now
        val w = win ?: Rect(0, 0, bmp.width, bmp.height)
        val r = Rect(w.left, w.top + w.height() * 8 / 100, w.right, w.bottom)          // thẻ nằm ngay dưới dải chỉ đường ở trên cùng (ảnh 03/12), không chỉ nửa dưới
        val c = crop(bmp, r) ?: return
        val k = (1100f / c.width).coerceAtMost(1f)
        val img = if (k < 1f) Bitmap.createScaledBitmap(c, (c.width * k).toInt(), (c.height * k).toInt(), true) else c
        recognizer.process(InputImage.fromBitmap(img, 0)).addOnSuccessListener { t ->
            // gom các dòng chữ cùng hàng (số khoảng cách và tên thẻ nằm cùng hàng ngang)
            val lines = t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }.sortedBy { it.boundingBox!!.centerY() }
            val rows = ArrayList<MutableList<com.google.mlkit.vision.text.Text.Line>>()
            for (l in lines) {
                val last = rows.lastOrNull()
                if (last != null && kotlin.math.abs(last[0].boundingBox!!.centerY() - l.boundingBox!!.centerY()) <= maxOf(12, l.boundingBox!!.height())) last.add(l) else rows.add(mutableListOf(l))
            }
            for (row in rows) cardRow(row.sortedBy { it.boundingBox!!.left }.joinToString(" ") { it.text }, "ảnh")
        }.addOnFailureListener { }
    }

    /** Một hàng chữ của thẻ báo trước → cảnh báo đèn. Chỉ báo khi còn gần (không có "km"), mỗi thẻ một lần. */
    private fun cardRow(raw: String, src: String) {
        val t = fold(raw)
        val kind = when {
            t.contains("gioi han tiep theo") || t.contains("toc do gioi han") -> 7
            t.contains("phat nguoi") || (t.contains("camera") && !t.contains("den do")) -> 4
            t.contains("camera") && t.contains("den do") -> 5
            t.contains("cam vuot") -> 6
            else -> return
        }
        if (Regex("\\d\\s*km\\b").containsMatchIn(t)) return          // còn xa
        val dm = Regex("(\\d{2,4})\\s*m\\b").find(t) ?: return
        val d = dm.groupValues[1].toInt()
        var lim = 0
        if (kind == 7) {
            lim = Regex("\\b(\\d{2,3})\\b").findAll(t.removeRange(dm.range)).mapNotNull { it.value.toIntOrNull() }.firstOrNull { it in 10..130 && it % 5 == 0 } ?: return
        }
        fireCard(kind, d, lim, src)
    }

    /** Báo đèn cho một cảnh báo phía trước (thẻ chữ hoặc biển nằm trên bản đồ): mỗi cái một lần, hiện lại sau 20 giây mới báo lại. */
    private fun fireCard(kind: Int, d: Int, lim: Int, src: String) {
        val key = "$kind:$lim"
        val now = System.currentTimeMillis()
        val seen = cardSeen[key] ?: 0L
        cardSeen[key] = now
        if (now - seen > 20000L) cardFired.remove(key)          // thẻ mới (hoặc hiện lại sau một lúc)
        if (cardFired.containsKey(key)) return
        val near = when (kind) { 7 -> d <= 300; 6 -> d <= 200; else -> d <= S.camDist.intValue }
        if (!near) return
        if (kind == 7) {
            val cur = S.speedLimit.intValue
            // chỉ nhắc khi đoạn sắp tới giới hạn THẤP hơn: thấp hơn giới hạn đang có, hoặc chưa biết giới hạn mà xe đang chạy nhanh hơn
            if (!((cur > 0 && lim < cur) || (cur == 0 && S.carSpeed() > lim))) return
        }
        cardFired[key] = now
        S.ocrNote.value = "thẻ báo trước ($src): " + when (kind) { 7 -> "giới hạn tiếp theo $lim"; 6 -> "cấm vượt"; 5 -> "camera đèn đỏ"; else -> "camera phạt nguội" } + " $d m"
        AlertBridge.event(kind)
    }

    /** Số mét ghi ngay bên phải biển (viên thuốc xám của biển phía trước trên bản đồ); -1 nếu không có hoặc ở xa (km). */
    private fun pillDist(bmp: Bitmap, ring: Rect, cb: (Int) -> Unit) {
        val c = crop(bmp, Rect(ring.right, ring.top, ring.right + ring.width() * 2, ring.bottom)) ?: return cb(-1)
        val k = (100f / c.height).coerceIn(1f, 4f)
        val big = Bitmap.createScaledBitmap(c, (c.width * k).toInt(), (c.height * k).toInt(), true)
        recognizer.process(InputImage.fromBitmap(big, 0)).addOnSuccessListener { t ->
            val txt = t.text.lowercase().replace('\n', ' ')
            val m = Regex("^\\s*(\\d{2,4})\\s*m\\b").find(txt)
            cb(m?.groupValues?.get(1)?.toIntOrNull() ?: -1)
        }.addOnFailureListener { cb(-1) }
    }

    /** Tìm vùng viền đỏ hình vuông (biển tròn) có ruột sáng. Chạy trên ảnh thu nhỏ, trả về hình chữ nhật theo toạ độ ảnh gốc. */
    private fun findRedRings(b: Bitmap): List<Rect> {
        val sc = (b.width / 720f).coerceAtLeast(1f)
        val w = (b.width / sc).toInt(); val hh = (b.height / sc).toInt()
        val s = Bitmap.createScaledBitmap(b, w, hh, true)
        val px = IntArray(w * hh); s.getPixels(px, 0, w, 0, 0, w, hh)
        if (s !== b) s.recycle()          // ảnh thu nhỏ chỉ cần tới đây; quét 2,5 giây một lần nên trả bộ nhớ ngay
        fun red(c: Int): Boolean { val r = (c shr 16) and 255; val g = (c shr 8) and 255; val bl = c and 255; return r >= 110 && r - g >= 60 && r - bl >= 45 && g < 120 }
        val cell = 4; val cw = w / cell; val ch = hh / cell
        val on = BooleanArray(cw * ch)
        for (cy in 0 until ch) for (cx in 0 until cw) {
            var n = 0
            for (y in cy * cell until cy * cell + cell) for (x in cx * cell until cx * cell + cell) if (red(px[y * w + x])) n++
            on[cy * cw + cx] = n >= 3
        }
        val seen = BooleanArray(on.size)
        val found = ArrayList<Pair<Int, Rect>>()
        for (i in on.indices) {
            if (!on[i] || seen[i]) continue
            var x0 = cw; var y0 = ch; var x1 = 0; var y1 = 0; var cnt = 0
            val st = ArrayDeque<Int>(); st.add(i); seen[i] = true
            while (st.isNotEmpty()) {
                val k = st.removeLast(); val x = k % cw; val y = k / cw
                cnt++; x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx in 0 until cw && ny in 0 until ch && on[ny * cw + nx] && !seen[ny * cw + nx]) { seen[ny * cw + nx] = true; st.add(ny * cw + nx) }
                }
            }
            val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
            if (bw < 4 || bh < 4 || bw > cw / 3) continue
            val asp = bw.toFloat() / bh
            if (asp < 0.8f || asp > 1.25f) continue
            if (cnt < bw + bh || cnt > bw * bh * 3 / 4) continue   // vành rỗng, không phải khối đặc
            // ruột phải sáng (nền trắng hoặc xanh của biển)
            var lit = 0; var tot = 0
            val ix0 = (x0 + bw / 4) * cell; val ix1 = (x1 + 1 - bw / 4) * cell; val iy0 = (y0 + bh / 4) * cell; val iy1 = (y1 + 1 - bh / 4) * cell
            for (y in iy0 until minOf(iy1, hh)) for (x in ix0 until minOf(ix1, w)) { val c = px[y * w + x]; tot++; val cr = (c shr 16) and 255; val cg = (c shr 8) and 255; val cb = c and 255; if ((cr > 120 && cg > 120 && cb > 120) || (cb > 150 && cr < 90 && cb - cr > 90)) lit++ }   // ruột trắng (biển tốc độ, camera) hoặc xanh dương (biển cấm dừng đỗ)
            if (tot == 0 || lit * 100 / tot < 30) continue
            val score = lit
            run { found.add(score to Rect((x0 * cell * sc).toInt(), (y0 * cell * sc).toInt(), ((x1 + 1) * cell * sc).toInt(), ((y1 + 1) * cell * sc).toInt())) }
        }
        return found.sortedByDescending { it.first }.take(8).map { it.second }
    }

    private fun crop(b: Bitmap, r: Rect): Bitmap? {
        val x = r.left.coerceIn(0, b.width - 1); val y = r.top.coerceIn(0, b.height - 1)
        val w = (r.right.coerceIn(0, b.width) - x); val hh = (r.bottom.coerceIn(0, b.height) - y)
        if (w < 8 || hh < 8) return null
        return Bitmap.createBitmap(b, x, y, w, hh)
    }

    private fun skip(p: String) = p == packageName || p == "com.android.systemui" || p == "com.android.settings" ||
        p.contains("inputmethod") || p.contains("launcher")

    private fun walk(n: AccessibilityNodeInfo?, out: MutableSet<String>, f: Found?, depth: Int) {
        if (n == null || depth > 40 || !n.isVisibleToUser || --budget < 0) return
        if (f == null && out.size >= 80) return          // cửa sổ app khác chỉ để xem thử; cửa sổ app bản đồ thì luôn đọc hết
        val id = n.viewIdResourceName?.substringAfter(":id/") ?: ""
        val low = id.lowercase()
        val t = n.text?.toString()?.trim().orEmpty()
        val d = n.contentDescription?.toString()?.trim().orEmpty()
        if (f != null && d.isNotEmpty() && f.descs.size < 60) { val rr = Rect(); n.getBoundsInScreen(rr); for (part in d.split('\n')) { val q = part.trim(); if (q.isNotEmpty()) { f.descs.add(q); f.tops.add(rr.top); f.rcs.add(rr) } } }   // Vietmap gộp "0 / km/h / 50" thành MỘT mô tả nhiều dòng
        if (f != null) {
            if (t.isNotEmpty()) {
                if (low.contains("instruction")) f.instr = t
                else if (low.contains("roadname")) f.road = t
                else if (low.contains("currentspeed")) f.spd = t
            } else {
                val r = Rect(); n.getBoundsInScreen(r)
                if (low.contains("imgdirection")) f.arrow = r
                else if (low.contains("speedsignlimit")) f.sign = r
            }
        }
        if (t.isNotEmpty()) out.add(if (id.isNotEmpty()) "$t  [$id]" else t)
        else if (d.isNotEmpty()) out.add("mô tả: $d" + (if (id.isNotEmpty()) "  [$id]" else "") + (if (f != null) Rect().also { n.getBoundsInScreen(it) }.let { "  @${it.left},${it.top} ${it.width()}x${it.height()}" } else ""))
        else if (id.isNotEmpty() && (n.className?.toString() ?: "").contains("Image")) out.add("hình [$id]")
        for (i in 0 until n.childCount) walk(n.getChild(i), out, f, depth + 1)
    }
}
