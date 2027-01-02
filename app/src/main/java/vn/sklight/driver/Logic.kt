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
        if (level == 2 && prevLevel != 2 && prevLevel != 3) return when (kind) { 3 -> "Chú ý người phía trước"; 4 -> "Chú ý động vật phía trước"; else -> "Chú ý xe phía trước" }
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
class Vat(val l: Float, val t: Float, val r: Float, val b: Float, val kind: Int, val dist: Float, val x: Float, val moi: Boolean, val ten: String = "car", val diem: Float = 1f, val mep: Boolean = false, val be: Float = 1.8f, val canh: Boolean = false) {          // be: bề ngang thật suy ra (mét)
             // mep: khung chạm mép trái / phải hình, bề ngang không đủ
             // canh: khung bị đúng một mép bên của hình cắt (xe đi sát bên cạnh thường như vậy)
    /** Khung trùm qua tim đường mình đi. */
    val quaTim get() = kotlin.math.abs(x) < be / 2f - 0.1f
    /** Số mét đã lọc theo nhiều lần đo, và tên xe theo số đông các lần nhìn (0.8.3). */
    var loc = dist; var tenChac = ten
    var ma = -1; var du = false; var nguoc = false
    /** Ô tô đi sát bên cạnh (0.9.5): bị mép hình cắt mất một phần và chưa lần nào thấy ở trước mũi. Tâm phần còn thấy lệch vào trong nên trông như ở làn mình; không tính là xe phía trước. */
    var ben = false
    /** Nhóm vật chắc chắn hơn, xét qua nhiều lần nhìn: người ngồi trên xe máy thì là xe máy, một lần gọi nhầm không làm ô tô thành xe máy (0.8.4). */
    var loai = kind
    /** Đang lại gần mình bao nhiêu mét mỗi giây (âm = đang xa dần, NaN = chưa đo đủ chắc) và mức báo áp sát: 0 không, 2 chú ý, 3 phanh (0.8.5). */
    var toi = Float.NaN; var apSat = 0
}

/**
 * Báo sớm khi đang áp sát nhanh (0.8.5): cứ giữ tốc độ này thì mấy giây nữa chạm. [met] từ đầu xe mình, [chac] mét mỗi giây đang lại gần, đã trừ bớt sai số
 * nên số đo còn rung thì im lặng. [cu] mức đang báo: đã báo thì giữ thêm một chút để không chớp tắt.
 */
object ApSat {
    const val PHANH = 3f          // giây; đo mất chừng nửa giây nên thực tế báo lúc còn khoảng 2,5 giây
    const val CHU_Y = 4.2f
    fun muc(met: Float, chac: Float, cu: Int): Int {
        if (chac.isNaN() || chac < 2.5f) return 0          // chênh dưới 9 km/h: để luật khoảng cách lo
        val giay = met / chac
        return if (giay < PHANH + (if (cu == 3) 0.6f else 0f)) 3 else if (giay < CHU_Y + (if (cu >= 2) 0.6f else 0f)) 2 else 0
    }
}

/**
 * Cảnh báo "gần hơn mức quy định" kéo dài thì chỉ nhắc rõ lúc đầu (0.9.6): [GIAY] giây đầu hiện băng chữ và phủ màu, sau đó chỉ còn ô số mét đổi màu. Hết rồi vào lại thì nhắc lại,
 * nhưng hết chưa tới 3 giây thì coi như vẫn lần đó.
 */
class NhacGan {
    private var tu = -1L; private var cuoi = -99_999L
    fun hien(muc: Int, apSat: Boolean, ms: Long): Boolean {
        if (muc == 3) { tu = -1L; return true }
        if (muc != 2) return false
        if (tu < 0 || ms - cuoi > 3000) tu = ms
        cuoi = ms; return apSat || ms - tu < GIAY
    }
    private companion object { const val GIAY = 4000L }
}

/**
 * Camera chưa tự căn hướng ([roLan] false) thì chưa biết chắc xe trước ở làn mình hay làn bên (ảnh cao tốc 02/01/2027: xe làn trái bị hô PHANH), nên khoảng cách gần chỉ báo vàng.
 * Vẫn báo đỏ khi đang áp sát nhanh ([apSat] 3) và khi là người, động vật ([loai] từ 3). Người, động vật còn ở ngoài vạch làn mình ([x] mét lệch tim làn, đã rõ làn) thì báo vàng, vào làn mới đỏ.
 */
