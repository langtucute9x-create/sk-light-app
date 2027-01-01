package vn.sklight.app

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Hộp thấy khi tìm. [id]: iPhone là mã CoreBluetooth cấp riêng cho từng máy (không phải địa chỉ hộp), Android là địa chỉ Bluetooth. */
data class BoxDev(val id: String, val name: String, val rssi: Int)

enum class BtState { UNKNOWN, ON, OFF, NO_PERMISSION, UNSUPPORTED }

/** Phần Bluetooth riêng của từng máy. Luật nối lại, thứ tự và nhịp gửi lệnh nằm ở [BoxSession]. */
interface BleLink {
    val state: StateFlow<BtState>
    val found: StateFlow<List<BoxDev>>
    /** true khi đã nối và sẵn sàng ghi lệnh. */
    val connected: StateFlow<Boolean>
    /** Hộp ATW / RCH dùng lệnh chữ: khung 2E không được gửi xuống. */
    val textBox: StateFlow<Boolean>
    /** Lý do không điều khiển được hộp vừa nối, null khi bình thường. */
    val error: StateFlow<String?>
    /** true khi hộp vừa nối không phải hộp đèn SK; kết nối đã được ngắt, đừng thử lại. */
    val saiLoai: StateFlow<Boolean>
    /** Tên hộp đang nối, null khi máy không cho biết. */
    val name: StateFlow<String?>
    /** MTU của kết nối, kể cả 3 byte đầu: một lần ghi được mtu − 3 byte. */
    val mtu: Int
    val incoming: SharedFlow<ByteArray>
    /** Thuộc tính kênh ghi theo bảng Bluetooth: 0x04 ghi không xác nhận, 0x08 ghi có xác nhận. */
    val thuocTinhGhi: Int get() = 0
    /** Đo sóng tới hộp đang nối, trả số dBm. false = chưa nối. */
    fun doSong(xong: (Int) -> Unit): Boolean = false
    fun scan()
    fun stopScan()
    fun connect(id: String)
    fun disconnect()
    /** false = máy đang bận, gửi lại sau. */
    fun write(frame: ByteArray): Boolean
}

/** Cùng bộ lọc tên với app Android (BleLed.scanCb). */
fun isBoxName(name: String): Boolean =
    name.contains("CTH2") || name.contains("CZH2") || name.contains("Pocket") || name.contains("BT2") || name.contains("ATW", true) || name.startsWith("RCH", true)
