package vn.sklight.car.car

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.delay
import vn.sklight.car.core.VideoCfg

/**
 * Man hinh Compose ve len man hinh ao. Presentation khong co Activity nen phai tu gan
 * LifecycleOwner / SavedStateRegistryOwner / ViewModelStoreOwner vao cay View cho Compose.
 * Chi Android; kiem bang xe/DHU o Task 9. Goi [setTouch] tu luong bat ky (da quy doi sang pixel hinh ao).
 */
class CarPresentation(ctx: Context, display: Display, private val cfg: VideoCfg) :
    Presentation(ctx, display), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    private val registry = LifecycleRegistry(this)
    private val ssController = SavedStateRegistryController.create(this)
    private val vmStore = ViewModelStore()
    private var touch by mutableStateOf<Offset?>(null)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = ssController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = vmStore

    fun setTouch(p: TouchPoint?) { touch = p?.let { Offset(it.x, it.y) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ssController.performAttach()
        ssController.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        val view = ComposeView(context)
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setContent { TestScreen(cfg, touch) }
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

/** Man thu: logo SK, do phan giai, dong ho giay, cham tai diem cham. */
@Composable
private fun TestScreen(cfg: VideoCfg, touch: Offset?) {
    var sec by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(1000); sec++ } }
    Box(Modifier.fillMaxSize().background(Color(0xFF101418))) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("SK", color = Color(0xFFFFB300), fontSize = 96.sp)
            Text("${cfg.width}x${cfg.height} @${cfg.fps}", color = Color.White, fontSize = 32.sp)
            Text("%02d:%02d".format(sec / 60, sec % 60), color = Color.White, fontSize = 48.sp)
        }
        Canvas(Modifier.fillMaxSize()) {
            touch?.let { drawCircle(Color.Red, radius = 24f, center = it) }
        }
    }
}