fun mucRoLan(muc: Int, roLan: Boolean, apSat: Int, loai: Int, x: Float = 0f): Int =
    if (muc != 3) muc else if (loai >= 3) (if (roLan && kotlin.math.abs(x) > 1.75f) 2 else 3) else if (!roLan && apSat < 3) 2 else 3

/** Ghép mức theo khoảng cách với mức áp sát, lấy mức nặng hơn. Không có xe, đang lùi (0) hoặc chưa đủ tốc độ cảnh báo (4) thì giữ nguyên. */
fun gopMuc(muc: Int, apSat: Int): Int = if (muc in 1..3) maxOf(muc, apSat) else muc

/** Chữ hiện chênh lệch tốc độ; dưới 3 km/h thì đo không chắc nên coi như đi đều. */
fun chuChenh(toi: Float): String? {
    if (toi.isNaN()) return null
    val k = Math.round(toi * 3.6f)
    return if (k >= 3) "gần lại $k km/h" else if (k <= -3) "xa dần ${-k} km/h" else "đi đều"
}

/** Tốc độ xe phía trước (km/h) = tốc độ xe mình bớt phần đang lại gần. null khi chưa biết, hoặc xe đó đang chạy ngược lại. */
fun kmhXeTruoc(kmh: Float, toi: Float): Int? {
    if (kmh < 0f || toi.isNaN()) return null
    val v = kmh - toi * 3.6f
    return if (v < -12f) null else Math.round(maxOf(0f, v))
}

/**
 * Tự tinh chỉnh chân trời khi xe chạy (0.8.3). Căn lúc đỗ sau một xe ở gần thì gần đúng nhưng chân trời dễ lệch vài phần trăm chiều cao hình, và ở xa lệch đó làm số mét sai gấp mấy lần
 * (video 25/12: xe cách gần 30 m báo 10 m). Mỗi ô tô con thấy trên đường cho một ước lượng chân trời ([Rules.horizonFromCar]), xe càng xa càng chính xác nên tính theo trọng số.
 */
class CanLai {
    private class Mau(val hz: Float, val nang: Float, val ms: Long)
    private val ds = ArrayList<Mau>()
    /** Chân trời đã học (0..1 theo chiều cao hình), -1 = chưa đủ mẫu. */
    @Volatile var hz = -1f; private set
    val soMau get() = ds.size
    fun xoa() { ds.clear(); hz = -1f }
    /** Lấy lại số học từ lần chạy trước. */
    fun nho(h: Float) { ds.clear(); hz = if (h in 0.15f..0.85f) h else -1f }

    /** [h] chân trời suy từ một ô tô con, [rong] bề ngang khung theo phần bề ngang hình, [goc] chân trời người dùng căn. */
    fun them(h: Float, rong: Float, goc: Float, ms: Long) {
        if (rong <= 0f || rong > 0.15f || kotlin.math.abs(h - goc) > 0.15f) return          // xe quá gần thì sai số lớn hơn cả độ lệch cần tìm
        ds.add(Mau(h, 1f / rong, ms)); while (ds.size > 80) ds.removeAt(0)
        if (ds.size < 12 || ms - ds[0].ms < 3000) return
        val s = ds.sortedBy { it.hz }; val tong = s.sumOf { it.nang.toDouble() }
        fun phan(p: Double): Float { var c = 0.0; for (m in s) { c += m.nang; if (c >= tong * p) return m.hz }; return s.last().hz }
        if (phan(0.75) - phan(0.25) > 0.04f) return          // các xe nói quá khác nhau: đường dốc, nhận nhầm
        val moi = phan(0.5); hz = if (hz < 0f) moi else hz + (moi - hz) * 0.1f
    }
}

/** Kết quả tự căn khi chạy (0.9.1): [cam] hướng camera, [thuoc] độ cao nhân tiêu cự theo bề ngang hình (-1 chưa đo được), [cao] độ cao camera, mét (-1 chưa biết). */
class TuCan(val cam: CamLan, val thuoc: Float, val cao: Float)

/** Các số dùng để đo, đơn vị điểm ảnh. [hy] [vpx] [laneK] [hf] để vẽ và tính lệch làn; [goc] [camH] [f] đo ở gần; [hoc] [caoXa] [fXa] đo ở xa (xem [metXa]). */
class SoCan(val hy: Float, val vpx: Float, val laneK: Float, val hf: Float, val goc: Float, val camH: Float, val f: Float, val hoc: Float, val caoXa: Float, val fXa: Float)

