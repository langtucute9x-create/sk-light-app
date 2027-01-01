@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package vn.sklight.app

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import platform.AVFAudio.*
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState
import platform.darwin.NSObject

/** Bộ đọc chữ thành tiếng có sẵn của iPhone. Chỉ đọc khi app đang mở: Apple không cho app Bluetooth phát tiếng ở nền. */
object DocIos : BoDoc {
    override val state = mutableIntStateOf(0)
    override val note = mutableStateOf("")
    private var dangDoc: AVSpeechUtterance? = null
    private var xong: (() -> Unit)? = null
    override val talking: Boolean get() = may2.speaking || loa?.playing == true
    private val nghe = object : NSObject(), AVSpeechSynthesizerDelegateProtocol {
        override fun speechSynthesizer(synthesizer: AVSpeechSynthesizer, didFinishSpeechUtterance: AVSpeechUtterance) {
            henGio.sau(0) { if (didFinishSpeechUtterance == dangDoc) { dangDoc = null; val x = xong; xong = null; x?.invoke() }; hang.tiep() }
        }
    }

    // ----- giọng thu sẵn -----
    private val hang = HangCau({ talking }) { phatThu(it) || doc(it, false) }
    private var loa: AVAudioPlayer? = null
    private var giuTieng = false                     // đang làm nhỏ nhạc của app khác, phát xong phải trả lại
    private val ngheLoa = object : NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
            henGio.sau(0) { if (player == loa) { loa = null; hang.tiep(); if (loa == null) traTieng() } }
        }
    }
    private fun traTieng() {
        if (!giuTieng) return
        giuTieng = false
        AVAudioSession.sharedInstance().setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null)
    }
    private fun tatLoa() { loa?.stop(); loa = null; traTieng() }
    /** Phát câu có giọng thu. false = câu này chưa thu, hoặc máy không phát được: để giọng máy đọc. */
    private fun phatThu(cau: String): Boolean {
        if (!CauDoc.tiengViet) return false          // giọng thu là tiếng Việt
        val tep = GiongThu.tep(cau)?.let(::duongTepIos) ?: return false
        if (UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateActive || !NSFileManager.defaultManager.fileExistsAtPath(tep)) return false
        if (!NgheIos.dangNghe) {                     // đang nghe mic thì phần âm thanh là của mic, không đụng vào
            val am = AVAudioSession.sharedInstance()
            giuTieng = am.setCategory(AVAudioSessionCategoryPlayback, AVAudioSessionModeDefault, AVAudioSessionCategoryOptionDuckOthers, null) && am.setActive(true, null)
        }
        val m = AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(tep), error = null).apply { delegate = ngheLoa }
        loa = m
        if (m.play()) return true
        tatLoa(); return false
    }
    /** Câu app tự nói: có giọng thu thì phát giọng thu, đang có tiếng khác thì chờ đọc nối sau. */
    fun noi(cau: String) = hang.them(cau)
    // để máy tự lo phần tiếng: nhạc đang phát chỉ nhỏ đi lúc đọc rồi to lại, không bị dừng
    private val may2 by lazy { AVSpeechSynthesizer().apply { usesApplicationAudioSession = false; delegate = nghe } }

    // thang của Apple: 0,5 là tốc độ thường, 1 là nhanh nhất
    private val TOC_DO = floatArrayOf(0.5f, 0.56f, 0.62f)
    override val tocDo by lazy { mutableIntStateOf(may.kho("sklight").so("ttsRate", 1).coerceIn(0, 2)) }
    override fun datTocDo(muc: Int) { tocDo.intValue = muc.coerceIn(0, 2); may.kho("sklight").ghi { dat("ttsRate", tocDo.intValue) } }

    private fun cacGiong() = AVSpeechSynthesisVoice.speechVoices().filterIsInstance<AVSpeechSynthesisVoice>().filter { it.language.startsWith("vi") }.sortedBy { it.identifier }
    private fun coGiong(ma: String) = AVSpeechSynthesisVoice.voiceWithLanguage(ma) != null
    private fun giong(): AVSpeechSynthesisVoice? {
        val chon = may.kho("sklight").chuoi("ttsVoice")
        return (if (chon.isNotEmpty()) AVSpeechSynthesisVoice.voiceWithIdentifier(chon) else null) ?: AVSpeechSynthesisVoice.voiceWithLanguage("vi-VN")
    }

    /** [chen] = bỏ câu đang đọc dở; false thì đọc nối sau. Trả false khi máy không đọc được. */
    fun doc(cau: String, chen: Boolean, then: (() -> Unit)? = null): Boolean {
        if (UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateActive) return false
        val (chu, ma) = CauDoc.chon(cau, ::coGiong) ?: return false
        val v = if (CauDoc.tiengViet) giong() else AVSpeechSynthesisVoice.voiceWithLanguage(ma)
        state.intValue = if (v == null) 3 else 2
        if (v == null) return false
        if (chen) { hang.bo(); tatLoa(); xong = null; dangDoc = null; if (may2.speaking) may2.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate) }
        val u = AVSpeechUtterance(string = if (CauDoc.tiengViet) chu.replace("%", " phần trăm") else chu).apply { voice = v; rate = TOC_DO[tocDo.intValue] }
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
    override fun probe() { state.intValue = if (CauDoc.tiengViet && giong() == null) 3 else 2 }
    override fun reset() { stop(); state.intValue = 0 }
    override fun install() = Notice.show(L.tr("Vào Cài đặt iPhone, mục Trợ năng, Nội dung được đọc, Giọng nói, tải giọng Tiếng Việt."), true)
    override fun stop() { hang.bo(); tatLoa(); xong = null; dangDoc = null; if (may2.speaking) may2.stopSpeakingAtBoundary(AVSpeechBoundary.AVSpeechBoundaryImmediate) }
}
