package vn.sklight.car.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult.HandshakeStatus
import javax.net.ssl.SSLEngineResult.Status
import javax.net.ssl.X509TrustManager

/**
 * Lớp TLS thật cho phiên Android Auto: điện thoại là **server** (SSLEngine, useClientMode = false), xe là client.
 *
 * Ghép bản ghi qua nhiều khung: byte vào được dồn vào [pending]; chỉ khi SSLEngine báo đủ một bản ghi
 * (không phải BUFFER_UNDERFLOW) mới giải mã. Một khung có thể chứa nửa bản ghi hoặc nhiều bản ghi — cả hai đều đúng.
 * Không an toàn đa luồng: gọi từ một luồng phiên.
 *
 * Tin chứng chỉ xe vô điều kiện: ranh giới an toàn của AAP là đường cáp/Wi-Fi tới xe, không phải PKI.
 * Chỉ bật TLSv1.2 (giao thức AAP dùng; TLS 1.3 thêm thông điệp sau bắt tay làm lệch khung bắt tay).
 */
class RealTls(keyManagers: Array<KeyManager>) : TlsLayer {
    private val trustAll = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers() = arrayOf<X509Certificate>()
    }

    internal val engine: SSLEngine = SSLContext.getInstance("TLS")
        .apply { init(keyManagers, arrayOf(trustAll), null) }
        .createSSLEngine()
        .apply {
            useClientMode = false
            wantClientAuth = true
            enabledProtocols = arrayOf("TLSv1.2")
        }

    private var pending = ByteArray(0)

    /** Bắt tay đã xong và mọi byte bắt tay đã trả hết cho người gọi. */
    @Volatile
    var handshakeDone = false
        private set
    override fun handshakeComplete() = handshakeDone

    private var finishedReported = false
    private var sawHello = false

    private fun runTasks() {
        var t = engine.delegatedTask
        while (t != null) { t.run(); t = engine.delegatedTask }
    }

    /** Giải mã càng nhiều bản ghi đầy đủ càng tốt từ [pending]; dư/thiếu giữ lại cho lần sau. */
    private fun drain(plain: ByteArrayOutputStream): Boolean {
        var progressed = false
        while (pending.isNotEmpty()) {
            val src = ByteBuffer.wrap(pending)
            val dst = ByteBuffer.allocate(engine.session.applicationBufferSize)
            val r = engine.unwrap(src, dst)
            pending = pending.copyOfRange(src.position(), pending.size)
            dst.flip()
            plain.write(dst.array(), 0, dst.limit())
            when (r.status) {
                Status.BUFFER_UNDERFLOW -> return progressed // cần thêm byte
                Status.CLOSED -> return progressed
                Status.BUFFER_OVERFLOW -> error("bộ đệm giải mã tràn")
                else -> progressed = progressed || r.bytesConsumed() > 0
            }
            if (r.bytesConsumed() == 0 && r.bytesProduced() == 0) return progressed
            if (engine.handshakeStatus == HandshakeStatus.NEED_WRAP) return progressed
        }
        return progressed
    }

    override fun handshakeStep(incoming: ByteArray): ByteArray? {
        if (finishedReported) return null
        pending += incoming
        // Chưa có ClientHello thì SSLEngine còn NOT_HANDSHAKING: chưa xong, đừng báo xong.
        if (!sawHello && pending.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream()
        val plain = ByteArrayOutputStream()
        if (!sawHello) { sawHello = true; drain(plain) } // byte đầu tiên khởi động bắt tay phía server
        var guard = 0
        loop@ while (guard++ < 10_000) {
            when (engine.handshakeStatus) {
                HandshakeStatus.NEED_TASK -> runTasks()
                HandshakeStatus.NEED_WRAP -> {
                    val buf = ByteBuffer.allocate(engine.session.packetBufferSize)
                    engine.wrap(ByteBuffer.allocate(0), buf)
                    buf.flip(); out.write(buf.array(), 0, buf.limit())
                }
                HandshakeStatus.NEED_UNWRAP -> {
                    if (pending.isEmpty()) break@loop
                    val before = pending.size
                    drain(plain)
                    if (pending.size == before && engine.handshakeStatus == HandshakeStatus.NEED_UNWRAP) break@loop
                }
                else -> break@loop // NOT_HANDSHAKING / FINISHED
            }
        }
        val done = engine.handshakeStatus == HandshakeStatus.NOT_HANDSHAKING
        if (done) handshakeDone = true
        // Xong mà không còn gì để gửi: báo xong ngay. Còn byte cuối (Finished của server): trả byte, lần sau trả null.
        if (done && out.size() == 0) { finishedReported = true; return null }
        if (done) finishedReported = true
        return out.toByteArray()
    }

    override fun wrap(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val src = ByteBuffer.wrap(b)
        while (src.hasRemaining()) {
            val buf = ByteBuffer.allocate(engine.session.packetBufferSize)
            val r = engine.wrap(src, buf)
            buf.flip(); out.write(buf.array(), 0, buf.limit())
            if (r.status == Status.CLOSED) break
            check(r.status != Status.BUFFER_UNDERFLOW)
        }
        return out.toByteArray()
    }

    override fun unwrap(b: ByteArray): ByteArray {
        pending += b
        val plain = ByteArrayOutputStream()
        drain(plain)
        return plain.toByteArray()
    }
}
