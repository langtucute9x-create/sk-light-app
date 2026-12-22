package vn.sklight.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.4.263: "toàn bộ", "tất nhiên" (bỏ dấu thành "toan bo", "tat nhien") không được hiểu thành lệnh tắt. */
class HoiTest {
    @Test fun toanBoKhongPhaiLaTat() { assertFalse(hoiSaysOff("toan bo", "tat", "huy", "bo", "ngung")) }
    @Test fun batToanBoKhongPhaiLaTat() { assertFalse(hoiSaysOff("bat toan bo", "tat", "huy", "bo", "ngung")) }
    @Test fun tatNhienKhongPhaiLaTat() { assertFalse(hoiSaysOff("tat nhien bat canh bao cua", "tat", "huy", "ngung", "dung lai", "bo")) }
    @Test fun tatCaKhongPhaiLaTat() { assertFalse(hoiSaysOff("tat ca", "tat", "huy", "bo", "ngung")) }
    @Test fun tatToanBoVanLaTat() { assertTrue(hoiSaysOff("tat toan bo", "tat", "huy", "bo", "ngung")) }
    @Test fun boCanhBaoVanLaTat() { assertTrue(hoiSaysOff("bo canh bao cua", "tat", "huy", "bo", "ngung")) }
}
