package vn.sklight.app

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.getValue
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Ra lệnh bằng giọng nói, không dùng AI: bộ nhận giọng nói có sẵn của máy đổi lời nói thành chữ,
 * rồi so với bảng lệnh cố định. Trạng thái (S.voiceState): 0 ẩn, 1 đang nghe, 2 đã làm, 3 chưa có lệnh,
 * 4 bảng câu lệnh, 5 máy chưa có bộ nhận giọng nói, 6 lỗi.
 */
object Voice {
    private var sr: SpeechRecognizer? = null
    private val h = Handler(Looper.getMainLooper())
    private var gen = 0                              // lượt nghe hiện tại; trả lời của lượt cũ bị bỏ qua
    val phase = mutableIntStateOf(0)                 // 0 đang mở micro, 1 sẵn sàng nghe, 2 đang nghe thấy tiếng, 3 đang xử lý
    val level = mutableFloatStateOf(0f)              // độ lớn tiếng thu được, 0..1
    var engine = ""                                  // gói của bộ nhận giọng nói đang dùng (để báo khi lỗi)
    private val mutedStreams = ArrayList<Int>()      // các luồng âm thanh app đang tạm tắt tiếng trong lúc nghe
    @Volatile var mutedAt = 0L                       // lúc app tạm tắt tiếng gần nhất (Speaker kiểm lại trước khi đọc câu trả lời)

