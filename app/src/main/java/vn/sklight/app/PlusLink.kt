package vn.sklight.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf

/**
 * Quyền Hỗ trợ tiếp cận dùng để đọc app bản đồ và chia đôi màn hình:
 * bản đầy đủ = dịch vụ của chính SK Light; bản CH Play = dịch vụ của app SK Light Plus (chỉ khi máy có cài Plus).
 */
object Acc {
    fun pkg(c: Context): String = if (BuildConfig.PLAY) PlusLink.PKG else c.packageName
    /** Có tính năng này không: bản CH Play chưa cài Plus thì ẩn hết các mục liên quan. */
    fun available(c: Context) = !BuildConfig.PLAY || PlusLink.installed(c)
    fun on(c: Context) = available(c) &&
        (Settings.Secure.getString(c.contentResolver, "enabled_accessibility_services") ?: "").contains(pkg(c) + "/")
}

/**
 * Nối bản CH Play với app "SK Light Plus" (vn.sklight.plus, module plus, cài bằng APK ngoài CH Play).
 * Plus không có giao diện: chỉ giữ dịch vụ Hỗ trợ tiếp cận, đọc chữ / chụp màn hình / chia đôi màn hình khi SK Light hỏi,
 * và chỉ trả lời SK Light (kiểm tra chứng chỉ ký). SK Light cũng chỉ nối với Plus có chứng chỉ trong [Trust.CERTS].
 *
 * Giao thức (Messenger, phải khớp vn.sklight.plus.PlusService):
 *   SK Light gửi: 1 chào (replyTo, "maps" = gợi ý tên app bản đồ) · 2 cấu hình (arg1 đang đọc, arg2 đọc mọi app)
 *                 3 đọc chữ (arg1 số thứ tự, arg2 mọi app) · 4 chụp màn hình (arg1 số thứ tự) · 5 chia đôi màn hình
 *                 6 nhận dữ liệu Waze (arg1 1 bật / 0 tắt; Plus 1.2.0, VER 2)
 *   Plus gửi:     101 trạng thái (arg1 = 1 dịch vụ đang chạy, arg2 = phiên bản Plus) · 102 sự kiện ("pkg")
 *                 103 kết quả đọc chữ (arg1, "s" = Bundle SnapIO) · 104 ảnh chụp (arg1, "hb" HardwareBuffer, "cs" ColorSpace.Named)
 *                 105 trạng thái Waze (arg1, "lbl") · 106 số liệu Waze ("w") — xem [WazeLink]
 */
object PlusLink : ScreenSource {
    const val PKG = "vn.sklight.plus"
    private const val SVC = "vn.sklight.plus.PlusService"

    /** Plus đang nối và dịch vụ Hỗ trợ tiếp cận của Plus đang chạy. */
    val ready = mutableStateOf(false)
    val version = mutableStateOf(0)

    private val h = Handler(Looper.getMainLooper())
    private var app: Context? = null
    @Volatile private var remote: Messenger? = null
    private var bound = false
    private var seq = 0
    private val snaps = HashMap<Int, (Snap?) -> Unit>()
    private val shots = HashMap<Int, (Bitmap?) -> Unit>()

    fun installed(c: Context) = try { c.packageManager.getPackageInfo(PKG, 0); true } catch (_: Exception) { false }

