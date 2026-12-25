package vn.sklight.driver

/*
 * Logic thuần của 0.7.0 (không dùng lớp Android), có bài kiểm tra trong app/src/test: chọn giới hạn tốc độ, câu đọc cảnh báo,
 * chống đọc lặp, ghi chuyến đi. Sửa số ở đây thì sửa cả bài kiểm tra.
 */

/** Giới hạn tốc độ đang dùng: SK Light gửi sang (còn tươi) hoặc người lái chọn tay. Chọn tay giữ tới khi SK Light báo một số MỚI khác 0. */
class LimitPick {
    var manual = 0; private set
    private var lastLink = 0

    /** [link] = số SK Light đang báo (0 = chưa biết / SK Light không gửi). Trả về giới hạn dùng (0 = không có) và nguồn: 1 SK Light, 2 chọn tay. */
    fun pick(link: Int): Pair<Int, Int> {
        if (link > 0 && link != lastLink) manual = 0   // gặp biển mới: bỏ số chọn tay
        lastLink = link
        return if (manual > 0) manual to 2 else if (link > 0) link to 1 else 0 to 0
    }

    /** Chạm một số: chọn số đó; chạm lại đúng số đang chọn tay thì bỏ chọn tay (về số của SK Light). */
    fun tap(v: Int) { manual = if (manual == v) 0 else v }

    /** Nạp lại số chọn tay đã lưu. */
    fun restore(v: Int) { manual = v.coerceAtLeast(0) }
}

/** Quá tốc độ: vượt giới hạn hơn 2 km/h (GPS lệch chừng 1–2 km/h). */
fun overSpeed(kmh: Float, limit: Int) = limit > 0 && kmh > limit + 2f

/** Cổng chống lặp: cùng một câu chỉ cho qua khi đã cách lần trước ít nhất [gapMs]. */
class Gate(private val gapMs: Long) {
    private val last = HashMap<String, Long>()
    fun allow(key: String, now: Long): Boolean {
        val t = last[key]
        if (t != null && now - t < gapMs) return false
        last[key] = now; return true
    }
}

/**
 * Câu cần đọc cho khung hình này, null = im lặng. Chỉ đọc khi trạng thái XẤU ĐI: vào mức gần, vào mức quá gần, bắt đầu quá tốc độ.
 * [kind] = nhóm vật dẫn đầu (Kind): người / động vật / xe đạp có câu riêng khi quá gần.
 */
object Speak {
    fun phrase(prevLevel: Int, level: Int, kind: Int, wasOver: Boolean, over: Boolean, limit: Int): String? {
        if (level == 3 && prevLevel != 3) return when (kind) { 3 -> "Có người phía trước"; 4 -> "Có động vật phía trước"; 2 -> "Phanh, xe đạp phía trước"; else -> "Phanh" }
        if (level == 2 && prevLevel != 2 && prevLevel != 3) return "Chú ý xe phía trước"
        if (over && !wasOver) return "Quá tốc độ, giới hạn $limit"
        return null
    }
}

/** Một cảnh báo trong chuyến: [type] 2 gần, 3 quá gần, 5 quá tốc độ; [dist] mét (-1 không có), [kmh] tốc độ lúc đó, [limit] giới hạn lúc đó. */
class TripEvent(val at: Long, val type: Int, val dist: Float, val kmh: Float, val limit: Int)

/**
 * Ghi một chuyến đi từ các khung hình. Chuyến bắt đầu khi tốc độ GPS vượt 10 km/h; kết thúc khi đứng yên (dưới 10 km/h hoặc mất GPS) quá 5 phút.
 * Chỉ tính thời gian lúc đang chạy (trên 10 km/h); bước giữa hai khung hình quá 2 giây (mất hình) không tính.
 */
class TripLog {
    var start = 0L; private set
    var end = 0L; private set
    var driveMs = 0L; private set
    var distM = 0.0; private set
    val msLevel = LongArray(4)          // thời gian (ms) theo mức 1 an toàn, 2 gần, 3 quá gần (chỉ khi có xe phía trước)
    var nNear = 0; private set
    var nClose = 0; private set
    var nOver = 0; private set
    val events = ArrayList<TripEvent>()
    val active get() = start != 0L && end == 0L

    private var lastAt = 0L
    private var lastMove = 0L
    private var prevLevel = 0
    private var wasOver = false

    /** Đưa một khung hình vào. Trả về true khi chuyến VỪA kết thúc ở lần gọi này. [stepM] = quãng đường GPS kể từ lần gọi trước. */
    fun feed(now: Long, kmh: Float, level: Int, dist: Float, limit: Int, stepM: Double): Boolean {
        val moving = kmh > 10f
        if (start == 0L) { if (!moving) return false; start = now; lastMove = now; lastAt = now }
        if (end != 0L) return false
        val dt = now - lastAt
        lastAt = now
        if (moving) {
            lastMove = now
            if (dt in 1..2000) { driveMs += dt; if (level in 1..3) msLevel[level] += dt }
            if (stepM in 0.0..200.0) distM += stepM
            val over = overSpeed(kmh, limit)
            if (level == 3 && prevLevel != 3) { nClose++; add(TripEvent(now, 3, dist, kmh, limit)) }
            else if (level == 2 && prevLevel != 2 && prevLevel != 3) { nNear++; add(TripEvent(now, 2, dist, kmh, limit)) }
            if (over && !wasOver) { nOver++; add(TripEvent(now, 5, dist, kmh, limit)) }
            wasOver = over; prevLevel = level
        } else {
            prevLevel = 0; wasOver = false
            if (now - lastMove > 5 * 60_000L) { end = lastMove; return true }
        }
        return false
    }

