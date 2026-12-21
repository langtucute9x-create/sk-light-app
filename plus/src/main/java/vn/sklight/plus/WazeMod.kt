package vn.sklight.plus

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel

/**
 * Nhận dữ liệu trực tiếp từ bản "Waze Mod" (Waze có thêm module com.waze.gw) qua cổng dữ liệu của nó (AIDL com.wazemod.api).
 * Waze gốc trên CH Play KHÔNG có cổng này: máy không có Waze Mod thì [state] = 0 và SK Light không hiện gì.
 *
 * Giao thức (dịch ngược Waze Mod 10, API_VERSION 1; viết tay thay cho file AIDL, mã lệnh phải giữ đúng):
 *   dịch vụ: action com.wazemod.api.action.BIND, interface "com.wazemod.api.IWazeModData"
 *     2 getApiVersion() -> int · 3 getSnapshot() -> Bundle · 4 registerListener(listener) · 5 unregisterListener(listener)
 *   listener "com.wazemod.api.IWazeModListener" (Waze gọi một chiều): 2 onUpdate(Bundle) · 3 onRevoked()
 *   xin quyền: startActivityForResult action com.wazemod.api.action.REQUEST_ACCESS (xem [WazeAccessActivity]);
 *   Waze Mod cấp quyền theo tên gói + SHA-256 chứng chỉ ký của Plus, app chưa được cấp gọi vào bị SecurityException.
 * Bundle: speed, speed_limit, speed_min, overspeed, navigating, turn, then_turn, turn_distance_m, roundabout_exit, current_street,
 *   next_street, eta_clock, eta_minutes, remaining_m, avg_zone, avg_remaining_m, avg_recommended_speed, avg_percent, api, timestamp,
 *   alerts[] {type, distance_m, value, jam_severity, jam_delay_min}, lanes[] {directions, recommended}. Không có vị trí GPS.
 */
object WazeMod {
    const val BIND = "com.wazemod.api.action.BIND"
    const val REQUEST = "com.wazemod.api.action.REQUEST_ACCESS"
    private const val DESC = "com.wazemod.api.IWazeModData"
    private const val LDESC = "com.wazemod.api.IWazeModListener"

    /** 0 máy không có Waze Mod · 1 có Waze Mod nhưng chưa cho phép · 2 đang nhận dữ liệu · 3 nối lỗi (đang thử lại) · 4 SK Light đang tắt nhận */
    @Volatile var state = 0
        private set
    @Volatile var label = ""
        private set
    var onState: ((Int, String) -> Unit)? = null
    var onData: ((Bundle) -> Unit)? = null

    private val th by lazy { HandlerThread("waze-mod").also { it.start() } }
    private val w by lazy { Handler(th.looper) }
    private var app: Context? = null
    @Volatile private var want = false
    @Volatile private var remote: IBinder? = null
    private var bound = false
    private var host = ""
    @Volatile private var sentAt = 0L

    /** Các gói có cổng dữ liệu Waze Mod trên máy. */
    fun hosts(c: Context): List<String> = try {
        c.packageManager.queryIntentServices(Intent(BIND), 0).mapNotNull { it.serviceInfo?.packageName }.distinct()
    } catch (_: Throwable) { emptyList() }

    /** SK Light bật / tắt nhận dữ liệu Waze. */
    fun want(c: Context, on: Boolean) {
        app = c.applicationContext
        if (on == want && (bound || !on)) { report(c); return }       // SK Light báo lại cùng cài đặt: không đăng ký trùng
        want = on
        if (on) connect(c) else disconnect()
    }

    fun connect(c: Context) {
        val a = c.applicationContext; app = a
        if (!want) return
        if (bound) { w.post { register() }; return }          // đã nối: thử đăng ký lại (vừa được cho phép)
        val hs = hosts(a)
        if (hs.isEmpty()) { set(0, ""); return }
        host = hs.first()
        label = name(a, host)
        bound = try { a.bindService(Intent(BIND).setPackage(host), conn, Context.BIND_AUTO_CREATE) } catch (_: Throwable) { false }
        if (!bound) set(3, label)
    }

