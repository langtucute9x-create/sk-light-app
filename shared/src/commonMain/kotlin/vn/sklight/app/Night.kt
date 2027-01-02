package vn.sklight.app

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** Tự dịu đèn ban đêm: tới giờ tối thì hạ độ sáng xuống mức ban đêm, sáng ra trả lại mức ban ngày. */
object Night {
    var active = false
        private set

    /** Máy chưa biết vị trí nhưng để giờ Việt Nam: tính theo điểm giữa nước (Đà Nẵng), lệch thực tế chừng 20 phút. */
    fun tamTinh() = (S.lat.isNaN() || S.lon.isNaN()) && lich().lechPhut == 420

    /** Giờ mặt trời mọc và lặn hôm nay (phút tính từ 0 giờ, giờ của máy), null nếu chưa có vị trí và máy không để giờ Việt Nam. */
    fun sunToday(): Pair<Int, Int>? {
        val tam = tamTinh()
        val lat = if (tam) 16.05 else S.lat; val lon = if (tam) 108.2 else S.lon
        if (lat.isNaN() || lon.isNaN()) return null
        val nay = lich()
        val g = 2 * PI / 365 * (nay.ngayTrongNam - 1)
        val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val d = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val la = rad(lat)
        val c = cos(rad(90.833)) / (cos(la) * cos(d)) - tan(la) * tan(d)
        if (c < -1 || c > 1) return null
        val ha = doGoc(acos(c))
        val tz = nay.lechPhut.toDouble()
        val rise = (720 - 4 * (lon + ha) - eq + tz).roundToInt()
        val set = (720 - 4 * (lon - ha) - eq + tz).roundToInt()
        return Pair(((rise % 1440) + 1440) % 1440, ((set % 1440) + 1440) % 1440)
    }

    /** Khoảng giờ dịu đèn đang áp dụng: (bắt đầu, kết thúc) tính bằng phút. */
    fun window(): Pair<Int, Int> {
        if (S.nightMode.intValue == 0) { val s = sunToday(); if (s != null) return Pair(s.second, s.first) }
        return Pair(S.nightFrom.intValue, S.nightTo.intValue)
    }

    fun hm(m: Int) = hai(m / 60) + ":" + hai(m % 60)

    /** Bây giờ có nằm trong khoảng giờ ban đêm không (dùng cho dịu đèn và giao diện tự động). */
    fun isNightNow(): Boolean {
        val c = lich()
        val now = c.gio * 60 + c.phut
        val (from, to) = window()
        return if (from <= to) now in from until to else now >= from || now < to
    }

    /** Gọi định kỳ và mỗi khi đổi cài đặt. */
    fun tick() {
        val night = S.nightOn.value && isNightNow()
        if (night) {
            if (active) return
            active = true
            if (S.dayBri == null) S.dayBri = intArrayOf(S.bri[0], S.bri[1], S.bri[2])
            for (i in 0..2) S.bri[i] = S.nightBri.intValue
        } else {
            if (!active && S.dayBri == null) return
            active = false
            S.dayBri?.let { d -> for (i in 0..2) S.bri[i] = d[i] }
            S.dayBri = null
        }
        S.saveSettings()
        if (S.connected.value && S.on.value) S.sendBright()
    }

    /** Đổi mức ban đêm bằng thanh trượt trong Cài đặt. */
    fun setLevel(v: Int) {
        S.nightBri.intValue = v
        if (active) { for (i in 0..2) S.bri[i] = v; if (S.connected.value && S.on.value) S.sendBright() }
        S.saveSettings()
    }
}
