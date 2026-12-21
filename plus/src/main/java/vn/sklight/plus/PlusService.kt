package vn.sklight.plus

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger

/**
 * Cổng SK Light nối vào (Messenger). Giao thức phải khớp vn.sklight.app.PlusLink:
 *   SK Light gửi: 1 chào ("maps") · 2 cấu hình (arg1 đang đọc, arg2 đọc mọi app) · 3 đọc chữ (arg1 số thứ tự, arg2 mọi app)
 *                 4 chụp màn hình (arg1 số thứ tự) · 5 chia đôi màn hình · 6 nhận dữ liệu Waze Mod (arg1 1 bật / 0 tắt; VER ≥ 2)
 *   Plus gửi:     101 trạng thái (arg1 = 1 dịch vụ đang chạy, arg2 = VER) · 102 sự kiện ("pkg")
 *                 103 kết quả đọc chữ (arg1, "s") · 104 ảnh chụp (arg1, "hb", "cs")
 *                 105 trạng thái Waze Mod (arg1 = WazeMod.state, "lbl" tên app) · 106 dữ liệu Waze Mod ("w" = Bundle của Waze, xem WazeMod)
 * Tin của app không phải SK Light (sai chứng chỉ) bị bỏ qua.
 */
class PlusService : Service() {
    companion object {
        const val APP = "vn.sklight.app"
        const val VER = 2
        @Volatile private var client: Messenger? = null
        @Volatile private var active = false
        @Volatile private var all = false
        @Volatile private var maps: Array<String> = emptyArray()
        private var evAt = 0L
        private var evPkg = ""

        fun isMap(p: String): Boolean { val l = p.lowercase(); return maps.any { l.contains(it) } }

        fun pushState() { send(101, if (PlusReader.inst != null) 1 else 0, VER) }

        init {
            WazeMod.onState = { st, l -> send(105, st, data = Bundle().apply { putString("lbl", l) }) }
            WazeMod.onData = { b -> send(106, data = Bundle().apply { putBundle("w", b) }) }
        }

        /** Màn hình app [pkg] vừa đổi: báo SK Light (chỉ khi SK Light đang cần đọc; tối đa 4 lần/giây cho cùng một app). */
        fun onEvent(pkg: String) {
            if (!active || client == null) return
            if (!all && !isMap(pkg)) return
            val now = System.currentTimeMillis()
            if (pkg == evPkg && now - evAt < 250) return
            evAt = now; evPkg = pkg
            send(102, data = Bundle().apply { putString("pkg", pkg) })
        }

        private fun send(what: Int, arg1: Int = 0, arg2: Int = 0, data: Bundle? = null): Boolean {
            val c = client ?: return false
            return try { c.send(Message.obtain(null, what, arg1, arg2).also { if (data != null) it.data = data }); true }
            catch (_: Exception) { client = null; active = false; false }      // SK Light đã tắt
        }
    }

    private val h = Handler(Looper.getMainLooper()) { m -> try { handle(m) } catch (_: Throwable) {}; true }
    private val messenger = Messenger(h)

    override fun onBind(intent: Intent?): IBinder = messenger.binder
    override fun onUnbind(intent: Intent?): Boolean { client = null; active = false; WazeMod.want(this, false); return false }

    private fun handle(m: Message) {
        if (!PlusTrust.uidOk(this, m.sendingUid, APP)) return
        m.replyTo?.let { client = it }
        when (m.what) {
            1 -> { m.data?.getStringArray("maps")?.let { maps = it.map { s -> s.lowercase() }.toTypedArray() }; pushState(); WazeMod.report(this) }
            2 -> { active = m.arg1 == 1; all = m.arg2 == 1 }
            3 -> {
                val id = m.arg1
                val b = try { PlusReader.inst?.snap(m.arg2 == 1) } catch (_: Throwable) { null }
                send(103, id, data = Bundle().apply { if (b != null) putBundle("s", b) })
            }
            4 -> {
                val id = m.arg1
                val r = PlusReader.inst
                if (r == null) { send(104, id); return }
                r.shot { hb, cs ->
                    send(104, id, data = Bundle().apply { if (hb != null) { putParcelable("hb", hb); putInt("cs", cs) } })
                    try { hb?.close() } catch (_: Throwable) {}          // đã chép sang SK Light lúc gửi
                }
            }
            5 -> PlusReader.inst?.split()
            6 -> WazeMod.want(this, m.arg1 == 1)
        }
    }
}
