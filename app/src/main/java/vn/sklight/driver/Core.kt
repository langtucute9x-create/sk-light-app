package vn.sklight.driver

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

/** Màu và vài hàm dựng giao diện dùng chung (kiểu nền đen, xanh lá nhạt, chữ trắng). */
object Ui {
    const val GREEN = 0xFFA6F08F.toInt()
    const val AMBER = 0xFFFFC043.toInt()
    const val RED = 0xFFFF6A62.toInt()
    const val GRAY = 0xFFD6D8DC.toInt()
    const val MUTED = 0xFFB9BCC2.toInt()
    const val PINK = 0xFFFE2CAA.toInt()
    const val CARD = 0xFF161617.toInt()
    const val PANEL = 0xE618181A.toInt()
    const val LINE = 0x33FFFFFF
    const val WHITE = 0xFFFFFFFF.toInt()
    const val BLACK = 0xFF000000.toInt()

    fun levelColor(l: Int) = when (l) { 1, 4 -> GREEN; 2 -> AMBER; 3 -> RED; else -> GRAY }

    fun dp(c: Context, v: Float) = (v * c.resources.displayMetrics.density).roundToInt()

    fun bg(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius; if (strokeW > 0) setStroke(strokeW, stroke)
    }

    fun text(c: Context, s: String, size: Float, color: Int = WHITE, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    /** Nút viên thuốc. filled = nền trắng chữ đen, không thì viền mờ chữ trắng. */
    fun pill(c: Context, s: String, filled: Boolean = false, onClick: () -> Unit): Button = Button(c).apply {
        text = s; isAllCaps = false; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; stateListAnimator = null
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        setPadding(dp(c, 20f), 0, dp(c, 20f), 0)
        stylePill(this, filled)
        setOnClickListener { onClick() }
    }

    fun stylePill(b: Button, filled: Boolean, accent: Int = WHITE) {
        val r = dp(b.context, 26f).toFloat()
        if (filled) { b.background = bg(accent, r); b.setTextColor(BLACK) }
        else { b.background = bg(0xFF1B1B1D.toInt(), r, 0x55FFFFFF, dp(b.context, 1f)); b.setTextColor(WHITE) }
    }

    fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(CARD, dp(c, 20f).toFloat(), LINE, dp(c, 1f))
        setPadding(dp(c, 18f), dp(c, 14f), dp(c, 18f), dp(c, 14f))
    }

    /** Một dòng cài đặt: tên + mô tả bên trái, điều khiển bên phải. */
    fun row(c: Context, title: String, sub: String, control: View?): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(c, 56f)
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(c, title, 15f, WHITE, true))
        if (sub.isNotEmpty()) col.addView(text(c, sub, 12f, MUTED))
        addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (control != null) addView(control, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(c, 12f) })
    }

    fun soon(c: Context) = text(c, "Sắp có", 13f, MUTED, true).apply {
        background = bg(0, dp(c, 16f).toFloat(), 0x55FFFFFF, dp(c, 1f)); setPadding(dp(c, 14f), dp(c, 6f), dp(c, 14f), dp(c, 6f))
    }

    fun switch(c: Context, on: Boolean, onSet: (Boolean) -> Unit) = Switch(c).apply {
        isChecked = on
        val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(st, intArrayOf(WHITE, 0xFFCFCFD4.toInt()))
        trackTintList = ColorStateList(st, intArrayOf(GREEN, 0xFF55555A.toInt()))
        setOnCheckedChangeListener { _, v -> onSet(v) }
    }

    /** Ô chọn một trong nhiều: nút đang chọn nền trắng chữ đen. */
    fun seg(c: Context, labels: List<String>, sel: Int, onPick: (Int) -> Unit): LinearLayout {
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            background = bg(0xFF0A0A0B.toInt(), dp(c, 26f).toFloat(), 0x44FFFFFF, dp(c, 1f))
            setPadding(dp(c, 4f), dp(c, 4f), dp(c, 4f), dp(c, 4f))
        }
        val btns = ArrayList<Button>()
        fun paint(s: Int) = btns.forEachIndexed { i, b ->
            b.background = bg(if (i == s) WHITE else 0, dp(c, 22f).toFloat()); b.setTextColor(if (i == s) BLACK else WHITE)
        }
        labels.forEachIndexed { i, l ->
            val b = Button(c).apply {
                text = l; isAllCaps = false; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; stateListAnimator = null
                minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
                setPadding(dp(c, 16f), 0, dp(c, 16f), 0)
                setOnClickListener { paint(i); onPick(i) }
            }
            btns.add(b); box.addView(b, LinearLayout.LayoutParams(-2, dp(c, 44f)))
        }
        paint(sel)
        return box
    }
}

