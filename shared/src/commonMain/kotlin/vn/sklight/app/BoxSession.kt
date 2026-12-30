package vn.sklight.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Điều khiển một hộp đèn: thứ tự lệnh lúc mới nối, hàng đợi gửi, tự nối lại. Nhịp thời gian lấy theo BleLed của app Android.
 * Mọi hàm gọi trên luồng giao diện; [scope] cũng phải chạy trên luồng giao diện.
 */
class BoxSession(private val link: BleLink, private val scope: CoroutineScope) {
    private class Item(val key: Int, val data: ByteArray)

    private val q = ArrayDeque<Item>()
    private var pump: Job? = null
    private var hello: Job? = null
    private var again: Job? = null
    private var want: String? = null
    private var bri = 100

    init {
        scope.launch {
            combine(link.connected, link.state) { c, b -> c to b }.distinctUntilChanged().collect { (c, b) ->
                again?.cancel()
                if (c) { if (hello == null) hello = scope.launch { greet() } }
                else {
                    hello?.cancel(); hello = null; pump?.cancel(); pump = null; q.clear()
                    if (want != null && b == BtState.ON) again = scope.launch { reconnect() }
                }
            }
        }
        scope.launch {
            var off = false
            link.state.collect { b ->
                if (b == BtState.ON && off && !link.connected.value) want?.let { link.connect(it) }
                off = b != BtState.ON
            }
        }
    }

    fun scan() { if (link.state.value == BtState.ON) link.scan() }

    fun connect(id: String) {
        want = id; link.stopScan(); again?.cancel()
        if (link.state.value == BtState.ON) { link.connect(id); again = scope.launch { reconnect() } }
    }

    fun disconnect() { want = null; again?.cancel(); link.disconnect() }

    fun power(on: Boolean) = put(1, if (on) Protocol.bright(true, true, bri, bri) else Protocol.bright(false, true, 100, 100))
    fun brightness(v: Int) { bri = v.coerceIn(0, 100); put(1, Protocol.bright(true, true, bri, bri)) }
    fun color(rgb: Int) = put(2, Protocol.color(true, rgb, rgb, false))

    /** Hộp vừa nối cần 0,8 giây mới sẵn sàng; các lệnh hỏi gửi sau gói mở app 0,7 giây. */
    private suspend fun greet() {
        delay(800)
        val f = Protocol.init()
        put(-1, f[0]); delay(700)
        for (x in f.drop(1)) put(-1, x)
    }

    /** Thử lại sau 1,2 giây hai lần đầu, rồi thưa dần tới 60 giây; luôn đúng hộp đã chọn. */
    private suspend fun reconnect() {
        var n = 0
        while (true) {
            delay(if (n < 2) 1_200L else min(3_000L shl min(n - 2, 5), 60_000L)); n++
            if (link.connected.value) return
            link.connect(want ?: return)
        }
    }

    /** [key] >= 0: lệnh mới cùng loại thay lệnh cũ còn chờ, để kéo thanh màu không dồn lệnh. */
    private fun put(key: Int, data: ByteArray) {
        if (!link.connected.value || link.textBox.value) return
        if (key >= 0) q.removeAll { it.key == key }
        q.addLast(Item(key, data))
        if (pump?.isActive != true) pump = scope.launch { run() }
    }

    private suspend fun run() {
        while (true) {
            val x = q.removeFirstOrNull() ?: return
            var tries = 0
            while (!link.write(x.data) && tries++ < 8) delay(120)          // máy báo bận: giữ gói, thử lại
            delay(40)
        }
    }
}
