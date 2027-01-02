package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test

class CaiDatTest {
    // mã của PackageInstaller: 1 lỗi chung, 2 bị chặn, 3 người dùng hủy, 4 tệp hỏng, 5 khác chữ ký, 6 thiếu chỗ, 7 không hợp máy
    @Test fun chiTuThuLaiKhiLoiChung() {
        assertTrue(CaiDat.thuLai(1, 1)); assertTrue(CaiDat.thuLai(1, 2)); assertFalse(CaiDat.thuLai(1, 3))
        for (m in listOf(2, 3, 5, 6, 7)) assertFalse("mã $m", CaiDat.thuLai(m, 1))
    }
    @Test fun baoDungLyDo() {
        assertTrue(CaiDat.lyDo(6, null).contains("không đủ chỗ")); assertTrue(CaiDat.lyDo(5, "X").contains("chữ ký"))
        assertTrue(CaiDat.lyDo(1, "INSTALL_FAILED_INTERNAL_ERROR").contains("INTERNAL_ERROR")); assertFalse(CaiDat.lyDo(3, "aborted").contains("aborted"))
    }
}