    fun disconnect() {
        val r = remote
        if (r != null) w.post { try { call(r, 5) { it.writeStrongBinder(listener) } } catch (_: Throwable) {} }
        remote = null
        if (bound) { try { app?.unbindService(conn) } catch (_: Throwable) {}; bound = false }
        w.removeCallbacks(tick)
        val a = app ?: return
        set(if (hosts(a).isEmpty()) 0 else 4, label)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, b: IBinder?) {
            remote = b ?: return
            try { b.linkToDeath({ remote = null; again() }, 0) } catch (_: Throwable) {}
            w.post { register() }
        }
        override fun onServiceDisconnected(name: ComponentName?) { remote = null; set(3, label) }       // Waze bị tắt: máy tự nối lại
        override fun onBindingDied(name: ComponentName?) { again() }                                // Waze vừa cập nhật
        override fun onNullBinding(name: ComponentName?) { again() }
    }

    private fun again() {
        remote = null
        val a = app ?: return
        if (bound) { try { a.unbindService(conn) } catch (_: Throwable) {}; bound = false }
        set(3, label)
        if (want) w.postDelayed({ connect(a) }, 5000)
    }

    /** Chạy ở luồng riêng: Waze trả lời đồng bộ. */
    private fun register() {
        val r = remote ?: return
        try {
            call(r, 4) { it.writeStrongBinder(listener) }
            set(2, label)
            snapshot()
            w.removeCallbacks(tick); w.postDelayed(tick, 2000)
        } catch (_: SecurityException) { set(1, label) }           // chưa được cho phép trong Waze
        catch (_: Throwable) { set(3, label) }
    }

    // Waze chỉ đẩy khi số liệu đổi: xe đứng yên thì không có gì mới. Cứ 2 giây chưa gửi gì thì tự hỏi một lần để SK Light biết dữ liệu còn sống.
    private val tick = object : Runnable {
        override fun run() {
            if (!want || remote == null || state != 2) return
            if (System.currentTimeMillis() - sentAt > 1800) snapshot()
            w.postDelayed(this, 2000)
        }
    }

    private fun snapshot() {
        val r = remote ?: return
        try {
            val b = call(r, 3) { } ?: return
            push(b)
        } catch (_: SecurityException) { set(1, label) } catch (_: Throwable) {}
    }

    private fun push(b: Bundle) { sentAt = System.currentTimeMillis(); onData?.invoke(b) }

    /** Gọi đồng bộ hàm [code] của cổng dữ liệu; trả Bundle nếu hàm có trả về. */
    private fun call(r: IBinder, code: Int, args: (Parcel) -> Unit): Bundle? {
        val d = Parcel.obtain(); val rep = Parcel.obtain()
        try {
            d.writeInterfaceToken(DESC); args(d)
            r.transact(code, d, rep, 0)
            rep.readException()
            return if (code == 3 && rep.dataAvail() > 0 && rep.readInt() != 0) Bundle.CREATOR.createFromParcel(rep) else null
        } finally { d.recycle(); rep.recycle() }
    }

    private val listener = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                INTERFACE_TRANSACTION -> { reply?.writeString(LDESC); return true }
                2 -> {
                    data.enforceInterface(LDESC)
                    val b = if (data.readInt() != 0) Bundle.CREATOR.createFromParcel(data) else null
                    if (b != null) w.post { push(b) }
                    return true
                }
                3 -> { data.enforceInterface(LDESC); w.post { set(1, label) }; return true }      // người dùng thu hồi quyền trong Waze
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private fun set(s: Int, l: String) {
        val ch = s != state || l != label
        state = s; label = l
        if (ch) onState?.invoke(s, l)
    }

    /** Báo lại trạng thái hiện tại (khi SK Light vừa nối). */
    fun report(c: Context) {
        if (state == 0 || state == 4) {
            val hs = hosts(c)
            if (hs.isEmpty()) state = 0 else { if (!want) state = 4; if (label.isEmpty()) label = name(c, hs.first()) }
        }
        onState?.invoke(state, label)
    }

    private fun name(c: Context, p: String) =
        try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(p, 0)).toString() } catch (_: Throwable) { p }
}
