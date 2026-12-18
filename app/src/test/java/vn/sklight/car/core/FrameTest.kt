package vn.sklight.car.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun roundTripOneFrame() {
        val f = Frame(3, Frame.FLAG_FIRST or Frame.FLAG_LAST or Frame.FLAG_ENCRYPTED, bytes(1, 2, 3, 250))
        val wire = encodeFrame(f)
        assertEquals(4 + 4, wire.size)
        assertEquals(3, wire[0].toInt())
        assertEquals(0, wire[2].toInt())
        assertEquals(4, wire[3].toInt())
        val out = FrameParser().feed(wire)
        assertEquals(listOf(f), out)
    }

    @Test
    fun twoFramesInOneFeed() {
        val a = Frame(0, Frame.FLAG_SINGLE, bytes(9, 9))
        val b = Frame(7, Frame.FLAG_SINGLE or Frame.FLAG_CONTROL, bytes(1))
        val out = FrameParser().feed(encodeFrame(a) + encodeFrame(b))
        assertEquals(listOf(a, b), out)
    }

    @Test
    fun frameSplitAcrossTwoFeeds() {
        val f = Frame(2, Frame.FLAG_SINGLE, ByteArray(300) { (it % 251).toByte() })
        val wire = encodeFrame(f)
        val p = FrameParser()
        assertTrue(p.feed(wire.copyOfRange(0, 2)).isEmpty())
        assertTrue(p.feed(wire.copyOfRange(2, 100)).isEmpty())
        assertEquals(listOf(f), p.feed(wire.copyOfRange(100, wire.size)))
    }

    @Test
    fun fragmentsReassembled() {
        val whole = ByteArray(10) { it.toByte() }
        val first = Frame(5, Frame.FLAG_FIRST or Frame.FLAG_ENCRYPTED, whole.copyOfRange(0, 4))
        val mid = Frame(5, Frame.FLAG_ENCRYPTED, whole.copyOfRange(4, 7))
        val last = Frame(5, Frame.FLAG_LAST or Frame.FLAG_ENCRYPTED, whole.copyOfRange(7, 10))
        val wire = encodeFrame(first, totalSize = 10) + encodeFrame(mid) + encodeFrame(last)
        val p = FrameParser()
        assertTrue(p.feed(wire.copyOfRange(0, 12)).isEmpty())
        val out = p.feed(wire.copyOfRange(12, wire.size))
        assertEquals(1, out.size)
        assertEquals(5, out[0].channel)
        assertEquals(Frame.FLAG_FIRST or Frame.FLAG_LAST or Frame.FLAG_ENCRYPTED, out[0].flags)
        assertEquals(whole.toList(), out[0].payload.toList())
    }

    @Test
    fun otherChannelFrameBetweenFragmentsNotMixed() {
        val first = Frame(5, Frame.FLAG_FIRST, bytes(1, 2))
        val other = Frame(6, Frame.FLAG_SINGLE, bytes(42))
        val last = Frame(5, Frame.FLAG_LAST, bytes(3))
        val out = FrameParser().feed(encodeFrame(first, totalSize = 3) + encodeFrame(other) + encodeFrame(last))
        assertEquals(2, out.size)
        assertEquals(other, out[0])
        assertEquals(bytes(1, 2, 3).toList(), out[1].payload.toList())
    }
}