    /**
     * 1.4.179 (lỗi 01/12/2026: bấm mic ra lệnh thì câu trả lời không ra tiếng / bị lỗi trên màn xe): có màn xe bật lại tiếng chậm
     * hoặc bỏ qua lệnh bật lại. Trước khi đọc: nếu luồng nhạc vẫn đang tắt tiếng do chính app tắt trong 60 giây qua thì bật lại thêm lần nữa.
     */
    fun ensureSound() {
        if (System.currentTimeMillis() - mutedAt > 60000L) return
        try {
            val am = SA.app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            for (st in intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM)) try { if (am.isStreamMute(st)) am.adjustStreamVolume(st, AudioManager.ADJUST_UNMUTE, 0) } catch (_: Exception) {}
        } catch (_: Exception) {}
    }

    /**
     * Tắt tiếng "tinh tinh" của bộ nhận giọng nói: bộ nhận không có cách tắt riêng, nên app tạm tắt tiếng luồng nhạc
     * và luồng hệ thống từ lúc bắt đầu nghe tới khi có kết quả. Chỉ đụng tới luồng đang có tiếng, xong thì bật lại đúng các luồng đó.
     */
    private fun quiet(on: Boolean) {
        try {
            val am = SA.app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (on) {
                if (!S.voiceQuiet.value || mutedStreams.isNotEmpty()) return
                for (st in intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_SYSTEM)) {
                    try { if (!am.isStreamMute(st)) { am.adjustStreamVolume(st, AudioManager.ADJUST_MUTE, 0); mutedStreams.add(st); mutedAt = System.currentTimeMillis(); saveMuted() } } catch (e: Exception) {}
                }
            } else {
                for (st in mutedStreams) try { am.adjustStreamVolume(st, AudioManager.ADJUST_UNMUTE, 0) } catch (e: Exception) {}
                mutedStreams.clear(); saveMuted()
            }
        } catch (e: Exception) {}
    }

    // 1.4.263: nhớ các luồng đang tạm tắt tiếng; app bị tắt giữa lúc nghe thì lần mở sau bật tiếng lại (trước đây nhạc và lời dẫn đường có thể kẹt tắt tiếng)
    private fun saveMuted() { try { SA.app.getSharedPreferences("sklight", Context.MODE_PRIVATE).edit().putString("voiceMuted", mutedStreams.joinToString(",")).apply() } catch (e: Exception) {} }
    fun unstick(c: Context) {
        try {
            val p = c.getSharedPreferences("sklight", Context.MODE_PRIVATE)
            val v = (p.getString("voiceMuted", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }
            if (v.isEmpty()) return
            val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            for (st in v) try { am.adjustStreamVolume(st, AudioManager.ADJUST_UNMUTE, 0) } catch (e: Exception) {}
            p.edit().remove("voiceMuted").apply()
        } catch (e: Exception) {}
    }

    /** Có kết quả: chờ tiếng báo kết thúc của bộ nhận trôi qua rồi mới bật tiếng lại và xử lý (để câu trả lời nghe được). */
    private fun settle(my: Int, block: () -> Unit) {
        if (mutedStreams.isEmpty()) { block(); return }
        h.postDelayed({ quiet(false); h.postDelayed({ ensureSound(); if (my == gen) block() }, 300) }, 350)
    }

    // 1.4.197: gọi "SK ơi …" thì câu nào không phải lệnh có sẵn sẽ hỏi trợ lý AI (xem Ai.kt). Bộ nhận hay nghe "SK" thành "ét ca / ếch ca".
    private val WAKE = Regex("^\\s*(?:s\\.?\\s?k\\.?|[eéẹ]t\\s?ca|[eếé]ch\\s?ca|[eé]t\\s?k|ếch\\s?k|sờ\\s?ca|esk|essay)\\s*ơi[\\s,.!?]*", RegexOption.IGNORE_CASE)
    private var aiUntil = 0L                         // vừa gọi "SK ơi" trống hoặc bấm "Nói tiếp": câu kế tiếp cũng tính là hỏi trợ lý
    /** Phần còn lại của câu sau lời gọi "SK ơi"; null nếu câu không mở đầu bằng lời gọi. */
    fun wake(t: String): String? = WAKE.find(t)?.let { t.substring(it.range.last + 1).trim() }
    fun talkMore(c: Context) { Ai.touch(); aiUntil = System.currentTimeMillis() + 25000L; start(c) }
    /** 1.4.202: quay lại cuộc hội thoại AI đang mở (lớp phủ đã ẩn để thao tác app): hiện lại câu trả lời gần nhất kèm nút "Nói tiếp". */
    fun resume() { if (Ai.active()) { Ai.touch(); show(7, Ai.lastQ, Ai.lastA, keep = false) } else Ai.endIfExpired() }
    // 1.4.203: lớp phủ giọng nói thành khung chat: giữ các lượt hỏi đáp (lệnh đèn và AI) để hiện dạng bong bóng
    class Msg(val id: Int, val user: Boolean, val text: String, val tag: String)
    val chat = mutableStateListOf<Msg>()
    private var chatSeq = 0
    private var chatAt = 0L
    private fun log(user: Boolean, text: String, tag: String = "") {
        val now = System.currentTimeMillis()
        if (now - chatAt > Ai.SESSION_MS && !Ai.active()) chat.clear()
        chatAt = now
        chat.add(Msg(++chatSeq, user, text, tag)); while (chat.size > 24) chat.removeAt(0)
    }
    /** Nút "Hội thoại mới": bỏ cuộc hội thoại đang mở, AI không nhớ các câu cũ nữa. */
    fun fresh() { Ai.reset(); chat.clear() }
    /** Bấm micro trong khung chat: nghe câu kế tiếp, đang có hội thoại thì gia hạn 10 phút. */
    fun mic(c: Context) { Ai.touch(); start(c) }
    /** 1.4.204: dừng nghe nhưng giữ khung chat mở (trạng thái 8 = khung chat đang rảnh). Bấm micro lúc đang nghe, hoặc im lặng khi đang có hội thoại. */
    fun pause() {
        gen++
        h.removeCallbacksAndMessages(null)
        try { sr?.cancel(); sr?.destroy() } catch (_: Exception) {}
        sr = null
        quiet(false)
        phase.intValue = 0; level.floatValue = 0f
        S.voiceHeard.value = ""; S.voiceState.intValue = 8; S.voiceTick.intValue++
    }
    private fun closeOrPause() { if (chat.isNotEmpty()) pause() else close() }

    private fun askAi(c: Context, heard: String, q: String) {
        if (q.isBlank()) { aiUntil = System.currentTimeMillis() + 25000L; after = 1; answer(c, heard, "Dạ, em nghe"); return }
        // tắt trợ lý AI: lời gọi "SK ơi" chỉ bị bỏ đi, phần còn lại chạy như câu lệnh thường
        if (!Ai.on.value) { val m = run(q); if (m != null) answer(c, heard, m) else { show(3, heard); Speaker.say(c, "Em chưa có lệnh này") }; return }
        h.removeCallbacksAndMessages(null)
        try { sr?.cancel(); sr?.destroy() } catch (_: Exception) {}
        sr = null; quiet(false)
        val my = ++gen
        show(1, heard); phase.intValue = 3
        Thread {
            val o = Ai.ask(q)
            h.post {
                if (my != gen) return@post
                if (o.err.isNotEmpty()) {
                    // không hỏi được AI (mất mạng, máy chủ chưa bật): câu là lệnh có sẵn thì vẫn làm
                    val m = run(q)
                    if (m != null) answer(c, heard, m) else { log(true, heard); log(false, o.err, "AI chuyên sâu"); show(6, msg = o.err); Speaker.say(c, o.err) }
                    return@post
                }
                val lam = if (o.command.isNotEmpty()) try { run(o.command) } catch (_: Exception) { null } else null
                val dap = if (lam != null && KHONG_CO in lam) KHONG_CO else o.reply          // AI không biết bản này thiếu gì: đừng nói "đã bật" thứ không có
                show(7, heard, dap)
                val hold = 6000L + if (S.voiceReply.value) 0L else dap.length * 60L
                Speaker.say(c, dap, then = { h.postDelayed({ if (my == gen && S.voiceState.intValue == 7) S.voiceState.intValue = 0 }, hold) })
            }
        }.start()
    }

    private fun results(c: Context, list: List<String>) {
        val ai = System.currentTimeMillis() < aiUntil; aiUntil = 0L
        // câu hỏi / lệnh về tính năng bản này không có: trả lời thẳng, không để AI hướng dẫn mục không có. Câu ghép nhiều lệnh thì xét từng lệnh ở appCmd
        // chỉ xét câu nghe đúng nhất, câu đoán thêm hay lẫn chữ
        list.firstOrNull()?.let { s -> val q = wake(s) ?: s; if (!cauDungDuoc(q) && !NOI.containsMatchIn(q.lowercase())) { Ai.note(q, KHONG_CO); answer(c, s, KHONG_CO); return } }
        // 15/12/2026: hội thoại cảnh báo / giới thiệu tính năng chạy trên máy, không cần Chuyên sâu (Hoi.kt). Đi trước AI để câu trả lời "kiểu 2" không bị gửi lên AI.
        Hoi.handle(list.map { wake(it) ?: it }.filter { it.isNotBlank() })?.let { (q, m) -> answer(c, list.firstOrNull { (wake(it) ?: it) == q } ?: q, m); return }
        // 1.4.272: câu hay hỏi về cách dùng app trả lời ngay trên máy, khỏi tốn lượt AI (HoiDap.kt)
        for (s in list) { val q = wake(s) ?: s; HoiDap.traLoi(q, Cong.ban)?.let { Ai.note(q, it); answer(c, s, it); return } }
        for (s in list) { val q = wake(s); if (q != null) {
            // "SK ơi bật đèn": lệnh ngắn rõ ràng thì chạy trên máy trước; chưa nối hộp thì để AI trả lời như cũ
            if (S.connected.value && HoiDap.lenhNgan(q)) { val m = run(q); if (m != null) { answer(c, s, m); return } }
            askAi(c, s, q); return
        } }
        if (ai && list.isNotEmpty()) { askAi(c, list[0], list[0]); return }
        // 1.4.207: đang trong hội thoại AI (10 phút) mà nói tiếp thì vẫn hỏi AI, không bắt gọi "SK ơi" lại. Câu hỏi / câu dài đi thẳng tới AI
        // (không để bộ nhận lệnh trên máy nuốt mất); câu ngắn kiểu lệnh ("bật đèn") vẫn chạy ngay trên máy, không chạy được thì mới hỏi AI.
        if (list.isNotEmpty() && Ai.on.value && (Ai.active() || Ai.deep.value)) {
            val t = list[0].trim().lowercase()
            val words = t.split(Regex("\\s+")).size
            val ask = Regex("(gì|nào|sao|không|hả|nhỉ|thế|vậy|ở đâu|bao nhiêu|tại sao|làm sao|giúp|gợi ý|hướng dẫn|cách|là gì|có thể)").containsMatchIn(t)
            if ((Ai.active() && (words > 3 || ask)) || (Ai.deep.value && ask)) { askAi(c, list[0], list[0]); return }
        }
        for (cand in list) { val m = run(cand); if (m != null) { answer(c, cand, m); return } }
        if (list.isEmpty()) closeOrPause()          // 1.4.199: không nghe thấy câu nào thì tự ẩn, không giữ bảng "Không nghe thấy câu lệnh"
        // 1.4.203: bật "Chuyên sâu" hoặc đang trong hội thoại AI thì câu không phải lệnh có sẵn đi thẳng tới AI
        else if (Ai.on.value && (Ai.deep.value || Ai.active())) askAi(c, list[0], list[0])
        else { show(3, list[0]); Speaker.say(c, "Em chưa có lệnh này") }
    }

    // tên dài đứng trước để "xanh lá" không bị hiểu thành "xanh". Tên màu theo tờ "Hướng dẫn điều khiển giọng nói" của SK:
    // "xanh lam" = xanh dương đậm, "xanh da trời" = xanh nhạt.
    private val COLORS: List<Triple<List<String>, Int, String>> = listOf(
        Triple(listOf("xanh lá", "xanh lục", "lá cây"), 0x41E01F, "xanh lá"),
        Triple(listOf("xanh da trời", "xanh ngọc", "xanh nhạt"), 0x17F4EA, "xanh da trời"),
        Triple(listOf("xanh lam", "xanh dương", "xanh biển", "xanh nước biển", "xanh"), 0x4E78FF, "xanh lam"),
        Triple(listOf("đỏ"), 0xFF2A48, "đỏ"), Triple(listOf("cam"), 0xFF7A1A, "cam"), Triple(listOf("vàng"), 0xFFE114, "vàng"),
        Triple(listOf("tím"), 0x8A00FF, "tím"), Triple(listOf("trắng"), 0xFFFFFF, "trắng"), Triple(listOf("hồng"), 0xFE2CAA, "hồng")
    )

    /** Mục 3 của tờ hướng dẫn: số gọi ("chế độ một"), id hiệu ứng của hộp, các tên gọi. Tờ hướng dẫn không có số mười. */
    private val GUIDE: List<Triple<List<String>, Int, List<String>>> = listOf(
        Triple(listOf("một", "1"), 6, listOf("thể thao")),
        Triple(listOf("hai", "2"), 7, listOf("ma thuật")),
        Triple(listOf("ba", "3"), 13, listOf("đuôi sao chổi", "sao chổi")),
        Triple(listOf("bốn", "4", "tư"), 15, listOf("xuân về hoa nở", "xuân về")),
        Triple(listOf("năm", "5"), 18, listOf("khúc tình ca mùa đông", "tình ca mùa đông")),
        Triple(listOf("sáu", "6"), 19, listOf("nhảy theo nhạc")),
        Triple(listOf("bảy", "bẩy", "7"), 52, listOf("mây trôi nước chảy", "mây trôi")),
        Triple(listOf("tám", "8"), 53, listOf("xếp chồng")),
        Triple(listOf("chín", "9"), 50, listOf("nhịp điệu năng động")),
        Triple(listOf("mười một", "11"), 12, listOf("cuộn đủ màu")),
        Triple(listOf("mười hai", "12"), 51, listOf("chiếu sáng năng động"))
    )

    /** Việc cần làm sau khi đọc xong câu trả lời: 0 không, 1 nghe tiếp (vừa được gọi tên), 2 đóng thẻ, 3 đổi giọng đọc. */
    var after = 0

    private val DIGIT = mapOf("không" to 0, "một" to 1, "mốt" to 1, "hai" to 2, "ba" to 3, "bốn" to 4, "tư" to 4, "năm" to 5, "lăm" to 5,
        "sáu" to 6, "bảy" to 7, "bẩy" to 7, "tám" to 8, "chín" to 9)

    /** Đọc số ở đầu danh sách chữ: "12", "mười hai", "hai mươi mốt"… Trả về null nếu không phải số. */
    private fun viNum(w: List<String>): Int? {
        if (w.isEmpty()) return null
        w[0].toIntOrNull()?.let { return it }
        if (w[0] == "mười") return 10 + (w.getOrNull(1)?.let { DIGIT[it] } ?: 0)
        if (w[0] == "nửa" || w[0] == "một nửa") return 50
        if (w[0] == "trăm") return 100
        val d = DIGIT[w[0]] ?: return null
        if (w.getOrNull(1) == "trăm") return d * 100
        if (w.getOrNull(1) == "mươi" || w.getOrNull(1) == "chục") return d * 10 + (w.getOrNull(2)?.let { DIGIT[it] } ?: 0)
        return d
    }

    /** Từ đệm hay chen giữa chữ khóa và con số: "độ sáng CÒN 30", "giảm độ sáng XUỐNG 30%", "tốc độ chạy LÊN MỨC 8". */
    private val FILL = setOf("còn", "xuống", "lên", "về", "thành", "bằng", "mức", "ở", "đến", "tới", "khoảng", "là", "để", "đặt", "cho", "thêm",
        "số", "chừng", "tầm", "lại", "đi", "đèn", "chạy", "của", "khoảng chừng", "tầm khoảng", "giúp", "em", "anh", "chị", "nhé", "nha", "ạ")

    /** Số đứng sau chữ khóa [key] trong [t] (bỏ qua các từ đệm), ví dụ "chỉnh độ sáng còn 30%" → 30. */
    private fun numNear(t: String, key: String): Int? {
        var i = t.indexOf(key)
        while (i >= 0) {
            val w = t.substring(i + key.length).trim().split(' ').filter { it.isNotEmpty() }
            var j = 0
            while (j < w.size && j < 5 && w[j] in FILL) j++
            if (j < w.size) viNum(w.subList(j, w.size))?.let { return it }
            i = t.indexOf(key, i + key.length)
        }
        return null
    }

    /** "chế độ 15", "bật chế độ số mười lăm", "đổi hiệu ứng 20": chọn chế độ theo số in trên ô. */
    private fun modeByNumber(t: String): Effect? {
        val m = Regex("(?:chế độ|hiệu ứng)(?: số)? (.+)$").find(t) ?: return null
        val n = viNum(m.groupValues[1].split(' ')) ?: return null
        return Effects.byNum(n)
    }

    /** [word] xuất hiện trong [t] thành cụm từ riêng (không dính vào chữ khác). */
    private fun has(t: String, word: String) = Regex("(^|\\s)" + Regex.escape(word) + "(\\s|$)").containsMatchIn(t)

    private fun pick(e: Effect): String { S.pickEffect(e); return "Em đã chuyển sang chế độ ${e.name} rồi" }

    /** Bỏ dấu tiếng Việt, để so tên khi máy nghe sai dấu hoặc sai chữ gần âm ("cuộn" thành "quận", "cuốn"). */
    private fun fold(x: String): String =
        java.text.Normalizer.normalize(x.lowercase().replace('đ', 'd'), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ").trim()

    private fun lev(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    /**
     * Tìm chế độ có tên gần giống nhất với một cụm trong câu [t] (so không dấu, cho sai tối đa khoảng 1/4 số chữ).
     * Chỉ xét tên dài từ 6 chữ cái trở lên để không bắt nhầm các từ ngắn.
     */
    private fun fuzzyMode(t: String): Effect? {
        val words = fold(t).split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        // có chữ "chế độ" / "hiệu ứng" thì cho sai nhiều hơn một chút
        val joined = words.joinToString(" ")
        val limit = if (joined.contains("che do") || joined.contains("hieu ung")) 0.26f else 0.2f
        val cands = ArrayList<Pair<String, Effect>>()
        for (g in GUIDE) Effects.byId(g.second)?.let { e -> for (n in g.third) cands.add(fold(n) to e) }
        for (e in Effects.all) cands.add(fold(e.name) to e)
        var best: Effect? = null; var bestScore = 1f; var bestLen = 0
        for ((name, e) in cands) {
            if (name.replace(" ", "").length < 6) continue
            val k = name.split(" ").size
            for (n in listOf(k, k - 1, k + 1)) {
                if (n < 1 || n > words.size) continue
                for (i in 0..words.size - n) {
                    val w = words.subList(i, i + n).joinToString(" ")
                    val d = lev(w, name)
                    val score = d.toFloat() / name.length
                    if (d <= 3 && score <= limit && (score < bestScore || (score == bestScore && name.length > bestLen))) { best = e; bestScore = score; bestLen = name.length }
                }
            }
        }
        return best
    }
    private fun zn(z: Int) = when (z) { 1 -> " khu vực 1"; 2 -> " khu vực 2"; 0 -> " cả xe"; else -> "" }
    /** Độ sáng hiện tại của khu vực [z] (-1 = khu vực đang chọn trong trang Đèn). */
    private fun curBri(z: Int) = if (S.txt.value) Tx.bri[if (z > 0 && Tx.split.value) z else Tx.zone.intValue] * 100 / 9 else when {
        z > 0 && S.zone.intValue == 0 -> S.bri[0]
        z == 0 && S.zone.intValue != 0 -> maxOf(S.bri[1], S.bri[2])      // hai khu đang đặt riêng: bri[0] là số cũ, lấy khu sáng hơn làm mốc
        else -> S.bri[if (z >= 0) z else S.zone.intValue]
    }
    private fun bright(v: Int, z: Int): String {
        if (S.txt.value) {      // hộp ATW / RCH: độ sáng 1..9 (Tx.kt), khu vực theo Tx.zone
            if (z > 0 && !Tx.split.value) Tx.setSplit(true)
            if (z >= 0) Tx.zone.intValue = if (Tx.split.value) z else 0
            Tx.bright(((v * 9 + 50) / 100).coerceIn(1, 9))
            return "Em đã chỉnh độ sáng${zn(z)} $v% rồi"
        }
        if (z >= 0 && z != S.zone.intValue) {
            if (z != 0 && S.zone.intValue == 0) { S.bri[1] = S.bri[0]; S.bri[2] = S.bri[0] }      // đang đồng nhất: khu vực còn lại giữ mức đang sáng
            S.zone.intValue = z
        }
        S.setBright(v)
        return "Em đã chỉnh độ sáng${zn(z)} $v% rồi"
    }
    private fun speed(v: Int): String {
        if (S.txt.value) { Tx.setRgbSpeed(v); Tx.setFlowSpeed((v + 1) / 2); return "Em đã chỉnh tốc độ $v rồi" }      // hộp ATW / RCH: tốc độ đổi màu 1..10, tốc độ dòng chạy 1..5
        S.setSpeed(v); return "Em đã chỉnh tốc độ $v rồi"
    }
    private fun curSpeed() = if (S.txt.value) Tx.rgbSpeed.intValue else S.speed.intValue

    /** Thực hiện câu lệnh. Trả về câu trả lời (hiện trên thẻ và đọc thành tiếng), hoặc null nếu không có lệnh này. So trên chữ CÓ DẤU. */
    private val NOI = Regex("\\s+(?:và|rồi|sau đó|đồng thời)\\s+")

    fun run(raw: String): String? {
        // câu có nhiều lệnh nối bằng "và / rồi / sau đó": làm lần lượt từng lệnh (trước đây chỉ làm lệnh khớp đầu tiên)
        carryZ = -1
        val low = raw.lowercase()
        val join = NOI
        // tên chế độ / bối cảnh tự đặt có sẵn chữ nối ("Xanh và đỏ") thì không tách, kẻo gọi tên lại thành hai lệnh đổi màu
        val named = (Seqs.list.map { it.name } + Scenes.all().map { it.name } + Effects.all.map { it.name })
            .any { n -> n.isNotBlank() && join.containsMatchIn(n.lowercase()) && low.contains(n.lowercase()) }
        val parts = if (named) listOf(low) else low.split(join).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return runOne(raw)
        val outs = LinkedHashSet<String>(); var aft = 0
        for (p in parts) { val r = runOne(p); if (r != null) { outs.add(r); if (after != 0) aft = after } }
        carryZ = -1
        if (outs.isEmpty()) return runOne(raw)
        after = aft
        return outs.joinToString(". ")
    }

    private var carryZ = -1          // khu vực nêu ở vế trước của cùng một câu: "khu vực 2 màu đỏ và sáng hơn" thì vế sau vẫn là khu vực 2

    private fun runOne(raw: String): String? {
        after = 0
        var t = raw.lowercase().replace("%", " phần trăm").replace(Regex("[.,!?]"), " ").replace(Regex("\\s+"), " ").trim()
        // máy hay nghe "độ sáng" thành "đổ sáng", "độ xáng"; "tốc độ" thành "tốc đô"
        t = t.replace("đổ sáng", "độ sáng").replace("độ xáng", "độ sáng").replace("tốc đô ", "tốc độ ").replace("ánh sáng", "độ sáng")
        if (t.isEmpty()) return null
        // các câu không cần hộp đèn
        if (has(t, "hẹn gặp lại") || has(t, "tạm biệt")) { after = 2; return "Hẹn gặp lại ạ" }
        if (has(t, "đổi giọng nói") || has(t, "đổi giọng") || has(t, "thay giọng nói")) { after = 3; return "Em đổi giọng rồi ạ" }
        val called = has(t, "xin chào") || has(t, "này đèn viền") || has(t, "đèn viền ơi")
        if (called && t.split(" ").size <= 5) { after = 1; return "Em nghe đây ạ" }
        appCmd(t)?.let { return it }
        boxCmd(t)?.let { return it }
        if (!S.connected.value) return "Em chưa kết nối với hộp đèn"

        // khu vực nêu trong câu: "khu vực 2 màu đỏ", "vùng 1 sáng hơn", "cả xe màu trắng". z: -1 không nêu, 0 cả xe, 1, 2
        var z = -1
        Regex("(khu vực|khu|vùng) (số )?(1|2|một|hai)(\\s|$)").find(t)?.let { m ->
            z = if (m.groupValues[3] == "1" || m.groupValues[3] == "một") 1 else 2
            t = t.removeRange(m.range).replace(Regex("\\s+"), " ").trim()
        }
        if (z < 0 && (has(t, "cả xe") || has(t, "đồng nhất") || has(t, "toàn bộ") || has(t, "tất cả"))) z = 0
        val said = z                                     // khu vực nêu ngay trong vế này
        if (z >= 0) carryZ = z else z = carryZ
        if (said == 2) {      // chế độ màu của khu vực 2 (tĩnh / tự động / nhấp nháy)
            val v = if (has(t, "tự động")) 1 else if (has(t, "nhấp nháy") || has(t, "chớp")) 2 else if (has(t, "tĩnh") || has(t, "đứng yên")) 0 else -1
            if (v >= 0) {
                if (S.setZ2(v)) return "Em đã chuyển khu vực 2 sang ${listOf("màu tĩnh", "màu tự động", "màu nhấp nháy")[v]} rồi"
                S.refreshBlocks(); return "Em chưa đọc được cài đặt từ hộp đèn"
            }
        }
        // không nêu khu vực thì luôn là CẢ XE, không theo khu vực đang chọn trên trang Đèn (nói một đằng, app làm một nẻo)
        val zd = if (z < 0) 0 else z
        val cur = curBri(zd)
        // độ sáng có số: "độ sáng 30%", "chỉnh độ sáng còn 30%", "giảm độ sáng xuống ba mươi phần trăm", "sáng 50", "để đèn sáng một nửa".
        // có chữ "thêm" ("tăng thêm 20%", "giảm thêm 10") thì cộng / trừ vào mức đang có, còn lại là đặt đúng mức đó.
        val more = has(t, "thêm")
        val down = has(t, "giảm") || has(t, "hạ") || has(t, "tối") || has(t, "bớt")
        (numNear(t, "độ sáng") ?: if (has(t, "sáng") && !t.contains("tốc độ")) numNear(t, "sáng") else null)?.let { n ->
            val v = if (more) (if (down) cur - n else cur + n) else n
            return bright(v.coerceIn(if (down || more) 5 else 0, 100).coerceAtLeast(1), zd)
        }
        if (!t.contains("chào mừng")) (numNear(t, "tốc độ") ?: if (has(t, "nhanh") || has(t, "chậm")) numNear(t, if (has(t, "nhanh")) "nhanh" else "chậm" ) else null)?.let { n ->
            val v = if (more) (if (has(t, "giảm") || has(t, "chậm")) curSpeed() - n else curSpeed() + n) else n
            return speed(v.coerceIn(1, 10))
        }
        if (has(t, "tắt đèn") || t == "tắt" || has(t, "tắt hết") || has(t, "màu đen") || has(t, "tắt đi") || has(t, "tắt hộp") || has(t, "tắt led") || has(t, "tắt đèn viền")) { S.setPower(false); return "Em đã tắt đèn rồi" }
        if (has(t, "bật đèn") || has(t, "mở đèn") || t == "bật" || has(t, "bật lại") || has(t, "bật lên") || has(t, "mở lại") || has(t, "bật led") || has(t, "bật hộp")) { S.setPower(true); return "Em đã bật đèn rồi" }
        if (has(t, "sáng tối đa") || has(t, "sáng nhất") || has(t, "độ sáng tối đa") || has(t, "độ sáng cao nhất") || has(t, "sáng hết cỡ") || has(t, "sáng max")) return bright(100, zd)
        if (has(t, "sáng tối thiểu") || has(t, "tối nhất") || has(t, "độ sáng thấp nhất") || has(t, "độ sáng tối thiểu") || has(t, "mờ nhất")) return bright(5, zd)
        if (has(t, "sáng một nửa") || has(t, "nửa độ sáng") || has(t, "sáng vừa") || has(t, "độ sáng vừa")) return bright(50, zd)
        if (has(t, "sáng hơn") || has(t, "tăng sáng") || has(t, "sáng lên") || has(t, "tăng độ sáng") || has(t, "sáng thêm") || has(t, "tối quá") || has(t, "hơi tối")
            || has(t, "cho sáng") || has(t, "nâng độ sáng")) return bright((cur + 20).coerceAtMost(100), zd)
        if (has(t, "tối hơn") || has(t, "giảm sáng") || has(t, "tối lại") || has(t, "dịu") || has(t, "giảm độ sáng") || has(t, "hạ độ sáng") || has(t, "mờ đi") || has(t, "mờ hơn")
            || has(t, "tối đi") || has(t, "sáng quá") || has(t, "chói") || has(t, "bớt sáng") || has(t, "hơi sáng")) return bright((cur - 20).coerceAtLeast(5), zd)
        if (has(t, "nhanh nhất") || has(t, "tốc độ tối đa") || has(t, "tốc độ cao nhất")) return speed(10)
        if (has(t, "chậm nhất") || has(t, "tốc độ tối thiểu") || has(t, "tốc độ thấp nhất")) return speed(1)
        if (has(t, "tăng tốc") || has(t, "nhanh hơn") || has(t, "nhanh lên") || has(t, "chạy nhanh") || has(t, "tăng tốc độ")) return speed((curSpeed() + 2).coerceAtMost(10))
        if (has(t, "chậm lại") || has(t, "chậm hơn") || has(t, "giảm tốc") || has(t, "chậm xuống") || has(t, "chạy chậm") || has(t, "giảm tốc độ")) return speed((curSpeed() - 2).coerceAtLeast(1))
        // hộp ATW / RCH: chế độ gọi theo tên trong bảng chế độ của hộp ("chế độ thở", "sao băng", "theo nhạc", "dòng chạy đơn sắc"…)
        if (S.txt.value) txMode(t)?.let { return it }
        if (has(t, "đổi hướng") || has(t, "đảo hướng")) {
            return if (S.flipDir()) "Em đã đổi hướng ánh sáng chạy rồi" else "Em chưa đọc được cài đặt hướng từ hộp đèn"
        }
        if (listOf("đổi hiệu ứng", "đổi chế độ", "chuyển hiệu ứng", "chuyển chế độ").any { t.endsWith(it) }) {
            val l = Effects.all.filter { it.id != 0 }
            return pick(l[(l.indexOfFirst { it.id == S.mode.intValue } + 1) % l.size])
        }
        // gọi theo số in trên ô chế độ (1–12 trùng tờ hướng dẫn của SK, từ 13 trở đi chỉ nút mic trên app hiểu)
        modeByNumber(t)?.let { return pick(it) }
        // tờ hướng dẫn của SK: "chế độ một" … "chế độ mười hai" và tên riêng của từng chế độ
        // 1.4.263: hai ô nay tên Ma thuật 1 và Ma thuật 2; chỉ nói "ma thuật" thì vẫn là Ma thuật 1 (dòng GUIDE bên dưới)
        if (has(t, "ma thuật 2") || has(t, "ma thuật hai")) Effects.byId(9)?.let { return pick(it) }
        for (g in GUIDE) if (g.first.any { has(t, "chế độ $it") || has(t, "chế độ số $it") }) Effects.byId(g.second)?.let { return pick(it) }
        for (g in GUIDE) if (g.third.any { has(t, it) } && (t.contains("chế độ") || t.contains("hiệu ứng"))) Effects.byId(g.second)?.let { return pick(it) }
        if (has(t, "nhịp điệu sôi động") || has(t, "sôi động")) Effects.byId(4)?.let { return pick(it) }
        if (has(t, "nhịp điệu năng động")) Effects.byId(50)?.let { return pick(it) }
        // chế độ gọi kèm "chế độ", "hiệu ứng", "mùa": nhận cả tên một chữ (thở, chớp, xuân…)
        for (e in Effects.all) { val n = e.name.lowercase(); if (has(t, "chế độ $n") || has(t, "hiệu ứng $n") || has(t, "mùa $n")) return pick(e) }
        // chế độ tự đặt: gọi theo tên
        Seqs.list.forEachIndexed { i, q -> if (q.name.isNotBlank() && has(t, q.name.lowercase())) { S.pickAuto(Auto.SEQ_BASE + i); return "Em đã chuyển sang chế độ ${q.name} rồi" } }
        // bối cảnh gọi theo tên
        Scenes.all().forEachIndexed { i, sc -> if (has(t, sc.name.lowercase())) { Scenes.apply(i); return "Em đã chuyển sang bối cảnh ${sc.name} rồi" } }
        // chế độ tên từ hai chữ trở lên: gọi thẳng tên
        for (e in Effects.all) { val n = e.name.lowercase(); if (n.contains(' ') && has(t, n)) return pick(e) }
        for (g in GUIDE) if (g.third.any { has(t, it) }) Effects.byId(g.second)?.let { return pick(it) }
        if (has(t, "mùa hè")) Effects.byId(16)?.let { return pick(it) }
        // máy nghe sai chữ ("quận đủ màu", "cuốn đủ màu", "mai trôi"…): lấy chế độ có tên gần giống nhất
        if (COLORS.none { c -> c.first.any { has(t, it) } }) fuzzyMode(t)?.let { return pick(it) }      // câu có tên màu thì để phần chọn màu bên dưới xử lý
        if (has(t, "bảy màu") || has(t, "7 màu") || has(t, "đủ màu")) Effects.byId(1)?.let { return pick(it) }
        // màu: cần chữ "màu", có nêu khu vực, hoặc câu rất ngắn
        if (z >= 0 || t.contains("màu") || t.split(" ").size <= 3) for (c in COLORS) if (c.first.any { has(t, it) }) {
            if (S.mode.intValue != 0) { S.mode.intValue = 0; S.sendEffect() }      // đang chạy hiệu ứng thì về Đơn sắc để thấy màu
            if (zd != 0 && S.czone.intValue == 0) { S.col[1] = S.col[0]; S.col[2] = S.col[0] }      // đang đồng nhất: khu vực còn lại giữ màu đang có
            S.czone.intValue = zd
            S.setColor(c.second)
            S.resendColorSoon()
            return "Em đã đổi${zn(zd)} sang màu ${c.third} rồi"
        }
        return null
    }

    /**
     * Chuyển hộp / nhóm đồng bộ (1.4.179): "điều khiển nhóm 1", "chuyển sang nhóm Xe nhà", "đồng bộ đèn" (một nhóm thì dùng luôn nhóm đó),
     * "chuyển sang hộp RCH", "điều khiển hộp 2". Máy hay nghe "đồng bộ" thành "đảng bộ", "đồng bố".
     */
    private fun boxCmd(t: String): String? {
        val f = " " + fold(t) + " "
        val gs = Group.groups; val bs = Group.boxes
        val sync = f.contains(" dong bo ") || f.contains(" dang bo ") || f.contains(" dong bo") || f.contains(" nhom ")
        if (sync && gs.isNotEmpty() && !(has(t, "tắt") || has(t, "bỏ") || has(t, "thoát") || has(t, "ngừng"))) {
            var i = -1
            gs.forEachIndexed { k, g -> if (g.name.isNotBlank() && f.contains(" " + fold(g.name) + " ")) i = k }
            if (i < 0) numNear(t, "nhóm")?.let { n -> if (n in 1..gs.size) i = n - 1 }
            if (i < 0 && gs.size == 1) i = 0
            if (i < 0) return "Anh muốn điều khiển nhóm nào ạ: " + gs.mapIndexed { k, g -> "nhóm ${k + 1} ${g.name}" }.joinToString(", ")
            Group.useGroup(i); return "Em đang chuyển sang điều khiển nhóm ${gs[i].name}"
        }
        val sw = has(t, "chuyển sang") || has(t, "điều khiển") || has(t, "kết nối") || has(t, "nối với") || has(t, "đổi sang")
        if (sw && (f.contains(" hop ") || bs.any { b -> f.contains(" " + fold(Group.short(b)) + " ") })) {
            var b: Group.MyBox? = null
            for (x in bs) for (n in listOf(x.nick, x.name, Group.short(x))) if (n.isNotBlank() && f.contains(" " + fold(n) + " ")) b = x
            if (b == null) numNear(t, "hộp")?.let { n -> b = bs.getOrNull(n - 1) }
            if (b == null && bs.size == 2 && f.contains(" hop con lai ")) b = bs.firstOrNull { it.mac != S.savedMac }
            val x = b ?: return null
            Group.useBox(x.mac); return "Em đang chuyển sang hộp ${Group.short(x)}"
        }
        return null
    }

    /** Chế độ của hộp ATW / RCH theo tên: ưu tiên "nhóm + tên" ("thở nhiều màu", "dòng chạy kéo đuôi"), rồi tên riêng dài nhất. */
    private fun txMode(t: String): String? {
        val f = " " + fold(t) + " "
        var best: Triple<Int, String, String>? = null      // độ dài khớp, tên đọc, lệnh
        for ((sec, rows) in TX_SECTIONS) for ((row, items) in rows) for ((n, code) in items) {
            val full = listOf("$row $n", "$n $row", n).map { fold(it) }
            for (k in full) if (k.length >= 3 && f.contains(" $k ")) {
                val score = k.length + if (f.contains(" " + fold(sec.removePrefix("Chế độ ")) + " ")) 2 else 0
                if (best == null || score > best.first) best = Triple(score, if (k == fold(n) && row != "Cơ bản" && row != "Hiệu ứng") "$row $n" else n, code)
            }
        }
        val b = best ?: return null
        // tên một chữ dễ trùng câu thường ("thở", "đơn sắc"): cần có chữ chế độ / hiệu ứng / kiểu đi kèm
        if (b.first < 7 && !(t.contains("chế độ") || t.contains("hiệu ứng") || t.contains("kiểu"))) return null
        Tx.setMode(b.third); S.on.value = true
        return "Em đã chuyển sang chế độ ${b.second.lowercase()} rồi"
    }

    /** Số đầu tiên đứng sau một trong các từ [keys]: "chế độ số 5", "tốc độ đèn chào mừng để hai". */
    private fun numAfter(t: String, vararg keys: String): Int? {
        for (k in keys) {
            val i = t.indexOf(k); if (i < 0) continue
            val w = t.substring(i + k.length).trim().split(' ').filter { it.isNotEmpty() }
            for (j in w.indices) viNum(w.subList(j, w.size))?.let { return it }
        }
        return null
    }

    private fun openApp() {
        if (S.appVisible) return
        try { SA.app.packageManager.getLaunchIntentForPackage(SA.app.packageName)?.let { SA.app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } } catch (e: Exception) {}
    }

    /**
     * Lệnh cài đặt của app (1.4.104): chào mừng, mở trang, màn hình chờ, cảnh báo khi lái, dịu đèn ban đêm, nút nổi, lời chào.
     * Tên mục so KHÔNG DẤU (máy hay nghe sai dấu: "nút nổ", "bảo rẽ"); chữ bật / tắt so có dấu. Chưa thử trên máy thật.
     * Trả về null nếu câu không thuộc nhóm này. Lệnh chào mừng ghi vào hộp bằng đúng các lệnh mà trang Chào mừng đang dùng.
     */
    private fun appCmd(t: String): String? {
        if (!cauDungDuoc(t)) return KHONG_CO
        val f = " " + fold(t) + " "
        fun fc(vararg w: String) = w.any { f.contains(it) }
        val onW = has(t, "bật") || has(t, "mở") || has(t, "kích hoạt") || has(t, "cho phép")
        val offW = has(t, "tắt") || has(t, "đóng") || has(t, "hủy") || has(t, "huỷ") || has(t, "bỏ") || has(t, "ngừng") || has(t, "dừng") || has(t, "ẩn")
        val sw: Boolean? = if (offW) false else if (onW) true else null
        fun st(b: Boolean) = if (b) "bật" else "tắt"

        // ----- lời chào (mp3) -----
        if (fc("loi chao") && (has(t, "bật") || has(t, "tắt"))) {      // "mở lời chào" là mở trang, xem bên dưới
            val c = SA.app; val g = !has(t, "tắt")
            return when {
                fc("len xe") -> { Greet.setOpenOn(c, g); "Em đã ${st(g)} lời chào lên xe rồi" }
                fc("xuong xe") -> { Greet.setDownOn(c, g); "Em đã ${st(g)} lời chào xuống xe rồi" }
                else -> { Greet.setEnabled(c, g); "Em đã ${st(g)} lời chào rồi" }
            }
        }
        // ----- hiệu ứng chào mừng của hộp -----
        if (fc("chao mung") && !fc("trang chao mung")) {
            if (!S.connected.value) return "Em chưa kết nối với hộp đèn"
            fun need(): String { S.refreshBlocks(); return "Em chưa đọc được cài đặt chào mừng từ hộp đèn" }
            if (fc("toc do")) {
                val n = numAfter(t, "tốc độ") ?: return "Tốc độ chào mừng có từ 1 đến 4 ạ"
                if (n !in 1..4) return "Tốc độ chào mừng có từ 1 đến 4 ạ"
                S.setWSpeed(n - 1); return "Em đã chỉnh tốc độ chào mừng $n rồi"
            }
            if (fc("tuy chinh")) return if (S.setBlk(3, 0x07, 7)) "Em đã chuyển chào mừng sang tùy chỉnh rồi" else need()
            if (fc("che do", "hieu ung", "kieu")) numAfter(t, "chế độ", "kiểu", "hiệu ứng chào mừng", "chào mừng")?.let { n ->
                if (n !in 1..6) return "Chào mừng có chế độ 1 đến 6 ạ"
                return if (S.setBlk(3, 0x07, n - 1)) "Em đã chuyển chào mừng sang chế độ $n rồi" else need()
            }
            if (sw != null) {
                if (fc("xung quanh")) {
                    if (!S.blkBit(1, 0x04)) return "Cần bật hiệu ứng chào mừng trước ạ"
                    return if (S.setBlk(3, 0x10, if (sw) 0x10 else 0)) "Em đã ${st(sw)} chào xung quanh xe rồi" else need()
                }
                return if (S.setBlk(1, 0x04, if (sw) 0x04 else 0)) "Em đã ${st(sw)} hiệu ứng chào mừng rồi" else need()
            }
        }
        // ----- màn hình chờ -----
        if (fc("man hinh cho")) {
            IDLE_CLOCKS.forEachIndexed { i, n -> if (fc("dong ho " + fold(n)) || fc("kieu " + fold(n))) { S.idleClock.intValue = i; S.saveSettings(); return "Em đã đổi đồng hồ màn hình chờ sang kiểu $n rồi" } }
            IDLE_BGS.forEachIndexed { i, n -> if (fc("nen " + fold(n))) { S.idleBg.intValue = i; S.saveSettings(); return "Em đã đổi hình nền màn hình chờ sang $n rồi" } }
            if (sw != null) {
                if (has(t, "tự") || fc("khi xe chay")) { S.idleOn.value = sw; S.saveSettings(); return "Em đã ${st(sw)} tự mở màn hình chờ khi xe chạy rồi" }
                if (sw) openApp()
                S.idleShow.value = sw; S.lastTouch = System.currentTimeMillis()
                return if (sw) "Em đã mở màn hình chờ rồi" else "Em đã đóng màn hình chờ rồi"
            }
        }
        // ----- mở trang -----
        if (has(t, "mở") || has(t, "vào") || has(t, "sang") || has(t, "chuyển") || fc(" trang ")) {
            fun go(tab: Int, sub: Int, name: String): String { openApp(); S.idleShow.value = false; S.subPage.intValue = sub; S.goTab.intValue = tab; return "Em đã mở trang $name rồi" }
            if (fc("trang den")) return go(0, 0, "Đèn")
            if (fc("trang chao mung")) return go(1, 0, "Chào mừng")
            if (fc("dan duong") && !fc("bao")) return go(2, 0, "Dẫn đường")
            if (fc("loi chao")) return go(3, 18, "Lời chào")
            if (fc("giao dien")) return go(3, 1, "Cài đặt giao diện")
            if (fc("cam nang", "huong dan")) return go(3, 12, "Cẩm nang sử dụng")
            if (fc("tro ly", "giong noi") && !fc("doi giong")) return go(3, 4, "Trợ lý")
            if (fc("cai dat")) return go(3, 0, "Cài đặt")
        }
        // ----- độ sáng ban đêm + tự dịu đèn ban đêm -----
        if (fc("ban dem")) {
            if (fc("do sang", "muc sang")) numAfter(t, "ban đêm")?.let { n ->
                val v = ((n.coerceIn(5, 100) + 2) / 5) * 5
                Night.setLevel(v); return "Em đã đặt độ sáng ban đêm $v% rồi"
            }
            if (sw != null && (fc("diu", "giu den", "giam den") || has(t, "tự"))) { S.nightOn.value = sw; S.saveSettings(); Night.tick(); return "Em đã ${st(sw)} tự dịu đèn ban đêm rồi" }
        }
        if (fc("thoi tiet")) { Weather.speak(SA.app, true); return "Em xem thời tiết ngay đây" }
        if (sw == null) return null
        // ----- cảnh báo khi lái -----
        fun alert(name: String, can: TinhNang? = null, set: (Boolean) -> Unit): String { if (can != null && !co(can)) return KHONG_CO; set(sw); S.saveSettings(); SA.syncService(); return "Em đã ${st(sw)} $name rồi" }
        if (fc("canh bao") && fc("het", "tat ca", "toan bo", "moi canh bao")) return alert("tất cả cảnh báo") {
            S.warnOn.value = it; S.speedWarn.value = it; S.camWarn.value = it; S.redCamWarn.value = it; S.banWarn.value = it; S.limitChgWarn.value = it; boPhanThieu()
        }
        if (fc("bao re", "bao queo", "canh bao re")) return alert("báo rẽ") { S.warnOn.value = it }
        if (fc("qua toc do", "vuot toc do")) return if (!co(TinhNang.QUA_TOC_DO_BIEN)) Hoi.handle(listOf(t))?.second /* bản điện thoại chỉ có quá tốc độ theo xe */ else alert("báo quá tốc độ") { S.speedWarn.value = it }
        if (fc("den do") && fc("camera", "ca me ra", "vuot", "bao")) return alert("báo camera vượt đèn đỏ", TinhNang.CAMERA_DEN_DO) { S.redCamWarn.value = it }
        if (fc("camera", "ca me ra", "phat nguoi")) return alert("báo camera", TinhNang.CAMERA_PHAT_NGUOI) { S.camWarn.value = it }
        if (fc("bien cam", "cam vuot")) return alert("báo biển cấm", TinhNang.BIEN_CAM) { S.banWarn.value = it }
        if (fc("gioi han") && fc("bao", "giam")) return alert("báo giới hạn tốc độ giảm", TinhNang.GIOI_HAN_GIAM) { S.limitChgWarn.value = it }
        // ----- nút nổi -----
        if (fc("nut noi", "nut no ", "nut loi")) {
            if (sw && !(try { android.provider.Settings.canDrawOverlays(SA.app) } catch (e: Exception) { false })) return "Cần cấp quyền hiện trên ứng dụng khác trong Cài đặt trước ạ"
            SA.floatOn.value = sw; S.saveSettings(); SA.syncService(); FloatButton.sync(SA.app)
            return "Em đã ${st(sw)} nút nổi rồi"
        }
        return null
    }

    /** Hiện câu trả lời và đọc thành tiếng; đọc xong thì làm tiếp việc trong [after]. */
    /** Chạm một ô mẫu câu lệnh trong lớp phủ giọng nói: chạy luôn như vừa nói câu đó. */
    fun tap(c: Context, text: String) { close(); results(c, listOf(text)) }

    private fun answer(c: Context, heard: String, m: String) {
        val a = after
        show(2, heard, m)
        val done: () -> Unit = { if (a == 1) start(c) else if (a == 2) close() }
        if (a == 3) Speaker.changeVoice(c, m) else Speaker.say(c, m, then = done)
    }

    fun close() {
        gen++
        h.removeCallbacksAndMessages(null)
        try { sr?.cancel(); sr?.destroy() } catch (_: Exception) {}
        sr = null
        quiet(false)
        S.voiceState.intValue = 0
    }

    /** Các bộ nhận giọng nói có trong máy, của Google đứng trước (bộ mặc định của một số máy không phản hồi). */
    private fun engines(c: Context): List<ComponentName> {
        val l = try { c.packageManager.queryIntentServices(Intent("android.speech.RecognitionService"), 0) } catch (e: Exception) { emptyList() }
        return l.mapNotNull { it.serviceInfo?.let { s -> ComponentName(s.packageName, s.name) } }
            .sortedByDescending { it.packageName.startsWith("com.google") }
    }

    private fun show(state: Int, heard: String = "", msg: String = "", keep: Boolean = true) {
        if (keep && heard.isNotBlank() && (state == 2 || state == 3 || state == 7)) {
            log(true, heard); log(false, if (state == 3) "Chưa có lệnh này. Bật Chuyên sâu để em hỏi AI giúp anh." else msg, if (state == 7) "AI chuyên sâu" else "Lệnh đèn")
        }
        S.voiceHeard.value = heard; S.voiceMsg.value = msg
        S.voiceState.intValue = state; S.voiceTick.intValue++
    }

    /** Bắt đầu nghe (gọi trên luồng chính, đã có quyền micro). [attempt] = thứ tự bộ nhận giọng nói đang thử. */
    fun start(ctx: Context, attempt: Int = 0, retry: Int = 0) {
        val c = ctx.applicationContext
        val my = ++gen
        h.removeCallbacksAndMessages(null)
        Speaker.stop()
        try { sr?.cancel(); sr?.destroy() } catch (_: Exception) {}
        sr = null
        if (!try { SpeechRecognizer.isRecognitionAvailable(c) } catch (e: Exception) { false }) { show(5); return }
        val list = engines(c)
        val comp = list.getOrNull(attempt)
        engine = comp?.packageName ?: "mặc định của máy"
        phase.intValue = 0; level.floatValue = 0f
        quiet(true)
        try {
            val r = if (comp != null) SpeechRecognizer.createSpeechRecognizer(c, comp) else SpeechRecognizer.createSpeechRecognizer(c)
            // Chốt sớm: nhiều màn hình xe (ồn, mạng chậm) không tự nhận ra lúc người nói đã dứt câu nên chờ rất lâu.
            // Chữ nghe được đứng yên 1 giây thì bảo bộ nhận chốt lại; bộ nhận vẫn chưa trả kết quả thì dùng luôn chữ đang có.
            var done = false
            var lastText = ""
            val useHeard = Runnable {
                val heard = S.voiceHeard.value
                if (my == gen && !done && heard.isNotBlank()) {
                    done = true
                    h.removeCallbacksAndMessages(null)
                    try { r.cancel() } catch (_: Exception) {}
                    settle(my) { results(c, listOf(heard)) }
                }
            }
            val stable = Runnable {
                if (my == gen && !done) {
                    try { r.stopListening() } catch (_: Exception) {}
                    phase.intValue = 3
                    h.postDelayed(useHeard, 1200)
                }
            }
            r.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    if (my != gen || done) return
                    done = true
                    h.removeCallbacksAndMessages(null)
                    val list2: List<String> = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList()
                    settle(my) { results(c, list2) }
                }
                override fun onError(code: Int) {
                    if (my != gen || done) return
                    // bộ nhận báo lỗi nhưng đã nghe được chữ: dùng chữ đó thay vì báo lỗi
                    if (S.voiceHeard.value.isNotBlank() && code != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { useHeard.run(); return }
                    h.removeCallbacksAndMessages(null)
                    // 11 = dịch vụ nhận giọng nói bị ngắt kết nối giữa chừng, 5 = lỗi phía máy khách, 8 = đang bận: tạo lại bộ nhận và thử một lần nữa.
                    if ((code == 11 || code == 5 || code == 8) && retry < 1) {
                        try { sr?.cancel(); sr?.destroy() } catch (_: Exception) {}
                        sr = null
                        h.postDelayed({ if (my == gen) start(c, attempt, retry + 1) }, 500)
                        return
                    }
                    settle(my) {
                        if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) closeOrPause() else
                        run { val m = when (code) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Không nghe thấy câu lệnh."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Cần có mạng để nhận giọng nói."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Bộ nhận giọng nói chưa có quyền micro. Vào Cài đặt máy, mục Ứng dụng, chọn Google, bật quyền Micro."
                            12, 13 -> "Bộ nhận giọng nói của máy chưa có tiếng Việt."
                            11 -> "Bộ nhận giọng nói của Google bị ngắt kết nối (mã 11). Bấm mic để thử lại."
                            else -> "Bộ nhận giọng nói báo lỗi (mã $code)."
                        }; show(6, msg = m); Notice.show(c, L.tr(m)) }      // 1.4.263: trên điện thoại lỗi này trước đây không hiện ở đâu
                    }
                }
                override fun onReadyForSpeech(p: Bundle?) { if (my == gen) phase.intValue = 1 }
                override fun onBeginningOfSpeech() { if (my == gen) phase.intValue = 2 }
                override fun onRmsChanged(v: Float) { if (my == gen) level.floatValue = ((v + 2f) / 12f).coerceIn(0f, 1f) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {
                    if (my == gen && !done) { phase.intValue = 3; level.floatValue = 0f; h.removeCallbacks(stable); h.removeCallbacks(useHeard); h.postDelayed(useHeard, 1500) }
                }
                override fun onPartialResults(b: Bundle?) {
                    if (my != gen) return
                    val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                    if (done) return
                    if (t.isNotBlank()) {
                        S.voiceHeard.value = t; if (phase.intValue < 2) phase.intValue = 2
                        if (t != lastText) { lastText = t; h.removeCallbacks(stable); h.removeCallbacks(useHeard); h.postDelayed(stable, 1000) }
                    }
                }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName))
            sr = r
            show(1)
            // Bộ nhận không báo "sẵn sàng" sau 3 giây: thử bộ kế tiếp, hết thì báo lỗi (trước đây thẻ đứng mãi ở "Đang nghe").
            h.postDelayed({
                if (my != gen || phase.intValue != 0) return@postDelayed
                if (attempt + 1 < list.size) start(c, attempt + 1)
                else { close(); show(6, msg = "Bộ nhận giọng nói của máy không phản hồi. Mở app Google một lần, cho phép dùng micro, rồi thử lại.") }
            }, 3000)
            // Quá 12 giây chưa có kết quả: bảo bộ nhận chốt lại; thêm 4 giây nữa vẫn không có thì dừng.
            h.postDelayed({ if (my == gen) try { r.stopListening() } catch (_: Exception) {} }, 12000)
            h.postDelayed({
                if (my != gen) return@postDelayed
                val heard = S.voiceHeard.value
                close()
                if (heard.isNotBlank()) results(c, listOf(heard))
                else close()
            }, 16000)
        } catch (e: Exception) { quiet(false); show(6, msg = "Không mở được bộ nhận giọng nói của máy.") }
    }
}

