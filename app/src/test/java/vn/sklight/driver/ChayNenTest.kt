package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test

/** Tắt Luôn chạy nền thì rời màn hình quá 1 phút là dừng (0.9.3). */
class ChayNenTest {
    @Test fun tatThiDungSauMotPhut() { assertTrue(nenTuDung(false, 60001L)) }
    @Test fun roiRaChocLatThiChuaDung() { assertFalse(nenTuDung(false, 0L)); assertFalse(nenTuDung(false, 60000L)) }
    @Test fun batThiKhongBaoGioTuDung() { assertFalse(nenTuDung(true, 3600_000L)) }
}
