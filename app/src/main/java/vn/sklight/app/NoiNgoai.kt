package vn.sklight.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Giọng máy khi app để ngôn ngữ khác tiếng Việt. Tách khỏi [Speaker] vì Speaker chỉ mở được bộ đọc có giọng tiếng Việt. */
object NoiNgoai {
    private val h = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var san = false
    private val cho = ArrayList<Pair<String, (() -> Unit)?>>()
    private val xong = HashMap<String, (() -> Unit)?>()
    private var seq = 0

    /** Gọi trên luồng giao diện. Không đọc được thì vẫn gọi [then]. */
    fun doc(c: Context, cau: String, then: (() -> Unit)? = null) {
        val e = tts
        if (e != null && san) { phat(e, cau, then); return }
        cho.add(cau to then)
        if (e == null) tts = try { TextToSpeech(c.applicationContext) { st -> h.post { moXong(st == TextToSpeech.SUCCESS) } } } catch (_: Exception) { null }
        if (tts == null) moXong(false)
    }
    fun dung() { cho.clear(); xong.clear(); try { tts?.stop() } catch (_: Exception) {}; Speaker.focus(false) }

    private fun moXong(ok: Boolean) {
        val e = tts; val l = ArrayList(cho); cho.clear()
        if (!ok || e == null) { try { e?.shutdown() } catch (_: Exception) {}; tts = null; l.forEach { it.second?.invoke() }; return }      // lần sau mở lại
        san = true
        e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { h.post { het(id) } }
            @Deprecated("") override fun onError(id: String?) { h.post { het(id) } }
        })
        l.forEach { phat(e, it.first, it.second) }
    }
    private fun phat(e: TextToSpeech, cau: String, then: (() -> Unit)?) {
        val (chu, ma) = CauDoc.chon(cau) { m -> try { e.isLanguageAvailable(Locale.forLanguageTag(m)) >= TextToSpeech.LANG_AVAILABLE } catch (_: Exception) { false } } ?: run { then?.invoke(); return }
        val id = "ng${++seq}"; xong[id] = then
        try { e.language = Locale.forLanguageTag(ma) } catch (_: Exception) {}
        NgheAndroid.ensureSound(); Speaker.focus(true)
        val r = try { e.speak(chu, TextToSpeech.QUEUE_ADD, null, id) } catch (_: Exception) { TextToSpeech.ERROR }
        if (r != TextToSpeech.SUCCESS) het(id)
    }
    private fun het(id: String?) { val d = xong.remove(id); if (xong.isEmpty()) Speaker.focus(false); d?.invoke() }
}
