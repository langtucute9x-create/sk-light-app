package vn.sklight.app

import androidx.compose.runtime.mutableStateOf

/**
 * 1.4.197: trợ lý AI, chỉ dùng khi người dùng gọi "SK ơi …". Không gọi thì lệnh chạy ngay trên máy như cũ, không tốn token, không chờ.
 * App không giữ khoá AI: chỉ hỏi SK Core qua cổng POST /api/public/sk-light-ai. Máy chủ trả {status:"ok", reply, command?};
 * command (nếu có) là một câu lệnh có sẵn, app chạy bằng Voice.run như người dùng vừa nói.
 */
object Ai {
    private const val URL_AI = "https://core.sklight.vn/api/public/sk-light-ai"
    val on = mutableStateOf(true)
    private val hist = ArrayList<Pair<String, String>>()      // vài lượt hỏi đáp gần nhất, chỉ giữ trong bộ nhớ
    private var histAt = 0L
    const val SESSION_MS = 10 * 60_000L              // 1.4.202: một cuộc hội thoại sống 10 phút kể từ lần trả lời hoặc lần bấm "Nói tiếp" gần nhất
    val live = mutableStateOf(false)                 // có hội thoại đang mở: hiện nút "Trợ lý AI" để quay lại khi lớp phủ đã ẩn
    var lastQ = ""; var lastA = ""
    fun active() = hist.isNotEmpty() && gio() - histAt <= SESSION_MS
    /** Bấm "Nói tiếp": gia hạn thêm 10 phút. */
    fun touch() { if (hist.isNotEmpty()) histAt = gio() }
    /** Hết 10 phút mà không nói tiếp: bỏ cuộc hội thoại, câu sau là hội thoại mới. */
    fun endIfExpired() { if (live.value && !active()) { hist.clear(); live.value = false; Voice.chat.clear() } }

    class Out(val reply: String, val command: String, val err: String)

    val deep = mutableStateOf(false)                 // 1.4.203: nút "Chuyên sâu": câu không phải lệnh có sẵn thì hỏi AI luôn, không cần gọi "SK ơi"
    fun load() { val p = may.kho("ai"); on.value = p.co("on", true); deep.value = p.co("deep", false) }
    fun setDeep(v: Boolean) { deep.value = v; may.kho("ai").ghi { dat("deep", v) } }
    fun reset() { hist.clear(); live.value = false; lastQ = ""; lastA = "" }
    fun leftSec(now: Long) = ((SESSION_MS - (now - histAt)) / 1000L).coerceAtLeast(0L)
    fun setOn(v: Boolean) { on.value = v; may.kho("ai").ghi { dat("on", v) } }

    /** 1.4.272: câu vừa trả lời trên máy. Đang trong hội thoại AI thì ghi lại để AI hiểu câu nói tiếp; ngoài hội thoại thì không mở hội thoại mới. */
    fun note(q: String, a: String) { if (active()) { hist.add(q to a); while (hist.size > 4) hist.removeAt(0) } }

    suspend fun ask(q: String): Out {
        try {
            val now = gio()
            if (now - histAt > SESSION_MS) hist.clear()
            val ids = Act.ids()
            // 1.4.201: hỏi về thời tiết thì đưa số liệu thật ở vị trí xe cho AI, nếu không AI không có gì để trả lời.
            val wx = if (Regex("thời tiết|trời (mưa|nắng|nóng|lạnh)|có mưa|mưa không|nhiệt độ|mang ô|nắng không", RegexOption.IGNORE_CASE).containsMatchIn(q)) Weather.brief() else null
            val ask = if (wx != null) "[Thời tiết bây giờ ở chỗ xe đang đứng: $wx] ${q.take(180)}" else q.take(300)
            val l = lich(now)
            val body = Js().put("action", "chat").put("device", ids.first).put("box", ids.second).put("master", ids.third).put("app", S.VER)
                .put("text", ask.take(300))
                .put("history", hist.map { (x, y) -> Js().put("q", x).put("a", y) })
                .put("ctx", Js().put("time", "${l.gio.toString().padStart(2, '0')}:${l.phut.toString().padStart(2, '0')}").put("connected", S.connected.value).put("car", S.isCar.value))
            val r = may.goi(URL_AI, body.toString(), choMs = 25000)
            if (r.ma == 404) return Out("", "", "Trợ lý AI chưa được bật trên máy chủ.")
            val j = try { Js.doc(r.chu) } catch (_: Exception) { return Out("", "", "Trợ lý AI đang bận, anh thử lại sau.") }
            val reply = j.optString("reply").trim()
            if (j.optString("status") != "ok" || reply.isEmpty()) return Out("", "", j.optString("message").ifBlank { "Trợ lý AI đang bận, anh thử lại sau." })
            hist.add(q to reply); while (hist.size > 4) hist.removeAt(0); histAt = now; lastQ = q; lastA = reply.take(600); live.value = true
            return Out(reply.take(600), j.optString("command").trim(), "")
        } catch (_: Exception) { return Out("", "", "Em chưa nối được mạng để hỏi trợ lý AI.") }
    }
}
