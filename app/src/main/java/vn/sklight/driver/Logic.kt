package vn.sklight.driver

/*
 * Logic thuần của 0.7.0 (không dùng lớp Android), có bài kiểm tra trong app/src/test: chọn giới hạn tốc độ, câu đọc cảnh báo,
 * chống đọc lặp, ghi chuyến đi. Sửa số ở đây thì sửa cả bài kiểm tra.
 */

/**
 * Giới hạn tốc độ đang dùng: SK Light gửi sang (còn tươi) hoặc người lái chọn tay. Chọn tay giữ tới khi SK Light báo một số MỚI khác 0,
 * hoặc tới khi tắt app (0.8.1: không nhớ sang lần chạy sau, kẻo hôm sau đi đường khác vẫn bị báo theo số cũ).
 */
class LimitPick {
    var manual = 0; private set
    private var lastLink = 0

    /** [link] = số SK Light đang báo (0 = chưa biết / SK Light không gửi). Trả về giới hạn dùng (0 = không có) và nguồn: 1 SK Light, 2 chọn tay, 3 SK Light lấy từ bản đồ mở ([sure] = false). */
    fun pick(link: Int, sure: Boolean = true): Pair<Int, Int> {
        if (link > 0 && link != lastLink) manual = 0   // gặp biển mới: bỏ số chọn tay
        if (link > 0) lastLink = link          // số chớp mất rồi hiện lại vẫn là biển cũ
        return if (manual > 0) manual to 2 else if (link > 0) link to (if (sure) 1 else 3) else 0 to 0
    }

    /** Chạm một số: chọn số đó; chạm lại đúng số đang chọn tay thì bỏ chọn tay (về số của SK Light). */
    fun tap(v: Int) { manual = if (manual == v) 0 else v }
}

/** Quá tốc độ: vượt giới hạn hơn 2 km/h (GPS lệch chừng 1–2 km/h). */
fun overSpeed(kmh: Float, limit: Int) = limit > 0 && kmh > limit + 2f

/**
 * Có báo quá tốc độ không. Số từ bản đồ mở (nguồn 3) có thể là của đường bên cạnh nên chỉ hiện biển, không đọc, không tô đỏ, không ghi vào chuyến đi;
 * SK Light cũng không nháy đèn với nguồn này. Lỗi 25/12/2026: đường 70 mà đọc "quá tốc độ, giới hạn 50".
 */
fun baoQuaTocDo(kmh: Float, limit: Int, src: Int) = src != 3 && overSpeed(kmh, limit)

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
        val a = kotlin.math.abs(goc)
        if (goc.isNaN() || a <= 3f) return 0f
        val v = maxOf(0f, kmh) / 3.6f
        val g = if (a < 9f) (a - 3f) * 1.5f else a          // 3 đến 9 độ tăng dần, khỏi giật một nấc khi vừa rời thẳng lái
        return (if (goc > 0f) g else -g) * CONG_MOI_DO / (1f + GIAM_THEO_TOC * v * v)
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

    /** Độ rõ 0..1 của vạch dẫn: rõ khi chạy chậm (dưới 20 km/h) hoặc đánh lái nhiều; chạy nhanh mà lái thẳng thì mờ hẳn cho đỡ rối. */
    fun doRo(goc: Float, kmh: Float): Float {
        if (goc.isNaN()) return 0f
        val cham = (40f - maxOf(0f, kmh)) / 20f; val danh = (kotlin.math.abs(goc) - 30f) / 60f
        return maxOf(cham, danh).coerceIn(0f, 1f)
    }
}

/**
 * Làm mượt thảm xanh (0.8.2). Hộp chỉ trả góc lái khoảng 10 lần mỗi giây, màn vẽ 30 đến 60 lần: góc vẽ bám theo góc nhận được như lò xo tắt dần, tính theo thời gian
 * thật, nên trôi đều chứ không chạy rồi khựng ở mỗi số. Thử trên góc lái MG5 thật: trễ như cách cũ (khoảng 0,2 giây), độ giật còn 1/5.
 * Mất tín hiệu thì thảm mờ dần tại chỗ; có lại thì hiện dần ở góc mới.
 */
class LaiMuot {
    var goc = Float.NaN; private set
    var cong = 0f; private set
    var ro = 0f; private set
    private var da = 0f; private var hien = 0f; private var roT = Float.NaN; private var toc = Float.NaN; private var luc = 0L

    fun toi(moi: Float, kmh: Float, ms: Long) {
        val dt = (ms - luc).coerceIn(0L, 1000L) / 1000f; luc = ms
        fun tien(tau: Float) = 1f - kotlin.math.exp(-dt / tau)
        toc = if (toc.isNaN()) kmh else toc + (kmh - toc) * tien(0.4f)
        if (moi.isNaN()) { hien *= 1f - tien(0.12f); if (hien < 0.02f) { hien = 0f; goc = Float.NaN; roT = Float.NaN } }
        else {
            if (goc.isNaN()) { goc = moi; da = 0f; hien = 0f }
            hien += (1f - hien) * tien(0.12f)
            val e = kotlin.math.exp(-CUNG * dt); val d = goc - moi; val k = (da + CUNG * d) * dt
            da = (da - CUNG * k) * e; goc = moi + (d + k) * e
        }
        cong = DuongLai.doCong(goc, toc)
        val r = DuongLai.doRo(goc, toc); roT = if (roT.isNaN()) r else roT + (r - roT) * tien(0.15f); ro = roT * hien
    }
    private companion object { const val CUNG = 18f }
}

