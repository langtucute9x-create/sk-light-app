package vn.sklight.app

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Messenger

/**
 * Nhận mức cảnh báo và khoảng cách từ SK Driver trên cùng máy. SK Driver nối vào dịch vụ này và gửi tin 1
 * (data: level, dist, cam, sent, min). Chỉ nhận tin từ đúng app vn.sklight.driver có chứng chỉ được tin ([Trust]),
 * nên bản CH Play (mỗi app một khóa) và bản tải ngoài (khóa sklink) đều nối được với nhau.
 */
class DriverInService : Service() {
    private val h = Handler(Looper.getMainLooper()) { m ->
        if (m.what == 1 && Trust.uidOk(this, m.sendingUid, "vn.sklight.driver")) {
            try {
                S.init(this)
                val b = m.data
                DriverLink.onSignal(b.getInt("level", 0), b.getFloat("dist", -1f), b.getLong("cam", 0L), b.getLong("sent", 0L), false, b.getFloat("min", -1f))
            } catch (_: Throwable) {}
        }
        true
    }
    private val messenger = Messenger(h)
    override fun onBind(intent: Intent?): IBinder = messenger.binder
}
