package vn.sklight.car.core

import android.content.res.Configuration
import java.time.Instant
import java.time.ZoneId

/**
 * Các đích của launcher SK trên màn xe, theo thứ tự hiện trong dock trái.
 * [coNoiDung] = đã có nội dung thật chưa; đích chưa có thì hiện màn "Đang phát triển".
 * Thuần Kotlin để test trên JVM (như [mapTouch]).
 */
enum class Destination(val nhan: String, val coNoiDung: Boolean) {
    HOME("Trang chủ", true),
    BAN_DO("Bản đồ", false),
    NHAC("Nhạc", false),
    SK_LIGHT("SK Light", false),
    SK_DRIVER("SK Driver", false),
    GIONG_NOI("Giọng nói", false),
}

private val THU = arrayOf(
    "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ nhật"
)

/** Giờ 24h "HH:mm" theo [zone]. */
fun dinhDangGio(epochMs: Long, zone: ZoneId): String {
    val t = Instant.ofEpochMilli(epochMs).atZone(zone)
    return "%02d:%02d".format(t.hour, t.minute)
}

/** Ngày dạng "Thứ Sáu 19/12" theo [zone] (thứ tiếng Việt, ngày/tháng không đệm 0). */
fun dinhDangNgay(epochMs: Long, zone: ZoneId): String {
    val t = Instant.ofEpochMilli(epochMs).atZone(zone)
    val thu = THU[t.dayOfWeek.value - 1] // DayOfWeek: MONDAY=1..SUNDAY=7
    return "$thu ${t.dayOfMonth}/${t.monthValue}"
}

/** Ban đêm khi uiMode báo NIGHT_YES; NO và UNDEFINED đều là ban ngày. */
fun laBanDem(uiMode: Int): Boolean =
    (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
