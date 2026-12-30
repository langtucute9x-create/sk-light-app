package vn.sklight.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpgTepThatTest {
    @Test fun tepThatV6bQua() {
        val f = File("../docs/can-fw/mg5-v6b.upg").readBytes()
        assertNull(Upg.problem(f, "N12-ZHQ5-U-13"))
        assertEquals("N12-ZHQ5-U-13", Upg.model(f))
    }
}
