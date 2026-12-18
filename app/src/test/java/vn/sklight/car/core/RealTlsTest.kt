package vn.sklight.car.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.X509TrustManager
import org.junit.Assert.*
import org.junit.Test

/** Test dùng tệp p12 tự ký trong src/test/resources (khoá thử, mật khẩu "changeit"), không liên quan chứng chỉ Google. */
class RealTlsTest {
    private val p12 = javaClass.getResourceAsStream("/test-identity.p12")!!.readBytes()

    private fun newTls() = RealTls(Certs.keyManagers(p12, "changeit".toCharArray()))

    /** Phía xe: SSLEngine chế độ client, tin mọi chứng chỉ. */
    private class Car {
        private val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>?, a: String?) {}
            override fun checkServerTrusted(c: Array<X509Certificate>?, a: String?) {}
            override fun getAcceptedIssuers() = arrayOf<X509Certificate>()
        }
        val engine: SSLEngine = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), null) }
            .createSSLEngine().apply {
                useClientMode = true
                enabledProtocols = arrayOf("TLSv1.2")
                beginHandshake()
            }
        private var pending = ByteArray(0)

        /** Đẩy hết byte client muốn gửi; nhận [fromPhone] vào bộ đệm và giải mã được bao nhiêu thì giải. */
        fun pump(fromPhone: ByteArray, plainOut: ByteArrayOutputStream? = null): ByteArray {
            pending += fromPhone
            val out = ByteArrayOutputStream()
            var guard = 0
            while (guard++ < 1000) {
                when (engine.handshakeStatus) {
                    SSLEngineResult.HandshakeStatus.NEED_TASK -> {
                        var t = engine.delegatedTask
                        while (t != null) { t.run(); t = engine.delegatedTask }
                    }
                    SSLEngineResult.HandshakeStatus.NEED_WRAP -> {
                        val buf = ByteBuffer.allocate(engine.session.packetBufferSize)
                        engine.wrap(ByteBuffer.allocate(0), buf)
                        buf.flip(); out.write(buf.array(), 0, buf.limit())
                    }
                    else -> {
                        if (pending.isEmpty()) return out.toByteArray()
                        val src = ByteBuffer.wrap(pending)
                        val dst = ByteBuffer.allocate(engine.session.applicationBufferSize)
                        val r = engine.unwrap(src, dst)
                        pending = pending.copyOfRange(src.position(), pending.size)
                        dst.flip(); plainOut?.write(dst.array(), 0, dst.limit())
                        if (r.status == SSLEngineResult.Status.BUFFER_UNDERFLOW) return out.toByteArray()
                        if (r.bytesConsumed() == 0 && r.bytesProduced() == 0 &&
                            engine.handshakeStatus == SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING) return out.toByteArray()
                    }
                }
            }
            error("vòng lặp không dừng")
        }

        fun wrap(plain: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            val src = ByteBuffer.wrap(plain)
            while (src.hasRemaining()) {
                val buf = ByteBuffer.allocate(engine.session.packetBufferSize)
                engine.wrap(src, buf)
                buf.flip(); out.write(buf.array(), 0, buf.limit())
            }
            return out.toByteArray()
        }
    }

    private fun chunks(b: ByteArray, n: Int) = b.toList().chunked(n).map { it.toByteArray() }

    /** Chạy trọn bắt tay; xe -> điện thoại luôn bị chặt nhỏ [chunk] byte mỗi lần gọi. */
    private fun handshake(tls: RealTls, car: Car, chunk: Int) {
        var toPhone = car.pump(ByteArray(0)) // ClientHello
        var guard = 0
        while (!tls.handshakeDone) {
            assertTrue("bắt tay không xong", guard++ < 50)
            val toCar = ByteArrayOutputStream()
            val parts = if (toPhone.isEmpty()) listOf(ByteArray(0)) else chunks(toPhone, chunk)
            for (p in parts) {
                val o = tls.handshakeStep(p) ?: break
                toCar.write(o)
                if (tls.handshakeComplete()) { assertTrue("flight cuối phải có byte", o.isNotEmpty()); break }
            }
            toPhone = car.pump(toCar.toByteArray())
        }
    }

    @Test
    fun dungSslEngineCheDoServer() {
        val tls = newTls()
        assertFalse(tls.engine.useClientMode)
    }

    @Test
    fun batTayVoiMoiLanChiBay_byte_vaQuaVongKhuHoi() {
        val tls = newTls()
        val car = Car()
        handshake(tls, car, chunk = 7)
        assertTrue(tls.handshakeDone)
        assertNull(tls.handshakeStep(ByteArray(0)))
        assertEquals("TLSv1.2", tls.engine.session.protocol)

        // điện thoại -> xe
        val msg = ByteArray(40_000) { (it * 31).toByte() } // vượt 1 bản ghi TLS (16 KiB)
        val cipher = tls.wrap(msg)
        assertTrue(cipher.size > msg.size)
        val plainAtCar = ByteArrayOutputStream()
        car.pump(cipher, plainAtCar)
        assertArrayEquals(msg, plainAtCar.toByteArray())

        // xe -> điện thoại, chặt từng 5 byte: chỉ ra chữ khi đủ bản ghi
        val reply = "chao dien thoai".toByteArray()
        val replyCipher = car.wrap(reply)
        val got = ByteArrayOutputStream()
        for (p in chunks(replyCipher, 5).dropLast(1)) {
            val o = tls.unwrap(p)
            got.write(o)
        }
        assertEquals(0, got.size()) // chưa đủ bản ghi thì chưa có chữ
        got.write(tls.unwrap(chunks(replyCipher, 5).last()))
        assertArrayEquals(reply, got.toByteArray())
    }

    @Test
    fun batTayKhiNhieuBanGhiDonTrongMotLanDoc() {
        val tls = newTls()
        val car = Car()
        handshake(tls, car, chunk = 100_000)
        assertTrue(tls.handshakeDone)
        // hai bản ghi dồn một lần đọc
        val a = car.wrap("mot".toByteArray())
        val b = car.wrap("hai".toByteArray())
        assertEquals("mothai", String(tls.unwrap(a + b)))
    }

    @Test
    fun unwrapGhepBanGhiBiCatGiuaDuongVaPhanDu() {
        val tls = newTls()
        val car = Car()
        handshake(tls, car, chunk = 13)
        val a = car.wrap("AAAA".toByteArray())
        val b = car.wrap("BBBB".toByteArray())
        val all = a + b
        val cut = a.size + 3 // cắt giữa bản ghi thứ hai
        val o1 = tls.unwrap(all.copyOfRange(0, cut))
        assertEquals("AAAA", String(o1))
        val o2 = tls.unwrap(all.copyOfRange(cut, all.size))
        assertEquals("BBBB", String(o2))
    }
}
