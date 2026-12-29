package vn.sklight.driver

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService

/** Dịch vụ nền có nên tự dừng không: chưa bật Luôn chạy nền và đã quá 1 phút không ai xem. Có hình camera hay không thì không xét. */
fun nenTuDung(luonChay: Boolean, khongXemMs: Long) = !luonChay && khongXemMs > 60000L

/**
 * Dịch vụ nền: giữ nguồn hình và bộ xử lý ([Engine]) chạy khi SK Driver không ở phía trước, để SK Light dẫn đường mà vẫn nhận tín hiệu cảnh báo.
 * Có thông báo cố định với nút Dừng. Mở lại SK Driver thì màn hình chỉ gắn vào để xem.
 */
class DriverService : LifecycleService() {
    companion object {
        const val STOP = "vn.sklight.driver.STOP"
        const val CH = "driver_run"
        @Volatile var running = false

        /** Bắt đầu hoặc chạy lại nguồn hình theo cài đặt hiện tại (đổi nguồn, đổi địa chỉ). */
        fun start(c: Context) { try { ContextCompat.startForegroundService(c, Intent(c, DriverService::class.java)) } catch (_: Throwable) {} }
        fun stop(c: Context) { try { c.startService(Intent(c, DriverService::class.java).setAction(STOP)) } catch (_: Throwable) {} }
    }

    private var src: Src? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        Engine.init(this)
        if (intent?.action == STOP) {
            // thông báo vẫn phải gọi startForeground nếu dịch vụ vừa được khởi động bằng startForegroundService; ở đây chỉ dừng
            quit()
            return START_NOT_STICKY
        }
        goForeground()
        running = true
        xemLuc = SystemClock.elapsedRealtime()
        main.removeCallbacks(watch); main.postDelayed(watch, 5000)
        closeSrc()
        Engine.reset("")
        val cfg = Engine.cfg
        val gen = ++startGen
        if (cfg.auto) autoPick(cfg, gen) else begin(cfg)
        Engine.startGps()
        return START_NOT_STICKY
    }

    @Volatile private var startGen = 0

    private fun quit() {
        main.removeCallbacks(watch)
        closeSrc(); Engine.stopGps(); Link.stop(applicationContext, Engine.cfg.link); Trip.close()
        running = false
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    private val main = Handler(Looper.getMainLooper())
    private var xemLuc = 0L      // lần cuối còn người xem

    /**
     * Điện thoại (máy có pin, chưa bật Luôn chạy nền): rời màn hình SK Driver quá 1 phút thì tự dừng, dù camera vẫn có hình. Trước 0.9.3 chỉ dừng khi mất hình,
     * mà camera của chính điện thoại thì không bao giờ mất hình nên app chạy nền mãi. Đang chiếu sang SK Light cũng tính là đang xem.
     * Mở lại SK Driver thì chạy tiếp. Màn hình xe / Android box: luôn chạy nền, cứ dò lại camera.
     */
    private val watch = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.elapsedRealtime()
            if (MainActivity.shown || Engine.mirror != null) xemLuc = now
            if (nenTuDung(Engine.cfg.bgAlways(), now - xemLuc)) { quit(); return }
            main.postDelayed(this, 5000)
        }
    }

    /** Vuốt tắt SK Driver trong danh sách app gần đây: chưa bật Luôn chạy nền thì dừng ngay. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (running && !Engine.cfg.bgAlways()) quit()
    }

    private fun hasAnkai() = try { packageManager.getPackageInfo("com.ankai.cardvr", 0); true } catch (_: Throwable) { false }

    /** Máy có camera sau (điện thoại, máy tính bảng). Màn hình xe / Android box thường không có. */
    private fun hasBackCam() = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA)

    /** Mở nguồn hình theo cấu hình hiện tại (cfg.src: 0 camera điện thoại, 1 MJPEG, 2 RTSP, 3 uCarDvr). */
    private fun begin(cfg: Cfg) {
        if (cfg.src == 0) goForeground()   // khai thêm loại dịch vụ Camera để hệ thống không chặn camera khi app ở nền
        val s: Src = when (cfg.src) {
            0 -> PhoneSrc(this)
            1 -> MjpegSrc(applicationContext, cfg.url1)
            2 -> RtspSrc(applicationContext, cfg.url2)
            else -> AnkaiSrc(applicationContext)
        }
        Engine.reset(s.name)
        src = s
        s.start()
    }

    /**
     * Tự chọn nguồn hình: máy có app uCarDvr (camera tích hợp màn hình xe) thì dùng luôn; không thì dùng địa chỉ Wi-Fi camera đã dò được lần trước;
     * chưa có thì tự dò các địa chỉ camera thông dụng qua Wi-Fi đang nối. Máy có camera sau (điện thoại) mà dò không thấy camera Wi-Fi thì dùng
     * camera điện thoại; lần sau mở thẳng camera điện thoại (bấm Dò lại camera để dò Wi-Fi lại).
     */
    private fun autoPick(cfg: Cfg, gen: Int) {
        if (hasAnkai()) { cfg.switchSrc(3); begin(cfg); return }
        if ((cfg.src == 1 && cfg.url1.isNotBlank()) || (cfg.src == 2 && cfg.url2.isNotBlank())) { begin(cfg); return }
        if (cfg.src == 0 && hasBackCam()) { begin(cfg); return }
        Engine.reset("Tự dò camera")
        Engine.note("Đang tự dò camera hành trình qua Wi-Fi…")
        Thread({
            val r = Probe.run(applicationContext) { m -> if (gen == startGen && running) Engine.note(m) }
            Handler(Looper.getMainLooper()).post {
                if (gen != startGen || !running) return@post
                val h = r.hit
                if (h == null && hasBackCam()) {
                    Engine.note(r.msg + " Dùng camera điện thoại.")
                    cfg.switchSrc(0); cfg.save(); begin(cfg)
                    return@post
                }
                if (h == null) {
                    Engine.note(r.msg + " Sẽ dò lại sau ít giây.")
                    Handler(Looper.getMainLooper()).postDelayed({ if (gen == startGen && running) autoPick(cfg, gen) }, 15000)
                    return@post
                }
                cfg.switchSrc(h.src); if (h.src == 1) cfg.url1 = h.url else cfg.url2 = h.url
                cfg.save(); begin(cfg)
            }
        }, "probe").start()
    }

    private fun closeSrc() { try { src?.stop() } catch (_: Throwable) {}; src = null }

    private fun goForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "SK Driver đang chạy", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, DriverService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CH) else @Suppress("DEPRECATION") Notification.Builder(this))
            .setSmallIcon(R.drawable.ic_notif).setContentTitle("SK Driver đang chạy").setContentText("Đang theo dõi khoảng cách phía trước và gửi tín hiệu sang SK Light")
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Dừng", stop).build()).build()
        if (Build.VERSION.SDK_INT >= 29) {
            var t = 0
            if (Engine.cfg.src == 0 && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            if (t == 0) t = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            try { startForeground(1, n, t) } catch (_: Throwable) { try { startForeground(1, n) } catch (_: Throwable) {} }
        } else startForeground(1, n)
    }

    override fun onBind(intent: Intent): IBinder? { super.onBind(intent); return null }

    override fun onDestroy() {
        main.removeCallbacks(watch)
        closeSrc()
        Engine.stopGps()
        Link.stop(applicationContext, Engine.cfg.link)
        Trip.close()
        running = false
        super.onDestroy()
    }
}