/**
 * Trả lời bằng tiếng nói: bộ đọc chữ thành tiếng có sẵn của máy (không dùng AI).
 * Bộ đọc mặc định của máy không có tiếng Việt thì thử bộ đọc của Google. Không có giọng tiếng Việt thì app im lặng
 * (chỉ hiện chữ trên thẻ) và báo một lần; cách cài nằm ở Cài đặt > Trợ lý SK Light (AI).
 */
object Speaker {
    private const val GOOGLE = "com.google.android.tts"
    private val h = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    val state = mutableIntStateOf(0)                 // 0 chưa mở, 1 đang mở, 2 dùng được, 3 máy không có giọng tiếng Việt
    var engine = ""                                  // gói của bộ đọc đang dùng
    private var triedGoogle = false
    private var waiting: ((TextToSpeech?) -> Unit)? = null
    private var onDone: (() -> Unit)? = null
    private var seq = 0
    @Volatile var talking = false                    // 1.4.205: đang đọc một câu (để báo thời tiết chờ, không đè lên tiếng khác)
    private var told = false
    val note = androidx.compose.runtime.mutableStateOf("")                    // bộ đọc vừa làm gì (hiện ở trang Trợ lý), để dò khi không nghe thấy tiếng
    private var focusReq: android.media.AudioFocusRequest? = null

