package vn.sklight.app

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight

/** Bản cho máy tính, chỉ để chạy kiểm thử phần chung. */
actual fun henGioMay(): HenGio = object : HenGio { override fun sau(ms: Long, viec: () -> Unit): Hen = error("Bài kiểm thử phải đặt henGio") }
actual fun daBat(): Long = System.nanoTime() / 1_000_000
actual fun phong(ten: String, dam: FontWeight): Font = androidx.compose.ui.text.platform.Font("font/$ten", dam)
