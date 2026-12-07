package vn.sklight.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Xem trực tiếp màn Lái xe của SK Driver ngay trong SK Light. SK Light KHÔNG nối camera: nó đưa một mặt vẽ cho SK Driver (dịch vụ ShareService,
 * SK Driver kiểm tra chứng chỉ ký của SK Light) và SK Driver vẽ nguyên màn hình của nó lên đó. Chạm vào nút Cân chỉnh / Cài đặt trên hình thì mở SK Driver đúng màn đó.
 */
object DriverShare {
    private const val PKG = "vn.sklight.driver"
    private var out: Messenger? = null
    private var surface: Surface? = null
    private var w = 0
    private var h = 0
    private var bound = false
    private var app: Context? = null

    /** Trạng thái hiện đè lên khung hình; rỗng = đang có hình. */
    val state = mutableStateOf("Đang nối SK Driver…")
    private var lastOk = 0L

    private val reply = Messenger(Handler(Looper.getMainLooper()) { m ->
        if (m.what == 5) {
            val e = m.data?.getString("e") ?: ""
            state.value = if (e.isNotEmpty()) e else if (m.arg1 > 0) "" else "Đã nối SK Driver, đang chờ hình…"
            lastOk = android.os.SystemClock.elapsedRealtime()
        }
        if (m.what == 4 && m.arg1 >= 0) try {
            app?.startActivity(Intent().setComponent(ComponentName(PKG, "$PKG.MainActivity")).putExtra("screen", m.arg1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) {}
        true
    })

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) { out = Messenger(b); state.value = "Đã nối SK Driver, đang chờ hình…"; push() }
        override fun onServiceDisconnected(n: ComponentName?) { out = null; state.value = "SK Driver đã dừng. Chạm để mở lại." }
    }

    fun bind(c: Context) {
        app = c.applicationContext
        if (bound) return
        state.value = "Đang nối SK Driver…"; bindAt = android.os.SystemClock.elapsedRealtime()
        bound = try { c.applicationContext.bindService(Intent().setComponent(ComponentName(PKG, "$PKG.ShareService")), conn, Context.BIND_AUTO_CREATE) } catch (_: Throwable) { false }
        if (!bound) state.value = noLink()
    }

    private var tries = 0
    /** Lời báo khi chưa nối được: nói đúng bản SK Driver đang cài trên máy, không đoán. */
    private fun noLink(): String {
        val v = try { app?.packageManager?.getPackageInfo(PKG, 0)?.versionName } catch (_: Throwable) { null }
        return if (v == null) "Máy chưa cài SK Driver. Bấm Mở SK Driver hoặc cài SK Driver bản 0.4.2 trở lên."
        else "SK Driver $v đã cài nhưng chưa trả lời (thử nối lại lần $tries). Mở SK Driver một lần rồi quay lại SK Light."
    }

