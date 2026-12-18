package vn.sklight.car.car

import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TcpTransportTest {
    @Test fun listenAcceptsAndExchangesBytesBothWays() {
        val server = TcpTransport.listen(0)
        val port = server.localPort
        val ex = Executors.newSingleThreadExecutor()
        try {
            val got = ex.submit<ByteArray> { server.read() } // chan toi khi client noi + gui
            val client = TcpTransport.connect("127.0.0.1", port)
            client.write(byteArrayOf(1, 2, 3))
            assertArrayEquals(byteArrayOf(1, 2, 3), got.get(5, TimeUnit.SECONDS))
            server.write(byteArrayOf(9, 8))
            assertArrayEquals(byteArrayOf(9, 8), client.read())
            client.close()
            assertEquals(0, server.read().size) // client dong -> EOF -> mang rong
        } finally { server.close(); ex.shutdownNow() }
    }

    @Test fun closeWhileWaitingForClientReturnsEmpty() {
        val server = TcpTransport.listen(0)
        val ex = Executors.newSingleThreadExecutor()
        try {
            val got = ex.submit<ByteArray> { server.read() }
            Thread.sleep(200)
            server.close()
            assertEquals(0, got.get(5, TimeUnit.SECONDS).size)
        } finally { ex.shutdownNow() }
    }

    @Test fun connectToClosedPortFails() {
        val p = ServerSocket(0).use { it.localPort }
        var failed = false
        try { TcpTransport.connect("127.0.0.1", p) } catch (_: java.io.IOException) { failed = true }
        assertTrue(failed)
    }

    @Test fun defaultPortIs5277() = assertEquals(5277, TcpTransport.DEFAULT_PORT)
}
