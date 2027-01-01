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
 * Trả lời bằng tiếng nói: bộ đọc chữ thành tiếng có sẵn của máy (không dùng AI).
 * Bộ đọc mặc định của máy không có tiếng Việt thì thử bộ đọc của Google. Không có giọng tiếng Việt thì app im lặng
 * (chỉ hiện chữ trên thẻ) và báo một lần; cách cài nằm ở Cài đặt > Trợ lý SK Light (AI).
 */
object Speaker : BoDoc {
    override fun say(text: String, force: Boolean, then: (() -> Unit)?) = say(SA.app, text, force, then)
    override fun changeVoice(text: String) = changeVoice(SA.app, text)
    override fun probe() { if (CauDoc.tiengViet) probe(SA.app) else state.intValue = 2 }
    override fun install() = install(SA.app)
    private const val GOOGLE = "com.google.android.tts"
    private val h = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    override val state = mutableIntStateOf(0)                 // 0 chưa mở, 1 đang mở, 2 dùng được, 3 máy không có giọng tiếng Việt
    var engine = ""                                  // gói của bộ đọc đang dùng
    private var triedGoogle = false
    private var waiting: ((TextToSpeech?) -> Unit)? = null
    private var onDone: (() -> Unit)? = null
    private var seq = 0
    @Volatile override var talking = false                    // 1.4.205: đang đọc một câu (để báo thời tiết chờ, không đè lên tiếng khác)
    private var told = false
    override val note = androidx.compose.runtime.mutableStateOf("")                    // bộ đọc vừa làm gì (hiện ở trang Trợ lý), để dò khi không nghe thấy tiếng
    private var focusReq: android.media.AudioFocusRequest? = null

    /**
     * Xin / trả quyền phát tiếng tạm thời quanh mỗi câu đọc. Nhiều màn hình xe chỉ cho app đang giữ quyền phát tiếng ra loa
     * (khi app bản đồ hay nhạc đang giữ thì câu trả lời của SK Light bị nuốt mất). Phỏng đoán theo mô tả của chủ dự án 25/11, chưa thử trên xe.
     */
    internal fun focus(on: Boolean) {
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
        NgheAndroid.ensureSound()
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
        if (!CauDoc.tiengViet) { NoiNgoai.doc(ctx, text, then); return }
        use(ctx) { e ->
            if (e != null) speak(e, text, then)
            else { noVoice(ctx); if (then != null) h.postDelayed({ then() }, 1200) }
            Unit
        }
    }

    private var lastErr = ""
    private var lastErrAt = 0L

    /**
     * Đọc to một câu báo lỗi (luôn bật, không có công tắc). Ngôn ngữ khác thì [NoiNgoai] đọc câu đã dịch.
     * Cùng một câu không đọc lại trong [gapMs] để lỗi lặp (tự nối lại hộp, gõ sai nhiều lần) không làm phiền.
     */
    fun err(ctx: Context, text: String, gapMs: Long = 8000L) {
        if (text.isBlank()) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (text == lastErr && now - lastErrAt < gapMs) return
        lastErr = text; lastErrAt = now
        if (!CauDoc.tiengViet) { NoiNgoai.doc(ctx, text); return }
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
    override fun reset() {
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

    override fun stop() { NoiNgoai.dung(); onDone = null; talking = false; focus(false); try { tts?.stop() } catch (e: Exception) {} }
}
