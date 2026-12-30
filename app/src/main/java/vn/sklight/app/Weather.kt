package vn.sklight.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 1.4.196: báo thời tiết khi lên xe. Vừa nối xong hộp đèn thì lấy thời tiết nơi đang đứng (vị trí GPS app đã lưu, làm tròn 2 số lẻ)
 * từ Open-Meteo (miễn phí, không cần khoá) rồi đọc thành tiếng. Mỗi 3 giờ đọc tối đa một lần. Chỉ đọc khi app để tiếng Việt.
 */
object Weather {
    val on = mutableStateOf(true)
    private val h = Handler(Looper.getMainLooper())
    private var lastSay = 0L
    @Volatile private var busy = false

    fun load(c: Context) { val p = c.getSharedPreferences("wx", 0); on.value = p.getBoolean("on", true); lastSay = p.getLong("last", 0L) }
    fun setOn(c: Context, v: Boolean) { on.value = v; c.getSharedPreferences("wx", 0).edit().putBoolean("on", v).apply() }

    fun onConnected(c: Context) {
        if (!co(TinhNang.BAO_THOI_TIET) || !on.value || L.cur.intValue != 0) return
        if (System.currentTimeMillis() - lastSay < 3 * 3600_000L) return
        // 1.4.205: lấy số liệu song song với lời chào, nhưng chỉ đọc khi lời chào lên xe, lời chào mở máy và câu "Đã kết nối" đã đọc xong
        h.postDelayed({ if (S.connected.value) speak(c, false) }, 2500)
    }

    /** Chờ cho tới khi không còn tiếng nào đang phát (liền hai lần kiểm tra, cách nhau 0,7 giây) rồi mới chạy [go]; quá 60 giây vẫn bận thì bỏ. */
    private fun whenIdle(deadline: Long, quiet: Int = 0, go: () -> Unit) {
        val busyNow = Speaker.talking || Greet.playing()
        if (!busyNow && quiet >= 1) { go(); return }
        if (System.currentTimeMillis() > deadline) return
        h.postDelayed({ whenIdle(deadline, if (busyNow) 0 else quiet + 1, go) }, 700)
    }

    /** Lấy thời tiết rồi đọc. [asked] = người dùng vừa hỏi bằng giọng nói: thiếu vị trí / mất mạng thì nói rõ lý do. */
    fun speak(c: Context, asked: Boolean) {
        val app = c.applicationContext
        if (busy) return
        if (S.lat.isNaN() || S.lon.isNaN()) { if (asked) h.postDelayed({ Speaker.say(app, "Em chưa biết vị trí xe, anh bật định vị rồi thử lại", force = true) }, 2500); return }
        busy = true
        Thread {
            var text: String? = null
            try {
                val u = URL("https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code&hourly=precipitation_probability&forecast_hours=3&timezone=auto".format(java.util.Locale.US, S.lat, S.lon))
                val cn = u.openConnection() as HttpURLConnection
                cn.connectTimeout = 6000; cn.readTimeout = 6000
                val j = JSONObject(cn.inputStream.bufferedReader().use { it.readText() })
                val cur = j.getJSONObject("current")
                val t = Math.round(cur.getDouble("temperature_2m")).toInt()
                val sky = sky(cur.getInt("weather_code"))
                var rain = 0
                j.optJSONObject("hourly")?.optJSONArray("precipitation_probability")?.let { a -> for (i in 0 until a.length()) rain = maxOf(rain, a.optInt(i, 0)) }
                text = "Thời tiết bây giờ: $sky, $t độ." + (if (rain >= 40) " Khả năng mưa trong 3 giờ tới là $rain phần trăm, anh nhớ mang ô." else "")
            } catch (_: Exception) {}
            busy = false
            val say = text ?: if (asked) "Em chưa lấy được thời tiết, anh kiểm tra mạng giúp em" else null
            if (say != null) {
                val go = {
                    Speaker.say(app, say, force = true)
                    if (text != null) { lastSay = System.currentTimeMillis(); app.getSharedPreferences("wx", 0).edit().putLong("last", lastSay).apply() }
                }
                if (asked) h.postDelayed(go, 2500) else h.post { if (S.connected.value) whenIdle(System.currentTimeMillis() + 60_000L, 0, go) }
            }
        }.start()
    }

    /** 1.4.201: thời tiết bây giờ ở vị trí xe, một câu ngắn, để đưa cho trợ lý AI trả lời. Gọi ở luồng nền. Null khi thiếu vị trí hoặc mất mạng. */
    fun brief(): String? {
        if (S.lat.isNaN() || S.lon.isNaN()) return null
        return try {
            val u = URL("https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code&hourly=precipitation_probability&forecast_hours=3&timezone=auto".format(java.util.Locale.US, S.lat, S.lon))
            val cn = u.openConnection() as HttpURLConnection
            cn.connectTimeout = 5000; cn.readTimeout = 5000
            val j = JSONObject(cn.inputStream.bufferedReader().use { it.readText() })
            val cur = j.getJSONObject("current")
            var rain = 0
            j.optJSONObject("hourly")?.optJSONArray("precipitation_probability")?.let { a -> for (i in 0 until a.length()) rain = maxOf(rain, a.optInt(i, 0)) }
            "${sky(cur.getInt("weather_code"))}, ${Math.round(cur.getDouble("temperature_2m")).toInt()} độ, khả năng mưa 3 giờ tới $rain%"
        } catch (_: Exception) { null }
    }

    private fun sky(code: Int) = when (code) {
        0 -> "trời quang"; 1, 2 -> "trời ít mây"; 3 -> "trời nhiều mây"; 45, 48 -> "có sương mù"
        51, 53, 55, 56, 57 -> "mưa phùn"; 61, 80 -> "mưa nhẹ"; 63, 81 -> "mưa vừa"; 65, 82 -> "mưa to"
        95, 96, 99 -> "có dông"; 71, 73, 75, 77, 85, 86 -> "có tuyết"; else -> "trời nhiều mây"
    }
}
