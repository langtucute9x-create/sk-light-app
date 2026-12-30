package vn.sklight.app

import kotlin.test.*

class NhacBanXeTest {
    @Test fun chiNhacManXeChayBanChPlay() {
        for (b in Ban.entries) for (xe in listOf(true, false)) for (tat in listOf(true, false))
            assertEquals(b == Ban.CH_PLAY && xe && !tat, canNhacBanXe(b, xe, tat), "$b $xe $tat")
    }
}