    /**
     * Xin / trả quyền phát tiếng tạm thời quanh mỗi câu đọc. Nhiều màn hình xe chỉ cho app đang giữ quyền phát tiếng ra loa
     * (khi app bản đồ hay nhạc đang giữ thì câu trả lời của SK Light bị nuốt mất). Phỏng đoán theo mô tả của chủ dự án 25/11, chưa thử trên xe.
     */
    private fun focus(on: Boolean) {
        try {
            val am = SA.app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (on) {
                if (focusReq != null) return
                val r = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()).build()
                focusReq = r; am.requestAudioFocus(r)
            } else { focusReq?.let { am.abandonAudioFocusRequest(it) }; focusReq = null }
        } catch (_: Exception) {}
    }

    private fun open(c: Context, pkg: String?) {
        try {
            tts = if (pkg == null) TextToSpeech(c) { st -> h.post { opened(c, st) } } else TextToSpeech(c, { st -> h.post { opened(c, st) } }, pkg)
        } catch (e: Exception) { fail() }
    }

    private fun fail() {
        try { tts?.shutdown() } catch (e: Exception) {}
        tts = null
        state.intValue = 3
        val w = waiting; waiting = null
        w?.invoke(null)
    }

    private fun use(ctx: Context, block: (TextToSpeech?) -> Unit) {
        when (state.intValue) {
            2 -> block(tts)
            3 -> block(null)
            1 -> waiting = block
            else -> { state.intValue = 1; waiting = block; triedGoogle = false; open(ctx.applicationContext, null) }
        }
    }

    private fun opened(c: Context, st: Int) {
        val e = tts
        var ok = false
        if (st == TextToSpeech.SUCCESS && e != null) {
            val r = try { e.setLanguage(Locale("vi", "VN")) } catch (x: Exception) { TextToSpeech.LANG_NOT_SUPPORTED }
            ok = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (!ok || e == null) {
            val def = try { e?.defaultEngine } catch (x: Exception) { null }
            try { e?.shutdown() } catch (x: Exception) {}
            tts = null
            if (!triedGoogle && def != GOOGLE) { triedGoogle = true; open(c, GOOGLE) } else fail()
            return
        }
        engine = if (triedGoogle) GOOGLE else (try { e.defaultEngine } catch (x: Exception) { null } ?: "")
        state.intValue = 2
        try {
            val want = SA.ttsVoice
            if (want.isNotEmpty()) e.voices?.firstOrNull { it.name == want }?.let { e.voice = it }
        } catch (x: Exception) {}
        e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { h.post { note.value = "đang phát tiếng ($engine)" } }
            override fun onDone(id: String?) { finished(id, true) }
            @Deprecated("") override fun onError(id: String?) { finished(id, false) }
        })
        val w = waiting; waiting = null
        w?.invoke(e)
    }

    private fun finished(id: String?, ok: Boolean) {
        h.post { if (id == "sk$seq") { talking = false; focus(false); note.value = (if (ok) "đã đọc xong" else "bộ đọc báo lỗi") + " ($engine)"; val d = onDone; onDone = null; d?.invoke() } }
    }

    private fun noVoice(ctx: Context) {
        if (told) return
        told = true
        Notice.show(ctx.applicationContext, L.tr("Máy chưa có giọng đọc tiếng Việt nên app chưa trả lời bằng tiếng được. Vào Cài đặt, mục Trợ lý SK Light (AI) để cài."), true)
    }

    private fun speak(e: TextToSpeech, text: String, then: (() -> Unit)?) {
        onDone = then
        val id = "sk${++seq}"
        Voice.ensureSound()
        focus(true)
        val r = try { e.speak(text.replace("%", " phần trăm"), TextToSpeech.QUEUE_FLUSH, null, id) } catch (x: Exception) { TextToSpeech.ERROR }
        talking = r == TextToSpeech.SUCCESS
        val quietNow = try { val am = SA.app.getSystemService(Context.AUDIO_SERVICE) as AudioManager; am.isStreamMute(AudioManager.STREAM_MUSIC) || am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 } catch (x: Exception) { false }
        note.value = (if (r == TextToSpeech.SUCCESS) "đã gửi câu cho bộ đọc" else "bộ đọc từ chối đọc") + " ($engine)" + (if (quietNow) ", máy đang tắt tiếng hoặc âm lượng 0" else "")
        if (r != TextToSpeech.SUCCESS) { focus(false); onDone = null; then?.invoke() }
    }

    /** Đọc [text]; đọc xong (hoặc không đọc được) thì gọi [then]. [force]: đọc cả khi đã tắt công tắc trả lời (nút Nghe thử). */
    fun say(ctx: Context, text: String, force: Boolean = false, then: (() -> Unit)? = null) {
        if (!force && !S.voiceReply.value) { if (then != null) h.postDelayed({ then() }, 1200); return }      // đã tắt trả lời bằng tiếng: chỉ hiện chữ trên thẻ
        use(ctx) { e ->
            if (e != null) speak(e, text, then)
            else { noVoice(ctx); if (then != null) h.postDelayed({ then() }, 1200) }
            Unit
        }
    }

    private var lastErr = ""
    private var lastErrAt = 0L

    /**
     * Đọc to một câu báo lỗi (luôn bật, không có công tắc). Chỉ đọc khi app đang để tiếng Việt, vì giọng đọc là tiếng Việt.
     * Cùng một câu không đọc lại trong [gapMs] để lỗi lặp (tự nối lại hộp, gõ sai nhiều lần) không làm phiền.
     */
    fun err(ctx: Context, text: String, gapMs: Long = 8000L) {
        if (L.cur.intValue != 0 || text.isBlank()) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (text == lastErr && now - lastErrAt < gapMs) return
        lastErr = text; lastErrAt = now
        use(ctx) { e -> if (e != null) speak(e, text, null) else noVoice(ctx); Unit }
    }

    /** Chuyển sang giọng tiếng Việt kế tiếp của máy rồi đọc [text] bằng giọng mới. */
    fun changeVoice(ctx: Context, text: String) {
        use(ctx) { e ->
            if (e == null) { noVoice(ctx); return@use }
            val l = try { e.voices?.filter { it.locale.language == "vi" && !it.features.contains("notInstalled") }?.sortedBy { it.name } } catch (x: Exception) { null } ?: emptyList()
            if (l.size < 2) { speak(e, "Máy này chỉ có một giọng tiếng Việt", null); return@use }
            val cur = try { e.voice?.name } catch (x: Exception) { null }
            val v = l[(l.indexOfFirst { it.name == cur } + 1) % l.size]
            try { e.voice = v; SA.ttsVoice = v.name } catch (x: Exception) {}
            speak(e, text, null)
        }
    }

    /** Mở bộ đọc để biết máy có giọng tiếng Việt không (cho trang Giọng nói AI). */
    fun probe(ctx: Context) { if (state.intValue == 0) use(ctx) { } }

    /** Đóng bộ đọc để lần sau dò lại từ đầu (sau khi người dùng cài thêm giọng). */
    fun reset() {
        onDone = null; waiting = null; told = false
        try { tts?.shutdown() } catch (e: Exception) {}
        tts = null
        state.intValue = 0
    }

    /** Mở chỗ cài giọng đọc tiếng Việt: tải dữ liệu giọng của Google, không được thì mở cài đặt đọc chữ của máy, rồi CH Play. */
    fun install(ctx: Context) {
        val tries = listOf(
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(GOOGLE),
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$GOOGLE")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$GOOGLE"))
        )
        for (i in tries) { try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (e: Exception) {} }
        Notice.show(ctx.applicationContext, L.tr("Máy này không mở được CH Play."), true)
    }

    fun stop() { onDone = null; talking = false; focus(false); try { tts?.stop() } catch (e: Exception) {} }
}

