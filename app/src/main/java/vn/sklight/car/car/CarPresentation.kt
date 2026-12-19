package vn.sklight.car.car

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import vn.sklight.car.core.VideoCfg

/**
 * Man hinh Compose ve len man hinh ao. Presentation khong co Activity nen phai tu gan
 * LifecycleOwner / SavedStateRegistryOwner / ViewModelStoreOwner vao cay View cho Compose.
 * Chi Android. Chieu khung launcher ([LauncherHost]); cham tu xe bom vao Compose qua [dispatchTouch].
 */
class CarPresentation(ctx: Context, display: Display, private val cfg: VideoCfg) :
    Presentation(ctx, display), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    private val registry = LifecycleRegistry(this)
    private val ssController = SavedStateRegistryController.create(this)
    private val vmStore = ViewModelStore()
    private var composeView: ComposeView? = null
    private var downTime = 0L

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = ssController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = vmStore

    /**
     * Bơm một chạm thật vào cây Compose (toạ độ đã quy đổi sang pixel hình ảo).
     * [motionAction] là hằng [MotionEvent] (ACTION_DOWN/MOVE/UP). Phải gọi trên luồng chính.
     */
    fun dispatchTouch(x: Float, y: Float, motionAction: Int) {
        if (motionAction == MotionEvent.ACTION_DOWN) downTime = SystemClock.uptimeMillis()
        val ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), motionAction, x, y, 0)
        composeView?.dispatchTouchEvent(ev)
        ev.recycle()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ssController.performAttach()
        ssController.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        val view = ComposeView(context)
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setContent { LauncherHost(cfg) }
        composeView = view
        setContentView(view)
    }

    override fun onStart() { super.onStart(); registry.currentState = Lifecycle.State.RESUMED }

    override fun onStop() {
        registry.currentState = Lifecycle.State.CREATED
        super.onStop()
    }

    /** Presentation dung mot lan: DESTROYED khong quay lai duoc. */
    private fun destroy() {
        // INITIALIZED -> DESTROYED nem IllegalStateException (dismiss truoc show, hoac he thong cancel khi display bi go).
        if (registry.currentState != Lifecycle.State.INITIALIZED &&
            registry.currentState != Lifecycle.State.DESTROYED) {
            registry.currentState = Lifecycle.State.DESTROYED
        }
        vmStore.clear()
    }

    override fun dismiss() {
        super.dismiss()
        destroy()
    }

    /** Display bi go thi he thong goi cancel() (khong qua dismiss()), nen cung can dung guard. */
    override fun cancel() {
        super.cancel()
        destroy()
    }
}