/**
 * Chọn số để đo. Chưa tự căn xong ([tu] null) thì như trước giờ: số người dùng căn, cộng chân trời học từ ô tô ([hocCu], điểm ảnh, -1 chưa có). Tự căn xong thì theo tự căn; riêng xe ở gần vẫn theo
 * số người dùng đã căn tay lúc đỗ, nếu có căn.
 */
fun soCan(horizon: Float, vx: Float, laneK: Float, camH: Float, vfov: Float, hocCu: Float, tu: TuCan?, w: Float, h: Float): SoCan {
    val f = Rules.focalPx(h, vfov); val hy = horizon * h
    if (tu == null) return SoCan(hy, w / 2f + vx * w, laneK, camH * f, hy, camH, f, hocCu, camH, f)
    val cao = if (tu.cao > 0f) tu.cao else camH; val k = if (tu.thuoc > 0f) tu.thuoc * w else camH * f; val y = tu.cam.cy * h
    val canTay = kotlin.math.abs(horizon - 0.5f) > 0.002f || kotlin.math.abs(vfov - 50f) > 0.05f
    return SoCan(y, tu.cam.cx * w, 1.75f / cao, k, if (canTay) hy else y, if (canTay) camH else cao, if (canTay) f else k / cao, y, cao, k / cao)
}

/**
 * Số mét từ camera tới một vật. Ở gần (dưới 8 m) theo đúng số người dùng đã căn lúc đỗ; ở xa (trên 16 m) thì ô tô con đo theo bề ngang thật 1,8 m, không phụ thuộc chân trời nên xe
 * chúi, ngóc hay căn lệch đều không ảnh hưởng, vật khác đo theo chân trời đã học. Ở giữa thì chuyển dần. Điểm ảnh: [day] đáy khung, [goc] chân trời đã căn, [hoc] chân trời đã học
 * (-1 chưa có), [rong] bề ngang khung ô tô con (-1 = không phải ô tô con nhìn từ sau).
 */
fun metXa(day: Float, goc: Float, hoc: Float, rong: Float, camH: Float, f: Float, caoXa: Float = camH, fXa: Float = f): Float {          // caoXa, fXa: độ cao, tiêu cự tự căn khi chạy (0.9.1), chỉ dùng cho phần xa
    val gan = Rules.distance(camH, f, day - goc)
    val xa = if (rong > 0f) 1.8f * fXa / rong else if (hoc >= 0f) Rules.distance(caoXa, fXa, day - hoc) else return gan
    if (xa < 0f) return xa
    if (gan < 0f) return xa
    val t = ((xa - 8f) / 8f).coerceIn(0f, 1f)
    return Math.exp((1 - t) * Math.log(gan.toDouble()) + t * Math.log(xa.toDouble())).toFloat()
}

/**
 * Chặn số mét theo bề ngang (0.9.6). Chân trời căn lệch 3% thì số đo theo đáy khung của xe ở 50 m tụt còn một nửa (xe buýt trên cao tốc 02/01/2027: thật chừng 45 m, báo 24 m rồi hô PHANH).
 * Ô tô nào cũng rộng ít nhất chừng này mét nên không thể gần hơn số suy từ bề ngang khung; nhìn thẳng đuôi ([giua]) thì cũng không thể rộng quá 2,6 m. Chỉ dùng từ 8 m trở ra, gần hơn thì theo số căn tay.
 */
fun metRong(met: Float, rong: Float, ten: String, giua: Boolean, f: Float): Float {
    if (rong <= 0f) return met
    val it = (when (ten) { "bus" -> 2.2f; "truck" -> 1.7f; else -> 1.6f }) * f / rong; val nhieu = (if (ten == "car") 2.1f else 2.6f) * f / rong
    return if (it > 8f && met < it) it else if (giua && met > nhieu && nhieu > 8f) nhieu else met
}

/**
 * Đang chậm mà ô tô ngay giữa làn có khung thấp dẹt (mô hình chỉ thấy nửa trên, gầm tối bị bỏ): đáy khung cho số xa hơn hẳn số theo bề ngang thì tin bề ngang.
 * Xe đi ngang cũng có khung dẹt nên chỉ áp dụng khi chậm, lúc chưa tới tốc độ cảnh báo.
 */
