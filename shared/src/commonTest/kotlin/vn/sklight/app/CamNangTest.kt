package vn.sklight.app

import kotlin.test.*

class CamNangTest {
    private fun chu(l: List<Quick>) = l.flatMap { listOf(it.title, it.sub, it.note) + it.steps + it.more }

    @Test fun iphoneKhongNhacThuChiAndroidCo() {
        val cam = listOf("Hỗ trợ tiếp cận", "CH Play", "Play Protect", "APK", "nút nổi", "Android", "chia đôi màn hình", "mã QR", "Truy cập thông báo", "Giọng nói", "micro", "kích hoạt", "Bảo hành", "Màn hình chờ", "Dẫn đường", "Nâng cấp phần mềm", "vị trí của", "chạy nền")
        for (c in chu(mucCamNang(Ban.IPHONE))) for (t in cam) assertFalse(c.contains(t, ignoreCase = true), "\"$t\" trong: $c")
        assertTrue(mucCamNang(Ban.IPHONE).none { it.cmds })
    }

    @Test fun androidGiuNguyen() {
        assertEquals(listOf("Kết nối và kích hoạt", "Cấp quyền và dẫn đường", "Đèn và bối cảnh", "Ghép cửa với hộp đèn", "Khi lái xe", "Giọng nói", "Giao diện và cập nhật", "Sự cố thường gặp"), mucCamNang(Ban.APK).map { it.title })
        assertTrue(mucCamNang(Ban.APK)[5].cmds, "Voice.kt mở mục số 5")
        assertEquals(listOf(4, 4, 4, 3, 3, 4, 4, 4), mucCamNang(Ban.APK).map { it.steps.size })
        assertEquals(listOf(4, 2, 4, 3, 3, 4, 3, 4), mucCamNang(Ban.CH_PLAY).map { it.steps.size })
        assertTrue(chu(mucCamNang(Ban.APK)).any { it.contains("Hiện mã QR") }); assertFalse(chu(mucCamNang(Ban.CH_PLAY)).any { it.contains("Hiện mã QR") || it.contains("Play Protect") })
    }

    @Test fun chPlayKhongNhacThuKhongCo() {
        val c = chu(mucCamNang(Ban.CH_PLAY)).joinToString("\n").lowercase()
        for (x in listOf("màn hình chờ", "nút nổi", "chia đôi", "sk driver", "hỗ trợ tiếp cận", "luôn chạy nền", "mã qr", "sk light plus", "khoảng cách:", "trang khoảng cách", "quá gần", "quá tốc độ", "khi khởi động máy", "gofa", "apk"))
            assertFalse(x in c, x)
        assertTrue(mucCamNang(Ban.CH_PLAY)[5].cmds, "Voice.kt mở mục số 5")
    }
}
