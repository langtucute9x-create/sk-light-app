package vn.sklight.car.core

/** Đường truyền byte thô tới xe (USB phụ kiện hoặc TCP bản thử). [read] chặn tới khi có byte; ném lỗi hoặc trả mảng rỗng khi đóng. */
interface Transport {
    fun read(): ByteArray
    fun write(b: ByteArray)
    fun close()
}

/**
 * Lớp mã hoá. [handshakeStep] nhận byte bắt tay từ xe (rỗng ở bước đầu), trả byte cần gửi
 * (mảng rỗng = chưa có gì để gửi) hoặc null khi bắt tay đã xong. Bước TLS kết thúc khi [handshakeStep] trả null
 * HOẶC [handshakeComplete] true (sau khi gửi flight cuối đã trả). Cài thật: RealTls.
 */
interface TlsLayer {
    fun handshakeStep(incoming: ByteArray): ByteArray?

    /** Bắt tay đã hoàn tất (kể cả khi vừa trả flight cuối): bên gọi gửi flight đó rồi đi tiếp, không chờ thêm khung từ xe. */
    fun handshakeComplete(): Boolean
    fun wrap(b: ByteArray): ByteArray
    fun unwrap(b: ByteArray): ByteArray
}
