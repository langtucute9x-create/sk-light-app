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

/** Bộ nhận giọng nói của Android, cắm vào [Voice] dùng chung. */
object NgheAndroid : MayNghe {
    private var sr: SpeechRecognizer? = null
    private val h = Handler(Looper.getMainLooper())
    override fun coQuyen() = micAllowed(SA.app)
    override fun nghe() = start(SA.app)
    override fun tat() {
        h.removeCallbacksAndMessages(null)
        try { sr?.cancel(); sr?.destroy() } catch (_: Exception) {}
        sr = null
        quiet(false)
    }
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
        h.postDelayed({ quiet(false); h.postDelayed({ ensureSound(); if (my == Voice.gen) block() }, 300) }, 350)
    }

    /** Các bộ nhận giọng nói có trong máy, của Google đứng trước (bộ mặc định của một số máy không phản hồi). */
    private fun engines(c: Context): List<ComponentName> {
        val l = try { c.packageManager.queryIntentServices(Intent("android.speech.RecognitionService"), 0) } catch (e: Exception) { emptyList() }
        return l.mapNotNull { it.serviceInfo?.let { s -> ComponentName(s.packageName, s.name) } }
            .sortedByDescending { it.packageName.startsWith("com.google") }
    }

    /** Bắt đầu nghe (gọi trên luồng chính, đã có quyền micro). [attempt] = thứ tự bộ nhận giọng nói đang thử. */
    fun start(ctx: Context, attempt: Int = 0, retry: Int = 0) {
        val c = ctx.applicationContext
        val my = ++Voice.gen
        h.removeCallbacksAndMessages(null)
        Speaker.stop()
        try { sr?.cancel(); sr?.destroy() } catch (_: Exception) {}
        sr = null
        if (!try { SpeechRecognizer.isRecognitionAvailable(c) } catch (e: Exception) { false }) { Voice.show(5); return }
        val list = engines(c)
        val comp = list.getOrNull(attempt)
        Voice.engine = comp?.packageName ?: "mặc định của máy"
        Voice.phase.intValue = 0; Voice.level.floatValue = 0f
        quiet(true)
        try {
            val r = if (comp != null) SpeechRecognizer.createSpeechRecognizer(c, comp) else SpeechRecognizer.createSpeechRecognizer(c)
            // Chốt sớm: nhiều màn hình xe (ồn, mạng chậm) không tự nhận ra lúc người nói đã dứt câu nên chờ rất lâu.
            // Chữ nghe được đứng yên 1 giây thì bảo bộ nhận chốt lại; bộ nhận vẫn chưa trả kết quả thì dùng luôn chữ đang có.
            var done = false
            var lastText = ""
            val useHeard = Runnable {
                val heard = S.voiceHeard.value
                if (my == Voice.gen && !done && heard.isNotBlank()) {
                    done = true
                    h.removeCallbacksAndMessages(null)
                    try { r.cancel() } catch (_: Exception) {}
                    settle(my) { Voice.results(listOf(heard)) }
                }
            }
            val stable = Runnable {
                if (my == Voice.gen && !done) {
                    try { r.stopListening() } catch (_: Exception) {}
                    Voice.phase.intValue = 3
                    h.postDelayed(useHeard, 1200)
                }
            }
            r.setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    if (my != Voice.gen || done) return
                    done = true
                    h.removeCallbacksAndMessages(null)
                    val list2: List<String> = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: emptyList()
                    settle(my) { Voice.results(list2) }
                }
                override fun onError(code: Int) {
                    if (my != Voice.gen || done) return
                    // bộ nhận báo lỗi nhưng đã nghe được chữ: dùng chữ đó thay vì báo lỗi
                    if (S.voiceHeard.value.isNotBlank() && code != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { useHeard.run(); return }
                    h.removeCallbacksAndMessages(null)
                    // 11 = dịch vụ nhận giọng nói bị ngắt kết nối giữa chừng, 5 = lỗi phía máy khách, 8 = đang bận: tạo lại bộ nhận và thử một lần nữa.
                    if ((code == 11 || code == 5 || code == 8) && retry < 1) {
                        try { sr?.cancel(); sr?.destroy() } catch (_: Exception) {}
                        sr = null
                        h.postDelayed({ if (my == Voice.gen) start(c, attempt, retry + 1) }, 500)
                        return
                    }
                    settle(my) {
                        if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) Voice.closeOrPause() else
                        run { val m = when (code) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Không nghe thấy câu lệnh."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Cần có mạng để nhận giọng nói."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Bộ nhận giọng nói chưa có quyền micro. Vào Cài đặt máy, mục Ứng dụng, chọn Google, bật quyền Micro."
                            12, 13 -> "Bộ nhận giọng nói của máy chưa có tiếng Việt."
                            11 -> "Bộ nhận giọng nói của Google bị ngắt kết nối (mã 11). Bấm mic để thử lại."
                            else -> "Bộ nhận giọng nói báo lỗi (mã $code)."
                        }; Voice.show(6, msg = m); Notice.show(c, L.tr(m)) }      // 1.4.263: trên điện thoại lỗi này trước đây không hiện ở đâu
                    }
                }
                override fun onReadyForSpeech(p: Bundle?) { if (my == Voice.gen) Voice.phase.intValue = 1 }
                override fun onBeginningOfSpeech() { if (my == Voice.gen) Voice.phase.intValue = 2 }
                override fun onRmsChanged(v: Float) { if (my == Voice.gen) Voice.level.floatValue = ((v + 2f) / 12f).coerceIn(0f, 1f) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {
                    if (my == Voice.gen && !done) { Voice.phase.intValue = 3; Voice.level.floatValue = 0f; h.removeCallbacks(stable); h.removeCallbacks(useHeard); h.postDelayed(useHeard, 1500) }
                }
                override fun onPartialResults(b: Bundle?) {
                    if (my != Voice.gen) return
                    val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                    if (done) return
                    if (t.isNotBlank()) {
                        S.voiceHeard.value = t; if (Voice.phase.intValue < 2) Voice.phase.intValue = 2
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
            Voice.show(1)
            // Bộ nhận không báo "sẵn sàng" sau 3 giây: thử bộ kế tiếp, hết thì báo lỗi (trước đây thẻ đứng mãi ở "Đang nghe").
            h.postDelayed({
                if (my != Voice.gen || Voice.phase.intValue != 0) return@postDelayed
                if (attempt + 1 < list.size) start(c, attempt + 1)
                else { Voice.close(); Voice.show(6, msg = "Bộ nhận giọng nói của máy không phản hồi. Mở app Google một lần, cho phép dùng micro, rồi thử lại.") }
            }, 3000)
            // Quá 12 giây chưa có kết quả: bảo bộ nhận chốt lại; thêm 4 giây nữa vẫn không có thì dừng.
            h.postDelayed({ if (my == Voice.gen) try { r.stopListening() } catch (_: Exception) {} }, 12000)
            h.postDelayed({
                if (my != Voice.gen) return@postDelayed
                val heard = S.voiceHeard.value
                Voice.close()
                if (heard.isNotBlank()) Voice.results(listOf(heard))
                else Voice.close()
            }, 16000)
        } catch (e: Exception) { quiet(false); Voice.show(6, msg = "Không mở được bộ nhận giọng nói của máy.") }
    }
}

