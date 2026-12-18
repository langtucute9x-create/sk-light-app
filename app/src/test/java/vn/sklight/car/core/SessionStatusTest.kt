package vn.sklight.car.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionStatusTest {
    @Test fun noSessionMeansWaiting() {
        assertEquals(ConnStatus.WAITING, SessionStatus.from(null).status)
        assertEquals(ConnStatus.WAITING, SessionStatus.from("").status)
    }

    @Test fun freshSessionIsHandshake() {
        val s = "10:00:00.000 PHIEN MOI\n10:00:00.010 nhan phu kien Google/AA"
        assertEquals(ConnStatus.HANDSHAKE, SessionStatus.from(s).status)
    }

    @Test fun streamingShowsChosenConfig() {
        val s = "10:00:00.000 PHIEN MOI\n10:00:01.000 chon hinh VideoCfg(width=1280, height=720, fps=30, marginW=0, marginH=0, dpi=160)\n10:00:02.000 STREAMING"
        val r = SessionStatus.from(s)
        assertEquals(ConnStatus.STREAMING, r.status)
        assertEquals("1280x720 @30fps, 160 dpi", r.videoConfig)
    }

    @Test fun errorLineWinsBeforeTeardown() {
        val s = "10:00:00.000 PHIEN MOI\n10:00:01.000 LOI [TLS] het gio"
        val r = SessionStatus.from(s)
        assertEquals(ConnStatus.ERROR, r.status)
        assertEquals("TLS", r.errorStep)
    }

    @Test fun teardownAfterStreamingIsDisconnected() {
        val s = "a PHIEN MOI\nb STREAMING\nc don dep: mat ket noi: x"
        assertEquals(ConnStatus.DISCONNECTED, SessionStatus.from(s).status)
    }

    @Test fun teardownAfterErrorStaysError() {
        val s = "a PHIEN MOI\nb LOI [CERT] chua co\nc don dep: ket thuc"
        val r = SessionStatus.from(s)
        assertEquals(ConnStatus.ERROR, r.status)
        assertEquals("CERT", r.errorStep)
    }

    @Test fun noConfigWhenNotStreaming() {
        assertNull(SessionStatus.from("a PHIEN MOI").videoConfig)
    }
}