/** Thông số cân chỉnh và cài đặt, lưu trong SharedPreferences "skdriver". Cân chỉnh (chân trời, hướng, làn, độ cao, góc nhìn) lưu riêng cho từng nguồn hình. */
class Cfg(c: Context) {
    private val sp: SharedPreferences = c.getSharedPreferences("skdriver", Context.MODE_PRIVATE)
    @Volatile var src = sp.getInt("src", 3).let { if (it in 0..3) it else 3 }                  // nguồn hình: 0 camera sau điện thoại, 1 Wi-Fi MJPEG, 2 Wi-Fi RTSP, 3 camera tích hợp màn hình xe (uCarDvr)
    @Volatile var auto = sp.getBoolean("auto", true)         // tự chọn camera: uCarDvr nếu máy có, không thì tự dò Wi-Fi camera, không thấy thì dùng camera điện thoại
    @Volatile var url1 = sp.getString("url1", "") ?: ""      // địa chỉ luồng MJPEG
    @Volatile var url2 = sp.getString("url2", "") ?: ""      // địa chỉ luồng RTSP
    @Volatile var ankFmt = sp.getInt("ankFmt", 0)            // camera màn hình xe (uCarDvr): kiểu màu 0 NV21, 1 NV12, 2 I420
    @Volatile var horizon = 0.5f     // chân trời: 0 = mép trên hình, 1 = mép dưới
    @Volatile var vx = 0f            // hướng thẳng lệch khỏi giữa hình, tính theo bề rộng hình
    @Volatile var laneK = 1.4f       // nửa bề rộng làn (điểm ảnh) trên mỗi điểm ảnh dưới chân trời
    @Volatile var camH = 1.25f       // độ cao camera (m)
    @Volatile var vfov = 50f         // góc nhìn dọc (độ)
    @Volatile var front = 0f         // khoảng cách từ camera tới đầu xe mình (m): số mét báo ra tính từ đầu xe, không phải từ camera
    @Volatile var autoH = sp.getBoolean("autoH2", true)      // tự tinh chỉnh chân trời theo các ô tô thấy khi lái (0.8.3: mặc định bật, không ghi đè số người dùng căn)
    @Volatile var hoc = -1f          // chân trời đã học khi chạy, -1 chưa có
    fun luuHoc(h: Float) { hoc = h; sp.edit().putFloat(k("hoc"), h).apply() }
    @Volatile var gapSec = sp.getFloat("gap", 2f)            // khoảng cách tối thiểu theo giây
    @Volatile var gapMode = sp.getInt("gapMode", 0)          // 0 theo quy định (Thông tư 38/2024/TT-BGTVT, Điều 11), 1 theo số giây [gapSec]

    /**
     * Khoảng cách tối thiểu (m) ở tốc độ [kmh]; -1 = chưa tới tốc độ bắt đầu cảnh báo.
     * Theo quy định (đường khô ráo, tầm nhìn tốt): 60 km/h: 35 m; trên 60 đến 80: 55 m; trên 80 đến 100: 70 m; trên 100 đến 120: 100 m.
     * Dưới 60 km/h quy định không nêu số mét (người lái tự giữ), app dùng quy tắc số giây. Trên 120 km/h app giữ mức 100 m.
     */
    fun minDist(kmh: Float): Float = Rules.minDist(kmh, startKmh, gapMode, gapSec)
    @Volatile var startKmh = sp.getInt("startKmh", 40)       // bắt đầu cảnh báo từ tốc độ này
    @Volatile var beep = sp.getBoolean("beep", true)
    @Volatile var voice = sp.getBoolean("voice", true)       // 0.7.0: đọc cảnh báo bằng giọng tiếng Việt
    @Volatile var sens = sp.getInt("sens", 1).coerceIn(0, 2) // 0.7.0: mức báo "Gần": 0 sớm, 1 tiêu chuẩn, 2 muộn
    @Volatile var thermal = sp.getBoolean("thermal", true)
    @Volatile var roi = sp.getBoolean("roi", true)           // chỉ nhận diện dải giữa hình quanh chân trời (vật ở xa rõ hơn)
    @Volatile var tele = sp.getBoolean("tele", true)         // nhìn xa: xen kẽ một ô nhỏ quanh điểm cuối đường, giữ nguyên độ nét
    @Volatile var lan = sp.getInt("lan", 0).coerceIn(0, 2)      // 0.9.0: vạch làn xanh: 0 tự động theo sức máy, 1 luôn bật, 2 tắt
    @Volatile var lech = sp.getInt("lech", 50)               // 0.9.5: cảnh báo lệch làn từ tốc độ này, 0 = tắt
    @Volatile var alwaysBg = sp.getBoolean("alwaysBg", false) // điện thoại: luôn chạy nền. Tắt (mặc định) thì rời màn hình SK Driver quá 1 phút là tự dừng
    /** Máy là màn hình xe / Android box (không có pin), nhận cùng cách với SK Light: luôn chạy nền, không cần công tắc. */
    val isCar: Boolean = try {
        val b = c.applicationContext.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        b != null && !b.getBooleanExtra(android.os.BatteryManager.EXTRA_PRESENT, true)
    } catch (_: Throwable) { false }
    fun bgAlways() = isCar || alwaysBg
    @Volatile var link = sp.getBoolean("link", true)         // gửi mức cảnh báo sang SK Light
    @Volatile var gpu = sp.getBoolean("gpu", false)
    @Volatile var kinds = sp.getInt("kinds", 0x1F)           // bit theo Kind: 0 ô tô, 1 xe máy, 2 xe đạp, 3 người, 4 động vật

