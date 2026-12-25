package vn.sklight.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** Dịch vụ chạy nền: giữ kết nối với hộp đèn (tự nối lại), và giữ nút nổi trên màn hình. */
class KeepService : Service() {
    companion object {
        @Volatile var alive = false
        @Volatile var dangBat = false      // đã bảo bật, dịch vụ chưa kịp chạy lên
        @Volatile var tatNgay = false      // bị bảo tắt trong lúc đó: chạy lên rồi tự tắt
    }
    private val h = Handler(Looper.getMainLooper())
    private var lostSince = 0L
    private var swiped = false      // 1.4.263: app bị vuốt tắt lúc đang nạp firmware, nạp xong mới ngắt hộp
    private val loop = object : Runnable {
        override fun run() {
            try { S.autoConnect() } catch (_: Exception) {}
            try { permNotice() } catch (_: Exception) {}
            val now = System.currentTimeMillis()
            if (swiped && Upg.stopOnSwipe(S.bgAlways(), Iap.active())) { S.ble.disconnect(); stopSelf(); return }
            if (S.connected.value || S.appVisible || S.bgAlways()) lostSince = 0L
            else {
                if (lostSince == 0L) lostSince = now
                // Không luôn chạy nền (điện thoại): mất kết nối hộp quá 1 phút thì bỏ cuộc, ngừng nối lại và ngừng chạy nền. Mở app thì nối lại.
                if (now - lostSince >= 60000L) { S.ble.disconnect(); stopSelf(); return }
            }
            h.postDelayed(this, if (S.connected.value) 10000L else 5000L)
        }
    }

    private var permTold = false
    /**
     * 1.4.182: đang bật cảnh báo dẫn đường mà máy tắt quyền đọc thông báo (hay gặp sau cập nhật hệ thống): báo một lần trên thanh thông báo,
     * chạm để mở trang cấp quyền. Có quyền lại thì xoá thông báo, lần mất sau báo lại.
     */
    private fun permNotice() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        PermWatch.check(this)
        val lost = PermWatch.navUsed() && !PermWatch.notif.value
        if (!lost) { if (permTold) { nm.cancel(77); permTold = false }; return }
        if (permTold) return
        permTold = true
        nm.createNotificationChannel(NotificationChannel("perm", L.tr("Quyền đọc chỉ đường"), NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(this, 77, Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(77, Notification.Builder(this, "perm")
            .setContentTitle(L.tr("SK Light mất quyền đọc chỉ đường"))
            .setContentText(L.tr("Cảnh báo rẽ, quá tốc độ đang không chạy. Chạm để cấp lại quyền đọc thông báo."))
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentIntent(pi).setAutoCancel(true).build())
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        S.init(this)
        PlusLink.start(this)          // bản CH Play: nối SK Light Plus để vẫn đọc được Gofa khi app chạy nền
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("keep", L.tr("SK Light chạy nền"), NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "keep")
            .setContentTitle(L.tr("SK Light đang giữ kết nối với hộp đèn"))
            .setContentText(L.tr("Chạm để mở app"))
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(pi).setOngoing(true).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                // Thêm loại "vị trí" để GPS còn chạy khi app ở nền (tốc độ cho cảnh báo quá tốc độ). Máy không cho (chưa cấp quyền vị trí,
                // hoặc dịch vụ được bật lúc máy khởi động khi app chưa mở) thì chạy như cũ, chỉ giữ kết nối hộp; lần mở app kế tiếp sẽ thêm lại.
                var ok = false
                if (S.bgGps() && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    try { startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); ok = true } catch (_: Exception) {}
                }
                if (!ok) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            }
            else startForeground(1, n)
        } catch (e: Exception) { dangBat = false; stopSelf(); return START_NOT_STICKY }
        dangBat = false
        if (tatNgay) { tatNgay = false; stopSelf(); return START_NOT_STICKY }
        alive = true
        if (S.bgGps()) Gps.start(this)
        lostSince = 0L; swiped = false
        h.removeCallbacks(loop); h.post(loop)
        FloatButton.sync(this)
        return START_STICKY
    }

    /** 1.4.193: điện thoại vuốt tắt hẳn app (không phải màn xe / Android box, không bật "Luôn chạy nền") thì ngắt hộp và dừng chạy nền ngay. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // 1.4.263: đang nạp firmware CAN thì không ngắt (ngắt giữa chừng là hộp kẹt ở bộ nạp); vòng lặp sẽ ngắt khi nạp xong hoặc lỗi
        try { if (Upg.stopOnSwipe(S.bgAlways(), Iap.active())) { S.ble.disconnect(); stopSelf() } else if (!S.bgAlways()) swiped = true } catch (_: Exception) {}
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        alive = false
        LimitSign.hide()
        if (!S.uiStarted) Gps.stop()
        h.removeCallbacks(loop)
        FloatButton.hide(this)
        super.onDestroy()
    }
}

/** Máy khởi động xong: tự chạy dịch vụ nền để nối lại hộp đèn đã chọn. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent?) {
        val pr = goAsync()
        var later = false
        try {
            S.init(ctx); if (S.autoBoot.value) S.syncService(ctx, true)
            if (i?.action != Intent.ACTION_MY_PACKAGE_REPLACED) { later = true; Greet.onBoot(ctx.applicationContext) { try { pr.finish() } catch (_: Exception) {} } }
            // máy vừa khởi động (không tính lúc app vừa cập nhật): tự mở giao diện nếu người dùng bật
            if (i?.action != Intent.ACTION_MY_PACKAGE_REPLACED && S.autoOpen.value) {
                val app = ctx.applicationContext
                // Box khởi động xong còn tự bật launcher / app của hãng lên trước nên một lần mở lúc 4 giây hay bị đè: thử lại nhiều lần cho tới khi app lên (appVisible thì openUi tự dừng)
                val hd = android.os.Handler(android.os.Looper.getMainLooper())
                for (t in longArrayOf(4000, 12000, 25000, 45000, 70000)) hd.postDelayed({ S.openUi(app, true) }, t)
            }
        } catch (_: Exception) {}
        if (!later) try { pr.finish() } catch (_: Exception) {}
    }
}