private fun micAllowed(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Việc của nút mic: chạm để nói, chạm lần nữa để hủy, chưa có quyền micro thì xin. */
@Composable
private fun micTap(): () -> Unit {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) Voice.start(ctx) else Notice.show(ctx, L.tr("Cần quyền micro để ra lệnh bằng giọng nói."), true)
    }
    return { if (S.voiceState.intValue == 1) Voice.close() else if (micAllowed(ctx)) Voice.start(ctx) else ask.launch(Manifest.permission.RECORD_AUDIO) }
}

/** 1.4.269: nút gọi trợ lý trên màn hình chờ. [label] = kèm chữ (màn ngang), [dim] = nút mờ cho kiểu Tối giản. */
@Composable
fun IdleMic(modifier: Modifier, label: Boolean, dim: Boolean = false) {
    val tap = micTap(); val sh = RoundedCornerShape(25.dp)
    Row(
        modifier.height(50.dp).widthIn(min = 50.dp).clip(sh).then(if (dim) Modifier else Modifier.background(Pink)).clickable { S.lastTouch = System.currentTimeMillis(); tap() }.padding(horizontal = if (label) 18.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Filled.Mic, "Ra lệnh bằng giọng nói", tint = if (dim) Color(0x99FFFFFF) else Color.White, modifier = Modifier.size(26.dp))
        if (label) { Spacer(Modifier.width(8.dp)); T("Trợ lý AI", 15, FontWeight.Bold, Color.White) }
    }
}

