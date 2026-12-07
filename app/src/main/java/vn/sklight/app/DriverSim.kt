package vn.sklight.app

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/**
 * Mô phỏng cảnh báo khoảng cách ngay trong trang Khoảng cách: người dùng chọn một mức tốc độ của quy định, xe trước tự tiến lại gần rồi lùi xa, app tự tính mức như SK Driver
 * (mặc định của SK Driver: khoảng cách tối thiểu theo quy định, bắt đầu cảnh báo từ 40 km/h) rồi đưa vào đúng đường xử lý của tín hiệu thật
 * ([DriverLink.onSignal]) nên màu, khu nháy, kiểu nháy hiện đúng như cài đặt. Khi đang mô phỏng thì tín hiệu thật của SK Driver bị bỏ qua.
 */
object DriverSim {
    val on = mutableStateOf(false)
    val dist = mutableFloatStateOf(80f)        // mét tới xe trước
    val speed = mutableIntStateOf(80)          // km/h
    val real = mutableStateOf(true)            // có cho hộp đèn thật nháy theo không; tắt thì chỉ xem trên hình
    const val GAP = 2f
    const val START = 40

    private val h = Handler(Looper.getMainLooper())
    private var last = 0L
    private var n = 0
    private var t = 0f

    /** Bốn mức tốc độ theo quy định (Thông tư 38/2024, Điều 11) và khoảng cách tối thiểu tương ứng. */
    val BANDS = listOf(60 to 35, 80 to 55, 100 to 70, 120 to 100)

    /** Chạy mô phỏng ở một mức tốc độ của quy định. */
    fun play(kmh: Int) { speed.intValue = kmh; t = 0f; start() }

    /**
     * Khoảng cách tối thiểu ở tốc độ đang chọn (mét); -1 khi chưa tới tốc độ bắt đầu cảnh báo. Giống mặc định của SK Driver: theo quy định
     * (Thông tư 38/2024/TT-BGTVT, Điều 11): 60 km/h: 35 m; trên 60 đến 80: 55 m; trên 80 đến 100: 70 m; trên 100: 100 m; dưới 60 km/h tính 2 giây.
     */
    fun minD(): Float {
        val v = speed.intValue
        if (v < START) return -1f
        return if (v > 100) 100f else if (v > 80) 70f else if (v > 60) 55f else if (v == 60) 35f else v / 3.6f * GAP
    }
    /** Khoảng cách chuẩn ở tốc độ đang chọn, kể cả khi chưa tới tốc độ bắt đầu cảnh báo (khi đó tính 2 giây). */
    fun std(): Float { val m = minD(); return if (m > 0f) m else (speed.intValue / 3.6f * GAP).coerceAtLeast(5f) }

    /** "Gần": còn cách mức tối thiểu chưa tới 15% (ít nhất 5 m). */
    fun near(): Float { val m = minD(); return if (m < 0f) -1f else m + maxOf(5f, m * 0.15f) }
    /** Mức như SK Driver gửi: 1 an toàn, 2 gần, 3 quá gần, 4 chưa đủ tốc độ. */
    fun level(): Int { val m = minD(); val d = dist.floatValue; return if (m < 0f) 4 else if (d < m) 3 else if (d < near()) 2 else 1 }

    private val step = object : Runnable {
        override fun run() {
            if (!on.value) return
            val now = System.currentTimeMillis()
            val dt = ((now - last) / 1000f).coerceIn(0f, 0.2f); last = now
            Sim.travelled.floatValue += speed.intValue / 3.6f * dt
            // xe trước tự tiến lại gần rồi lùi xa (một vòng 12 giây) để lần lượt thấy An toàn, Gần, Quá gần
            t += dt
            val m = minD(); val hi = near() * 1.25f; val lo = m * 0.6f
            dist.floatValue = lo + (hi - lo) * (0.5f + 0.5f * kotlin.math.cos(2.0 * Math.PI * t / 12.0).toFloat())
            if (n++ % 4 == 0) DriverLink.onSignal(level(), dist.floatValue, 0L, 0L, true, minD())
            h.postDelayed(this, 40)
        }
    }

    fun start() {
        if (on.value) return
        Sim.stop()
        on.value = true; last = System.currentTimeMillis(); n = 0; t = 0f
        h.removeCallbacks(step); h.post(step)
    }

    fun stop() {
        if (!on.value) return
        on.value = false
        h.removeCallbacks(step)
        DriverLink.endSim()
    }
}
