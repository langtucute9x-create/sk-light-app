package vn.sklight.driver

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * 0.7.0: đọc cảnh báo bằng giọng tiếng Việt của máy (TextToSpeech, locale vi-VN). Chạy trong dịch vụ nền nên vẫn đọc khi app khác ở phía trước.
 * Máy không có giọng tiếng Việt thì [ok] = false: Engine dùng tiếng bíp như trước. Câu đọc chọn ở [Speak]; cùng một câu cách nhau ít nhất 8 giây.
 */
object Voice {
    private var tts: TextToSpeech? = null
    @Volatile var ok = false; private set
    /** Đã thử khởi động và biết máy không có giọng tiếng Việt (để màn Cài đặt báo). */
    @Volatile var missing = false; private set
    private val gate = Gate(8000L)

    fun init(c: Context) {
        if (tts != null) return
        try {
            tts = TextToSpeech(c.applicationContext) { st ->
                val t = tts ?: return@TextToSpeech
                if (st != TextToSpeech.SUCCESS) { missing = true; return@TextToSpeech }
                val r = t.setLanguage(Locale("vi", "VN"))
                ok = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
                missing = !ok
                if (ok) {
                    t.setSpeechRate(1.1f)
                    t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                }
            }
        } catch (_: Throwable) { missing = true }
    }

    /** Đọc [s] ngay (ngắt câu đang đọc) nếu câu này chưa đọc trong 8 giây gần đây. Trả về true nếu đã đọc. */
    fun say(s: String, now: Long): Boolean {
        val t = tts ?: return false
        if (!ok || !gate.allow(s, now)) return false
        return try { t.speak(s, TextToSpeech.QUEUE_FLUSH, null, "sk$now") == TextToSpeech.SUCCESS } catch (_: Throwable) { false }
    }

    fun shutdown() { try { tts?.shutdown() } catch (_: Throwable) {}; tts = null; ok = false }
}
