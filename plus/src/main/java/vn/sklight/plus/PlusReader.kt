package vn.sklight.plus

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent

/**
 * Dịch vụ Hỗ trợ tiếp cận của SK Light Plus. Chỉ làm "mắt" cho SK Light: báo khi màn hình app khác đổi, đọc chữ, chụp màn hình,
 * bật chia đôi màn hình. Không tự hiểu gì về bản đồ (việc đó SK Light làm, xem ScreenLogic bên app), nên Plus ít khi phải cập nhật.
 */
class PlusReader : AccessibilityService() {
    companion object { @Volatile var inst: PlusReader? = null }

    override fun onServiceConnected() { inst = this; PlusService.pushState() }
    override fun onUnbind(intent: Intent?): Boolean { if (inst === this) inst = null; PlusService.pushState(); return super.onUnbind(intent) }
    override fun onDestroy() { if (inst === this) inst = null; PlusService.pushState(); super.onDestroy() }
    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val pkg = e?.packageName?.toString() ?: return
        if (skip(pkg)) return
        PlusService.onEvent(pkg)
    }

    private fun skip(p: String) = p == packageName || p == PlusService.APP || p == "com.android.systemui" || p == "com.android.settings" ||
        p.contains("inputmethod") || p.contains("launcher")

    fun snap(all: Boolean): Bundle = SnapIO.collect(this, all, { PlusService.isMap(it) }, ::skip)

    /** Chụp màn hình (Android 11+). [cb] nhận ảnh dạng HardwareBuffer (gửi sang SK Light không phải chép) và mã ColorSpace.Named. */
    fun shot(cb: (HardwareBuffer?, Int) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { cb(null, -1); return }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(r: ScreenshotResult) { cb(r.hardwareBuffer, r.colorSpace.id) }
                override fun onFailure(code: Int) { cb(null, -1) }
            })
        } catch (_: Throwable) { cb(null, -1) }
    }

    fun split(): Boolean = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
}
