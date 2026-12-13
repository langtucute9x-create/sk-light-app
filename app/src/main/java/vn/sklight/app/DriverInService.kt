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
 * 1.4.214: SK Driver 0.7.0 gắn replyTo vào tin 1; SK Light trả tin 2 (arg1 = giới hạn tốc độ đang biết, km/h, 0 = chưa biết; arg2 = nguồn:
 * 1 app bản đồ, 2 bản đồ mở) khi số đổi hoặc mỗi 5 giây, để SK Driver hiện biển và đọc "quá tốc độ". SK Driver bản cũ không gắn replyTo thì không trả.
 */
class DriverInService : Service() {
    private var sentLimit = -1
    private var sentAt = 0L
    private val h = Handler(Looper.getMainLooper()) { m ->
        if (m.what == 1 && Trust.uidOk(this, m.sendingUid, "vn.sklight.driver")) {
            try {
                S.init(this)
                val b = m.data
                DriverLink.onSignal(b.getInt("level", 0), b.getFloat("dist", -1f), b.getLong("cam", 0L), b.getLong("sent", 0L), false, b.getFloat("min", -1f))
                val to = m.replyTo
                val lim = S.speedLimit.intValue
                val now = android.os.SystemClock.elapsedRealtime()
                if (to != null && (lim != sentLimit || now - sentAt > 5000)) {
                    try { to.send(android.os.Message.obtain(null, 2, lim, Limit.source)); sentLimit = lim; sentAt = now } catch (_: Throwable) { sentLimit = -1 }
                }
            } catch (_: Throwable) {}
        }
        true
    }
    private val messenger = Messenger(h)
    override fun onBind(intent: Intent?): IBinder = messenger.binder
}
