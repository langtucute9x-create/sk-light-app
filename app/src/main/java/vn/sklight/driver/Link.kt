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
 * 0.7.4: tin 2 của SK Light 1.4.224 có thêm data (kmh, gear 1 P/2 R/3 N/4 D, turn bit0 trái bit1 phải, acc) khi hộp CAN báo trạng thái xe,
 * gửi mỗi khoảng 1 giây. Dùng tốc độ xe thay GPS khi còn mới (dưới 2 giây); số R thì Engine tạm dừng cảnh báo xe phía trước.
 */
object Link {
    @Volatile private var limit = 0
    @Volatile private var limitAt = 0L
    /** Số lấy từ biển trên app bản đồ (true) hay từ bản đồ mở, có thể là của đường bên cạnh (false). */
    @Volatile var limitSure = true; private set
    private val inbox = Messenger(android.os.Handler(android.os.Looper.getMainLooper()) { m ->
        if (m.what == 2) {
            val t = SystemClock.elapsedRealtime()
            limit = m.arg1.coerceIn(0, 200); limitAt = t; limitSure = m.arg2 != 2
            // 0.7.4: SK Light 1.4.224 gửi kèm trạng thái xe đọc từ hộp CAN (không có = SK Light cũ / hộp không có firmware CAN)
            val b = try { m.peekData() } catch (_: Throwable) { null }
            if (b != null && b.containsKey("gear")) {
                carKmh = b.getInt("kmh", -1); carGear = b.getInt("gear", 0); carTurn = b.getInt("turn", 0); carAcc = b.getBoolean("acc", false); carAt = t
            }
            if (b != null && b.containsKey("steer")) { carSteer = b.getFloat("steer", Float.NaN); steerAt = t }
        }
        true
    })

    @Volatile private var carKmh = -1
    @Volatile private var carGear = 0
    @Volatile private var carTurn = 0
    @Volatile private var carAcc = false
    @Volatile private var carAt = 0L
    @Volatile private var carSteer = Float.NaN
    @Volatile private var steerAt = 0L
    /** 0.8.0: góc vô lăng (độ, dương = đánh trái); NaN = SK Light chưa gửi hoặc đã cũ quá 0,6 giây. */
    fun steer(now: Long = SystemClock.elapsedRealtime()): Float = if (steerAt != 0L && now - steerAt < 600) carSteer else Float.NaN
    private fun carFresh(now: Long) = carAt != 0L && now - carAt < 2000
    /** Tốc độ xe (km/h) SK Light đọc từ hộp CAN, -1 = không có hoặc đã cũ quá 2 giây (khi đó dùng GPS). */
    fun carSpeed(now: Long = SystemClock.elapsedRealtime()): Int = if (carFresh(now)) carKmh else -1
    /** Xe đang vào số R (theo hộp CAN). */
    fun reverse(now: Long = SystemClock.elapsedRealtime()): Boolean = carFresh(now) && carGear == 2
    /** Xi nhan: bit0 trái, bit1 phải (0 khi không có dữ liệu xe). */
    fun turn(now: Long = SystemClock.elapsedRealtime()): Int = if (carFresh(now)) carTurn and 3 else 0

    /** Giới hạn tốc độ SK Light đang báo (km/h), 0 = không có / đã cũ. */
    fun limit(now: Long = SystemClock.elapsedRealtime()): Int = if (limitAt != 0L && now - limitAt < 15000) limit else 0

    const val PKG = "vn.sklight.app"
    @Volatile var installed = false; private set
    @Volatile var sending = false; private set
    @Volatile var enabled = true; private set
    private var checkedAt = 0L
    private var lastAt = 0L
    private var lastLevel = -1
    private var lastLech = 0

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
     * [level] 0 không có vật, 1 an toàn, 2 gần, 3 quá gần, 4 chưa đủ tốc độ. [dist] mét (-1 = không có). [lech] lệch làn: 0 không, 1 trái, 2 phải (SK Light từ 1.4.278 nháy đèn theo). [camAt] = lúc bắt đầu xử lý khung hình
     * (đồng hồ elapsedRealtime, hai app trên cùng máy dùng chung) để SK Light đo độ trễ.
     * Đổi mức thì gửi ngay; không đổi thì gửi cách nhau ít nhất 180 ms (khoảng 5 lần mỗi giây) để SK Light biết SK Driver còn chạy.
     */
    fun send(c: Context, on: Boolean, level: Int, dist: Float, camAt: Long, minD: Float = -1f, lech: Int = 0) {
        val now = SystemClock.elapsedRealtime()
        check(c, now)
        enabled = on
        if (!on || !installed) { sending = false; if (!on) unbind(); return }
        ensure(c, now)
        val m = out ?: run { sending = false; return }
        if (level == lastLevel && lech == lastLech && now - lastAt < 180) return
        lastLevel = level; lastLech = lech; lastAt = now
        try {
            m.send(Message.obtain(null, 1).apply {
                replyTo = inbox
                data = Bundle().apply {
                    putInt("level", level); putFloat("dist", dist); putLong("cam", camAt); putFloat("min", minD); putInt("lech", lech); putLong("sent", SystemClock.elapsedRealtime())
                    putBoolean("hien", MainActivity.shown)          // 0.8.1: màn này đang hiện thì SK Light ẩn biển nổi, khỏi thấy hai biển
                }
            })
            sending = true
        } catch (_: Throwable) { sending = false; out = null }
    }

    /** SK Driver ngừng xử lý hình (rời màn hình, tắt app): báo mức 0 để SK Light trả đèn về ngay, không phải chờ hết 3 giây. */
    fun stop(c: Context, on: Boolean) { lastLevel = -1; if (on) send(c, true, 0, -1f, SystemClock.elapsedRealtime()); sending = false }
}