/** Nút mic: chạm để nói, chạm lần nữa để hủy. */
@Composable
fun MicBtn(size: Int = 46) {
    val on = S.voiceState.intValue == 1
    val tap = micTap()
    Box(
        Modifier.size(size.dp).orb(on)
            .clickable { tap() },
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Filled.Mic, "Ra lệnh bằng giọng nói", tint = if (on) Color.White else Pink, modifier = Modifier.size((size / 2).dp)) }
}

private class CmdGroup(val name: String, private val tatCa: List<String>, val run: Boolean = false, val note: String = "") {
    val cmds get() = tatCa.filter { cauDungDuoc(it) }
}
/** Câu mẫu: bỏ câu gọi tới tính năng bản này không có, nhóm hết câu thì ẩn. */
private class CmdSec(val title: String, val sub: String, val groups: List<CmdGroup>, val open: Boolean)

private val CMD_SECS = listOf(
    CmdSec("Hộp và nút mic đều hiểu", "Nói thẳng với hộp hoặc bấm mic trên app", listOf(
        CmdGroup("Gọi hộp", listOf("Xin chào SK Light", "Này đèn viền", "Hẹn gặp lại"), false, "Gọi để hộp nghe lệnh; xong thì nói “Hẹn gặp lại”."),
        CmdGroup("Bật tắt", listOf("bật đèn", "tắt đèn"), true),
        CmdGroup("Độ sáng", listOf("sáng hơn", "tối hơn", "độ sáng tối đa", "độ sáng tối thiểu"), true),
        CmdGroup("Màu", listOf("màu đỏ", "màu vàng", "màu xanh lá", "màu xanh lam", "màu xanh da trời", "màu tím", "màu trắng"), true),
        CmdGroup("Chế độ", listOf("chế độ tự động", "chế độ thở", "chế độ chớp", "nhịp điệu sôi động", "đổi hiệu ứng"), true),
        CmdGroup("Tốc độ", listOf("tăng tốc", "chậm lại"), true),
        CmdGroup("Khác", listOf("đổi hướng", "đổi giọng nói"), false)
    ), true),
    CmdSec("Chỉ nút mic trên app hiểu", "Nhiều lệnh hơn, có thể nêu khu vực", listOf(
        CmdGroup("Độ sáng", listOf("độ sáng 30%", "chỉnh độ sáng còn 30%", "giảm độ sáng xuống 30%", "tăng độ sáng lên 80%", "tăng thêm 20%", "sáng một nửa", "giảm độ sáng", "mờ đi"), true, "Có chữ “thêm” thì cộng / trừ vào mức đang có."),
        CmdGroup("Màu", listOf("màu cam", "màu hồng"), true),
        CmdGroup("Khu vực", listOf("khu vực 2 màu đỏ", "khu vực 1 màu xanh", "khu vực 2 sáng hơn", "cả xe màu trắng"), true, "Không nêu khu vực thì là cả xe."),
        CmdGroup("Bối cảnh", listOf("thư giãn", "thể thao", "ban đêm", "đón khách"), true, "Gọi theo tên bối cảnh, kể cả tên bạn tự đặt."),
        CmdGroup("Tốc độ", listOf("tốc độ 8", "tốc độ lên 8", "nhanh nhất", "chậm nhất", "nhanh lên", "chạy chậm"), true),
        CmdGroup("Hộp và nhóm", listOf("đồng bộ đèn", "điều khiển nhóm 1", "chuyển sang hộp 2", "chuyển sang hộp còn lại"), true, "Một nhóm đồng bộ thì nói “đồng bộ đèn” là đủ."),
        CmdGroup("Hộp ATW / RCH", listOf("chế độ thở", "chế độ theo nhạc", "sao băng", "dòng chạy kéo đuôi", "chế độ ảo ảnh"), true, "Gọi theo tên chế độ trong trang Đèn của hộp."),
        CmdGroup("Chế độ theo số", listOf("chế độ 15", "chế độ mười lăm"), true, "Mọi chế độ có số in ở góc ô (trang Đèn). Hộp chỉ hiểu số 1 đến 12: một Thể thao, hai Ma thuật, ba Đuôi sao chổi, bốn Xuân về hoa nở, năm Khúc tình ca mùa đông, sáu Nhảy theo nhạc, bảy Mây trôi nước chảy, tám Xếp chồng, chín Nhịp điệu năng động, mười một Cuộn đủ màu, mười hai Chiếu sáng năng động.")
    ), false),
    CmdSec("Lệnh cài đặt", "Chào mừng, mở trang, cảnh báo…", listOf(
        CmdGroup("Chào mừng", listOf("bật hiệu ứng chào mừng", "tắt hiệu ứng chào mừng", "chào mừng chế độ 5", "tốc độ chào mừng 2", "bật chào xung quanh xe")),
        CmdGroup("Mở trang", listOf("mở trang đèn", "mở trang chào mừng", "mở trang dẫn đường", "mở cài đặt", "mở lời chào", "mở cài đặt giao diện")),
        CmdGroup("Màn chờ", listOf("mở màn hình chờ", "đóng màn hình chờ", "bật tự mở màn hình chờ", "màn hình chờ đồng hồ neon", "màn hình chờ nền đêm sao")),
        CmdGroup("Hỏi tính năng & cảnh báo", listOf("có những tính năng đèn gì hay", "có những tính năng an toàn nào", "bật cảnh báo mở cửa", "cảnh báo điểm mù là gì", "bật cảnh báo quá tốc độ", "tắt cảnh báo khoảng cách", "đang bật những cảnh báo nào"), false, "Cảnh báo có nhiều kiểu thì em hỏi lại kiểu mấy. Không cần bật Chuyên sâu."),
        CmdGroup("Chỉnh sâu cảnh báo", listOf("chỉnh cảnh báo camera", "cảnh báo camera màu tím nháy khu vực 2", "báo rẽ trước 200 mét", "báo rẽ trong 5 giây", "tốc độ đèn báo rẽ 7", "ngưỡng quá tốc độ 100", "báo camera khi còn 250 mét", "cảnh báo khoảng cách mức quá gần màu đỏ", "cảnh báo khoảng cách kiểu thở", "cảnh báo biển cấm đang để thế nào"), false, "Nói “chỉnh cảnh báo …” để em hỏi lần lượt từng mục."),
        CmdGroup("Cảnh báo dẫn đường", listOf("tắt báo rẽ", "tắt báo quá tốc độ dẫn đường", "tắt báo camera", "tắt báo camera vượt đèn đỏ", "tắt báo biển cấm", "tắt hết cảnh báo"), false, "Đổi “tắt” thành “bật” để bật."),
        CmdGroup("Ban đêm", listOf("bật tự dịu đèn ban đêm", "độ sáng ban đêm 40")),
        CmdGroup("Khác", listOf("tắt nút nổi", "tắt lời chào", "bật lời chào xuống xe"))
    ), false)
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CmdChip(text: String, run: Boolean) {
    val ctx = LocalContext.current
    Box(
        Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).background(if (run) Pink.copy(alpha = 0.10f) else ChipBg)
            .border(1.dp, if (run) Pink.copy(alpha = 0.5f) else Bd, RoundedCornerShape(18.dp))
            .clickable {
                if (run) Notice.show(ctx, Voice.run(text) ?: "Chưa có lệnh này")
                else Notice.show(ctx, "Hãy nói câu này vào micro: “$text”")
            }.padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) { T(text, 13, color = if (run) Txt else SubTxt) }
}

