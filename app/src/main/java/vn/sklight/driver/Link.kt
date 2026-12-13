package vn.sklight.driver

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.SystemClock

/**
 * Liên kết SK Light: gửi mức cảnh báo và khoảng cách sang app SK Light (vn.sklight.app) trên cùng máy để SK Light nháy đèn.
 * SK Driver nối vào dịch vụ DriverInService của SK Light rồi gửi tin 1. SK Light chỉ nhận khi chứng chỉ ký của SK Driver được tin
 * (bản CH Play mỗi app một khóa nên không dùng quyền chữ ký nữa). SK Driver cũng chỉ gửi khi SK Light có chứng chỉ được tin.
 * SK Light không báo đã nháy đèn hay đã nối hộp đèn chưa.
 * 0.7.0: tin 1 gắn replyTo; SK Light từ 1.4.214 trả tin 2 (arg1 = giới hạn tốc độ km/h, 0 = chưa biết; arg2 = nguồn) khi số đổi hoặc mỗi 5 giây.
 * Quá 15 giây không có tin 2 (SK Light bản cũ, SK Light tắt) thì coi như không có giới hạn từ SK Light.
 */
object Link {
    @Volatile private var limit = 0
    @Volatile private var limitAt = 0L
    private val inbox = Messenger(android.os.Handler(android.os.Looper.getMainLooper()) { m ->
        if (m.what == 2) { limit = m.arg1.coerceIn(0, 200); limitAt = SystemClock.elapsedRealtime() }
        true
    })

    /** Giới hạn tốc độ SK Light đang báo (km/h), 0 = không có / đã cũ. */
    fun limit(now: Long = SystemClock.elapsedRealtime()): Int = if (limitAt != 0L && now - limitAt < 15000) limit else 0

    const val PKG = "vn.sklight.app"
    @Volatile var installed = false; private set
    @Volatile var sending = false; private set
    @Volatile var enabled = true; private set
    private var checkedAt = 0L
    private var lastAt = 0L
    private var lastLevel = -1

    @Volatile private var out: Messenger? = null
    @Volatile private var bound = false
    private var bindAt = 0L
    private var app: Context? = null
    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) { out = b?.let { Messenger(it) } }
        override fun onServiceDisconnected(n: ComponentName?) { out = null }
        override fun onBindingDied(n: ComponentName?) { out = null; unbind() }
        override fun onNullBinding(n: ComponentName?) { out = null; unbind() }
    }

    private fun check(c: Context, now: Long) {
        if (checkedAt != 0L && now - checkedAt < 5000) return
        checkedAt = now
        installed = try { c.packageManager.getPackageInfo(PKG, 0); true } catch (_: Throwable) { false }
    }

    /** Nối vào SK Light (thử lại sau 5 giây nếu chưa được). */
    private fun ensure(c: Context, now: Long) {
        if (out != null || (bound && now - bindAt < 5000)) return
        if (bound) unbind()
        if (!Trust.ok(c, PKG)) return
        bindAt = now
        val a = c.applicationContext
        app = a
        bound = try { a.bindService(Intent().setComponent(ComponentName(PKG, "$PKG.DriverInService")), conn, Context.BIND_AUTO_CREATE) } catch (_: Throwable) { false }
        if (!bound) try { a.unbindService(conn) } catch (_: Throwable) {}
    }

    private fun unbind() {
        if (bound) try { app?.unbindService(conn) } catch (_: Throwable) {}
        bound = false; out = null
    }

    /**
     * [level] 0 không có vật, 1 an toàn, 2 gần, 3 quá gần, 4 chưa đủ tốc độ. [dist] mét (-1 = không có). [camAt] = lúc bắt đầu xử lý khung hình
     * (đồng hồ elapsedRealtime, hai app trên cùng máy dùng chung) để SK Light đo độ trễ.
     * Đổi mức thì gửi ngay; không đổi thì gửi cách nhau ít nhất 180 ms (khoảng 5 lần mỗi giây) để SK Light biết SK Driver còn chạy.
     */
    fun send(c: Context, on: Boolean, level: Int, dist: Float, camAt: Long, minD: Float = -1f) {
        val now = SystemClock.elapsedRealtime()
        check(c, now)
        enabled = on
        if (!on || !installed) { sending = false; if (!on) unbind(); return }
        ensure(c, now)
        val m = out ?: run { sending = false; return }
        if (level == lastLevel && now - lastAt < 180) return
        lastLevel = level; lastAt = now
        try {
            m.send(Message.obtain(null, 1).apply {
                replyTo = inbox
                data = Bundle().apply {
                    putInt("level", level); putFloat("dist", dist); putLong("cam", camAt); putFloat("min", minD); putLong("sent", SystemClock.elapsedRealtime())
                }
            })
            sending = true
        } catch (_: Throwable) { sending = false; out = null }
    }

    /** SK Driver ngừng xử lý hình (rời màn hình, tắt app): báo mức 0 để SK Light trả đèn về ngay, không phải chờ hết 3 giây. */
    fun stop(c: Context, on: Boolean) { lastLevel = -1; if (on) send(c, true, 0, -1f, SystemClock.elapsedRealtime()); sending = false }
}
