@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package vn.sklight.app

import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.cinterop.get
import platform.AVFAudio.*
import platform.Foundation.NSLocale
import platform.Speech.*

/**
 * Bộ nhận giọng nói có sẵn của iPhone (tiếng Việt), cắm vào [Voice] dùng chung. Chỉ nghe sau khi bấm mic, xong một câu là tắt micro.
 * Các mốc thời gian giống bản Android: chữ đứng yên 1 giây thì chốt, quá 12 giây thì chốt, thêm 4 giây không có gì thì dừng.
 */
object NgheIos : MayNghe {
    private var may1: AVAudioEngine? = null
    private var xin: SFSpeechAudioBufferRecognitionRequest? = null
    private var viec: SFSpeechRecognitionTask? = null
    private var giuTieng = false                     // app đang giữ phần âm thanh của máy (nhạc nhỏ đi), phải trả lại

    val dangNghe get() = giuTieng
    override fun coQuyen() = SFSpeechRecognizer.authorizationStatus() == SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized &&
        AVAudioSession.sharedInstance().recordPermission == AVAudioSessionRecordPermissionGranted

    /** Hỏi lần lượt hai quyền của Apple: nhận dạng giọng nói rồi micro. [xong] chạy trên luồng giao diện. */
    fun xinQuyen(xong: (Boolean) -> Unit) {
        SFSpeechRecognizer.requestAuthorization { st ->
            if (st != SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized) henGio.sau(0) { xong(false) }
            else AVAudioSession.sharedInstance().requestRecordPermission { ok -> henGio.sau(0) { xong(ok) } }
        }
    }

    override fun tat() {
        viec?.cancel(); viec = null
        ngungThu(); xin = null
        if (giuTieng) { giuTieng = false; AVAudioSession.sharedInstance().setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null) }
    }
    private fun ngungThu() {
        may1?.let { if (it.running) it.stop(); it.inputNode.removeTapOnBus(0u) }
        may1 = null; xin?.endAudio()
    }
    private fun loi(cau: String) { tat(); Voice.phase.intValue = 0; Voice.level.floatValue = 0f; Voice.show(6, msg = cau); Notice.show(L.tr(cau), true) }

    override fun nghe() {
        val my = ++Voice.gen
        boDoc.stop(); tat()
        Voice.phase.intValue = 0; Voice.level.floatValue = 0f
        val bo = SFSpeechRecognizer(NSLocale("vi-VN"))
        if (!bo.available) { loi(if (may.coMang) "iPhone chưa nhận được tiếng Việt lúc này, thử lại sau." else "Cần có mạng để nhận giọng nói."); return }
        // micro của iPhone, tiếng ra loa xe như cũ: không chuyển loa xe sang kiểu gọi điện
        val am = AVAudioSession.sharedInstance()
        giuTieng = am.setCategory(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionModeDefault,
            AVAudioSessionCategoryOptionDuckOthers or AVAudioSessionCategoryOptionAllowBluetoothA2DP or AVAudioSessionCategoryOptionDefaultToSpeaker, null) && am.setActive(true, null)
        val m = AVAudioEngine(); val vao = m.inputNode; val dang = vao.outputFormatForBus(0u)
        if (!giuTieng || dang.sampleRate <= 0.0 || dang.channelCount == 0u) { loi("Chưa mở được micro. Đang gọi điện hoặc app khác đang dùng micro thì tắt đi rồi thử lại."); return }
        val x = SFSpeechAudioBufferRecognitionRequest().apply { shouldReportPartialResults = true; taskHint = SFSpeechRecognitionTaskHintSearch }
        xin = x; may1 = m
        var xong = false; var cu = ""
        fun dungChu() {
            val chu = S.voiceHeard.value
            if (my != Voice.gen || xong || chu.isBlank()) return
            xong = true; tat(); Voice.results(listOf(chu))
        }
        fun chot() { if (my == Voice.gen && !xong) { ngungThu(); Voice.phase.intValue = 3; Voice.level.floatValue = 0f; henGio.sau(1200) { dungChu() } } }
        val yen = Viec { chot() }
        vao.installTapOnBus(0u, 1024u, dang) { b, _ ->
            if (b != null) {
                x.appendAudioPCMBuffer(b)
                val n = b.frameLength.toInt(); val d = b.floatChannelData?.get(0)
                if (d != null && n > 0) {
                    var t = 0f; for (i in 0 until n) t += d[i] * d[i]
                    val db = 20f * log10(sqrt(t / n) + 1e-6f); val muc = ((db + 50f) / 40f).coerceIn(0f, 1f)
                    henGio.sau(0) { if (my == Voice.gen && !xong && may1 != null) Voice.level.floatValue = muc }
                }
            }
        }
        m.prepare()
        if (!m.startAndReturnError(null)) { loi("Chưa mở được micro. Đang gọi điện hoặc app khác đang dùng micro thì tắt đi rồi thử lại."); return }
        viec = bo.recognitionTaskWithRequest(x) { kq, err ->
            val ds = kq?.transcriptions?.filterIsInstance<SFTranscription>()?.map { it.formattedString }?.filter { it.isNotBlank() }.orEmpty()
            val cuoi = kq?.final == true; val hong = err != null
            henGio.sau(0) {
                if (my != Voice.gen || xong) return@sau
                val chu = ds.firstOrNull().orEmpty()
                if (chu.isNotEmpty()) {
                    S.voiceHeard.value = chu; if (Voice.phase.intValue < 2) Voice.phase.intValue = 2
                    if (chu != cu) { cu = chu; if (may1 != null) { yen.huy(); yen.sau(1000) } }
                }
                if (cuoi && ds.isNotEmpty()) { xong = true; yen.huy(); tat(); Voice.results(ds.take(3)) }
                else if (hong || cuoi) {
                    yen.huy()
                    if (S.voiceHeard.value.isNotBlank()) dungChu()
                    else { xong = true; if (!may.coMang) loi("Cần có mạng để nhận giọng nói.") else { tat(); Voice.closeOrPause() } }
                }
            }
        }
        Voice.show(1); Voice.phase.intValue = 1
        henGio.sau(12_000) { if (my == Voice.gen && !xong && may1 != null) { yen.huy(); chot() } }
        henGio.sau(16_000) { if (my == Voice.gen && !xong) { yen.huy(); xong = true; tat(); Voice.closeOrPause() } }
    }
}

/** Nút mic trên iPhone: lần đầu thì hỏi quyền, đã từ chối thì chỉ chỗ bật lại. */
fun chamMicIos(): () -> Unit = {
    if (S.voiceState.intValue == 1) Voice.close()
    else NgheIos.xinQuyen { ok -> if (ok) Voice.start() else Notice.show(L.tr("Cần quyền micro. Vào Cài đặt iPhone, mục Ứng dụng, SK Light, bật Micro và Nhận dạng giọng nói."), true) }
}