fun metCham(met: Float, rong: Float, asp: Float, x: Float, kmh: Float, f: Float): Float {
    val n = 1.8f * f / rong
    return if (kmh in 0f..15f && asp < 3.2f && kotlin.math.abs(x) < 1f && n < 0.7f * met) n else met
}

const val NHIN_GIUA = 0; const val NHIN_TOAN = 1; const val NHIN_XA = 2
/** Điểm tin của mô hình: từ DIEM_CHAC thì nhận ngay, từ DIEM_MO thì phải thấy lại ở lần nhìn khác mới nhận. */
const val DIEM_CHAC = 0.35f; const val DIEM_MO = 0.22f
/** Lần thứ [n] nhìn kiểu nào: cứ hai lần một lần nhìn ô giữa, xen giữa là toàn cảnh rồi nhìn xa. Không bật nhìn xa, hoặc xe trước đã sát ([sat]) thì dành cho toàn cảnh. */
fun kieuNhin(n: Int, xa: Boolean, sat: Boolean) = if (n % 2 == 0) NHIN_GIUA else if (!xa || sat || n % 4 == 1) NHIN_TOAN else NHIN_XA
/**
 * Khung "ô tô" không thể có thật: nóc nằm hẳn dưới chân trời (nắp ca pô, bóng phản chiếu trên kính), hoặc trùm gần hết bề ngang hình trong lúc xe mình đang chạy.
 * Camera gắn cao ([camH] mét, xe tải và xe khách) nhìn xuống nóc xe con thật, nên nóc được thấp hơn chân trời theo đúng tỉ lệ độ cao.
 */
fun khungMa(l: Float, t: Float, r: Float, b: Float, hy: Float, w: Float, h: Float, kmh: Float, camH: Float) =
    t > hy + 0.1f * h && t - hy > (0.25f + ((camH - 1.2f) / camH).coerceAtLeast(0f)) * (b - hy) || r - l > 0.85f * w && kmh > 5f

/** Hai khung là cùng một chiếc xe: mô hình hay cho cả "ô tô" lẫn "xe tải", hoặc khung cả xe lẫn khung nửa trên, cho một xe. Xe máy đứng cạnh thì hẹp hơn hẳn nên không gộp. */
fun cungXe(al: Float, at: Float, ar: Float, ab: Float, bl: Float, bt: Float, br: Float, bb: Float): Boolean {
    val w = minOf(ar, br) - maxOf(al, bl); val h = minOf(ab, bb) - maxOf(at, bt); if (w <= 0f || h <= 0f) return false
    return w * h > 0.75f * minOf((ar - al) * (ab - at), (br - bl) * (bb - bt)) && w > 0.65f * maxOf(ar - al, br - bl)
}

/** Khung chạm mép ô "nhìn xa" [w] x [h]: xe bị ô cắt nên mép dưới không phải bánh xe. Mô hình đặt mép lệch vài phần trăm nên chừa 6% phía dưới (trước chừa 3 điểm ảnh: xe đỗ sát bị đo thành 6 m). */
fun biCat(l: Float, r: Float, b: Float, w: Float, h: Float) = b > h * 0.94f || l < w * 0.02f || r > w * 0.98f

/**
 * Mô hình hay gọi ô tô con, xe bán tải nhìn từ sau là "xe tải" / "xe buýt" (video 26/12/2026). Xe tải, xe buýt thật nhìn từ sau thì cao hơn hẳn bề ngang, và cao trên 2,1 m.
 * [w] x [h] khung (điểm ảnh), [met] số mét theo mặt đường (-1 chưa biết), [giua] xe nằm ngay trước mũi (nhìn thẳng đuôi xe), [cat] khung bị mép hình cắt nên không đo được.
 */
fun suaTen(ten: String, w: Float, h: Float, met: Float, giua: Boolean, cat: Boolean, f: Float): String {
    if ((ten != "truck" && ten != "bus") || cat || w <= 0f) return ten
    if (giua) return if (h / w < 1.15f) "car" else ten
    return if (met > 0f && h * met / f < 2.1f) "car" else ten
}

