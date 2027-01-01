package vn.sklight.app

import androidx.compose.runtime.mutableStateOf
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * 1.4.196: báo thời tiết khi lên xe. Vừa nối xong hộp đèn thì lấy thời tiết nơi đang đứng (vị trí GPS app đã lưu, làm tròn 2 số lẻ)
 * từ Open-Meteo (miễn phí, không cần khoá) rồi đọc thành tiếng. Mỗi 3 giờ đọc tối đa một lần. Chỉ đọc khi app để tiếng Việt.
 */
object Weather {
    val on = mutableStateOf(true)
    /** Hỏi thời tiết mà chưa có vị trí: iPhone xin phép ngay lúc này. */
    var xinViTri: () -> Unit = {}
    private var lastSay = 0L
    @Volatile private var busy = false

    fun load() { val p = may.kho("wx"); on.value = p.co("on", true); lastSay = p.soLon("last", 0L) }
    fun setOn(v: Boolean) { on.value = v; may.kho("wx").ghi { dat("on", v) } }

    fun onConnected() {
        if (!co(TinhNang.BAO_THOI_TIET) || !on.value || L.cur.intValue != 0) return
        if (gio() - lastSay < 3 * 3600_000L) return
        // 1.4.205: lấy số liệu song song với lời chào, nhưng chỉ đọc khi lời chào lên xe, lời chào mở máy và câu "Đã kết nối" đã đọc xong
        henGio.sau(2500) { if (S.connected.value) speak(false) }
    }

    /** Chờ cho tới khi không còn tiếng nào đang phát (liền hai lần kiểm tra, cách nhau 0,7 giây) rồi mới chạy [go]; quá 60 giây vẫn bận thì bỏ. */
    private fun whenIdle(deadline: Long, quiet: Int = 0, go: () -> Unit) {
        val busyNow = boDoc.talking || Cong.dangPhatTieng()
        if (!busyNow && quiet >= 1) { go(); return }
        if (gio() > deadline) return
        henGio.sau(700) { whenIdle(deadline, if (busyNow) 0 else quiet + 1, go) }
    }

    /** Lấy thời tiết rồi đọc. [asked] = người dùng vừa hỏi bằng giọng nói: thiếu vị trí / mất mạng thì nói rõ lý do. */
    fun speak(asked: Boolean) {
        if (busy) return
        if (S.lat.isNaN() || S.lon.isNaN()) { if (asked) xinViTri(); if (asked) henGio.sau(2500) { boDoc.say("Em chưa biết vị trí xe, anh bật định vị rồi thử lại", force = true) }; return }
        busy = true
        Act.chay {
            var text: String? = null
            try {
                val (sky, t, rain) = lay()
                text = "Thời tiết bây giờ: $sky, $t độ." + (if (rain >= 40) " Khả năng mưa trong 3 giờ tới là $rain phần trăm, anh nhớ mang ô." else "")
            } catch (_: Exception) {}
            busy = false
            val say = text ?: if (asked) "Em chưa lấy được thời tiết, anh kiểm tra mạng giúp em" else null
            if (say != null) {
                val go = {
                    boDoc.say(say, force = true)
                    if (text != null) { lastSay = gio(); may.kho("wx").ghi { dat("last", lastSay) } }
                }
                if (asked) henGio.sau(2500, go) else henGio.sau(0) { if (S.connected.value) whenIdle(gio() + 60_000L, 0, go) }
            }
        }
    }

    /** 1.4.201: thời tiết bây giờ ở vị trí xe, một câu ngắn, để đưa cho trợ lý AI trả lời. Null khi thiếu vị trí hoặc mất mạng. */
    suspend fun brief(): String? {
        if (S.lat.isNaN() || S.lon.isNaN()) return null
        return try {
            val (sky, t, rain) = lay()
            "$sky, $t độ, khả năng mưa 3 giờ tới $rain%"
        } catch (_: Exception) { null }
    }

    /** Trời thế nào, bao nhiêu độ, khả năng mưa 3 giờ tới (%). Vị trí chỉ gửi hai số lẻ (khoảng 1 km). */
    private suspend fun lay(): Triple<String, Int, Int> {
        val r = may.goi("https://api.open-meteo.com/v1/forecast?latitude=${hai(S.lat)}&longitude=${hai(S.lon)}&current=temperature_2m,weather_code&hourly=precipitation_probability&forecast_hours=3&timezone=auto", choMs = 6000)
        val j = Js.doc(r.chu); val cur = j.optJs("current") ?: throw Exception("thieu current")
        if (r.ma != 200 || !cur.has("temperature_2m")) throw Exception("HTTP ${r.ma}")
        var rain = 0
        for (x in j.optJs("hourly")?.optList("precipitation_probability").orEmpty()) rain = maxOf(rain, (x as? Number)?.toInt() ?: 0)
        return Triple(sky(cur.optInt("weather_code")), cur.optDouble("temperature_2m").roundToInt(), rain)
    }
    internal fun hai(v: Double): String { val n = (v * 100).roundToLong(); val a = abs(n); return (if (n < 0) "-" else "") + "${a / 100}." + (a % 100).toString().padStart(2, '0') }

    private fun sky(code: Int) = when (code) {
        0 -> "trời quang"; 1, 2 -> "trời ít mây"; 3 -> "trời nhiều mây"; 45, 48 -> "có sương mù"
        51, 53, 55, 56, 57 -> "mưa phùn"; 61, 80 -> "mưa nhẹ"; 63, 81 -> "mưa vừa"; 65, 82 -> "mưa to"
        95, 96, 99 -> "có dông"; 71, 73, 75, 77, 85, 86 -> "có tuyết"; else -> "trời nhiều mây"
    }
}