    /** Đóng chuyến ngay (tắt app / dừng dịch vụ). Trả về true nếu có chuyến đáng lưu (chạy ít nhất 1 phút). */
    fun close(now: Long): Boolean {
        if (!active) return false
        end = if (lastMove != 0L) lastMove else now
        return driveMs >= 60_000L
    }

    private fun add(e: TripEvent) { events.add(e); if (events.size > 200) events.removeAt(0) }
}

/**
 * Đường xe sẽ đi theo góc vô lăng (0.8.0), tính cho mặt đường phẳng. Gốc là giữa cầu sau, vì cầu sau luôn lăn theo cung tròn quanh tâm quay.
 * Hai hệ số đo từ log MG5 thật (24/12): lệch tốc độ hai bánh cùng cầu 0,00065 mỗi độ vô lăng, vết bánh 1,56 m; chạy nhanh thì xe quay ít hơn một chút.
 * Xe khác phải đo lại hai hệ số này.
 */
object DuongLai {
    private const val CONG_MOI_DO = 0.000417f          // 1/m cho mỗi độ vô lăng
    private const val GIAM_THEO_TOC = 0.0005f          // theo (m/s) bình phương
    const val CAM_TOI_CAU_SAU = 1.6f                   // camera sau kính lái nằm trước cầu sau khoảng 1,6 m
    const val NUA_XE = 0.95f                           // nửa bề ngang xe, cộng chút dư

    /** Độ cong (1/m), dương = sang trái. [goc] độ vô lăng, dương = đánh trái; NaN = không có tín hiệu. */
    fun doCong(goc: Float, kmh: Float): Float {
        if (goc.isNaN() || kotlin.math.abs(goc) < 3f) return 0f
        val v = maxOf(0f, kmh) / 3.6f
        return goc * CONG_MOI_DO / (1f + GIAM_THEO_TOC * v * v)
    }

    /** Mép đường cách tim xe [mep] mét (dương = phải), ở chỗ cách camera [truoc] mét về phía trước: nằm lệch ngang bao nhiêu mét. null = đường đã quay ngang, không tới chỗ đó. */
    fun ngang(cong: Float, mep: Float, truoc: Float): Float? {
        if (kotlin.math.abs(cong) < 1e-5f) return mep
        val y = truoc + CAM_TOI_CAU_SAU
        val r = 1f / cong; val rm = r + mep          // tâm quay nằm bên trái r mét; mép phải xa tâm hơn khi đánh trái
        val trong = rm * rm - y * y
        if (rm * r <= 0f || trong <= (0.17f * rm) * (0.17f * rm)) return null          // quay quá 80 độ
        return (if (r > 0f) kotlin.math.sqrt(trong) else -kotlin.math.sqrt(trong)) - r
    }

    /** Điểm sau khi đi [s] mét từ cầu sau dọc theo cung, trên mép [mep]: ra[0] lệch ngang (dương = phải), ra[1] cách camera về phía trước, đều là mét. */
    fun theo(cong: Float, mep: Float, s: Float, ra: FloatArray) {
        if (kotlin.math.abs(cong) < 1e-5f) { ra[0] = mep; ra[1] = s - CAM_TOI_CAU_SAU; return }
        val r = 1f / cong; val rm = r + mep; val g = s * kotlin.math.abs(cong)
        ra[0] = rm * kotlin.math.cos(g) - r; ra[1] = kotlin.math.abs(rm) * kotlin.math.sin(g) - CAM_TOI_CAU_SAU
    }

    /** Đang đánh lái khi chạy chậm: cất ba thẻ dưới đáy để thấy đoạn đường ngay trước đầu xe. [dangGon] = đang cất sẵn. */
    fun thuGon(goc: Float, kmh: Float, dangGon: Boolean): Boolean {
        if (goc.isNaN()) return false
        val g = kotlin.math.abs(goc)
        return if (dangGon) g > 25f && kmh < 35f else g > 45f && kmh < 25f
    }

    /** Độ rõ 0..1 của vạch dẫn: rõ khi chạy chậm (dưới 20 km/h) hoặc đánh lái nhiều; chạy nhanh mà lái thẳng thì mờ hẳn cho đỡ rối. */
    fun doRo(goc: Float, kmh: Float): Float {
        if (goc.isNaN()) return 0f
        val cham = (40f - maxOf(0f, kmh)) / 20f; val danh = (kotlin.math.abs(goc) - 30f) / 60f
        return maxOf(cham, danh).coerceIn(0f, 1f)
    }
}
