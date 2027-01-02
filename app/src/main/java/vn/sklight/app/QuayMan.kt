package vn.sklight.app

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import androidx.compose.runtime.mutableStateOf

/**
 * Android 10 trở xuống: dịch vụ Hỗ trợ tiếp cận không chụp được màn hình, nên xin quyền quay màn hình để lấy ảnh thay (chỉ bản APK, mặc định tắt).
 * Android hỏi người dùng mỗi lần app khởi động lại; bị từ chối thì không hỏi nữa cho tới khi người dùng tự bấm.
 * Ảnh chỉ lấy lúc cần đọc: mỗi lần dựng một màn hình ảo mới rồi bỏ ngay, giữa hai lần máy không phải dựng hình thừa.
 * Đo 02/01/2027 trên Android 10: giữ một màn hình ảo rồi gắn lại chỗ vẽ thì màn hình đứng yên không có hình nào tới.
 * (Android 14 trở lên cấm dựng nhiều màn hình ảo trong một lần cho phép, nhưng máy đó chụp được bằng Hỗ trợ tiếp cận nên không dùng tới đây.)
 */
object QuayMan {
    val bat = mutableStateOf(false)                 // công tắc trong cài đặt
    val dang = mutableStateOf(false)                // đã được phép và đang lấy ảnh được
    private var daHoi = false                       // mỗi lần app chạy chỉ tự hỏi một lần

    /** Máy này cần cách quay màn hình không. */
    fun can() = co(TinhNang.DOC_MAN_HINH) && Build.VERSION.SDK_INT < 30
    /** Lấy được ảnh màn hình không, bằng cách nào cũng được. */
    fun chupDuoc() = if (can()) dang.value else Build.VERSION.SDK_INT >= 30

    fun datBat(c: Context, v: Boolean) {
        bat.value = v; S.saveSettings()
        if (v) xin(c) else c.stopService(Intent(c, QuayService::class.java))
    }
    fun khiMoApp(c: Context) { if (can() && bat.value && !dang.value && !daHoi) xin(c) }
    fun xin(c: Context) {
        daHoi = true
        try { c.startActivity(Intent(c, XinQuayActivity::class.java).apply { if (c !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) } catch (_: Exception) {}
    }
    /** Chụp một ảnh; gọi và trả lời trên luồng chính, null khi không chụp được. */
    fun chup(cb: (Bitmap?) -> Unit) { val s = QuayService.inst; if (s == null) cb(null) else s.chup(cb) }
}

/** Màn trong suốt chỉ để hiện hộp hỏi quyền quay màn hình của Android. */
class XinQuayActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (b != null) return                       // màn dựng lại khi hộp hỏi đang mở: chờ kết quả, không hỏi chồng
        try { startActivityForResult((getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent(), 1) } catch (_: Exception) { finish() }
    }
    @Deprecated("Đủ dùng cho một hộp hỏi")
    override fun onActivityResult(q: Int, r: Int, d: Intent?) {
        if (r == RESULT_OK && d != null) try { startForegroundService(Intent(this, QuayService::class.java).putExtra("ma", r).putExtra("du", d)) } catch (_: Exception) {}
        finish()
    }
}

/** Giữ quyền quay màn hình trong lúc app chạy. Android bắt phải là dịch vụ có thông báo. */
class QuayService : Service() {
    companion object { @Volatile var inst: QuayService? = null }
    private val chinh = Handler(Looper.getMainLooper())
    private var luong: HandlerThread? = null
    private var quay: MediaProjection? = null
    private var ban = false
    private val khiDung = object : MediaProjection.Callback() { override fun onStop() { chinh.post { stopSelf() } } }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        try {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel("quay", L.tr("SK Light đang đọc màn hình"), NotificationManager.IMPORTANCE_LOW))
            val n = Notification.Builder(this, "quay").setContentTitle(L.tr("SK Light đang đọc màn hình")).setContentText(L.tr("Chạm để mở app"))
                .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
            if (Build.VERSION.SDK_INT >= 29) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(3, n)
            @Suppress("DEPRECATION") val du = i?.getParcelableExtra<Intent>("du")
            if (du == null || !QuayMan.bat.value) { stopSelf(); return START_NOT_STICKY }
            don()                                   // xin lại khi đang chạy: bỏ phiên cũ
            val q = (getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).getMediaProjection(i.getIntExtra("ma", 0), du)
            if (q == null) { stopSelf(); return START_NOT_STICKY }
            q.registerCallback(khiDung, chinh); quay = q
            luong = HandlerThread("quay").also { it.start() }
            inst = this; QuayMan.dang.value = true
        } catch (e: Exception) { stopSelf() }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun co() = DisplayMetrics().also { (getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it) }

    fun chup(cb: (Bitmap?) -> Unit) {
        val q = quay; val l = luong
        if (ban || q == null || l == null) { cb(null); return }
        ban = true
        var d: ImageReader? = null; var v: VirtualDisplay? = null; var xong = false
        fun tra(b: Bitmap?) {                       // luôn ở luồng chính
            if (xong) return
            xong = true; ban = false
            try { v?.release() } catch (_: Exception) {}
            try { d?.close() } catch (_: Exception) {}
            cb(b)
        }
        try {
            val m = co()
            val doc = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 2); d = doc
            doc.setOnImageAvailableListener({ r ->
                val b = try { r.acquireLatestImage()?.use(::chep) } catch (_: Throwable) { null }
                if (b != null) { r.setOnImageAvailableListener(null, null); chinh.post { tra(b) } }
            }, Handler(l.looper))
            v = q.createVirtualDisplay("SK Light", m.widthPixels, m.heightPixels, m.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, doc.surface, null, chinh)
            chinh.postDelayed({ tra(null) }, 1500)
        } catch (_: Exception) { tra(null) }
    }

    private fun chep(a: Image): Bitmap {
        val p = a.planes[0]; val rong = p.rowStride / p.pixelStride; val bo = p.buffer
        val full = Bitmap.createBitmap(rong, a.height, Bitmap.Config.ARGB_8888)
        // có máy bỏ phần đệm ở hàng cuối nên bộ đệm ngắn hơn ảnh vài điểm
        val du = p.rowStride * a.height
        full.copyPixelsFromBuffer(if (bo.remaining() >= du) bo else java.nio.ByteBuffer.allocate(du).also { it.put(bo); it.rewind() })
        return if (rong == a.width) full else Bitmap.createBitmap(full, 0, 0, a.width, a.height)
    }

    private fun don() {
        inst = null; ban = false; QuayMan.dang.value = false
        try { quay?.unregisterCallback(khiDung); quay?.stop() } catch (_: Exception) {}
        luong?.quitSafely(); quay = null; luong = null
    }
    override fun onDestroy() { don(); super.onDestroy() }
}
