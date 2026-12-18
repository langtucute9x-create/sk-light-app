package vn.sklight.car.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VideoConfigTest {
    private val p1080 = VideoCfg(1920, 1080, 30, 0, 0, 160)
    private val p1080f60 = VideoCfg(1920, 1080, 60, 0, 0, 160)
    private val p720 = VideoCfg(1280, 720, 30, 0, 0, 160)
    private val p480 = VideoCfg(854, 480, 30, 0, 0, 160)
    private val w800 = VideoCfg(800, 480, 30, 0, 0, 160)

    @Test fun picks720WhenOffered() {
        assertEquals(p720, pickVideoConfig(listOf(p1080, p720, p480), null))
    }

    @Test fun picks800x480WhenNothingAbove720Cap() {
        assertEquals(w800, pickVideoConfig(listOf(p1080, w800), null))
    }

    @Test fun prefersHigherFpsAtSameResolution() {
        val p720f60 = p720.copy(fps = 60)
        assertEquals(p720f60, pickVideoConfig(listOf(p720, p720f60), null))
    }

    @Test fun headUnitCapForcesLowerConfig() {
        val hu = HeadUnit("VinFast", "VFe34", maxHeight = 720)
        assertEquals(w800, pickVideoConfig(listOf(p1080f60, w800), hu))
    }

    @Test fun headUnitCanLowerCapBelow720() {
        val hu = HeadUnit("X", "Y", maxHeight = 480)
        assertEquals(w800, pickVideoConfig(listOf(p720, w800), hu))
    }

    @Test fun headUnitMaxFps() {
        val hu = HeadUnit("X", "Y", maxFps = 30)
        val p720f60 = p720.copy(fps = 60)
        assertEquals(p720, pickVideoConfig(listOf(p720f60, p720), hu))
    }

    @Test fun onlyTooBigOffered_fallsBackToSmallestOffered() {
        assertEquals(p1080f60, pickVideoConfig(listOf(p1080f60), HeadUnit("VinFast", "VFe34", maxHeight = 720)))
    }

    @Test fun emptyListThrowsClearError() {
        try {
            pickVideoConfig(emptyList(), null)
            fail("expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    private val json = """
        {"rules":[
          {"match":{"make":"Volkswagen","name":"MIB Regio"},"apply":{"micSetup":false}},
          {"match":{"make":"VinFast","name":"VFe34"},"apply":{"maxHeight":720}}
        ]}
    """.trimIndent()

    @Test fun loaderMatchesVinFastCaseInsensitiveSubstring() {
        val hu = HeadUnitRules.parse(json).resolve("vinfast", "VFe34 HU")
        assertEquals(720, hu.maxHeight)
    }

    @Test fun loaderMatchesVwAndCarriesMicSetup() {
        val hu = HeadUnitRules.parse(json).resolve("Volkswagen", "MIB Regio")
        assertEquals(false, hu.micSetup)
        assertNull(hu.maxHeight)
    }

    @Test fun loaderNoMatchGivesPlainHeadUnit() {
        val hu = HeadUnitRules.parse(json).resolve("Toyota", "Camry")
        assertEquals(HeadUnit("Toyota", "Camry"), hu)
    }

    @Test fun seededAssetParses() {
        val text = java.io.File("src/main/assets/head_units.json").readText()
        assertEquals(720, HeadUnitRules.parse(text).resolve("VinFast", "VFe34").maxHeight)
        assertEquals(false, HeadUnitRules.parse(text).resolve("Volkswagen", "MIB Regio").micSetup)
    }
}
