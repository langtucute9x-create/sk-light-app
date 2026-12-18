package vn.sklight.car.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SessionLogTest {
    @Before fun clear() = SessionLog.reset()

    @Test
    fun keepsOnlyTwentyNewestSessions() {
        for (i in 1..25) { SessionLog.begin(); SessionLog.step("phien $i") }
        val r = SessionLog.recent()
        assertEquals(20, r.size)
        assertTrue(r.first().contains("phien 6"))
        assertTrue(r.last().contains("phien 25"))
    }

    @Test
    fun dumpIsCopyableText() {
        SessionLog.begin(); SessionLog.step("VERSION")
        SessionLog.error("TLS", "qua han")
        val d = SessionLog.dump()
        assertTrue(d.contains("VERSION"))
        assertTrue(d.contains("LOI") && d.contains("TLS") && d.contains("qua han"))
    }

    @Test
    fun stepWithoutBeginStartsASession() {
        SessionLog.step("x")
        assertEquals(1, SessionLog.recent().size)
    }
}