    /** Gọi khi mở app / khi dịch vụ giữ kết nối chạy. Chỉ bản CH Play cần Plus; không có Plus thì không làm gì. */
    fun start(c: Context) {
        if (!BuildConfig.PLAY) return
        val a = c.applicationContext
        app = a
        if (bound) return
        if (!installed(a) || !Trust.ok(a, PKG)) return
        bound = try { a.bindService(Intent().setClassName(PKG, SVC), conn, Context.BIND_AUTO_CREATE) } catch (_: Exception) { false }
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, b: IBinder?) {
            if (b == null) return
            remote = Messenger(b)
            send(1, data = Bundle().apply { putStringArray("maps", NavListener.mapHints()) })
        }
        override fun onServiceDisconnected(name: ComponentName?) { remote = null; lost() }      // Plus bị tắt: máy tự nối lại khi Plus chạy lại
        override fun onBindingDied(name: ComponentName?) { reset() }                            // Plus vừa được cài lại / cập nhật
        override fun onNullBinding(name: ComponentName?) { reset() }
    }

    private fun reset() {
        remote = null; lost()
        val a = app ?: return
        try { a.unbindService(conn) } catch (_: Exception) {}
        bound = false
        h.postDelayed({ start(a) }, 3000)
    }

    private fun lost() {
        ready.value = false
        WazeLink.onState(-1, "")
        ScreenLogic.detach(this)
        snaps.values.toList().also { snaps.clear() }.forEach { it(null) }
        shots.values.toList().also { shots.clear() }.forEach { it(null) }
    }

    private val local = Messenger(Handler(Looper.getMainLooper()) { m -> try { handle(m) } catch (_: Throwable) {}; true })

    private fun handle(m: Message) {
        val a = app ?: return
        if (!Trust.uidOk(a, m.sendingUid, PKG)) return          // chỉ nhận tin của đúng app Plus đã ký khóa SK
        when (m.what) {
            101 -> {
                version.value = m.arg2
                val on = m.arg1 == 1
                ready.value = on
                if (on) ScreenLogic.attach(a, this) else ScreenLogic.detach(this)
                if (m.arg2 >= 2) WazeLink.sync()
            }
            102 -> m.data?.getString("pkg")?.let { ScreenLogic.onEvent(it) }
            105 -> WazeLink.onState(m.arg1, m.data?.getString("lbl") ?: "")
            106 -> WazeLink.onData(m.data?.getBundle("w"))
            103 -> snaps.remove(m.arg1)?.invoke(SnapIO.decode(m.data?.getBundle("s")))
            104 -> shots.remove(m.arg1)?.invoke(toBitmap(m.data))
        }
    }

    @Suppress("DEPRECATION")
    private fun toBitmap(d: Bundle?): Bitmap? {
        if (d == null || Build.VERSION.SDK_INT < 30) return null
        return try {
            d.classLoader = HardwareBuffer::class.java.classLoader
            val hb = d.getParcelable<HardwareBuffer>("hb") ?: return null
            val cs = ColorSpace.Named.values().getOrNull(d.getInt("cs", -1))?.let { ColorSpace.get(it) } ?: ColorSpace.get(ColorSpace.Named.SRGB)
            val b = Bitmap.wrapHardwareBuffer(hb, cs)?.copy(Bitmap.Config.ARGB_8888, false)
            hb.close(); b
        } catch (_: Throwable) { null }
    }

    private fun send(what: Int, arg1: Int = 0, arg2: Int = 0, data: Bundle? = null): Boolean {
        val r = remote ?: return false
        return try {
            r.send(Message.obtain(null, what, arg1, arg2).also { it.replyTo = local; if (data != null) it.data = data })
            true
        } catch (_: Exception) { false }
    }

    override fun snap(all: Boolean, cb: (Snap?) -> Unit) {
        val id = ++seq
        snaps[id] = cb
        if (!send(3, id, if (all) 1 else 0)) { snaps.remove(id); cb(null); return }
        h.postDelayed({ snaps.remove(id)?.invoke(null) }, 4000)
    }

    override fun shot(cb: (Bitmap?) -> Unit) {
        val id = ++seq
        shots[id] = cb
        if (!send(4, id)) { shots.remove(id); cb(null); return }
        h.postDelayed({ shots.remove(id)?.invoke(null) }, 5000)
    }

    /** Bật / tắt nhận số liệu Waze qua Plus. */
    fun waze(on: Boolean) { send(6, if (on) 1 else 0) }

    override fun split(): Boolean = ready.value && send(5)

    override fun config(active: Boolean, all: Boolean) { send(2, if (active) 1 else 0, if (all) 1 else 0) }
}
