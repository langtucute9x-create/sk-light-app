package vn.sklight.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bản CH Play (điện thoại) và bản APK (màn hình xe) khác nhau đúng theo bảng tính năng. */
class PhanBanTest {
    private val congTac = listOf(S.idleOn, SA.floatOn, SA.autoOpen, SA.autoBoot, SA.alwaysBg, SA.screenAuto,
        S.speedWarn, S.camWarn, S.redCamWarn, S.banWarn, S.limitChgWarn, S.drvOn, S.drvAuto)

    @After fun traLai() { Cong.ban = Ban.APK; congTac.forEach { it.value = false }; S.warnOn.value = false; S.limitOsm.value = true }

    @Test fun trangCuaChPlay() {
        for (t in listOf(3, 16, 18, 20, 21, 22, 23, 25, 26)) assertFalse("trang $t", coTrangAndroid(t, Ban.CH_PLAY))
        for (t in listOf(1, 2, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 17, 19, 24)) assertTrue("trang $t", coTrangAndroid(t, Ban.CH_PLAY))
    }
    @Test fun trangCuaApk() { for (t in 1..27) assertTrue("trang $t", coTrangAndroid(t, Ban.APK)) }

    @Test fun menuHaiBan() {
        assertEquals(listOf("Đèn", "Chào mừng", "Dẫn đường", "Trạng thái xe", "Cài đặt"), cacMuc(phanAndroid(Ban.CH_PLAY)).map { it.ten })
        assertEquals(listOf("Đèn", "Chào mừng", "Dẫn đường", "Cài đặt", "Khoảng cách"), cacMuc(phanAndroid(Ban.APK)).map { it.ten })
        val p = phanAndroid(Ban.CH_PLAY); assertEquals(null, p.manCho); assertEquals(null, p.nutChiaDoi); assertTrue(p.nutMic != null)
        val a = phanAndroid(Ban.APK); assertTrue(a.manCho != null && a.nutChiaDoi != null)
    }

    private fun batHet() { congTac.forEach { it.value = true }; S.warnOn.value = true; S.limitOsm.value = true }
    @Test fun capNhatDeTuBanCu() {
        batHet(); boPhanThieu(Ban.CH_PLAY)
        congTac.forEachIndexed { i, c -> assertFalse("công tắc $i", c.value) }
        assertTrue(S.warnOn.value); assertTrue(S.limitOsm.value)
    }
    @Test fun apkKhongMatGi() {
        batHet(); boPhanThieu(Ban.APK)
        congTac.forEachIndexed { i, c -> assertTrue("công tắc $i", c.value) }
        assertTrue(S.warnOn.value)
    }
    @Test fun manHinhXeDungBanDienThoaiKhongChayNenMai() {
        S.isCar.value = true
        try { Cong.ban = Ban.CH_PLAY; assertFalse(SA.bgAlways()); Cong.ban = Ban.APK; assertTrue(SA.bgAlways()) } finally { S.isCar.value = false }
    }
    @Test fun moPhongChiHienCanhBaoBanDoCo() {
        assertEquals(listOf(1, 2), loaiMoPhong(Ban.CH_PLAY).map { it.second })
        assertEquals((1..7).toList(), loaiMoPhong(Ban.APK).map { it.second })
    }
}
