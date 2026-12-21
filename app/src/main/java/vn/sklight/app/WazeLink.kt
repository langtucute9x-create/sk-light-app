package vn.sklight.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/**
 * Dữ liệu trực tiếp của Waze, lấy qua app SK Light Plus (Plus nối vào cổng dữ liệu của bản Waze có hỗ trợ, xem vn.sklight.plus.WazeMod).
 * Chính xác hơn đọc màn hình Waze: giới hạn tốc độ, cảnh báo camera / cấm vượt kèm khoảng cách, hướng rẽ và khoảng cách tới chỗ rẽ
 * đến thẳng từ Waze. Chỉ có ở bản CH Play khi máy cài SK Light Plus 1.2.0 trở lên VÀ một bản Waze có cổng dữ liệu; không có thì mục này ẩn.
 */
object WazeLink {
    /** Trạng thái Plus báo: -1 Plus chưa báo (Plus cũ / chưa nối) · 0 máy không có Waze hỗ trợ · 1 chưa cho phép · 2 đang nhận · 3 nối lỗi · 4 đang tắt */
    val state = mutableIntStateOf(-1)
    val label = mutableStateOf("")
    /** Tóm tắt số liệu mới nhất, cho thẻ trên màn hình Dẫn đường. */
    val info = mutableStateOf("")

    private val h = Handler(Looper.getMainLooper())
    @Volatile private var at = 0L
    private var navOn = false
    private val off = Runnable { if (navOn) { navOn = false; AlertBridge.onNavOff() } }

    /** Có số liệu Waze mới (trong 6 giây): bộ đọc màn hình bỏ qua Waze, giới hạn lấy từ đây. */
    fun fresh() = System.currentTimeMillis() - at < 6000
    /** Mục Waze có hiện trên app không. */
    fun present() = state.intValue > 0

    fun onState(st: Int, lbl: String) { h.post { state.intValue = st; label.value = lbl.ifEmpty { "Waze" }; if (st != 2) info.value = "" } }

    /** Plus vừa nối: bật / tắt theo cài đặt. */
    fun sync() = PlusLink.waze(S.wazeOn.value)

    /** Mở màn hình cho phép của Waze (qua Plus, vì Waze cấp quyền cho chính app Plus). */
    fun requestAccess(c: Context): Boolean = try {
        c.startActivity(Intent().setClassName(PlusLink.PKG, "vn.sklight.plus.WazeAccessActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: Exception) { false }

    // Bảng loại cảnh báo của Waze (mã "type" trong alerts): 1 cảnh sát, 2 camera tốc độ, 3 camera đèn đỏ, 4 nguy hiểm, 5 tai nạn, 6 kẹt xe,
    // 7 đường đóng, 8 đổi giới hạn, 9 cấm vượt ... (theo LacViet carlauncher; số 1–3 chắc chắn, các số sau cần đối chiếu khi chạy thật)
    private val ALERT_NAMES = mapOf(1 to "cảnh sát", 2 to "camera tốc độ", 3 to "camera đèn đỏ", 4 to "nguy hiểm", 5 to "tai nạn",
        6 to "kẹt xe", 7 to "đường đóng", 8 to "đổi giới hạn", 9 to "cấm vượt")

    /** Mã hướng rẽ của Waze ("turn") -> hướng của NavState. */
    private fun dir(t: Int): Char = when (t) {
        1 -> 'S'; 2, 4, 6, 11, 13, 15 -> 'L'; 3, 5, 7, 12, 14, 16 -> 'R'; 8, 20 -> 'U'; 10, 19 -> 'O'; 17 -> 'A'; else -> '?'
    }

    @Suppress("DEPRECATION")
    fun onData(b: Bundle?) {
        b ?: return
        if (!S.wazeOn.value) return
        at = System.currentTimeMillis()
        val lim = b.getInt("speed_limit", 0)
        if (lim in 5..150) Limit.setWaze(lim) else Limit.setWaze(0)
        // cảnh báo phía trước: camera tốc độ, camera đèn đỏ, cấm vượt trong khoảng "Báo camera khi còn" -> nháy đèn như biển đọc từ màn hình
        val names = ArrayList<String>()
        val alerts = try { b.getParcelableArray("alerts") } catch (_: Throwable) { null }
        alerts?.forEach { p ->
            val a = p as? Bundle ?: return@forEach
            val t = a.getInt("type", 0); val d = a.getInt("distance_m", -1)
            names.add("${ALERT_NAMES[t] ?: "loại $t"}${if (d >= 0) " $d m" else ""}")
            if (d < 0 || d > S.camDist.intValue) return@forEach
            when (t) { 2 -> AlertBridge.event(4); 3 -> AlertBridge.event(5); 9 -> AlertBridge.event(6) }
        }
        // chỉ đường
        val nav = b.getBoolean("navigating", false)
        val td = b.getInt("turn_distance_m", -1)
        if (nav && td >= 0) {
            val s = NavState()
            s.on = true; s.dir = dir(b.getInt("turn", 0)); s.distM = td; s.street = b.getString("next_street") ?: ""
            s.eta = b.getString("eta_clock") ?: ""; s.pkg = "com.waze"; s.time = at
            navOn = true
            AlertBridge.onNav(s)
            h.removeCallbacks(off); h.postDelayed(off, 8000)
        } else if (navOn) { h.removeCallbacks(off); off.run() }
        val sp = b.getInt("speed", -1)
        val txt = buildString {
            append("Tốc độ ${if (sp >= 0) "$sp km/h" else "-"}, giới hạn ${if (lim > 0) "$lim km/h" else "chưa có"}")
            if (b.getBoolean("avg_zone", false)) append(", đoạn đo tốc độ trung bình (nên đi ${b.getInt("avg_recommended_speed", 0)} km/h)")
            if (nav && td >= 0) append("\nRẽ sau $td m" + (b.getString("next_street")?.let { if (it.isNotEmpty()) " vào $it" else "" } ?: ""))
            if (names.isNotEmpty()) append("\nPhía trước: " + names.joinToString(", "))
        }
        h.post { info.value = txt }
    }
}