/** Câu lệnh giọng nói: ô tìm, 3 phần gập được, mỗi lệnh là một ô. Chạm ô có viền hồng để chạy thử lệnh ngay; ô xám thì chỉ nói vào micro. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CmdList() {
    var q by remember { mutableStateOf("") }
    val opens = remember { mutableStateListOf(*CMD_SECS.map { it.open }.toTypedArray()) }
    val key = q.trim().lowercase()
    T("Các câu lệnh", 16, FontWeight.ExtraBold)
    androidx.compose.material3.OutlinedTextField(
        q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(L.tr("Tìm lệnh, ví dụ: màu, sáng, mở")) }
    )
    Hint("Chạm ô có viền hồng để chạy thử lệnh ngay trên đèn. Ô xám chỉ dùng được khi nói vào micro.", 12)
    var any = false
    CMD_SECS.forEachIndexed { si, sec ->
        val groups = sec.groups.map { g -> CmdGroup(g.name, if (key.isEmpty()) g.cmds else g.cmds.filter { it.lowercase().contains(key) || g.name.lowercase().contains(key) }, g.run, g.note) }.filter { it.cmds.isNotEmpty() }
        if (groups.isEmpty()) return@forEachIndexed
        any = true
        val show = key.isNotEmpty() || opens[si]
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Bd, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { opens[si] = !opens[si] }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { T(sec.title, 14, FontWeight.Bold); T(sec.sub, 11, color = Grey) }
                if (key.isEmpty()) Icon(if (opens[si]) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = SubTxt, modifier = Modifier.size(22.dp))
            }
            if (show) groups.forEach { g ->
                Spacer(Modifier.height(6.dp))
                T(g.name, 12, FontWeight.Bold, Pink)
                Spacer(Modifier.height(4.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    g.cmds.forEach { CmdChip(it, g.run) }
                }
                if (g.note.isNotEmpty()) { Spacer(Modifier.height(4.dp)); T(g.note, 11, color = Grey) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (!any) T("Không có lệnh nào khớp.", 13, color = SubTxt)
}

/** Trang "Trợ lý SK Light (AI)": cài đặt mô-đun giọng nói của hộp, câu lệnh, rồi tới phần nút mic của app. */
@Composable
fun VoicePage() {
    BackToSettings()
    if (!S.txt.value) BoxVoiceCard()          // 1.4.208: mô-đun giọng nói là của hộp Pocket Link
    Card {
        T("Các câu lệnh", 16, FontWeight.ExtraBold)
        Spacer(Modifier.height(12.dp))
        OutlineBtn("Xem các câu lệnh", Modifier.fillMaxWidth()) { S.manualOpen.intValue = 5; S.subPage.intValue = 12 }
    }
    Card {
        GroupTitle(Icons.Filled.Mic, "Nút mic trên app", 16)
        Spacer(Modifier.height(8.dp))
        SwitchRow("Trả lời bằng tiếng nói", "", S.voiceReply.value) { S.voiceReply.value = it; if (!it) Speaker.stop(); S.saveSettings() }
        val ctx = LocalContext.current
        SwitchRow("Gọi “SK ơi” để hỏi trợ lý AI", "", Ai.on.value) { Ai.setOn(ctx, it) }
        Hint("Ví dụ: “SK ơi, tôi chán quá”. Không gọi “SK ơi” thì lệnh chạy ngay trên máy, không qua AI. Cần có mạng.", 12)
        if (co(TinhNang.BAO_THOI_TIET)) SwitchRow("Báo thời tiết khi lên xe", "", Weather.on.value) { Weather.setOn(ctx, it) }
        val st = Speaker.state.intValue
        LaunchedEffect(Unit) { Speaker.probe(ctx) }
        if (st != 2) T(when (st) { 2 -> ""; 3 -> "Máy chưa có giọng đọc tiếng Việt, nên app chưa trả lời bằng tiếng được."; else -> "Đang kiểm tra giọng đọc của máy…" }, 12, color = if (st == 3) Pink else Grey)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (st == 3) OutlineBtn("Cài giọng đọc tiếng Việt", Modifier.weight(1.6f)) { Speaker.install(ctx) }
            // chỉ đóng mở lại bộ đọc khi máy báo chưa có giọng (dò lại sau khi cài); đang dùng được thì đọc luôn
            OutlineBtn(if (st == 3) "Kiểm tra lại" else "Nghe thử", Modifier.weight(1f)) { if (st == 3) Speaker.reset(); Speaker.say(ctx, "Xin chào, em là SK Light", force = true) }
        }
        if (Speaker.note.value.isNotEmpty()) T("Bộ đọc: " + Speaker.note.value, 11, color = Grey)
    }
}

/** Thẻ nhỏ dưới menu: đang nghe, kết quả, hoặc hướng dẫn. Ẩn khi không dùng. */
@Composable
fun VoicePanel(modifier: Modifier = Modifier) {
    val st = S.voiceState.intValue
    val tick = S.voiceTick.intValue
    if (st != 5) return          // 1.4.196: mọi phản hồi khác hiện trong lớp phủ giọng nói; 1.4.194: đang nghe / đã làm / chưa có lệnh hiện ở lớp phủ đáy màn hình (VoiceOverlay)
    val ctx = LocalContext.current
    LaunchedEffect(st, tick) { if (st == 2) { delay(2000); if (S.voiceState.intValue == 2) S.voiceState.intValue = 0 } }
    val again = { if (micAllowed(ctx)) Voice.start(ctx) else Voice.close() }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.r(10))).background(if (st == 1) tint(0.06f) else CardBg)
            .border(1.dp, if (st == 1) tint(0.5f) else Bd, RoundedCornerShape(Theme.r(10))).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (st) {
            1 -> {
                val ph = Voice.phase.intValue
                val heard = S.voiceHeard.value
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(if (ph == 0) Grey else Pink), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Mic, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(when (ph) { 0 -> "Đang mở micro…"; 2 -> "Đang nghe thấy tiếng…"; 3 -> "Đang xử lý…"; else -> "Mời nói" }, 16, FontWeight.ExtraBold)
                        if (heard.isNotBlank()) T("Nghe được: “$heard”", 12, color = SubTxt)
                        else Hint("Nói: “màu đỏ”, “sáng hơn”, “chế độ thở”", 12)
                    }
                    OutlineBtn("Hủy", Modifier.width(64.dp)) { Voice.close() }
                }
                // thanh báo độ lớn tiếng micro đang thu: nói mà thanh không nhúc nhích là máy chưa nghe thấy
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Bd)) {
                    Box(Modifier.fillMaxWidth(Voice.level.floatValue.coerceIn(0.02f, 1f)).fillMaxHeight().background(Pink))
                }
            }
            2 -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFFE3F5E6)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, null, tint = Color(0xFF2E8B3D), modifier = Modifier.size(24.dp)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { T("Nghe được: “${S.voiceHeard.value}”", 12, color = SubTxt); T(S.voiceMsg.value, 16, FontWeight.ExtraBold) }
            }
            3 -> {
                T("Nghe được: “${S.voiceHeard.value}”", 12, color = SubTxt)
                T("Chưa có lệnh này", 16, FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineBtn("Nói lại", Modifier.weight(1f), again)
                    OutlineBtn("Xem các câu lệnh", Modifier.weight(1.6f)) { S.voiceState.intValue = 4 }
                    OutlineBtn("Đóng", Modifier.weight(1f)) { Voice.close() }
                }
            }
            4 -> {
                CmdList()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineBtn("Nói thử", Modifier.weight(1f), again)
                    OutlineBtn("Đóng", Modifier.weight(1f)) { Voice.close() }
                }
            }
            5 -> {
                T("Máy này chưa có bộ nhận giọng nói", 16, FontWeight.ExtraBold)
                T("Cài hoặc bật app Google từ CH Play, rồi quay lại chạm nút mic.", 13, color = SubTxt)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineBtn("Mở CH Play", Modifier.weight(1f)) {
                        val id = "com.google.android.googlequicksearchbox"
                        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e: Exception) {
                            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            catch (e2: Exception) { Notice.show(ctx, L.tr("Máy này không mở được CH Play."), true) }
                        }
                    }
                    OutlineBtn("Đóng", Modifier.weight(1f)) { Voice.close() }
                }
            }
            else -> {
                T(S.voiceMsg.value, 15, FontWeight.Bold)
                T("Bộ nhận giọng nói: ${Voice.engine}", 11, color = Grey)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineBtn("Nói lại", Modifier.weight(1f), again)
                    OutlineBtn("Xem các câu lệnh", Modifier.weight(1.6f)) { S.voiceState.intValue = 4 }
                    OutlineBtn("Đóng", Modifier.weight(1f)) { Voice.close() }
                }
            }
        }
    }
}


/**
 * 1.4.194: lớp phủ giọng nói kiểu trợ lý: bấm mic thì nền mờ đi, đáy màn hình hiện sóng âm (nhảy theo [Voice.level]) và câu nói.
 * Trạng thái 1 đang nghe, 2 đã làm (tự đóng sau 1,8 giây), 3 chưa có lệnh. Các trạng thái khác vẫn dùng [VoicePanel].
 */
@Composable
fun VoiceOverlay(modifier: Modifier = Modifier) {
    val st = S.voiceState.intValue
    val tick = S.voiceTick.intValue
    if (st == 0 || st == 5) return
    val ctx = LocalContext.current
    LaunchedEffect(st, tick) { if (st == 2) { delay(if (Ai.live.value) 5000 else 1800); if (S.voiceState.intValue == 2) S.voiceState.intValue = 0 } }
    val ph = Voice.phase.intValue
    val heard = S.voiceHeard.value
    val still = !Theme.fx.value
    val thinking = st == 1 && ph == 3
    val listening = st == 1 && !thinking          // 1.4.204: tính cả lúc đang mở bộ nhận, để bấm micro là thấy phản hồi ngay
    val lvl = if (listening) Voice.level.floatValue.coerceIn(0f, 1f) else 0f
    val cfgV = androidx.compose.ui.platform.LocalConfiguration.current
    val wideV = cfgV.screenWidthDp > cfgV.screenHeightDp
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    val noRipple = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(if (st == 4) 0xB8060820 else 0x66060820)).clickable(indication = null, interactionSource = noRipple) { Voice.close() })
        if (st == 4) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.78f).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(CardBg)
                .navigationBarsPadding().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { CmdList() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineBtn("Nói thử", Modifier.weight(1f)) { if (micAllowed(ctx)) Voice.start(ctx) else Voice.close() }
                OutlineBtn("Đóng", Modifier.weight(1f)) { Voice.close() }
            }
        } else {
            // 1.4.203: khung chat chiếm không quá nửa màn hình; mở ra bằng chuyển động 3D (ngả từ dưới lên)
            val enter = remember { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
            LaunchedEffect(Unit) { enter.animateTo(1f, androidx.compose.animation.core.tween(420)) }
            val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }
            val left = Ai.leftSec(now)
            val status = when {
                listening -> L.tr(if (ph >= 1) "Đang nghe… anh nói đi (bấm micro để dừng)" else "Đang mở micro…")
                thinking -> L.tr("AI đang trả lời…")
                Ai.live.value && left > 0 -> L.tr("Hội thoại còn") + " ${left / 60}:${(left % 60).toString().padStart(2, '0')}"
                Ai.deep.value -> L.tr("Chuyên sâu đang bật: hỏi gì cũng được")
                else -> L.tr("Sẵn sàng nhận lệnh đèn")
            }
            val onMic: () -> Unit = { if (st == 1) Voice.pause() else if (micAllowed(ctx)) Voice.mic(ctx) else Voice.close() }
            val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
            BoxWithConstraints(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.48f)
                    .graphicsLayer {
                        val k = 1f - enter.value
                        transformOrigin = TransformOrigin(0.5f, 1f); cameraDistance = 14f * dens
                        rotationX = -26f * k; translationY = size.height * 0.22f * k; alpha = enter.value
                    }
                    .clip(shape).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFA101A46), Color(0xFF050A26))))
                    .border(1.dp, Color(0x552D6AFF), shape)
                    .clickable(indication = null, interactionSource = noRipple) {}
                    .navigationBarsPadding().padding(horizontal = if (wideV) 22.dp else 14.dp, vertical = 12.dp)
            ) {
                val hBox = maxHeight
                if (wideV) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.width(220.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                        VMascot((hBox - 150.dp).coerceIn(44.dp, 150.dp), st, ph, lvl, still)
                        VMicBtn(60.dp, listening, lvl, still, onMic)
                        VDeep()
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        VHead(status, null)
                        VChat(Modifier.weight(1f).fillMaxWidth(), true, st, heard, thinking, still)
                        VChips(ctx)
                    }
                } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VHead(status) { VMascot(48.dp, st, ph, lvl, still) }
                    VChat(Modifier.weight(1f).fillMaxWidth(), false, st, heard, thinking, still)
                    VChips(ctx)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VDeep()
                        VWave(Modifier.weight(1f).height(36.dp), listening, thinking, lvl, still)
                        VMicBtn(58.dp, listening, lvl, still, onMic)
                    }
                }
            }
        }
    }
}

