package vn.sklight.app

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.coroutines.MainScope
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIBackgroundTaskInvalid
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIInterfaceOrientationMaskLandscapeRight
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.UIKit.UIWindowSceneGeometryPreferencesIOS
import platform.UIKit.UIApplication
import kotlin.experimental.ExperimentalNativeApi

private val link by lazy { IosBleLink() }
private val hop by lazy { BoxSession(link, MainScope()) }
private var daMo = false

/**
 * Chạy ngay khi iOS bật app, trước khi có màn hình: iOS có thể tự bật app ở nền để trả lại kết nối hộp, lúc đó không có giao diện nào được dựng.
 */
fun khoiDong() {
    if (daMo) return
    daMo = true
    may = MayIos(); TheoMang.chay(); ganKichHoat(); DongRieng.ungDung = { ResetBoxRow() }; S.nap(); Act.init()
    ganNhom(); Cong.noiKem = { ma, san, rot -> link.noiKem(ma, san, rot) }; Group.init()
    ganCanhBao(); duongNap = hop; ganNap { hop }; chonTep = { xong -> { moChonTep(xong) } }
    mayNghe = NgheIos; boDoc = DocIos; chamMic = { chamMicIos() }; DongRieng.cauLenh = { CmdList() }; Weather.load(); Ai.load()
    mayAnh = { MayAnhIos }; Cong.dangPhatTieng = { boDoc.talking }; Weather.xinViTri = { ViTri.xinPhep(); ViTri.bat() }
    Cong.coTrang = { it in TRANG_IPHONE }
    link.khiPhucHoi = { henGio.sau(0) { if (UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateBackground) ChayNen.vao() } }
    ChayNen.xinThem = ::xinThemGio
    nghe(UIApplicationDidBecomeActiveNotification) { S.appVisible = true; S.uiStarted = true; Notice.winFocus = true; S.lastTouch = gio(); ViTri.bat(); S.autoConnect() }
    nghe(UIApplicationWillResignActiveNotification) { if (S.voiceState.intValue != 0) Voice.close(); S.appVisible = false; S.uiStarted = false; Notice.winFocus = false }
    nghe(UIApplicationDidEnterBackgroundNotification) { ViTri.tat(); ChayNen.vao() }
    nghe(UIApplicationWillEnterForegroundNotification) { ChayNen.ra(); traGio() }
    S.chay(hop)
}

private var viecNen = UIBackgroundTaskInvalid
private fun traGio() { if (viecNen != UIBackgroundTaskInvalid) { UIApplication.sharedApplication.endBackgroundTask(viecNen); viecNen = UIBackgroundTaskInvalid } }
/** iOS cho thêm khoảng nửa phút lúc vừa ra nền. */
private fun xinThemGio() { traGio(); viecNen = UIApplication.sharedApplication.beginBackgroundTaskWithExpirationHandler { traGio() } }

/** Biến môi trường để chụp ảnh kiểm tra, chỉ đọc trong bản Debug: SKL_DEMO=1, SKL_TRANG=<trang>:<trang con>, SKL_TOI=1, SKL_CUON=<px>, SKL_NGANG=1. */
@OptIn(ExperimentalNativeApi::class)
private fun bien(ten: String): String? = if (Platform.isDebugBinary) NSProcessInfo.processInfo.environment[ten] as? String else null

fun MainViewController(): UIViewController {
    khoiDong()
    val trang = bien("SKL_TRANG")?.split(":")?.map { it.toInt() }
    if (trang != null) {
        splashDone = true; cuonDau = bien("SKL_CUON")?.toIntOrNull() ?: 0
        Theme.mode.intValue = if (bien("SKL_TOI") == "1") 1 else 0
        if (bien("SKL_DEMO") == "1") Demo.start() else if (Demo.on.value) Demo.stop(false)
        S.subPage.intValue = trang.getOrElse(1) { 0 }
        if (bien("SKL_NGANG") == "1") henGio.sau(800) {
            UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>().forEach { it.requestGeometryUpdateWithPreferences(UIWindowSceneGeometryPreferencesIOS(UIInterfaceOrientationMaskLandscapeRight), null) }
        }
    }
    return ComposeUIViewController {
        GiaoDien {
            val rieng = remember { phanIphone() }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val w = maxWidth.value.toInt(); val h = maxHeight.value.toInt()
                KhungApp(rieng, w > h && w >= 600, w, h, trang?.get(0) ?: 0)
            }
        }
    }
}

private fun nghe(ten: String?, viec: () -> Unit) { NSNotificationCenter.defaultCenter.addObserverForName(ten, null, NSOperationQueue.mainQueue) { viec() } }

/** Phần cắm vào khung chung trên iPhone. Để trống phần nào thì phần đó ẩn hẳn. */
fun phanIphone() = PhanRieng(
    trangDanDuong = trangDanDuongIphone(),
    trangTrangThai = TrangRieng({ CarStatusPage(false) }, { _, _ ->
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, bottom = 10.dp)) { CarStatusPage(false) }
    }),
    trangCaiDat = trangCaiDatIphone { S.pickNow.value = true },
    bangTren = { NhacBluetooth(it); FwBanner(it) },
    hangNhom = { GroupStrip(it) }, nhomDangChay = { Group.active.intValue >= 0 },
    nutMic = { MicBtn(it) },
    lopTren = { FwDialog(); VoiceOverlay(Modifier.align(Alignment.BottomCenter)); AiChip(Modifier.align(Alignment.BottomEnd)) },
    canNhapMa = ::canNhapMa, trangNhapMa = { ActivationPage(true) }, giuTrang = { Upg.keepPage(it, Iap.active()) },
)

/** Trang con riêng mà iPhone đã có: 4 trợ lý giọng nói, 17 nâng cấp phần mềm hộp, 19 kiểm tra lỗi. */
private val TRANG_IPHONE = setOf(4, 17, 19)
