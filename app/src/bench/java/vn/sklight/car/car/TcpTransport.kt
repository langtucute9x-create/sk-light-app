package vn.sklight.car.car

import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import vn.sklight.car.core.Transport

/**
 * Transport TCP CHI CO trong ban dung `bench` (thu ban voi Google DHU, khong can USB).
 * Hop dong giong UsbTransport: [read] chan, tra mang rong khi doi phia dong / [close]; [write] ne IOException.
 * Che do nghe ([listen]): chua co ket noi, [read]/[write] dau tien se chan cho DHU noi vao; [close] danh thuc.
 */
class TcpTransport private constructor(
    private val server: ServerSocket?,
    initial: Socket?,
) : Transport {
    private val lock = Any()
    @Volatile private var socket: Socket? = initial
    @Volatile private var closed = false
    private val buf = ByteArray(16 * 1024)

    val localPort: Int get() = server?.localPort ?: socket?.localPort ?: -1

    /** Cho ket noi (chi che do nghe). null neu da dong. */
    private fun sock(): Socket? {
        socket?.let { return it }
        val srv = server ?: return null
        synchronized(lock) {
            socket?.let { return it }
            return try {
                srv.accept().also { s ->
                    s.tcpNoDelay = true
                    socket = s
                    if (closed) { runCatching { s.close() }; return null }
                }
            } catch (e: IOException) {
                if (closed) null else throw e
            }
        }
    }

    override fun read(): ByteArray {
        val s = sock() ?: return ByteArray(0)
        val n = try { s.getInputStream().read(buf) } catch (e: IOException) {
            if (closed) return ByteArray(0)
            throw e
        }
        return if (n <= 0) ByteArray(0) else buf.copyOf(n)
    }

    override fun write(b: ByteArray) {
        if (closed) throw IOException("da dong")
        val s = sock() ?: throw IOException("da dong")
        s.getOutputStream().apply { write(b); flush() }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { server?.close() }
        runCatching { socket?.close() }
    }

    companion object {
        const val DEFAULT_PORT = 5277

        /** Nghe tren [port] (0 = cong tuy y, doc [localPort]); DHU noi vao qua `adb forward`. */
        fun listen(port: Int = DEFAULT_PORT): TcpTransport {
            val srv = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(port))
            }
            return TcpTransport(srv, null)
        }

        /** Chu dong noi toi [host]:[port] (trinh gia dau xe lang nghe). */
        fun connect(host: String, port: Int = DEFAULT_PORT, timeoutMs: Int = 5000): TcpTransport {
            val s = Socket()
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(host, port), timeoutMs)
            return TcpTransport(null, s)
        }
    }
}
