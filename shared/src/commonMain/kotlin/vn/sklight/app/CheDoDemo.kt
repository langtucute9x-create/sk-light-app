package vn.sklight.app

import androidx.compose.runtime.mutableStateOf

/**
 * Chế độ demo (1.4.215): dùng thử app khi không có hộp đèn SK, kể cả trên Android Auto.
 * Lý do: Google Play từ chối bản 277 (09/12/2026) vì người duyệt không có hộp đèn nên không vào được app.
 * Bật demo thì app coi như đã nối một hộp Pocket Link đã kích hoạt; mọi lệnh Bluetooth bị bỏ (BleLed.put),
 * không tự nối hộp thật. Đèn được mô phỏng bằng thanh màu trong app (DemoCard).
 */
object Demo {
    val on = mutableStateOf(false)
    const val NAME = "SK Light Demo"
    private val kho get() = may.kho("demo")

    /** Gọi cuối S.init: lần trước đang demo thì vào lại demo (để mở Android Auto vẫn thấy). */
    fun restore() { if (kho.co("on")) start() }

    fun start() {
        try { S.ble.disconnect() } catch (_: Exception) {}
        on.value = true
        S.userOff = true                       // không tự nối hộp thật khi đang demo
        S.txt.value = false; S.isCzh.value = false
        S.devName.value = NAME
        S.conn.value = "Chế độ demo"
        Cong.doiDemo(true)
        S.connected.value = true
        S.blk = Upg.demoBlk(); S.blkVer.intValue++      // 1.4.266
        kho.ghi { dat("on", true) }
    }

    fun stop(reconnect: Boolean = true) {
        on.value = false
        kho.ghi { dat("on", false) }
        S.connected.value = false
        Cong.doiDemo(false)
        S.blk = null; S.blkVer.intValue++
        S.devName.value = ""
        S.conn.value = "Chưa kết nối"
        S.userOff = false
        if (reconnect) try { S.autoConnect() } catch (_: Exception) {}
    }

    fun modeName(): String = Effects.groups.flatMap { it.items }.firstOrNull { it.id == S.mode.intValue }?.name ?: ""
}
