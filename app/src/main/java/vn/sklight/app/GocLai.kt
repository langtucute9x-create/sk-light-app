package vn.sklight.app

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * 1.4.267: góc lái của xe (hộp MG5 v6c, 9C D3) cho SK Driver vẽ đường cong. Hộp trả thêm khung 2E 9C 09 S92 S93 S94 44 03 | góc i16 (1/16 độ, dương = trái) |
 * tuổi (10 ms, tối đa 255) | đã có. Chỉ hỏi khi SK Driver đang nối và máy nổ; hết thì vòng hỏi tự dừng, hộp đời cũ không bao giờ bị hỏi lệnh này.
 */
object GocLai {
    /** Góc vô lăng (độ, dương = trái). null = không phải khung góc lái; NaN = hộp chưa thấy góc lái hoặc góc đã cũ quá nửa giây. */
    fun giai(d: ByteArray): Float? {
        fun u(i: Int) = d[i].toInt() and 0xFF
        if (d.size < 12 || u(1) != 0x9C || u(2) != 9 || u(6) != 0x44 || u(7) != 3) return null
        return if (u(11) != 1 || u(10) > 50) Float.NaN else ((u(9) shl 8) or u(8)).toShort() / 16f
    }

    /** [doi] số đời bản hộp, [driverCach] / [hoiCach] số ms từ tin SK Driver gần nhất / câu hỏi trước, [daTraLoi] hộp đã trả lời câu hỏi trước chưa. */
    fun nenHoi(doi: Int, driverCach: Long, hoiCach: Long, daTraLoi: Boolean) = doi >= 7 && driverCach < 1500 && hoiCach >= (if (daTraLoi) 70 else 400)

    private val h by lazy { Handler(Looper.getMainLooper()) }
    private var chay = false
    private var driverAt = 0L
    private var hoiAt = 0L
    private var nhanAt = 0L
    private var gui: ((Float) -> Unit)? = null

    /** SK Driver vừa gửi tin: [g] là cách gửi góc lái trả lại cho nó. */
    fun driverCon(g: (Float) -> Unit) {
        gui = g; driverAt = SystemClock.elapsedRealtime()
        if (!chay && X.fwGen >= 7) { chay = true; h.post(vong) }
    }

    fun on(goc: Float) { nhanAt = SystemClock.elapsedRealtime(); if (!goc.isNaN()) gui?.invoke(goc) }

    private val vong = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (X.fwGen < 7 || now - driverAt >= 1500) { chay = false; gui = null; return }
            if (S.connected.value && !Demo.on.value && !Iap.busy && !GhiXe.on && CarLive.fresh() && CarLive.acc == true && nenHoi(X.fwGen, now - driverAt, now - hoiAt, nhanAt >= hoiAt)) {
                hoiAt = now; S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0xD3), 91)
            }
            h.postDelayed(this, 25)
        }
    }
}