    // camera điện thoại giữ khóa cũ (không tiền tố) để bản đã cân chỉnh không mất
    private fun k(n: String) = if (src == 0) n else "s${src}_$n"
    init { load() }
    private fun load() {
        horizon = sp.getFloat(k("horizon"), 0.5f); vx = sp.getFloat(k("vx"), 0f); laneK = sp.getFloat(k("laneK"), 1.4f)
        camH = sp.getFloat(k("camH"), 1.25f); vfov = sp.getFloat(k("vfov"), 50f); front = sp.getFloat(k("front"), 0f); hoc = sp.getFloat(k("hoc"), -1f)
    }
    /** Đổi nguồn hình: lưu cân chỉnh của nguồn cũ rồi nạp cân chỉnh của nguồn mới. */
    fun switchSrc(n: Int) { if (n == src) return; save(); src = n; load(); sp.edit().putInt("src", n).apply() }
    val url get() = if (src == 1) url1 else if (src == 2) url2 else ""

    fun save() {
        sp.edit().putInt("src", src).putBoolean("auto", auto).putString("url1", url1).putString("url2", url2).putInt("ankFmt", ankFmt)
            .putFloat(k("horizon"), horizon).putFloat(k("vx"), vx).putFloat(k("laneK"), laneK).putFloat(k("camH"), camH).putFloat(k("vfov"), vfov).putFloat(k("front"), front).putBoolean("autoH2", autoH)
            .putFloat("gap", gapSec).putInt("gapMode", gapMode).putInt("startKmh", startKmh).putBoolean("beep", beep).putBoolean("thermal", thermal)
            .putBoolean("voice", voice).putInt("sens", sens)
            .putBoolean("gpu", gpu).putBoolean("link", link).putBoolean("alwaysBg", alwaysBg).putBoolean("roi", roi).putBoolean("tele", tele).putInt("lan", lan).putInt("lech", lech).putInt("kinds", kinds or 1).apply()
    }
}

/**
 * Các phép tính cảnh báo, tách riêng khỏi Android để có bài kiểm tra tự động (app/src/test). Sửa số ở đây thì sửa cả bài kiểm tra.
 */
object Rules {
    /**
     * Khoảng cách tối thiểu (m) ở tốc độ [kmh]; -1 = chưa tới tốc độ bắt đầu cảnh báo [startKmh].
     * [gapMode] 0 = theo quy định (Thông tư 38/2024/TT-BGTVT, Điều 11): 60 km/h: 35 m; trên 60 đến 80: 55 m; trên 80 đến 100: 70 m;
     * trên 100: 100 m (trên 120 app vẫn giữ 100 m). Dưới 60 km/h quy định không nêu số mét nên tính theo số giây [gapSec]. [gapMode] 1 = luôn theo số giây.
     */
    fun minDist(kmh: Float, startKmh: Int, gapMode: Int, gapSec: Float): Float {
        if (kmh < startKmh) return -1f
        if (gapMode == 0) {
            if (kmh > 100.5f) return 100f
            if (kmh > 80.5f) return 70f
            if (kmh > 60.5f) return 55f
            if (kmh >= 59.5f) return 35f
        }
        return kmh / 3.6f * gapSec
    }

