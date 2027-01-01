package vn.sklight.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Nâng cấp phần mềm chip Bluetooth của hộp (tệp .ufw). Trang Nâng cấp chỉ biết trạng thái ở đây; việc nạp do từng máy làm
 * (Android: Rf.kt). Chưa thử trên hộp thật nên chỉ mở trong chế độ nghiên cứu.
 */
object NapRf {
    /** Bắt đầu nạp tệp đang chọn. null = máy này chưa làm được. */
    var batDau: (() -> Unit)? by mutableStateOf(null)
    /** Đang nạp: việc nạp giữ kết nối riêng tới hộp, app không được tự nối lại hay ngắt. */
    var busy by mutableStateOf(false)
    var status by mutableStateOf("")
    val progress = mutableIntStateOf(-1)

    fun laUfw(ten: String) = ten.lowercase().endsWith(".ufw")
    /** Hộp dùng chung (CTH) chỉ có nâng cấp RF. S.commonBox() luôn false trong chế độ nghiên cứu nên không dùng ở đây. */
    fun hopChiRf() = S.devName.value.contains("CTH", ignoreCase = true)
    /** Lý do chưa nạp được, null = nạp được. */
    fun chan(): String? = when {
        batDau == null -> "Chưa làm được nâng cấp RF trong app này."
        !S.connected.value || Demo.on.value -> "Chưa kết nối hộp đèn."
        !Iap.hasFile() || !laUfw(Iap.fileName) -> "Hãy chọn tệp .ufw trước."
        S.speedKmh.floatValue >= 3f -> "Xe đang chạy. Dừng xe rồi mới nạp."
        Iap.active() -> "Hộp đang nạp, chờ xong rồi thử lại."
        else -> null
    }
}
