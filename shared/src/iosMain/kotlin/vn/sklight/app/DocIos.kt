package vn.sklight.app

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import platform.AVFAudio.*
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState
import platform.darwin.NSObject

/** Bộ đọc chữ thành tiếng có sẵn của iPhone. Chỉ đọc khi app đang mở: Apple không cho app Bluetooth phát tiếng ở nền. */
object DocIos : BoDoc {
    override val state = mutableIntStateOf(0)
    override val note = mutableStateOf("")
    private var dangDoc: AVSpeechUtterance? = null
    private var xong: (() -> Unit)? = null
    override val talking: Boolean get() = may2.speaking
    private val nghe = object : NSObject(), AVSpeechSynthesizerDelegateProtocol {
        override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didFinishSpeechUtterance: AVSpeechUtterance) {
            henGio.sau(0) { if (didFinishSpeechUtterance == dangDoc) { dangDoc = null; val x = xong; xong = null; x?.invoke() } }
        }
    }
    // để máy tự lo phần tiếng: nhạc đang phát chỉ nhỏ đi lúc đọc rồi to lại, không bị dừng
    private val may2 by lazy { AVSpeechSynthesizer().apply { usesApplicationAudioSession = false; delegate = nghe } }

    private fun cacGiong() = AVSpeechSynthesisVoice.speechVoices().filterIsInstance<AVSpeechSynthesisVoice>().filter { it.language.startsWith("vi") }.sortedBy { it.identifier }
    private fun giong(): AVSpeechSynthesisVoice? {
        val chon = may.kho("sklight").chuoi("ttsVoice")
        return (if (chon.isNotEmpty()) AVSpeechSynthesisVoice.voiceWithIdentifier(chon) else null) ?: AVSpeechSynthesisVoice.voiceWithLanguage("vi-VN")
    }

    /** [chen] = bỏ câu đang đọc dở; false thì đọc nối sau. Trả false khi máy không đọc được. */
    fun doc(cau: String, chen: Boolean, then: (() -> Unit)? = null): Boolean {
        if (UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateActive) return false
        val v = giong(); state.intValue = if (v == null) 3 else 2
        if (v == null) return false
        if (chen) { xong = null; dangDoc = null; if (may2.speaking) may2.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate) }
        val u = AVSpeechUtterance(string = cau.replace("%", " phần trăm")).apply { voice = v }
        if (chen || then != null) { dangDoc = u; xong = then }
        may2.speakUtterance(u); return true
    }

    override fun say(text: String, force: Boolean, then: (() -> Unit)?) {
        if ((!force && !S.voiceReply.value) || !doc(text, true, then)) { if (then != null) henGio.sau(1200) { then() } }
    }
    override fun changeVoice(text: String) {
        val l = cacGiong()
        if (l.size < 2) { say("Máy này chỉ có một giọng tiếng Việt", true); return }
        val cu = giong()?.identifier; val moi = l[(l.indexOfFirst { it.identifier == cu } + 1) % l.size]
        may.kho("sklight").ghi { dat("ttsVoice", moi.identifier) }; say(text, true)
    }
    override fun probe() { state.intValue = if (giong() == null) 3 else 2 }
    override fun reset() { stop(); state.intValue = 0 }
    override fun install() = Notice.show(L.tr("Vào Cài đặt iPhone, mục Trợ năng, Nội dung được đọc, Giọng nói, tải giọng Tiếng Việt."), true)
    override fun stop() { xong = null; dangDoc = null; if (may2.speaking) may2.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate) }
}