    /**
     * Ngưỡng "Gần" (vàng) theo mức báo [sens]: 0 sớm +15%, 1 tiêu chuẩn đúng mức tối thiểu, 2 muộn -15% (0.9.6; trước là +30, +15, +5% nên báo cả khi còn đủ khoảng cách).
     * Không đổi mức tối thiểu hiện trên màn.
     */
    fun nearDist(minD: Float, sens: Int = 1): Float = minD * when (sens) { 0 -> 1.15f; 2 -> 0.85f; else -> 1f }

    /** Khoảng cách từ đầu xe mình tới vật: khoảng cách đo từ camera trừ phần từ camera tới đầu xe. Không xuống dưới 0,1 m; -1 giữ nguyên (không có vật). */
    fun fromBumper(distCam: Float, front: Float): Float = if (distCam < 0f) distCam else maxOf(0.1f, distCam - front)

    /** Kết quả tự căn từ một ô tô con đứng yên cách camera [distCam] mét: chân trời (0..1), góc nhìn dọc (độ), hướng thẳng, bề rộng làn. null nếu số lạ. */
    class AutoCal(val horizon: Float, val vfov: Float, val vx: Float, val laneK: Float)
    fun calFromCar(bottom: Float, widthPx: Float, centerX: Float, imgW: Float, imgH: Float, distCam: Float, camH: Float): AutoCal? {
        if (widthPx < 20f || distCam < 1f) return null
        val fpx = widthPx * distCam / 1.8f                      // bề ngang thật của ô tô con khoảng 1,8 m
        val vf = Math.toDegrees(2.0 * kotlin.math.atan((imgH / 2f / fpx).toDouble())).toFloat()
        val hz = (bottom - camH * fpx / distCam) / imgH
        val vx = (centerX - imgW / 2f) / imgW
        if (hz !in 0.15f..0.85f || vf !in 25f..100f || vx !in -0.25f..0.25f) return null
        return AutoCal(hz, vf, vx, (1.75f / camH).coerceIn(0.5f, 3f))   // làn rộng khoảng 3,5 m: nửa làn 1,75 m
    }

    /**
     * Vị trí đường chân trời (điểm ảnh từ mép trên hình) suy từ MỘT ô tô con nhìn từ sau: đáy khung [bottom], bề ngang khung [widthPx], bề ngang thật 1,8 m.
     * Từ distance = camH * f / (bottom - chân trời) = 1,8 * f / widthPx, tiêu cự f triệt tiêu: chân trời = bottom - camH * widthPx / 1,8.
     */
    fun horizonFromCar(bottom: Float, widthPx: Float, camH: Float): Float = bottom - camH * widthPx / 1.8f

    /** Mức cảnh báo: 0 không có vật, 1 an toàn, 2 gần, 3 quá gần, 4 chưa đủ tốc độ / chưa có GPS. [dist] < 0 = không có vật dẫn đầu. */
    /** 0.7.4: tốc độ dùng cho cảnh báo: tốc độ xe từ SK Light nếu có (>= 0), không thì GPS (-1 = chưa có). */
    fun pickSpeed(car: Int, gps: Float): Float = if (car >= 0) car.toFloat() else gps

    /** 0.7.4: đang lùi (số R) thì tạm dừng cảnh báo xe phía trước: mức 0, không đọc, không bíp, SK Light không nháy đèn. */
    fun levelDrive(dist: Float, minD: Float, sens: Int, reverse: Boolean, kmh: Float = 0f, cu: Int = 0): Int = if (reverse) 0 else level(dist, minD, sens, kmh, cu)

    /**
     * 0.9.6: đỏ (PHANH) chỉ khi thật sự sát: dưới [giayDo] giây theo tốc độ [kmh]. Gần hơn mức tối thiểu [minD] mà chưa sát thì vàng. Trước đây cứ dưới mức quy định (70 m ở 87 km/h) là hô
     * PHANH, trên cao tốc thành ra báo suốt. [cu] mức đang báo: nới thêm một chút để số đo rung quanh ngưỡng không báo đi báo lại.
     */
    fun level(dist: Float, minD: Float, sens: Int = 1, kmh: Float = 0f, cu: Int = 0): Int =
        if (dist < 0f) 0 else if (minD < 0f) 4 else if (dist < minOf(minD, kmh / 3.6f * giayDo(sens)) * (if (cu == 3) 1.1f else 1f)) 3
        else if (dist < nearDist(minD, sens) * (if (cu == 2 || cu == 3) 1.05f else 1f)) 2 else 1
    fun giayDo(sens: Int) = when (sens) { 0 -> 1.5f; 2 -> 1f; else -> 1.2f }