/** Nhân vật 3D đang chọn (Cài đặt > Khi lái xe > nút nổi): nghe thì phồng theo tiếng, xử lý thì lắc đầu, xong thì nhảy lên. */
@Composable
private fun VMascot(size: Dp, st: Int, ph: Int, lvl: Float, still: Boolean) {
    val mk = SA.floatMascot.intValue
    var mv by remember { mutableStateOf<android.webkit.WebView?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Mascot.free(mv); mv = null } }
    LaunchedEffect(st, ph) { Mascot.mood(mv, if (st == 1 && ph == 3) "think" else if (st == 1 && ph >= 2) "listen" else "idle"); if (st == 2 || st == 7) Mascot.jump(mv) }
    LaunchedEffect((lvl * 20).toInt()) { if (st == 1 && ph >= 2) Mascot.lvl(mv, lvl) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (st == 1 && ph >= 2 && !still) Box(Modifier.size(size * (0.8f + lvl * 0.2f)).clip(CircleShape).background(Color(0x2935E0FF)))
        if (mk > 0) androidx.compose.ui.viewinterop.AndroidView(
            factory = { c -> android.widget.FrameLayout(c).also { fl -> Mascot.view(c, mk)?.let { w -> fl.addView(w, android.widget.FrameLayout.LayoutParams(-1, -1)); mv = w } } },
            modifier = Modifier.size(size)
        ) else LogoMark(size * 0.7f)
    }
}

@Composable
private fun VHead(status: String, icon: (@Composable () -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (icon != null) icon()
        Column(Modifier.weight(1f)) {
            Text(L.tr("Trợ lý SK"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(status, color = Color(0xFFAEB8E6), fontSize = 12.sp, maxLines = 1)
        }
        if (Voice.chat.isNotEmpty()) VPill("Hội thoại mới") { Voice.fresh() }
        Box(Modifier.size(40.dp).clip(CircleShape).border(1.dp, Color(0x667DA8FF), CircleShape).clickable { Voice.close() }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.KeyboardArrowDown, L.tr("Ẩn hội thoại"), tint = Color(0xFFDCE3FF), modifier = Modifier.size(24.dp))
        }
    }
}

/** Các lượt hỏi đáp dạng bong bóng; bong bóng mới lật lên theo trục ngang (3D). */
@Composable
private fun VChat(modifier: Modifier, big: Boolean, st: Int, heard: String, thinking: Boolean, still: Boolean) {
    val list = Voice.chat
    val sc = rememberScrollState()
    val pending = st == 1 && heard.isNotBlank()
    LaunchedEffect(list.size, pending, thinking) { delay(60); sc.animateScrollTo(sc.maxValue) }
    val fs = if (big) 17 else 14
    Column(modifier.verticalScroll(sc), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
        if (list.isEmpty() && !pending && !thinking) Text(
            L.tr("Bấm micro rồi nói lệnh đèn. Bật Chuyên sâu để hỏi AI mọi thứ, không cần gọi “SK ơi”."),
            color = Color(0xFFAEB8E6), fontSize = fs.sp, lineHeight = (fs + 7).sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        )
        for (m in list) key(m.id) { VMsg(m.user, m.text, m.tag, fs, still, 1f) }
        if (pending) VMsg(true, heard, "", fs, true, 0.6f)
        if (thinking) VMsg(false, L.tr("AI đang trả lời…"), "", fs, true, 0.75f)
    }
}

@Composable
private fun VMsg(user: Boolean, text: String, tag: String, fs: Int, still: Boolean, dim: Float) {
    val a = remember { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 260f)) }
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    val sh = if (user) RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp) else RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
    Box(Modifier.fillMaxWidth().padding(start = if (user) 40.dp else 0.dp, end = if (user) 0.dp else 28.dp), contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.graphicsLayer {
                val k = 1f - a.value
                transformOrigin = TransformOrigin(if (user) 1f else 0f, 1f); cameraDistance = 10f * dens
                rotationX = -70f * k; rotationY = (if (user) -18f else 18f) * k
                scaleX = 0.9f + 0.1f * a.value; scaleY = scaleX; alpha = a.value.coerceIn(0f, 1f) * dim
            }.clip(sh).background(if (user) Pink else Color(0xFF1B2454)).padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            if (tag.isNotEmpty()) Text(L.tr(tag), color = Color(0xFF7FE9FF), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = Color.White, fontSize = fs.sp, lineHeight = (fs + 6).sp)
        }
    }
}

@Composable
private fun VChips(ctx: Context) {
    val picks = remember { VOICE_SAMPLES.filter { cauDungDuoc(it) }.shuffled().take(6) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VChip(L.tr("Xem các câu lệnh"), true) { S.voiceState.intValue = 4; S.voiceTick.intValue++ }
        for (t in picks) VChip("“" + L.tr(t) + "”", false) { Voice.tap(ctx, t) }
    }
}

@Composable
private fun VChip(text: String, strong: Boolean, onClick: () -> Unit) {
    val sh = RoundedCornerShape(20.dp)
    Box(
        Modifier.heightIn(min = 40.dp).clip(sh).background(if (strong) Color(0x2635E0FF) else Color(0xFF121A44)).border(1.dp, if (strong) Color(0x9935E0FF) else Color(0xFF3A4C9C), sh)
            .clickable(onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center
    ) { Text(text, color = Color(0xFFDCE3FF), fontSize = 13.sp, maxLines = 1) }
}

/** Nút "Chuyên sâu": bật thì câu không phải lệnh có sẵn hỏi AI luôn, không cần gọi "SK ơi". */
@Composable
private fun VDeep() {
    val ctx = LocalContext.current
    val on = Ai.deep.value && Ai.on.value
    val sh = RoundedCornerShape(24.dp)
    val x by androidx.compose.animation.core.animateDpAsState(if (on) 16.dp else 2.dp, label = "dk")
    Row(
        Modifier.heightIn(min = 46.dp).clip(sh).background(if (on) Color(0xFF123A5C) else Color.Transparent).border(1.5.dp, if (on) Color(0xFF35E0FF) else Color(0xFF3A4C9C), sh)
            .clickable { if (!Ai.on.value) Ai.setOn(ctx, true); Ai.setDeep(ctx, !on) }.padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(Modifier.size(34.dp, 20.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Color(0xFF1FA9D6) else Color(0xFF3A4C9C))) {
            Box(Modifier.padding(start = x, top = 2.dp).size(16.dp).clip(CircleShape).background(Color.White))
        }
        Text(L.tr("Chuyên sâu"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Nút micro dạng khối cầu 3D; đang nghe thì có vòng sáng phồng theo tiếng nói. */
@Composable
private fun VMicBtn(size: Dp, listening: Boolean, lvl: Float, still: Boolean, onClick: () -> Unit) {
    val base = Pink
    val hi = androidx.compose.ui.graphics.lerp(base, Color.White, 0.55f)
    val lo = androidx.compose.ui.graphics.lerp(base, Color.Black, 0.5f)
    Box(Modifier.size(size + 14.dp), contentAlignment = Alignment.Center) {
        if (listening) Box(Modifier.size(size + (if (still) 10.dp else (4 + lvl * 10).dp)).clip(CircleShape).background(Color(0x5535E0FF)))
        Box(
            Modifier.size(size).graphicsLayer { val k = if (listening && !still) 1f + lvl * 0.06f else 1f; scaleX = k; scaleY = k }
                .clip(CircleShape)
                .drawBehind {
                    val w = this.size.width; val h = this.size.height
                    drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(hi, base, lo), androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.28f), w * 0.85f))
                    drawCircle(Color(0x40FFFFFF), w * 0.16f, androidx.compose.ui.geometry.Offset(w * 0.33f, h * 0.26f))
                }.clickable(onClick = onClick), contentAlignment = Alignment.Center
        ) { Icon(Icons.Filled.Mic, L.tr("Bấm để nói"), tint = Color.White, modifier = Modifier.size(size * 0.45f)) }
    }
}

@Composable
private fun VWave(modifier: Modifier, listening: Boolean, thinking: Boolean, lvl: Float, still: Boolean) {
    val tr = androidx.compose.animation.core.rememberInfiniteTransition(label = "vw")
    val t by tr.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1400, easing = androidx.compose.animation.core.LinearEasing)), label = "t")
    val cyan = Color(0xFF35E0FF); val blue = Color(0xFF2D6AFF)
    androidx.compose.foundation.Canvas(modifier) {
        val n = 15; val gap = 4.dp.toPx(); val bw = 4.dp.toPx()
        val total = n * bw + (n - 1) * gap; val x0 = (size.width - total) / 2f
        for (i in 0 until n) {
            val d = (i - (n - 1) / 2f) / ((n - 1) / 2f)
            val env = Math.exp((-d * d * 2.6f).toDouble()).toFloat()
            val ang = t * 6.2831855f
            val wob = if (still) 0.5f else Math.abs(Math.sin((ang * 2 + i * 0.9f).toDouble()) * Math.sin((ang + i * 0.37f).toDouble())).toFloat()
            val amp = if (listening) 0.2f + lvl * 0.8f else if (thinking) 0.45f else 0.06f
            val h = (4.dp.toPx() + env * size.height * amp * wob).coerceAtMost(size.height)
            drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(cyan, blue), (size.height - h) / 2f, (size.height + h) / 2f),
                androidx.compose.ui.geometry.Offset(x0 + i * (bw + gap), (size.height - h) / 2f), androidx.compose.ui.geometry.Size(bw, h), androidx.compose.ui.geometry.CornerRadius(bw / 2f))
        }
    }
}

/** 1.4.202: nút nhỏ "Trợ lý AI" khi có hội thoại còn trong 10 phút mà lớp phủ đang ẩn; chạm để quay lại và nói tiếp. */
@Composable
fun AiChip(modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { while (true) { Ai.endIfExpired(); delay(15000) } }
    if (!Ai.live.value || S.voiceState.intValue != 0) return
    Box(modifier.navigationBarsPadding().padding(end = 12.dp, bottom = 84.dp)) {
        Box(
            Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xE60A1038)).border(1.dp, Color(0x9935E0FF), RoundedCornerShape(20.dp))
                .clickable { Voice.resume() }.padding(horizontal = 14.dp, vertical = 9.dp)
        ) { Text(L.tr("Trợ lý AI · nói tiếp"), color = Color(0xFFBFEFFF), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
    }
}

private val VOICE_SAMPLES = listOf("màu đỏ", "sáng hơn", "chế độ thở", "màu xanh lam", "tối hơn", "tắt đèn", "bật đèn", "độ sáng 50%", "màu tím", "thư giãn", "nhanh lên", "màu trắng", "đổi hiệu ứng", "thời tiết", "màu cam", "ban đêm", "SK ơi, gợi ý màu đèn", "SK ơi, kể chuyện vui")

/** Ô chat chứa một mẫu câu lệnh quanh nhân vật; chạm là chạy luôn. [left] = nằm bên trái nhân vật (đuôi ô quay về phía nhân vật). */
@Composable
private fun VBubble(text: String, left: Boolean, shift: Int, big: Boolean = false, onClick: () -> Unit) {
    val r = if (big) 22.dp else 16.dp
    val sh = if (left) RoundedCornerShape(r, r, 5.dp, r) else RoundedCornerShape(r, r, r, 5.dp)
    Box(
        Modifier.padding(start = if (left) 0.dp else shift.dp, end = if (left) shift.dp else 0.dp).clip(sh).background(Color(0x1FFFFFFF)).border(1.dp, Color(0x667DA8FF), sh)
            .clickable(onClick = onClick).padding(horizontal = if (big) 20.dp else 12.dp, vertical = if (big) 12.dp else 8.dp)
    ) { Text("“" + L.tr(text) + "”", color = Color(0xFFE8ECFF), fontSize = if (big) 18.sp else 13.sp, fontWeight = if (big) FontWeight.Medium else FontWeight.Normal, maxLines = 1) }
}

@Composable
private fun VPill(text: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0x2635E0FF)).border(1.dp, Color(0x9935E0FF), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)
    ) { Text(L.tr(text), color = Color(0xFFBFEFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}