/**
 * Theo dõi từng xe qua nhiều khung hình để chọn đúng xe phía trước (0.8.2). Trước đây xét từng hình riêng: tâm xe lọt vệt làn là tính ngay, nên xe ngược chiều ở làn trái
 * bị báo "Phanh" khi đường cong hoặc camera lệch hướng (anh gặp trên xe 25/12/2026).
 * - Xe mới thấy phải theo được khoảng 0,35 giây mới tính; đang lao tới nhanh hơn tốc độ xe mình mà không ở giữa làn thì chờ thêm tới 0,8 giây cho rõ.
 * - Xe ngược chiều (lại gần nhanh hơn hẳn tốc độ xe mình) và đường đi kéo dài tới ngang mình nằm hẳn bên trái: bỏ qua. Kéo dài tới giữa làn mình thì vẫn báo.
 * Người và động vật không bao giờ bị bỏ qua.
 */
class TheoXe {
    private class Vet(val ma: Int, var v: Vat, val tu: Long) { var luc = tu; var nguoc = false; val t = ArrayList<Long>(); val d = ArrayList<Float>(); val x = ArrayList<Float>()
        val t2 = ArrayList<Long>(); val d2 = ArrayList<Float>(); val w2 = ArrayList<Float>(); val k2 = ArrayList<Float>(); var loc = -1f; val phieu = HashMap<String, Float>(); var ten = v.ten
        val nhom = FloatArray(5); var loai = v.kind; var chayNhanh = 0
        val tn = ArrayList<Long>(); val nw = ArrayList<Float>(); var toi = Float.NaN; var sai = 0f; var met = 0f; var chac = 0f; var apSat = 0; var lien = 0; var truocMui = false }
    private var truoc = -1L; private var nhip = 100f; private var dan: Vat? = null; private var dungYen = false
    /** Quên một xe sau chừng này mili giây không thấy: máy nhận diện chậm thì chờ lâu hơn, không thì xe cứ mất rồi hiện lại. */
    private val quen get() = (nhip * 5f).coerceIn(600f, 2000f)