    /** Gọi đều từ khung hình: SK Driver không báo gì quá 3 giây thì nói rõ. */
    fun watch() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (bound && out != null && state.value.isEmpty() && now - lastOk > 3000) state.value = "SK Driver không còn gửi hình."
        if (out == null && (state.value.startsWith("Đang nối") || state.value.startsWith("SK Driver ") || state.value.startsWith("Máy chưa")) && now - bindAt > 3000) {
            tries++
            state.value = noLink()
            // Nối không được thì gỡ rồi nối lại sau mỗi 3 giây (trước đây chỉ nối một lần rồi bỏ)
            try { app?.unbindService(conn) } catch (_: Throwable) {}
            bound = false; bind(app ?: return)
            state.value = noLink()
        }
    }
    private var bindAt = 0L

    fun unbind() {
        send(Message.obtain(null, 2))
        if (bound) try { app?.unbindService(conn) } catch (_: Throwable) {}
        bound = false; out = null
    }

    private fun send(m: Message) { try { out?.send(m) } catch (_: Throwable) {} }

    private fun push() {
        val s = surface ?: return
        if (w <= 0 || h <= 0) return
        send(Message.obtain(null, 1, w, h).apply { data = Bundle().apply { putParcelable("s", s) }; replyTo = reply })
    }

    private var owner: SurfaceTexture? = null

    fun setSurface(st: SurfaceTexture, ww: Int, hh: Int) {
        val old = surface
        owner = st; surface = Surface(st); w = ww; h = hh; push()
        try { old?.release() } catch (_: Throwable) {}
    }

    /** Khung hình bị gỡ. Chỉ thôi vẽ khi đó đúng là khung đang dùng (lúc phóng to / thu nhỏ, khung mới có thể đã thay vào trước). */
    fun clear(st: SurfaceTexture) {
        if (st !== owner) return
        send(Message.obtain(null, 2)); try { surface?.release() } catch (_: Throwable) {}
        surface = null; owner = null
    }

    val full = mutableStateOf(false)

    fun resize(st: SurfaceTexture, ww: Int, hh: Int) { if (st === owner) { w = ww; h = hh; push() } }

    fun tap(x: Float, y: Float) {
        // chưa nối được hoặc SK Driver đã dừng: chạm là mở SK Driver
        if (out == null) { try { app?.packageManager?.getLaunchIntentForPackage(PKG)?.let { app?.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } catch (_: Throwable) {}; return }
        send(Message.obtain(null, 3, x.toInt(), y.toInt()).apply { replyTo = reply })
    }
}

/** Khung hình 16:9 chiếu màn Lái xe của SK Driver, có nút phóng to toàn màn hình. */
@Composable
fun DriverMirror() {
    val ctx = LocalContext.current
    DisposableEffect(Unit) { DriverShare.bind(ctx); onDispose { DriverShare.full.value = false; DriverShare.unbind() } }
    LaunchedEffect(Unit) { while (true) { delay(1000); DriverShare.watch() } }
    val full = DriverShare.full.value
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(Theme.r(10))).background(Color.Black), contentAlignment = Alignment.Center) {
        if (!full) MirrorView(false) else T("Đang xem toàn màn hình", 13, FontWeight.Bold, Color.White)
    }
    if (full) Dialog(onDismissRequest = { DriverShare.full.value = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) { MirrorView(true) }
    }
}

/** Mặt vẽ + dòng trạng thái + nút phóng to / thu nhỏ (giữa cạnh dưới, tránh hai nút Cân chỉnh và Cài đặt của SK Driver ở hai góc). */
@Composable
private fun MirrorView(full: Boolean) {
    val st = DriverShare.state.value
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                TextureView(c).apply {
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { DriverShare.setSurface(st, w, h) }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) { DriverShare.resize(st, w, h) }
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { DriverShare.clear(st); return true }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                    }
                    var lx = 0f; var ly = 0f
                    setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_UP) { lx = e.x; ly = e.y }; false }
                    setOnClickListener { DriverShare.tap(lx, ly) }
                }
            }
        )
        if (st.isNotEmpty()) Box(Modifier.fillMaxSize().background(Color(0xCC000000)).padding(16.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T(st, 13, FontWeight.Bold, Color.White)
                // chưa có hình (SK Driver chưa chạy, đã dừng, mất camera): nút mở thẳng SK Driver
                if (!st.startsWith("Đang nối")) {
                    Spacer(Modifier.height(10.dp))
                    val c = LocalContext.current
                    Box(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(Pink).clickable { if (DriverLink.installed(c)) DriverLink.open(c) else DriverLink.get(c) }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                        T(if (DriverLink.installed(c)) "Mở SK Driver" else "Tải SK Driver", 13, FontWeight.ExtraBold, Color.White)
                    }
                }
            }
        }
        val sz = if (full) 52 else 40
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = (if (full) 16 else 8).dp).size(sz.dp).clip(CircleShape)
                .background(Color(0xD0141416)).clickable { DriverShare.full.value = !full },
            contentAlignment = Alignment.Center
        ) { Icon(if (full) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, L.tr(if (full) "Thu nhỏ" else "Phóng to"), tint = Color.White, modifier = Modifier.size((sz * 0.6f).dp)) }
    }
}
