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
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.coroutines.MainScope
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIInterfaceOrientationMaskLandscapeRight
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.UIKit.UIWindowSceneGeometryPreferencesIOS
import platform.UIKit.UIApplication
import kotlin.experimental.ExperimentalNativeApi

private val hop by lazy { BoxSession(IosBleLink(), MainScope()) }

/** Biến môi trường để chụp ảnh kiểm tra, chỉ đọc trong bản Debug: SKL_DEMO=1, SKL_TRANG=<trang>:<trang con>, SKL_TOI=1, SKL_CUON=<px>, SKL_NGANG=1. */
@OptIn(ExperimentalNativeApi::class)
private fun bien(ten: String): String? = if (Platform.isDebugBinary) NSProcessInfo.processInfo.environment[ten] as? String else null

fun MainViewController(): UIViewController {
    may = MayIos(); S.nap()
    nghe(UIApplicationDidBecomeActiveNotification) { S.appVisible = true; S.uiStarted = true; Notice.winFocus = true; S.lastTouch = gio(); S.autoConnect() }
    nghe(UIApplicationWillResignActiveNotification) { S.appVisible = false; S.uiStarted = false; Notice.winFocus = false }
    S.chay(hop)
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
    trangTrangThai = TrangRieng({ CarStatusPage(false) }, { _, _ ->
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, bottom = 10.dp)) { CarStatusPage(false) }
    }),
    trangCaiDat = trangCaiDatIphone { S.pickNow.value = true },
    bangTren = { NhacBluetooth(it) },
)