    /**
     * Lọc số mét. Đáy khung hay nhảy (gầm xe tối, bóng đổ) còn bề ngang khung ổn định, mà số mét nhân bề ngang của một xe luôn không đổi: lấy số giữa của tích đó qua nhiều lần đo
     * làm thang rồi chia cho bề ngang lúc này. Người, xe hai bánh và khung bị cắt mép thì lấy số giữa của số mét. Xe mình đứng yên thì xét lâu hơn để số không nhảy.
     */
    private fun locMet(q: Vet, v: Vat, kmh: Float, ms: Long) {
        q.t2.add(ms); q.d2.add(v.dist); while (ms - q.t2[0] > 1500 && q.t2.size > 3) { q.t2.removeAt(0); q.d2.removeAt(0) }
        val yen = kmh in 0f..3f
        fun giuaCua(d: List<Float>) = d.sorted().let { it[(it.size - 1) / 2] }
        val giua = if (v.kind == 0 && !v.mep) {
            q.w2.add(v.r - v.l); q.k2.add(v.dist * (v.r - v.l)); if (q.w2.size > 5) q.w2.removeAt(0); while (q.k2.size > (if (yen) 40 else 12)) q.k2.removeAt(0)
            giuaCua(q.k2) / giuaCua(if (yen) q.w2 else q.w2.takeLast(3))
        } else giuaCua(if (yen) q.d2 else q.d2.takeLast(3))
        q.loc = if (q.loc < 0f) giua else q.loc + (giua - q.loc) * (if (yen) 0.3f else 0.6f)
        for (k in q.phieu.keys.toList()) q.phieu[k] = q.phieu[k]!! * 0.985f
        if (v.kind == 0 && q.phieu.isEmpty()) q.phieu["car"] = 1.5f          // ngoài đường ô tô con nhiều hơn hẳn: thấy "xe tải" vài lần mới tin
        q.phieu[v.ten] = (q.phieu[v.ten] ?: 0f) + v.diem
        val nhat = q.phieu.maxByOrNull { it.value }!!; if (nhat.value > (if (q.phieu.values.sum() < 4f) 1f else 1.6f) * (q.phieu[q.ten] ?: 0f)) q.ten = nhat.key
    }
    /**
     * Đang lại gần bao nhiêu mét mỗi giây, đo qua khoảng 1,6 giây. Ô tô: theo khung to lên hay nhỏ đi (nghịch đảo bề ngang tỉ lệ với số mét), chắc hơn nhiều so với đáy khung.
     * Vật khác thì theo số mét. Kèm sai số; sai số lớn quá thì coi như chưa biết.
     */
    private fun doToi(q: Vet, v: Vat, ms: Long) {
        val oto = q.loai == 0 && v.kind == 0
        if (oto && v.mep) { q.tn.clear(); q.nw.clear(); q.toi = Float.NaN; return }          // khung bị cắt mép: bề ngang không dùng được
        q.tn.add(ms); q.nw.add(if (oto) -1f / (v.r - v.l) else v.dist)          // số âm đánh dấu cách đo
        if (q.nw.size > 1 && (q.nw[q.nw.size - 2] < 0f) != (q.nw.last() < 0f)) { val t = q.tn.last(); val y = q.nw.last(); q.tn.clear(); q.nw.clear(); q.tn.add(t); q.nw.add(y) }
        while (ms - q.tn[0] > 1700) { q.tn.removeAt(0); q.nw.removeAt(0) }
        val n = q.tn.size
        if (n < 5 || ms - q.tn[0] < 800) { q.toi = Float.NaN; return }
        val k = if (oto) { if (q.k2.isEmpty()) { q.toi = Float.NaN; return }; q.k2.sorted()[(q.k2.size - 1) / 2] } else 1f          // số mét nhân bề ngang, không đổi với một xe
        val y = q.nw.map { kotlin.math.abs(it) * k }
        val (d, toi, sai) = docDuong(q.tn, y, ms, 0)
        q.met = d; q.sai = sai; q.toi = if (sai > maxOf(3f, 0.35f * kotlin.math.abs(toi))) Float.NaN else toi; q.chac = toi - sai
        // xe trước vừa phanh: một giây gần nhất cho thấy đang áp sát nhanh hơn thì tin đoạn đó, đòi chắc hơn
        val tu = q.tn.indexOfFirst { ms - it <= 1050 }
        if (n - tu >= 5) { val (_, t2, s2) = docDuong(q.tn, y, ms, tu); q.chac = maxOf(q.chac, t2 - 1.5f * s2) }
    }
    /** Khớp đường thẳng các số đo từ thứ [tu] trở đi: (số mét lúc này, mét mỗi giây đang lại gần, sai số của tốc độ đó). */
    private fun docDuong(t: List<Long>, y0: List<Float>, ms: Long, tu: Int): Triple<Float, Float, Float> {
        val x = t.drop(tu).map { (it - ms) / 1000f }; val y = y0.drop(tu); val (a, b) = khop(x, y)
        val mx = x.average().toFloat(); var xx = 0f; var du = 0f
        for (i in x.indices) { xx += (x[i] - mx) * (x[i] - mx); val e = y[i] - a - b * x[i]; du += e * e }
        val rung = maxOf(kotlin.math.sqrt(du / (x.size - 2)), 0.02f * a)          // ít số đo thì có khi tình cờ thẳng hàng: coi như rung ít nhất 2%
        return Triple(a, -b, rung / kotlin.math.sqrt(xx))
    }
    /**
     * Nhóm của vật theo số đông các lần nhìn. Người đi bộ và người đi xe máy: thấy chiếc xe dù chỉ vài lần, hoặc "người" di chuyển nhanh hơn người chạy bộ, thì là xe máy.
     * [toi] mét mỗi giây đang lại gần (NaN chưa đủ số đo), [minh] tốc độ xe mình (m/s, âm = chưa biết).
     */
    private fun xepNhom(q: Vet, v: Vat, toi: Float, minh: Float) {
        for (i in q.nhom.indices) q.nhom[i] *= 0.985f
        q.nhom[v.kind] += v.diem
        if (v.kind == 3 && !toi.isNaN() && minh >= 0f) q.chayNhanh = (q.chayNhanh + (if (minh - toi > 4.5f || minh - toi < -4.5f) 1 else -1)).coerceIn(0, 8)
        val hai = q.nhom[1] + q.nhom[2]; val nguoi = q.nhom[3]
        val haiBanh = hai > 0.12f * nguoi && hai > 0f || q.chayNhanh >= 4
        val diem = floatArrayOf(q.nhom[0], if (haiBanh) hai + nguoi else hai, 0f, if (haiBanh) 0f else nguoi, q.nhom[4])
        val nhat = diem.indices.maxByOrNull { diem[it] }!!
        val cu = if (q.loai == 2) 1 else q.loai
        val doi = nhat != cu && (diem[nhat] > 1.6f * diem[cu] || (cu == 3 && haiBanh))
        val nay = if (doi) nhat else cu
        q.loai = if (nay == 1 && q.nhom[2] > q.nhom[1]) 2 else nay
    }
    private fun tenTheoNhom(q: Vet): String {
        if (q.loai == 1) return "motorcycle"
        if (Kind.of(q.ten) == q.loai) return q.ten
        return q.phieu.filterKeys { Kind.of(it) == q.loai }.maxByOrNull { it.value }?.key ?: when (q.loai) { 0 -> "car"; 2 -> "bicycle"; 3 -> "person"; else -> q.ten }
    }
    private val vet = ArrayList<Vet>()
    private var so = 0

