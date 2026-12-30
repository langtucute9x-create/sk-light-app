package vn.sklight.app

import androidx.compose.runtime.mutableIntStateOf
import kotlin.math.PI
import kotlin.math.cos

/**
 * Bản thử cho "chế độ tự tạo": app tự gửi lệnh màu liên tục trong 20 giây để xem hộp đèn theo kịp tới đâu.
 * Chỉ dùng lệnh màu (01) có sẵn; chạy xong trả đèn về màu hoặc hiệu ứng đang đặt.
 */
object SeqTest {
    val kind = mutableIntStateOf(0)                 // 0 không chạy, 1 chuyển dần 3 màu, 2 thở một màu, 3 hai khu vực so le, 4 thở riêng khu vực 2, 5 chớp riêng khu vực 2
    val rate = mutableIntStateOf(1)                 // vị trí trong RATES
    val sent = mutableIntStateOf(0)
    val left = mutableIntStateOf(0)                 // giây còn lại
    val c1 = mutableIntStateOf(0)                   // màu đang gửi cho khu vực 1 và 2
    val c2 = mutableIntStateOf(0)
    val RATES = listOf(2, 5, 10, 20)                // số lệnh mỗi giây
    val NAMES = listOf("Chuyển dần 3 màu", "Thở một màu", "Hai khu vực so le", "Thở riêng khu vực 2", "Chớp riêng khu vực 2")
    const val SECS = 20
    private var t0 = 0L
    private val tick: Viec = Viec { step() }

    fun start(k: Int) {
        if (!S.connected.value) { Notice.show(L.tr("Chưa kết nối hộp đèn."), false); return }
        tick.huy()
        // kiểu 1..3: đang chạy hiệu ứng thì đưa hộp về Đơn sắc để lệnh màu có tác dụng. Kiểu 4, 5 để nguyên khu vực 1 đang chạy gì thì chạy.
        if (k <= 3 && S.mode.intValue != 0) S.ble.send(Protocol.effect(S.sens.intValue, S.m1, 0, 0, S.speed.intValue), 3)
        kind.intValue = k
        sent.intValue = 0
        left.intValue = SECS
        t0 = gio()
        tick.sau(0)
    }

    /** Dừng và trả đèn về như trước khi thử. */
    fun stop() {
        tick.huy()
        if (kind.intValue == 0) return
        kind.intValue = 0
        left.intValue = 0
        try {
            if (S.connected.value) { S.ble.send(S.colorFrame(), 2); if (S.mode.intValue != 0) S.sendEffect() }
        } catch (e: Exception) {}
    }

    private fun step() {
        val k = kind.intValue
        if (k == 0) return
        val el = gio() - t0
        if (el >= SECS * 1000L || !S.connected.value) { stop(); return }
        left.intValue = SECS - (el / 1000L).toInt()
        val a: Int; val b: Int; val uni: Boolean
        when (k) {
            1 -> {
                val cols = intArrayOf(0xFF0000, 0x0000FF, 0x00FF00)
                val p = (el % 6000L).toInt()
                val i = p / 2000
                a = mixRgb(cols[i], cols[(i + 1) % 3], (p % 2000) / 2000f); b = a; uni = true
            }
            2 -> { a = scaleRgb(0xFE2CAA, 0.06f + 0.94f * wave(el, 3000)); b = a; uni = true }
            3 -> { val f = wave(el, 3000); a = mixRgb(0xFF0000, 0x0000FF, f); b = mixRgb(0x0000FF, 0xFF0000, f); uni = false }
            else -> {
                // giữ màu khu vực 1, chỉ đổi khu vực 2 quanh màu đang đặt của nó
                val one = S.czone.intValue == 0
                a = if (one) S.col[0] else S.col[1]
                val base = if (one) S.col[0] else S.col[2]
                b = if (k == 4) scaleRgb(base, 0.06f + 0.94f * wave(el, 3000)) else if (el % 1000L < 500L) base else 0
                uni = false
            }
        }
        c1.intValue = a; c2.intValue = b
        if (S.alertKind.intValue == 0) {            // đang có cảnh báo thì nhường
            S.ble.send(Protocol.color(uni, a, b, S.invert.value), 2, true)
            sent.intValue++
        }
        tick.sau((1000 / RATES[rate.intValue.coerceIn(0, RATES.size - 1)]).toLong())
    }

    /** Sóng 0..1..0 với chu kỳ [period] ms. */
    private fun wave(el: Long, period: Int): Float = (0.5 - 0.5 * cos(2 * PI * (el % period) / period)).toFloat()

    private fun ch(x: Int, y: Int, f: Float) = (x + (y - x) * f).toInt().coerceIn(0, 255)
    private fun mixRgb(x: Int, y: Int, f: Float): Int =
        (ch((x shr 16) and 255, (y shr 16) and 255, f) shl 16) or (ch((x shr 8) and 255, (y shr 8) and 255, f) shl 8) or ch(x and 255, y and 255, f)
    private fun scaleRgb(x: Int, f: Float): Int = mixRgb(0, x, f)
}

/** Dừng chế độ đuổi: bỏ chế độ, trả đèn về màu đang đặt. */
fun stopChase() {
    Auto.leave(); S.mode.intValue = 0
    try { if (S.connected.value) { S.ble.send(Protocol.effect(S.sens.intValue, S.m1, 0, 0, S.speed.intValue), 3, true); S.ble.send(S.colorFrame(), 2, true) } } catch (e: Exception) {}
}
