package vn.sklight.car.core

import android.content.res.Configuration
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherTest {
    private val VN = ZoneId.of("Asia/Ho_Chi_Minh")
    private fun mocVN(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, VN).toInstant().toEpochMilli()

    @Test fun destination_co_6_dich_dung_thu_tu() {
        assertEquals(6, Destination.values().size)
        assertEquals(
            listOf("Trang chủ", "Bản đồ", "Nhạc", "SK Light", "SK Driver", "Giọng nói"),
            Destination.values().map { it.nhan }
        )
        assertEquals(
            listOf(true, false, false, false, false, false),
            Destination.values().map { it.coNoiDung }
        )
    }

    @Test fun dinh_dang_gio_24h() {
        assertEquals("09:42", dinhDangGio(mocVN(2026, 12, 19, 9, 42), VN))
        assertEquals("23:05", dinhDangGio(mocVN(2026, 12, 19, 23, 5), VN))
    }

    @Test fun dinh_dang_ngay_qua_nua_dem_khong_lech() {
        // 00:30 giờ VN ngày 20/12 phải ra ngày VN, không phải ngày UTC hôm trước
        assertEquals("Chủ nhật 20/12", dinhDangNgay(mocVN(2026, 12, 20, 0, 30), VN))
    }

    @Test fun la_ban_dem() {
        assertTrue(laBanDem(Configuration.UI_MODE_NIGHT_YES))
        assertFalse(laBanDem(Configuration.UI_MODE_NIGHT_NO))
        assertFalse(laBanDem(Configuration.UI_MODE_NIGHT_UNDEFINED))
    }
}
