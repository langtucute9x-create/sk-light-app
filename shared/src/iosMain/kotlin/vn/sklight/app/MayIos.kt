@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package vn.sklight.app

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechUtterance
import platform.CoreCrypto.CC_SHA256
import platform.Foundation.*
import platform.UIKit.popoverPresentationController
import platform.UIKit.UIApplication
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_after
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

class MayIos : May {
    override val laIphone = true
    override val phienBan = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String) ?: "?"
    override fun kho(ten: String): Kho = KhoIos(NSUserDefaults(suiteName = "vn.sklight.$ten"))
    override fun docTep(duong: String): ByteArray = docTepIos(duong)
    override fun bao(chu: String, lau: Boolean) {}            // iPhone không có dòng thông báo nổi ngoài app
    override fun moTrang(url: String) { NSURL.URLWithString(url)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) } }
    override fun giuManSang(giu: Boolean) { UIApplication.sharedApplication.idleTimerDisabled = giu }
    override fun saoChep(nhan: String, chu: String) { platform.UIKit.UIPasteboard.generalPasteboard.string = chu }
    // để máy tự lo phần tiếng: nhạc đang phát chỉ nhỏ đi lúc đọc rồi to lại, không bị dừng
    private val giong by lazy { AVSpeechSynthesizer().apply { usesApplicationAudioSession = false } }
    /** Chỉ đọc khi app đang mở: Apple không cho app Bluetooth phát tiếng ở nền. Máy chưa có giọng tiếng Việt thì im. */
    override fun noi(cau: String) {
        if (UIApplication.sharedApplication.applicationState != platform.UIKit.UIApplicationState.UIApplicationStateActive) return
        val v = AVSpeechSynthesisVoice.voiceWithLanguage("vi-VN") ?: return
        giong.speakUtterance(AVSpeechUtterance(string = cau).apply { voice = v })
    }
    private var loiCu = ""; private var loiLuc = 0L
    override fun noiLoi(cau: String) {
        if (L.cur.intValue != 0 || cau.isBlank() || (cau == loiCu && daBat() - loiLuc < 8000L)) return
        loiCu = cau; loiLuc = daBat(); noi(cau)
    }
    override val tenMay: String get() = tenMayIos()
    override val maMay: String by lazy { maMayKeychain() }
    override val lanBat: Int by lazy { lanBatIos() }
    override val coMang: Boolean get() = TheoMang.co
    override suspend fun goi(url: String, than: String?, dau: Map<String, String>, choMs: Int) = goiMang(url, than, dau, choMs)
    override val soBan: Int = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") as? String)?.toIntOrNull() ?: 0
    override suspend fun tai(url: String, toiDa: Int, co: Long, tien: (Int) -> Unit) = taiMang(url, toiDa)
    override fun chiaSe(chu: String) {
        val goc = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
        val b = platform.UIKit.UIActivityViewController(listOf(chu), null)
        b.popoverPresentationController?.let { it.sourceView = goc.view; it.sourceRect = goc.view.bounds }      // iPad bắt buộc có chỗ neo
        goc.presentViewController(b, true, null)
    }
}

private fun docTepIos(duong: String): ByteArray {
    val p = "${NSBundle.mainBundle.resourcePath}/compose-resources/composeResources/vn.sklight.app.res/$duong"
    return NSData.dataWithContentsOfFile(p)?.toBytes() ?: error("Thieu tep $duong trong app")
}

class KhoIos(private val u: NSUserDefaults) : Kho {
    override fun chuoi(k: String, d: String) = u.stringForKey(k) ?: d
    override fun so(k: String, d: Int) = if (coKhoa(k)) u.integerForKey(k).toInt() else d
    override fun soLon(k: String, d: Long) = if (coKhoa(k)) u.integerForKey(k).toLong() else d
    override fun co(k: String, d: Boolean) = if (coKhoa(k)) u.boolForKey(k) else d
    override fun coKhoa(k: String) = u.objectForKey(k) != null
    override fun ghi(f: GhiKho.() -> Unit) = object : GhiKho {
        override fun dat(k: String, v: String) = u.setObject(v, k)
        override fun dat(k: String, v: Int) = u.setInteger(v.toLong(), k)
        override fun dat(k: String, v: Long) = u.setInteger(v, k)
        override fun dat(k: String, v: Boolean) = u.setBool(v, k)
        override fun xoa(k: String) = u.removeObjectForKey(k)
    }.f()
}

actual fun henGioMay(): HenGio = object : HenGio {
    override fun sau(ms: Long, viec: () -> Unit): Hen {
        var bo = false
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, ms * 1_000_000L), dispatch_get_main_queue()) { if (!bo) viec() }
        return object : Hen { override fun huy() { bo = true } }
    }
}
actual fun gioMay(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
actual fun daBat(): Long = (platform.posix.clock_gettime_nsec_np(platform.posix.CLOCK_MONOTONIC.toUInt()) / 1_000_000u).toLong()
actual fun lich(ms: Long): Lich {
    val d = NSDate.dateWithTimeIntervalSince1970(ms / 1000.0); val cal = NSCalendar(NSCalendarIdentifierGregorian)
    val c = cal.components(NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitHour or NSCalendarUnitMinute or NSCalendarUnitSecond or NSCalendarUnitWeekday, d)
    val ngay = cal.ordinalityOfUnit(NSCalendarUnitDay, NSCalendarUnitYear, d).toInt()
    return Lich(c.year.toInt(), c.month.toInt(), c.day.toInt(), c.hour.toInt(), c.minute.toInt(), c.second.toInt(), c.weekday.toInt(), ngay, (cal.timeZone.secondsFromGMTForDate(d) / 60).toInt())
}
actual fun dauThapPhan(): Char = NSLocale.currentLocale.decimalSeparator.firstOrNull() ?: '.'
@Suppress("CAST_NEVER_SUCCEEDS")
actual fun boDau(s: String): String = (s.lowercase().replace('đ', 'd') as NSString).decomposedStringWithCanonicalMapping.filter { it.category != CharCategory.NON_SPACING_MARK && it.category != CharCategory.COMBINING_SPACING_MARK && it.category != CharCategory.ENCLOSING_MARK }
actual fun sha256Hex(b: ByteArray): String {
    val ra = UByteArray(32); val vao = if (b.isEmpty()) ByteArray(1) else b
    vao.usePinned { v -> ra.usePinned { r -> CC_SHA256(v.addressOf(0), b.size.toUInt(), r.addressOf(0)) } }
    return ra.joinToString("") { hex2(it.toInt()).lowercase() }
}
actual fun phong(ten: String, dam: FontWeight): Font = androidx.compose.ui.text.platform.Font("sk-$ten", { docTepIos("font/$ten") }, dam)