    /** [a] trùm gần hết xe [b] vừa cỡ, tâm ngang gần nhau. */
    private fun trum(a: Vat, b: Vat): Boolean { val g = maxOf(0f, minOf(a.r, b.r) - maxOf(a.l, b.l)) * maxOf(0f, minOf(a.b, b.b) - maxOf(a.t, b.t)); val w = a.r - a.l
        return b.kind == 0 && b.be <= 2.8f && g > 0.8f * (b.r - b.l) * (b.b - b.t) && b.r - b.l > 0.2f * w && kotlin.math.abs(a.l + a.r - b.l - b.r) / 2 < 0.2f * w }
    private fun giong(a: Vat, b: Vat): Float {
        fun nh(k: Int) = if (k == 0) 0 else if (k == 4) 2 else 1          // người, xe máy, xe đạp có thể là một; ô tô và xe máy trùng khung thì là một xe bị gọi nhầm
        val khac = nh(a.kind) != nh(b.kind); if (khac && (a.kind >= 3 || b.kind >= 3)) return 0f
        val w = minOf(a.r, b.r) - maxOf(a.l, b.l); val h = minOf(a.b, b.b) - maxOf(a.t, b.t); if (w <= 0f || h <= 0f) return 0f
        val g = w * h; val tl = g / ((a.r - a.l) * (a.b - a.t) + (b.r - b.l) * (b.b - b.t) - g)
        return if (khac && tl < 0.6f) 0f else tl
    }
    /** Đường thẳng khớp nhất y = a + b·x: trả về (a, b). */
    private fun khop(x: List<Float>, y: List<Float>): Pair<Float, Float> {
        val mx = x.average().toFloat(); val my = y.average().toFloat(); var xy = 0f; var xx = 0f
        for (i in x.indices) { xy += (x[i] - mx) * (y[i] - my); xx += (x[i] - mx) * (x[i] - mx) }
        val b = if (xx < 1e-6f) 0f else xy / xx; return my - b * mx to b
    }

