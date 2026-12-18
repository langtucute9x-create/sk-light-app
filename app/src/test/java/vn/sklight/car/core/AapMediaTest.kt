package vn.sklight.car.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class AapMediaTest {
    private fun big(n: Int) = ByteArray(n).also { Random(7).nextBytes(it) }

    @Test
    fun smallPayloadIsOneSingleFrame() {
        val wire = buildFragments(5, Frame.FLAG_ENCRYPTED, big(100), 16_000, { it })
        assertEquals(1, wire.size)
        val f = FrameParser().feed(wire[0]).single()
        assertEquals(Frame.FLAG_SINGLE or Frame.FLAG_ENCRYPTED, f.flags)
    }

    @Test
    fun largePayloadSplitsAndReassembles() {
        val payload = big(150_000) // > 65535
        val wire = buildFragments(5, 0, payload, 16_000, { it })
        assertTrue(wire.size >= 10)
        // FIRST mang 4 byte tong co, MIDDLE/LAST thi khong
        assertEquals(Frame.FLAG_FIRST, wire.first()[1].toInt() and 0x03)
        assertEquals(Frame.FLAG_LAST, wire.last()[1].toInt() and 0x03)
        assertEquals(0, wire[1][1].toInt() and 0x03)
        val total = ((wire[0][4].toInt() and 0xFF) shl 24) or ((wire[0][5].toInt() and 0xFF) shl 16) or
            ((wire[0][6].toInt() and 0xFF) shl 8) or (wire[0][7].toInt() and 0xFF)
        assertEquals(150_000, total)
        val parser = FrameParser()
        val out = wire.flatMap { parser.feed(it) }
        assertEquals(1, out.size)
        assertEquals(5, out[0].channel)
        assertArrayEquals(payload, out[0].payload)
    }

    @Test
    fun exactMultipleOfChunk() {
        val payload = big(32_000)
        val wire = buildFragments(2, 0, payload, 16_000, { it })
        assertEquals(2, wire.size)
        val parser = FrameParser()
        assertArrayEquals(payload, wire.flatMap { parser.feed(it) }.single().payload)
    }

    @Test
    fun transformAppliedPerFragment() {
        var calls = 0
        val wire = buildFragments(2, 0, big(40_000), 16_000, { calls++; it + byteArrayOf(0) })
        assertEquals(3, calls)
        assertEquals(3, wire.size)
    }

    @Test
    fun mediaBodyIsTimestampThenData() {
        val b = mediaDataBody(0x0102030405060708L, byteArrayOf(9, 8))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 8), b)
    }

    @Test
    fun splitMessageAndPingDetection() {
        val m = splitMessage(byteArrayOf(0x00, 0x0B, 1, 2))!!
        assertEquals(0x0B, m.id)
        assertArrayEquals(byteArrayOf(1, 2), m.body)
        assertTrue(isPingRequest(0, m.id))
        assertTrue(!isPingRequest(3, m.id))
        assertTrue(!isPingRequest(0, 0x0C))
        assertNull(splitMessage(byteArrayOf(1)))
    }
}
