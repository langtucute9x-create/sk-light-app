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
 * 1.4.224: khi hộp CAN báo trạng thái xe (CarLive), tin 2 có thêm data: kmh (tốc độ xe, -1 = không có), gear (1 P, 2 R, 3 N, 4 D, 0 không rõ),
 * turn (bit0 xi nhan trái, bit1 phải), acc; gửi mỗi 1 giây hoặc khi số / xi nhan đổi. Mất dữ liệu xe thì gửi một lần kmh = -1, gear = 0.
 * SK Driver từ 0.7.4 dùng tốc độ xe thay GPS và tạm dừng cảnh báo khi vào số R; bản cũ chỉ đọc arg1/arg2.
 */
class DriverInService : Service() {
    private var sentLimit = -1
    private var sentAt = 0L
    private var sentSig = -1                               // số/xi nhan/ACC đã gửi gần nhất, -1 = không có dữ liệu xe
    private val h = Handler(Looper.getMainLooper()) { m ->
        if (m.what == 1 && Trust.uidOk(this, m.sendingUid, "vn.sklight.driver")) {
            try {
                SA.init(this)
                val b = m.data
                DriverLink.onSignal(b.getInt("level", 0), b.getFloat("dist", -1f), b.getLong("cam", 0L), b.getLong("sent", 0L), false, b.getFloat("min", -1f), b.getInt("lech", 0))
                val h0 = b.getBoolean("hien", false); if (h0 != DriverLink.hien) { DriverLink.hien = h0; LimitSign.sync() }
                val to = m.replyTo
                val lim = S.speedLimit.intValue
                val now = android.os.SystemClock.elapsedRealtime()
                // 1.4.267: góc lái (hộp MG5 v6c) gửi ngay mỗi khi hộp trả lời, khoảng 10 lần/giây, kèm đủ các số khác
                if (to != null) GocLai.driverCon { g -> try { to.send(tin(true, g)) } catch (_: Throwable) {} }
                // 1.4.224: có dữ liệu xe từ hộp CAN thì gửi kèm Bundle (kmh, gear, turn, acc) mỗi 1 giây hoặc khi số / xi nhan đổi
                val car = CarLive.fresh()
                val sig = if (car) (CarLive.gearCode() shl 8) or (CarLive.turn() shl 4) or (if (CarLive.acc == true) 1 else 0) else -1
                if (to != null && (lim != sentLimit || now - sentAt > 5000 || (car && (sig != sentSig || now - sentAt > 1000)) || (!car && sentSig != -1))) {
                    try {
                        to.send(tin(car || sentSig != -1)); sentLimit = lim; sentAt = now; sentSig = sig
                    } catch (_: Throwable) { sentLimit = -1 }
                }
            } catch (_: Throwable) {}
        }
        true
    }
    private fun tin(xe: Boolean, goc: Float = Float.NaN) = android.os.Message.obtain(null, 2, S.speedLimit.intValue, Limit.source).apply {
        if (xe) data = android.os.Bundle().apply {
            putInt("kmh", CarLive.speedNow() ?: -1); putInt("gear", CarLive.gearCode()); putInt("turn", CarLive.turn()); putBoolean("acc", CarLive.acc == true)
            if (!goc.isNaN()) putFloat("steer", goc)          // độ, dương = trái
        }
    }
    private val messenger = Messenger(h)
    override fun onBind(intent: Intent?): IBinder = messenger.binder
}
