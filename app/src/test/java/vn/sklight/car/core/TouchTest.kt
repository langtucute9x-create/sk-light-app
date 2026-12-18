package vn.sklight.car.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sklight.car.car.TouchPoint
import vn.sklight.car.car.encoderBitrate
import vn.sklight.car.car.mapTouch
import vn.sklight.car.car.splitAnnexB

class TouchTest {
    private val cfg = VideoCfg(1280, 720, 30, 0, 0, 160)

    private fun near(e: Float, a: Float) = assertEquals(e, a, 0.001f)

    @Test fun centerMapsToCenter() {
        val p = mapTouch(TouchPoint(960f, 540f), 1920, 1080, cfg)
        near(640f, p.x); near(360f, p.y)
    }

    @Test fun originMapsToOrigin() {
        val p = mapTouch(TouchPoint(0f, 0f), 1920, 1080, cfg)
        near(0f, p.x); near(0f, p.y)
    }

    @Test fun bottomRightMapsToDisplaySize() {
        val p = mapTouch(TouchPoint(1920f, 1080f), 1920, 1080, cfg)
        near(1280f, p.x); near(720f, p.y)
    }

    @Test fun differentTouchSizeScalesAxesIndependently() {
        // man cam ung 800x480 -> hinh 1280x720: x*1.6, y*1.5
        val p = mapTouch(TouchPoint(400f, 120f), 800, 480, cfg)
        near(640f, p.x); near(180f, p.y)
    }

    @Test fun sameSizeIsIdentity() {
        val p = mapTouch(TouchPoint(123f, 456f), 1280, 720, cfg)
        near(123f, p.x); near(456f, p.y)
    }

    @Test fun edgePointsStayInsideAndClamp() {
        val over = mapTouch(TouchPoint(5000f, -7f), 1920, 1080, cfg)
        near(1280f, over.x); near(0f, over.y)
        val last = mapTouch(TouchPoint(1919f, 1079f), 1920, 1080, cfg)
        assertTrue(last.x in 1279f..1280f && last.y in 719f..720f)
    }

    @Test fun zeroTouchSizeDoesNotCrash() {
        val p = mapTouch(TouchPoint(10f, 10f), 0, 0, cfg)
        near(0f, p.x); near(0f, p.y)
    }

    @Test fun bitrateScalesWithPixelsAndFps() {
        assertEquals(4_000_000, encoderBitrate(VideoCfg(1280, 720, 30, 0, 0, 160)))
        assertEquals(8_000_000, encoderBitrate(VideoCfg(1280, 720, 60, 0, 0, 160)))
        assertTrue(encoderBitrate(VideoCfg(800, 480, 30, 0, 0, 160)) < 4_000_000)
    }

    @Test fun splitAnnexBFindsNalUnitsWithStartCodes() {
        val d = byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 0, 0, 1, 0x68, 3)
        val nals = splitAnnexB(d)
        assertEquals(2, nals.size)
        assertEquals(0x67, nals[0][0].toInt())
        assertEquals(3, nals[0].size)
        assertEquals(0x68, nals[1][0].toInt())
    }

    @Test fun splitAnnexBLastNalRunsToEnd() {
        val nals = splitAnnexB(byteArrayOf(0, 0, 1, 0x65, 9, 8, 7))
        assertEquals(1, nals.size)
        assertEquals(listOf<Byte>(0x65, 9, 8, 7), nals[0].toList())
    }

    @Test fun splitAnnexBNoStartCodeIsEmpty() {
        assertEquals(0, splitAnnexB(byteArrayOf(1, 2, 3, 4, 5)).size)
    }

    @Test fun splitAnnexBEmptyInput() {
        assertEquals(0, splitAnnexB(ByteArray(0)).size)
    }

    @Test fun splitAnnexBExtraLeadingZeroByte() {
        val nals = splitAnnexB(byteArrayOf(0, 0, 0, 0, 1, 0x67, 5))
        assertEquals(1, nals.size)
        assertEquals(listOf<Byte>(0x67, 5), nals[0].toList())
    }
}
