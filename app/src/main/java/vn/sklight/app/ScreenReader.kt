package vn.sklight.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent

/**
 * Dịch vụ Hỗ trợ tiếp cận của SK Light (chỉ có ở bản đầy đủ, bản CH Play gỡ khỏi manifest).
 * Chỉ làm "mắt": đọc chữ và chụp màn hình cho [ScreenLogic]; cách hiểu màn hình app bản đồ nằm ở [ScreenLogic].
 * Bản CH Play nhận đúng các việc này từ app SK Light Plus ([PlusLink]).
 */
class ScreenReader : AccessibilityService(), ScreenSource {
    companion object { @Volatile var inst: ScreenReader? = null }

    // 1.4.210: bỏ phím vô lăng học trong app (dùng biểu tượng "SK Light Mic" làm Ứng dụng điều hướng thay thế). Không chặn phím nào nữa.
    override fun onKeyEvent(e: android.view.KeyEvent): Boolean = false

    override fun onServiceConnected() { inst = this; ScreenLogic.attach(this, this); KhoiDong.vao(this, "quyền Hỗ trợ tiếp cận", false) }
    override fun onUnbind(intent: Intent?): Boolean { if (inst === this) inst = null; ScreenLogic.detach(this); return super.onUnbind(intent) }
    override fun onDestroy() { if (inst === this) inst = null; ScreenLogic.detach(this); super.onDestroy() }
    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val pkg = e?.packageName?.toString() ?: return
        if (skip(pkg)) return
        ScreenLogic.onEvent(pkg)
    }

    private fun skip(p: String) = p == packageName || p == PlusLink.PKG || p == "com.android.systemui" || p == "com.android.settings" ||
        p.contains("inputmethod") || p.contains("launcher")

    override fun snap(all: Boolean, cb: (Snap?) -> Unit) {
        cb(try { SnapIO.decode(SnapIO.collect(this, all, { NavListener.isMapApp(it) }, ::skip)) } catch (_: Throwable) { null })
    }

    override fun shot(cb: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { cb(null); return }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(r: ScreenshotResult) {
                    val bmp = try {
                        val hb = r.hardwareBuffer
                        val b = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                        hb.close(); b
                    } catch (_: Throwable) { null }
                    cb(bmp)
                }
                override fun onFailure(code: Int) { cb(null) }
            })
        } catch (_: Throwable) { cb(null) }
    }

    override fun split(): Boolean = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
}