private fun micAllowed(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Việc của nút mic: chạm để nói, chạm lần nữa để hủy, chưa có quyền micro thì xin. */
@Composable
fun micTap(): () -> Unit {
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) Voice.start() else Notice.show(ctx, L.tr("Cần quyền micro để ra lệnh bằng giọng nói."), true)
    }
    return { if (S.voiceState.intValue == 1) Voice.close() else if (micAllowed(ctx)) Voice.start() else ask.launch(Manifest.permission.RECORD_AUDIO) }
}

/** Thẻ nhỏ dưới menu: đang nghe, kết quả, hoặc hướng dẫn. Ẩn khi không dùng. */
@Composable
fun VoicePanel(modifier: Modifier = Modifier) {
    val st = S.voiceState.intValue
    val tick = S.voiceTick.intValue
    if (st != 5) return          // 1.4.196: mọi phản hồi khác hiện trong lớp phủ giọng nói; 1.4.194: đang nghe / đã làm / chưa có lệnh hiện ở lớp phủ đáy màn hình (VoiceOverlay)
    val ctx = LocalContext.current
    LaunchedEffect(st, tick) { if (st == 2) { delay(2000); if (S.voiceState.intValue == 2) S.voiceState.intValue = 0 } }
    val again = { if (micAllowed(ctx)) Voice.start() else Voice.close() }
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


/** Nhân vật 3D đang chọn (Cài đặt > Khi lái xe > nút nổi): nghe thì phồng theo tiếng, xử lý thì lắc đầu, xong thì nhảy lên. */
@Composable
fun VMascot(size: Dp, st: Int, ph: Int, lvl: Float, still: Boolean) {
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

