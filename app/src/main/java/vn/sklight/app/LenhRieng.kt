package vn.sklight.app

import android.content.Intent

/** Lệnh nói chỉ Android có, xem Voice.lenhRieng. [t] câu có dấu, [f] câu bỏ dấu có khoảng trắng hai đầu, [sw] bật / tắt / không nêu. */
private fun has(t: String, word: String) = Regex("(^|\\s)" + Regex.escape(word) + "(\\s|$)").containsMatchIn(t)
private fun fold(x: String): String = boDau(x).replace(Regex("\\s+"), " ").trim()

fun moAppLenTruoc() {
    try { SA.app.packageManager.getLaunchIntentForPackage(SA.app.packageName)?.let { SA.app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } } catch (e: Exception) {}
}

fun lenhRiengAndroid(cho: Int, t: String, f: String, sw: Boolean?): String? {
    fun fc(vararg w: String) = w.any { f.contains(it) }
    fun st(b: Boolean) = if (b) "bật" else "tắt"
    if (cho == 1) {
        if (fc("loi chao") && (has(t, "bật") || has(t, "tắt"))) {      // "mở lời chào" là mở trang, xem bên dưới
            val c = SA.app; val g = !has(t, "tắt")
            return when {
                fc("len xe") -> { Greet.setOpenOn(c, g); "Em đã ${st(g)} lời chào lên xe rồi" }
                fc("xuong xe") -> { Greet.setDownOn(c, g); "Em đã ${st(g)} lời chào xuống xe rồi" }
                else -> { Greet.setEnabled(c, g); "Em đã ${st(g)} lời chào rồi" }
            }
        }
    }
    if (cho == 2) {
        if (fc("man hinh cho")) {
            IDLE_CLOCKS.forEachIndexed { i, n -> if (fc("dong ho " + fold(n)) || fc("kieu " + fold(n))) { S.idleClock.intValue = i; S.saveSettings(); return "Em đã đổi đồng hồ màn hình chờ sang kiểu $n rồi" } }
            IDLE_BGS.forEachIndexed { i, n -> if (fc("nen " + fold(n))) { S.idleBg.intValue = i; S.saveSettings(); return "Em đã đổi hình nền màn hình chờ sang $n rồi" } }
            if (sw != null) {
                if (has(t, "tự") || fc("khi xe chay")) { S.idleOn.value = sw; S.saveSettings(); return "Em đã ${st(sw)} tự mở màn hình chờ khi xe chạy rồi" }
                if (sw) if (!S.appVisible) moAppLenTruoc()
                S.idleShow.value = sw; S.lastTouch = gio()
                return if (sw) "Em đã mở màn hình chờ rồi" else "Em đã đóng màn hình chờ rồi"
            }
        }
    }
    if (cho == 3 && sw != null) {
        if (fc("nut noi", "nut no ", "nut loi")) {
            if (sw && !(try { android.provider.Settings.canDrawOverlays(SA.app) } catch (e: Exception) { false })) return "Cần cấp quyền hiện trên ứng dụng khác trong Cài đặt trước ạ"
            SA.floatOn.value = sw; S.saveSettings(); SA.syncService(); FloatButton.sync(SA.app)
            return "Em đã ${st(sw)} nút nổi rồi"
        }
    }
    return null
}