    /** Tiêu cự tính bằng điểm ảnh từ chiều cao hình và góc nhìn dọc (độ). */
    fun focalPx(imgH: Float, vfovDeg: Float): Float = (imgH / 2f) / kotlin.math.tan(Math.toRadians(vfovDeg / 2.0)).toFloat()

    /** Góc nhìn dọc mới để số đo đổi từ [cu] sang [moi] mét (cùng tính từ camera): số mét tỉ lệ thuận với tiêu cự. */
    fun vfovTheoMet(vfov: Float, cu: Float, moi: Float): Float =
        if (cu < 1f || moi < 1f) vfov else Math.toDegrees(2.0 * kotlin.math.atan(kotlin.math.tan(Math.toRadians(vfov / 2.0)) * cu / moi)).toFloat().coerceIn(25f, 100f)

    /** Khoảng cách (m) tới vật có đáy khung nằm dưới chân trời [belowPx] điểm ảnh; -1 khi đáy ở sát hoặc trên chân trời. */
    fun distance(camH: Float, focalPx: Float, belowPx: Float): Float = if (belowPx > 2f) camH * focalPx / belowPx else -1f
}

/** Nhóm vật thể mà mô hình (bộ COCO) nhận ra được. Cây cối và vật cản lạ không có trong mô hình. */
object Kind {
    val ALLOW = listOf("car", "truck", "bus", "motorcycle", "bicycle", "person", "dog", "cat", "horse", "cow", "sheep")
    val GROUPS = listOf("Ô tô", "Xe máy", "Xe đạp", "Người", "Động vật")
    fun of(name: String) = when (name) {
        "car", "truck", "bus" -> 0
        "motorcycle" -> 1
        "bicycle" -> 2
        "person" -> 3
        "dog", "cat", "horse", "cow", "sheep" -> 4
        else -> -1
    }
    fun label(name: String) = when (name) {
        "car" -> "Ô tô"; "truck" -> "Xe tải"; "bus" -> "Xe buýt"; "motorcycle" -> "Xe máy"; "bicycle" -> "Xe đạp"
        "person" -> "Người"; "dog" -> "Chó"; "cat" -> "Mèo"; "horse" -> "Ngựa"; "cow" -> "Bò"; "sheep" -> "Cừu"
        else -> name
    }
    fun warn(kind: Int) = when (kind) {
        2 -> "Quá gần xe đạp phía trước!"
        3 -> "Có người phía trước!"
        4 -> "Có động vật phía trước!"
        else -> "Quá gần! Giữ khoảng cách"
    }
}

class Box(val r: RectF, val name: String, val kind: Int, val score: Float, val dist: Float)

/** Kết quả một khung hình. Toạ độ theo điểm ảnh của [bmp]. Mức: 0 không có vật, 1 an toàn, 2 gần, 3 quá gần, 4 chưa đủ tốc độ hoặc chưa có GPS. */
class Frame(
    val bmp: Bitmap, val boxes: List<Box>, val lead: Box?, val dist: Float, val err: Float, val speed: Float, val minD: Float,
    val level: Int, val fps: Float, val inferMs: Float, val hy: Float, val vpx: Float, val laneK: Float, val hf: Float,
    val gpu: Boolean, val hot: Boolean, val startKmh: Int,
    val calib: Int = 0, val tele: RectF? = null, // tự kiểm tra cân chỉnh bằng bề ngang ô tô: 0 ổn / chưa đủ dữ liệu, 1 đang báo XA hơn thực tế, 2 đang báo GẦN hơn thực tế, 3 không nạp được bộ nhận diện (chỉ có hình)
    val limit: Int = 0, val limSrc: Int = 0, val over: Boolean = false, // 0.7.0: giới hạn tốc độ (0 chưa biết), nguồn 1 SK Light / 2 chọn tay / 3 bản đồ mở, đang quá tốc độ
    val sens: Int = 1,
    val spdCar: Boolean = false, val rev: Boolean = false, val turn: Int = 0, // 0.7.4: tốc độ lấy từ xe (SK Light / hộp CAN), đang lùi, xi nhan bit0 trái bit1 phải
    val toi: Float = Float.NaN, val som: Boolean = false, val lech: Int = 0, // lech: 1 đang lệch qua vạch trái, 2 phải (0.9.5); 0.8.5: xe trước đang lại gần bao nhiêu m/s (NaN chưa biết); mức báo này là do áp sát nhanh, khoảng cách thì chưa tới mức đó
)