    /** Nhận các vật thấy lúc [ms], ghi vào từng vật: mã theo dõi, đã đủ chắc để báo chưa, có phải xe ngược chiều sắp lướt qua không. [kmh] tốc độ xe mình, âm = chưa biết. */
    fun nhin(ds0: List<Vat>, kmh: Float, ms: Long) {
        dungYen = kmh in 0f..3f          // đứng yên thì xe sát trước mũi không tự biến mất: chờ lâu hơn
        vet.removeAll { ms - it.luc > (if (dungYen && it.ma == dan?.ma && it.loc in 0f..12f) 3000f else quen) }
        if (truoc >= 0) nhip += ((ms - truoc).coerceIn(10, 600) - nhip) * 0.2f; truoc = ms
        // khung ô tô rộng quá 2,8 m mà trùm lên một xe đang thấy (hoặc lúc mình đứng yên): khung ma, bỏ (xe tải thật rộng tối đa 2,5 m)
        val ma = ds0.filter { v -> v.kind == 0 && v.be > 2.8f && (kmh in 0f..3f || ds0.any { it !== v && trum(v, it) } || vet.any { trum(v, it.v) }) }; val ds = ds0 - ma.toSet()
        val cap = ArrayList<Triple<Float, Vat, Vet>>(); for (v in ds) for (q in vet) { val g = giong(v, q.v); if (g > 0.15f) cap.add(Triple(g, v, q)) }
        cap.sortByDescending { it.first }
        val co = HashMap<Vat, Vet>(); val dung = HashSet<Vet>(); for ((_, v, q) in cap) if (v !in co && q !in dung) { co[v] = q; dung.add(q) }
        for (v in ds) {
            val q = co[v] ?: Vet(so++, v, ms).also { vet.add(it) }
            if (v.moi || q.t.isEmpty()) {          // vật giữ lại từ lần nhìn trước không phải số đo mới
                locMet(q, v, kmh, ms)
                if (!v.canh && kotlin.math.abs(v.x) < 1.3f || v.quaTim) q.truocMui = true else if (!v.canh && kotlin.math.abs(v.x) > 2f) q.truocMui = false
                q.v = v; q.luc = ms; q.t.add(ms); q.d.add(v.dist); q.x.add(v.x)
                while (q.t.size > 3 && ms - q.t[0] > 1200) { q.t.removeAt(0); q.d.removeAt(0); q.x.removeAt(0) }
            }
            val tuoi = ms - q.tu; val giua = kotlin.math.abs(v.x) < 0.9f; val minh = maxOf(0f, kmh) / 3.6f
            var laoToi = false
            val coToi = q.t.size >= 4 && q.t.last() - q.t[0] >= 600
            if (v.moi) xepNhom(q, v, if (coToi) -khop(q.t.map { (it - ms) / 1000f }, q.d).second else Float.NaN, if (kmh < 0f) -1f else minh)
            v.loai = q.loai
            if (v.moi) doToi(q, v, ms)
            var trungMui = kotlin.math.abs(v.x) < 1.1f
            if (v.loai < 3 && q.t.size >= 3) {
                val toi = -khop(q.t.map { (it - ms) / 1000f }, q.d).second          // mét mỗi giây đang lại gần
                val qua = khop(q.d, q.x).first          // lúc ngang mình thì lệch tim làn bao nhiêu mét
                laoToi = toi > minh + 2.5f
                if (kotlin.math.abs(qua) > 1.3f) trungMui = false          // sẽ lướt qua bên cạnh
                if (laoToi && qua < -1.3f && q.t.size >= 4) q.nguoc = true
                if (q.nguoc && ((qua > -0.6f && laoToi) || (v.dist < 12f && giua))) q.nguoc = false
            }
            v.ben = v.canh && v.loai == 0 && !q.truocMui
            v.loc = q.loc; v.tenChac = tenTheoNhom(q); v.ma = q.ma; v.nguoc = q.nguoc
            v.du = q.t.size >= 2 && tuoi >= (if (v.loai >= 3) 200 else if (laoToi && !giua) 800 else 350)
            // xe ngược chiều (lại gần nhanh hơn tốc độ xe mình) để luật cũ lo; hai lần nhìn liền nhau cùng thấy mới báo
            if (v.moi) {
                val m = if (v.du && !v.nguoc && trungMui && kmh > 0f && !q.toi.isNaN() && q.toi < minh + 2.5f + q.sai) ApSat.muc(maxOf(0.1f, q.met - 1.5f), q.chac, q.apSat) else 0          // 1,5 m từ camera tới đầu xe
                q.lien = if (m > q.apSat) q.lien + 1 else 0
                if (m <= q.apSat || q.lien >= 2) { q.apSat = m; q.lien = 0 }
            }
            v.toi = q.toi; v.apSat = q.apSat
        }
    }

    /**
     * Vật gần nhất nằm trong làn của mình. Người và động vật hay băng ngang nên nới rộng thêm một nửa. Đang theo một xe thì giữ xe đó, chỉ đổi khi có vật khác gần hơn rõ
     * (1 m và 15%); lỡ một hai lần không thấy thì vẫn giữ.
     */
    fun chon(ds: List<Vat>): Vat? {
        val co = ds.filter { it.du && !it.nguoc && !it.ben && kotlin.math.abs(it.x) < 1.75f * (if (it.loai >= 3) 1.5f else 1f) }
        val gan = co.minByOrNull { it.loc }; val cu = dan
        val giu = if (cu == null) null else co.firstOrNull { it.ma == cu.ma } ?: cu.takeIf { ds.none { v -> v.ma == cu.ma } && vet.any { it.ma == cu.ma } }
        dan = if (giu == null) gan else {
            // đứng yên: chỉ đổi khi vật kia nằm hẳn giữa làn và gần hơn nhiều (không nhảy sang xe đỗ làn bên)
            val moi = if (dungYen) co.filter { kotlin.math.abs(it.x) < 1f || it.loai >= 3 }.minByOrNull { it.loc } else gan
            if (moi != null && moi.ma != giu.ma && moi.loc < giu.loc - maxOf(1f, giu.loc * (if (dungYen) 0.35f else 0.15f))) moi else giu
        }
        return dan
    }
}