/** Một vật mô hình thấy trong hình, đủ số để theo dõi: khung, nhóm, [dist] mét, [x] mét lệch tim làn mình (dương = phải), [moi] = vừa thấy ở lần nhìn này. */
class Vat(val l: Float, val t: Float, val r: Float, val b: Float, val kind: Int, val dist: Float, val x: Float, val moi: Boolean) {
    var ma = -1; var du = false; var nguoc = false
}

/**
 * Theo dõi từng xe qua nhiều khung hình để chọn đúng xe phía trước (0.8.2). Trước đây xét từng hình riêng: tâm xe lọt vệt làn là tính ngay, nên xe ngược chiều ở làn trái
 * bị báo "Phanh" khi đường cong hoặc camera lệch hướng (anh gặp trên xe 25/12/2026).
 * - Xe mới thấy phải theo được khoảng 0,35 giây mới tính; đang lao tới nhanh hơn tốc độ xe mình mà không ở giữa làn thì chờ thêm tới 0,8 giây cho rõ.
 * - Xe ngược chiều (lại gần nhanh hơn hẳn tốc độ xe mình) và đường đi kéo dài tới ngang mình nằm hẳn bên trái: bỏ qua. Kéo dài tới giữa làn mình thì vẫn báo.
 * Người và động vật không bao giờ bị bỏ qua.
 */
class TheoXe {
    private class Vet(val ma: Int, var v: Vat, val tu: Long) { var luc = tu; var nguoc = false; val t = ArrayList<Long>(); val d = ArrayList<Float>(); val x = ArrayList<Float>() }
    private val vet = ArrayList<Vet>()
    private var so = 0

    private fun giong(a: Vat, b: Vat): Float {
        if ((a.kind >= 3) != (b.kind >= 3)) return 0f
        val w = minOf(a.r, b.r) - maxOf(a.l, b.l); val h = minOf(a.b, b.b) - maxOf(a.t, b.t); if (w <= 0f || h <= 0f) return 0f
        val g = w * h; return g / ((a.r - a.l) * (a.b - a.t) + (b.r - b.l) * (b.b - b.t) - g)
    }
    /** Đường thẳng khớp nhất y = a + b·x: trả về (a, b). */
    private fun khop(x: List<Float>, y: List<Float>): Pair<Float, Float> {
        val mx = x.average().toFloat(); val my = y.average().toFloat(); var xy = 0f; var xx = 0f
        for (i in x.indices) { xy += (x[i] - mx) * (y[i] - my); xx += (x[i] - mx) * (x[i] - mx) }
        val b = if (xx < 1e-6f) 0f else xy / xx; return my - b * mx to b
    }

    /** Nhận các vật thấy lúc [ms], ghi vào từng vật: mã theo dõi, đã đủ chắc để báo chưa, có phải xe ngược chiều sắp lướt qua không. [kmh] tốc độ xe mình, âm = chưa biết. */
    fun nhin(ds: List<Vat>, kmh: Float, ms: Long) {
        vet.removeAll { ms - it.luc > 600 }
        val cap = ArrayList<Triple<Float, Vat, Vet>>(); for (v in ds) for (q in vet) { val g = giong(v, q.v); if (g > 0.15f) cap.add(Triple(g, v, q)) }
        cap.sortByDescending { it.first }
        val co = HashMap<Vat, Vet>(); val dung = HashSet<Vet>(); for ((_, v, q) in cap) if (v !in co && q !in dung) { co[v] = q; dung.add(q) }
        for (v in ds) {
            val q = co[v] ?: Vet(so++, v, ms).also { vet.add(it) }
            if (v.moi || q.t.isEmpty()) {          // vật giữ lại từ lần nhìn trước không phải số đo mới
                q.v = v; q.luc = ms; q.t.add(ms); q.d.add(v.dist); q.x.add(v.x)
                while (q.t.size > 3 && ms - q.t[0] > 1200) { q.t.removeAt(0); q.d.removeAt(0); q.x.removeAt(0) }
            }
            val tuoi = ms - q.tu; val giua = kotlin.math.abs(v.x) < 0.9f; val minh = maxOf(0f, kmh) / 3.6f
            var laoToi = false
            if (v.kind < 3 && q.t.size >= 3) {
                val toi = -khop(q.t.map { (it - ms) / 1000f }, q.d).second          // mét mỗi giây đang lại gần
                val qua = khop(q.d, q.x).first          // lúc ngang mình thì lệch tim làn bao nhiêu mét
                laoToi = toi > minh + 2.5f
                if (laoToi && qua < -1.3f && q.t.size >= 4) q.nguoc = true
                if (q.nguoc && ((qua > -0.6f && laoToi) || (v.dist < 12f && giua))) q.nguoc = false
            }
            v.ma = q.ma; v.nguoc = q.nguoc
            v.du = q.t.size >= 2 && tuoi >= (if (v.kind >= 3) 200 else if (laoToi && !giua) 800 else 350)
        }
    }

    /** Vật gần nhất nằm trong làn của mình. Người và động vật hay băng ngang nên nới rộng thêm một nửa. */
    fun chon(ds: List<Vat>): Vat? = ds.filter { it.du && !it.nguoc && kotlin.math.abs(it.x) < 1.75f * (if (it.kind >= 3) 1.5f else 1f) }.minByOrNull { it.dist }
}
