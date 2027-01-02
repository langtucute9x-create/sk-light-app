package vn.sklight.driver

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * 0.9.0: phần tính của "vạch làn xanh", tách khỏi Android để có bài kiểm tra (NhanLanTest). Mô hình: openpilot của comma.ai (giấy phép MIT, xem assets/giay-phep-lan.txt).
 * Trục: x mét về phía trước camera, y mét ngang (dương = phải), z mét xuống dưới camera.
 */
class KetLan(
    val trai: FloatArray, val phai: FloatArray,          // 33 điểm (y, z) tại [LanMau.X]
    val pTrai: Float, val pPhai: Float,                  // độ chắc 0..1
    val v: Float, val vy: Float, val vz: Float, val yaw: Float,          // xe mình đi, theo mô hình: m/s; quay rad/s, dương = sang phải
    val luc: Long,                                       // lúc khung hình về tới app
) {
    /** Hai vạch nhìn từ chỗ xe đang đứng sau [t] giây, theo tốc độ và góc quay mô hình thấy lúc chụp (0.9.6, máy yếu nhìn làn gần 1 giây một lần). */
    fun dich(t: Float): KetLan {
        fun d(l: FloatArray) = FloatArray(66) { j -> val x = LanMau.X[j / 2]; if (j % 2 == 0) LanMau.tai(l, x + v * t, 0) - vy * t - yaw * t * x else LanMau.tai(l, x + v * t, 1) }
        return KetLan(d(trai), d(phai), pTrai, pPhai, v, vy, vz, yaw, luc)
    }
}

object LanMau {
    val X = FloatArray(33) { 192f * (it / 32f) * (it / 32f) }
    const val MP = 128 * 256; const val ANH = 6 * MP          // một mặt phẳng, một ảnh đã gói
    private fun sg(x: Float) = 1f / (1f + exp(-x))

    /** Lấy hai vạch của làn mình từ đầu ra của mô hình. Có số hỏng thì null; hai vạch chéo nhau hoặc làn rộng vô lý thì độ chắc = 0. */
    fun doc(o: FloatArray, luc: Long): KetLan? {
        for (i in 66 until 198) if (!o[i].isFinite()) return null
        for (i in 528 until 536) if (!o[i].isFinite()) return null
        for (i in 887 until 893) if (!o[i].isFinite()) return null
        val t = o.copyOfRange(66, 132); val p = o.copyOfRange(132, 198)
        val rong = p[16] - t[16]; val hop = if (rong in 1.9f..5.5f) 1f else 0f
        return KetLan(t, p, sg(o[531]) * hop, sg(o[533]) * hop, o[887], o[888], o[889], o[892], luc)
    }

    /** Gói ảnh 512x256 (ARGB) thành sáu mặt phẳng 128x256: bốn phần của độ sáng, rồi hai mặt màu. */
    fun goi(px: IntArray, ra: ByteArray, tu: Int) {
        for (j in 0 until 128) for (i in 0 until 256) {
            val a = 1024 * j + 2 * i; val o = tu + 256 * j + i; val c = px[a]
            ra[o] = sang(c); ra[o + MP] = sang(px[a + 512]); ra[o + 2 * MP] = sang(px[a + 1]); ra[o + 3 * MP] = sang(px[a + 513])
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            ra[o + 4 * MP] = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte(); ra[o + 5 * MP] = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte()
        }
    }
    private fun sang(c: Int) = (((66 * ((c shr 16) and 255) + 129 * ((c shr 8) and 255) + 25 * (c and 255) + 128) shr 8) + 16).toByte()

    /** Giá trị tại [x] mét trên vạch [l] (33 cặp số), [k] = 0 lấy ngang, 1 lấy cao. */
    fun tai(l: FloatArray, x: Float, k: Int): Float {
        val e = 32f * sqrt(x.coerceIn(0f, 191.9f) / 192f); val i = e.toInt().coerceAtMost(31)
        val t = (x.coerceIn(0f, 192f) - X[i]) / (X[i + 1] - X[i]); return l[2 * i + k] + (l[2 * i + 2 + k] - l[2 * i + k]) * t
    }
}

/**
 * Trí nhớ của mô hình. Nó được dạy ở nhịp 20 lần mỗi giây; máy ta chạy 2 đến 5 lần. Nếu cứ nối tiếp như thường thì mô hình tưởng xe chạy nhanh gấp mấy lần và mất vạch.
 * Ở đây xếp lại theo giờ thật: thử trên ba video, 2,5 lần mỗi giây vẫn chắc ngang 20 lần mỗi giây.
 */
class LichSu {
    private val ds = ArrayDeque<Pair<Long, FloatArray>>()
    fun xoa() = ds.clear()
    fun them(luc: Long, dac: FloatArray) { ds.addLast(luc to dac); while (ds.size > 40) ds.removeFirst() }
    /** Hàng i là lúc [luc] - 50·(128 - i) ms. Mô hình chỉ đọc mỗi 4 hàng một lần nên các hàng khác để 0. */
    fun dien(luc: Long, ra: FloatArray) {
        if (ds.isNotEmpty() && luc - ds.last().first !in 0..2000) ds.clear()
        for (i in 0 until 128 step 4) {
            val can = luc - 50L * (128 - i) + 60; val d = ds.lastOrNull { it.first <= can }?.second
            if (d == null) java.util.Arrays.fill(ra, i * 512, (i + 1) * 512, 0f) else System.arraycopy(d, 0, ra, i * 512, 512)
        }
    }
}

/** Hướng và góc nhìn của camera cho phần làn: [cx], [cy] điểm cuối đường theo bề ngang, chiều cao hình; [f] tiêu cự theo bề ngang hình. */
class CamLan(val cx: Float, val cy: Float, val f: Float) {
    fun chieu(y: Float, z: Float, x: Float, w: Float, h: Float, ra: FloatArray) { val k = f * w / x; ra[0] = cx * w + y * k; ra[1] = cy * h + z * k }
}

/**
 * Tự căn hướng camera trong lúc chạy: xe chạy thẳng mà mô hình thấy trôi ngang hay trôi dọc nghĩa là hướng camera đang để lệch; thấy chạy nhanh hơn tốc độ thật nghĩa là tiêu
 * cự đang để dài quá. 0.9.1: lệch nhiều thì mô hình chỉ báo được một phần, nên còn lệch rõ thì cứ chỉnh hết cỡ, gần đúng rồi mới chỉnh nhẹ. So với mặt đường đo trên video thật: chân trời
 * lệch 1 đến 2 điểm ảnh trên hình rộng 1280.
 */
class CanCam(private val goc: CamLan, dau: CamLan = goc, chacSan: Boolean = false) {
    @Volatile var cam = dau; private set
    /** Đã chỉnh vài vòng và không còn lệch rõ: dùng được cho khoảng cách. */
    @Volatile var chac = chacSan; private set
    /** Tăng lên mỗi khi hướng vừa đổi nhiều: các số đo theo hướng cũ phải bỏ. */
    @Volatile var xeDich = 0; private set
    /** Tiêu cự đã được so với tốc độ thật. */
    @Volatile var coToc = dau.f != goc.f; private set
    private val ds = ArrayList<FloatArray>(); private var lan = if (chacSan) 9 else 0
    /** [kmh] tốc độ thật, < 0 = không có. [cach] hai hình mô hình vừa so cách nhau mấy mili giây (mô hình tưởng là 200). Trả về true khi vừa căn lại. */
    fun them(k: KetLan, kmh: Float, tyLe: Float = 16f / 9f, cach: Long = 200): Boolean {
        if (k.v < 5f || abs(k.yaw) > 0.03f || maxOf(k.pTrai, k.pPhai) < 0.5f) return false
        ds.add(floatArrayOf(k.vy / k.v, k.vz / k.v, if (kmh > 20f) kmh / 3.6f / k.v * cach / 200f else Float.NaN)); if (ds.size < (if (lan == 0) 12 else 25)) return false
        fun giua(i: Int): Float { val s = ds.map { it[i] }.filter { !it.isNaN() }.sorted(); return if (s.size < ds.size / 2 || i == 2 && s[s.size * 3 / 4] - s[s.size / 4] > 0.3f * s[s.size / 2]) Float.NaN else s[s.size / 2] }          // tốc độ mô hình thấy quá loạn (máy bận): đừng tin
        val c = cam; val dx = giua(0) * c.f; val dy = giua(1) * c.f; val lech = maxOf(abs(dx), abs(dy)); val toc = giua(2)
        val g = if (lan == 0 || lech > 0.004f) 1f else 0.3f; val gf = if (lan < 3 || !coToc) 1f else 0.3f
        cam = CamLan((c.cx + g * dx).coerceIn(goc.cx - 0.2f, goc.cx + 0.2f), (c.cy + g * dy * tyLe).coerceIn(goc.cy - 0.2f, goc.cy + 0.2f),
            if (toc.isNaN()) c.f else (c.f * (1f + gf * (toc - 1f))).coerceIn(goc.f * 0.55f, goc.f * 1.6f))
        if (!toc.isNaN()) coToc = true
        if (lech > 0.004f) xeDich++
        lan++; chac = lan >= 2 && (lech < 0.006f || chac && lech < 0.012f); ds.clear(); return true
    }
}

/** Mảnh mặt đường ngay trước xe, trắng đen, theo cỡ hình rộng 1280: cột giữa là hướng đi, hàng đầu nằm dưới chân trời [TREN] điểm ảnh. */
class AnhDuong(val px: FloatArray) { companion object { const val W = 400; const val H = 250; const val TREN = 36f } }

/**
 * Thước đo mét (độ cao camera nhân tiêu cự, theo hình rộng 1280) tự chỉnh theo mặt đường: hai hình cách nhau chừng 0,1 giây, tốc độ xe cho biết đường phải trôi mấy mét; thước nào làm hai
 * hình khớp nhau nhất là thước đúng. Cộng dồn nhiều lần vì giờ hình về có xê dịch. Thử trên video có in tốc độ GPS: lệch 1 đến 7%.
 */
class ThuocDuong(private val goc: Float) {
    private val diem = DoubleArray(N); private var n = 0
    /** Thước đã đo, -1 = chưa đủ tin. */
    @Volatile var so = -1f; private set
    val soLan get() = n
    /** Điểm khớp trung bình của từng thước, để soi. */
    fun soi() = diem.joinToString(" ") { "%.2f".format(it / maxOf(1, n)) }
    fun nho(k: Float) { so = k }
    fun lamLai() { java.util.Arrays.fill(diem, 0.0); n = 0; so = -1f }

    /** [met] quãng đường xe đi giữa hai hình, [f] tiêu cự (theo hình rộng 1280), [xe] số mét tới xe gần nhất phía trước. */
    fun them(a: AnhDuong, b: AnhDuong, met: Float, f: Float, xe: Float) {
        val xa = minOf(16f, xe - 1f); if (xa < 10f || met < 0.4f || met > 4f) return
        val rows = ((xa - 6f) / 0.08f).toInt(); val p = FloatArray(rows * COT); val q = FloatArray(rows * COT); val s = DoubleArray(N)
        for (j in 0 until N) { val k = goc * thang(j.toFloat()); trai(a, k, f, 0f, rows, p); trai(b, k, f, met, rows, q); s[j] = khop(p, q, rows) }
        if (s.max() < 0.1) return          // đường trơn, nhòe: không nói được gì
        for (j in 0 until N) diem[j] += s[j]; n++
        if (n < 20) return
        var m = 0; for (j in 1 until N) if (diem[j] > diem[m]) m = j
        if (m == 0 || m == N - 1 || diem[m] / n < 0.2 || diem[m] - minOf(diem[maxOf(0, m - 4)], diem[minOf(N - 1, m + 4)]) < 0.03 * n) return
        val y0 = diem[m - 1]; val y1 = diem[m]; val y2 = diem[m + 1]; so = goc * thang(m + (0.5 * (y0 - y2) / (y0 - 2 * y1 + y2)).toFloat())
        if (n >= 60) { for (j in 0 until N) diem[j] *= 0.5; n /= 2 }          // số cũ nhạt dần
    }
    private fun thang(j: Float) = exp((j - N / 2) * 0.06f)
    /** Trải mặt đường thành hình nhìn từ trên xuống: mỗi hàng 8 cm dọc, mỗi cột 10 cm ngang. */
    private fun trai(a: AnhDuong, k: Float, f: Float, bot: Float, rows: Int, ra: FloatArray) {
        for (i in 0 until rows) { val d = 6f + i * 0.08f - bot; val y = k / d - AnhDuong.TREN; val iy = kotlin.math.floor(y).toInt()
            for (c in 0 until COT) { val x = AnhDuong.W / 2f + (c - COT / 2) * 0.1f * f / d; val ix = x.toInt()
                ra[i * COT + c] = if (d < 1f || iy < 0 || iy >= AnhDuong.H - 1 || x < 0f || ix >= AnhDuong.W - 1) 0f else { val o = iy * AnhDuong.W + ix; val u = x - ix; val v = y - iy
                    (a.px[o] * (1 - u) + a.px[o + 1] * u) * (1 - v) + (a.px[o + AnhDuong.W] * (1 - u) + a.px[o + AnhDuong.W + 1] * u) * v } } }
    }
    /** Hai hình giống nhau tới đâu sau khi bỏ phần sáng tối chung. */
    private fun khop(p: FloatArray, q: FloatArray, rows: Int): Double {
        boNen(p, rows); boNen(q, rows); var pq = 0.0; var pp = 0.0; var qq = 0.0
        for (i in p.indices) { pq += p[i] * q[i]; pp += p[i] * p[i]; qq += q[i] * q[i] }
        return pq / (sqrt(pp * qq) + 1000.0)
    }
    private fun boNen(p: FloatArray, rows: Int) {
        val t = DoubleArray((rows + 1) * (COT + 1)); val w = COT + 1
        for (i in 0 until rows) for (c in 0 until COT) t[(i + 1) * w + c + 1] = p[i * COT + c] + t[i * w + c + 1] + t[(i + 1) * w + c] - t[i * w + c]
        for (i in 0 until rows) for (c in 0 until COT) { val a = maxOf(0, i - 9); val b = minOf(rows, i + 10); val l = maxOf(0, c - 4); val r = minOf(COT, c + 5)
            p[i * COT + c] -= ((t[b * w + r] - t[a * w + r] - t[b * w + l] + t[a * w + l]) / ((b - a) * (r - l))).toFloat() }
    }
    private companion object { const val N = 13; const val COT = 31 }
}

/** Độ cao camera suy từ ô tô con nhìn từ sau (rộng khoảng 1,8 m): đáy khung thấp hơn chân trời bao nhiêu so với bề ngang khung, không cần biết tiêu cự. */
class CaoCam {
    private val ds = ArrayList<Float>()
    @Volatile var so = -1f; private set
    fun nho(h: Float) { so = h }
    fun lamLai() { ds.clear(); so = -1f }
    fun them(duoi: Float, rong: Float) {
        if (rong < 20f || duoi < 8f) return
        ds.add(1.8f * duoi / rong); if (ds.size > 80) ds.removeAt(0); if (ds.size < 15) return
        val s = ds.sorted(); val g = s[s.size / 2]; if (s[s.size * 3 / 4] - s[s.size / 4] < 0.25f * g && g in 0.8f..2.6f) so = g
    }
}

/** Vật có chân ở điểm ([px], [py]) trên hình lệch tim làn mình bao nhiêu mét, tính theo hai vạch thật (nửa làn = 1,75 m) nên đường cong vẫn đúng. null = vạch chưa chắc hoặc ngoài tầm. */
fun lechLan(k: KetLan, c: CamLan, px: Float, py: Float, w: Float, h: Float): Float? {
    if (minOf(k.pTrai, k.pPhai) < 0.5f) return null
    val o = FloatArray(2); fun y(d: Float) = c.cy * h + (LanMau.tai(k.trai, d, 1) + LanMau.tai(k.phai, d, 1)) / 2 * c.f * w / d
    var gan = 2f; var xa = 70f; if (py > y(gan) || py < y(xa)) return null
    repeat(14) { val g = (gan + xa) / 2; if (y(g) > py) gan = g else xa = g }
    val d = (gan + xa) / 2; c.chieu(LanMau.tai(k.trai, d, 0), 0f, d, w, h, o); val t = o[0]; c.chieu(LanMau.tai(k.phai, d, 0), 0f, d, w, h, o)
    return (px - (t + o[0]) / 2) / ((o[0] - t) / 2) * 1.75f
}

/**
 * Hai vạch để vẽ. Mô hình chỉ nhìn 2 đến 5 lần mỗi giây, màn vẽ 30 đến 60 lần: giữa hai lần nhìn thì dời vạch theo quãng xe đã đi và góc xe đã quay từ lúc chụp hình, rồi làm mượt.
 * Không chắc thì mờ dần. Đổi làn (vạch nhảy hẳn sang chỗ khác) thì mờ đi rồi hiện lại ở chỗ mới, không trượt ngang mặt đường.
 */
class LanMuot {
    private val l = arrayOf(FloatArray(66), FloatArray(66)); private val p = FloatArray(2); private var luc = 0L
    /** Phần thảm cũ phải nhường cho dải xanh, 0..1: nhường nhanh, hiện lại chậm để khỏi nhấp nháy khi vạch chập chờn. */
    var nhuong = 0f; private set
    /** Độ rõ 0..1 của vạch [k]: 0 trái, 1 phải. */
    fun ro(k: Int) = ((p[k] - 0.25f) / 0.4f).coerceIn(0f, 1f)
    fun ngang(k: Int, x: Float) = LanMau.tai(l[k], x, 0)
    fun cao(k: Int, x: Float) = LanMau.tai(l[k], x, 1)

    fun toi(k: KetLan?, ms: Long) {
        val dt = (ms - luc).coerceIn(0L, 500L) / 1000f; luc = ms
        val a = 1f - exp(-dt / 0.15f); val b = 1f - exp(-dt / 0.25f)
        val tuoi = if (k == null) 9f else (ms - k.luc) / 1000f; val t = tuoi.coerceIn(0f, 1.8f)
        for (i in 0..1) {
            val n = if (k == null) null else if (i == 0) k.trai else k.phai
            var dich = if (k == null || tuoi > 2f) 0f else if (i == 0) k.pTrai else k.pPhai
            if (n != null && k != null && dich > 0f) {
                fun y(x: Float) = LanMau.tai(n, x + k.v * t, 0) - k.vy * t - k.yaw * t * x
                val dau = ro(i) == 0f
                if (!dau && abs(y(12f) - ngang(i, 12f)) > 1f) dich = 0f
                else for (j in 0..32) { val x = LanMau.X[j]; val e = if (dau) 1f else a
                    l[i][2 * j] += (y(x) - l[i][2 * j]) * e; l[i][2 * j + 1] += (LanMau.tai(n, x + k.v * t, 1) - l[i][2 * j + 1]) * e }
            }
            p[i] += (dich - p[i]) * b; if (p[i] < 0.02f && dich == 0f) p[i] = 0f
        }
        val r = maxOf(ro(0), ro(1)); nhuong += (r - nhuong) * (1f - exp(-dt / (if (r > nhuong) 0.25f else 1.5f)))
    }
}

/** Dải xanh vẽ được tới bao xa: điểm đầu tiên ([x], [y] trên hình, xa dần theo [d]) rơi vào một khung xe thì dừng ở điểm ngay trước, không thì [xa]. */
fun toiXe(d: FloatArray, x: FloatArray, y: FloatArray, xe: List<FloatArray>, xa: Float): Float {
    for (i in d.indices) if (xe.any { x[i] > it[0] && x[i] < it[2] && y[i] > it[1] && y[i] < it[3] }) return d[maxOf(0, i - 1)]
    return xa
}

/**
 * Cảnh báo lệch làn (0.9.5). Đo từ hông xe tới từng vạch ở khoảng 2 mét trước camera, theo dõi vài lần nhìn để biết đang trôi về phía vạch nhanh hay chậm.
 * Mô hình hay thấy làn hẹp hơn thật (video thật: 2,3 đến 2,9 m) vì chưa biết đúng độ cao và tiêu cự camera, nên học bề ngang làn rồi kéo số mét về làn 3,3 m; làn đã rộng hơn thì giữ nguyên.
 * Báo khi hông xe đã chạm vạch, hoặc sắp chạm trong chưa tới 0,7 giây. Bật xi nhan (cả 4 giây sau khi tắt), đi chậm, làn quá hẹp hoặc vạch mờ thì không báo.
 */
class LechLan {
    private val t = ArrayList<Long>(); private val c = arrayOf(ArrayList<Float>(), ArrayList<Float>()); private val san = IntArray(2); private val luc = longArrayOf(-99_999, -99_999)
    private var cuoi = 0L; private var xiNhan = -99_999L; private val rong = ArrayList<Float>()
    /** Vừa bắt đầu báo ở lần gọi này: để phát tiếng một lần. */
    var vua = false; private set
    private val thay = floatArrayOf(Float.NaN, Float.NaN); private val thayLuc = LongArray(2)          // lần cuối thấy rõ từng vạch
    /** Hông xe còn cách vạch trái, phải bao nhiêu mét (số đo gần nhất), để soi. */
    val con = floatArrayOf(Float.NaN, Float.NaN)
    fun xoa() { t.clear(); c[0].clear(); c[1].clear(); san.fill(0); con.fill(Float.NaN); thay.fill(Float.NaN) }

    /** [k] hai vạch mới nhất, null = chưa dùng được. [tu] tốc độ bắt đầu báo, 0 = tắt. [xi] xi nhan khác 0 là đang bật. Trả về 0 không báo, 1 lệch trái, 2 lệch phải. */
    fun nhin(k: KetLan?, kmh: Float, tu: Int, xi: Int, ms: Long): Int {
        vua = false; if (xi != 0) xiNhan = ms
        if (tu <= 0 || kmh < tu || ms - xiNhan < 4000) { xoa(); return 0 }          // đang chủ động chuyển làn, hoặc đi chậm: học lại từ đầu
        if (k != null && k.luc > cuoi && ms - k.luc < 1500) { cuoi = k.luc; them(k); for (s in 0..1) if (sapLan(s, ms) && ms - maxOf(luc[0], luc[1]) > 4000) { luc[s] = ms; san[s] = 0; vua = true; break } }
        return if (ms - luc[0] < 2000) 1 else if (ms - luc[1] < 2000) 2 else 0
    }
    private fun them(k: KetLan) {
        if (t.isNotEmpty() && k.luc - t.last() > 2000) xoa()
        val a = LanMau.tai(k.trai, TRUOC, 0); val b = LanMau.tai(k.phai, TRUOC, 0)
        val haiVach = k.pTrai > 0.6f && k.pPhai > 0.6f; if (haiVach) { rong.add(b - a); if (rong.size > 60) rong.removeAt(0) }
        if (rong.size < 8) return
        val giua = rong.sorted()[rong.size / 2]; val tl = (LAN / giua).coerceIn(1f, 1.6f)
        if (haiVach && (b - a) * tl < 2.6f || abs(k.yaw) > 0.15f) { xoa(); return }          // làn thắt hẹp hẳn lại hoặc đang rẽ
        val m = floatArrayOf(if (k.pTrai < 0.6f) Float.NaN else -a * tl - NUA, if (k.pPhai < 0.6f) Float.NaN else b * tl - NUA)
        // vạch nhảy hẳn sang chỗ khác (kể cả sau một lúc bị khuất): xe đã sang làn mới, đo lại từ đầu và chỉ báo tiếp khi đã vào giữa làn. Xe thật không trôi ngang quá 1 m/s
        if ((0..1).any { !m[it].isNaN() && !thay[it].isNaN() && abs(m[it] - thay[it]) > 0.5f + (k.luc - thayLuc[it]) / 1000f }) xoa()
        for (s in 0..1) if (!m[s].isNaN()) { if (k.luc - thayLuc[s] > 1500) san[s] = 0; thay[s] = m[s]; thayLuc[s] = k.luc }
        t.add(k.luc); for (s in 0..1) { c[s].add(m[s]); con[s] = m[s]; san[s] = if (m[s].isNaN()) san[s] else if (m[s] > 0.2f) minOf(2, san[s] + 1) else if (san[s] < 2) 0 else 2 }
        while (t.last() - t[0] > 2500) { t.removeAt(0); c[0].removeAt(0); c[1].removeAt(0) }
    }
    private fun sapLan(s: Int, ms: Long): Boolean {
        if (san[s] < 2 || con[s].isNaN() || con[s] > 0.4f) return false
        val co = t.indices.filter { !c[s][it].isNaN() }; val gan = co.filter { t.last() - t[it] <= 1300 }          // mới đây trôi nhanh dần thì phải thấy ngay
        val i = if (gan.size >= 4) gan else co.takeLast(4); if (i.size < 3 || t[i.last()] - t[i[0]] < 400) return false
        if (co.maxOf { c[s][it] } - con[s] < 0.25f) return false          // đi sát vạch đều đều, số đo chỉ rung: không phải trôi
        val x = i.map { (t[it] - ms) / 1000f }; val y = i.map { c[s][it] }; val mx = x.average().toFloat(); val my = y.average().toFloat()
        var xy = 0f; var xx = 0f; for (j in x.indices) { xy += (x[j] - mx) * (y[j] - my); xx += (x[j] - mx) * (x[j] - mx) }
        val troi = -xy / xx; if (troi < 0.12f) return false          // mét mỗi giây đang trôi về phía vạch
        return con[s] - troi * ((ms - t.last()) / 1000f + 0.7f) <= 0f
    }
    private companion object { const val NUA = 0.92f; const val LAN = 3.3f; const val TRUOC = 2f }          // nửa bề ngang ô tô con; đo ở ngang đầu xe
}

/**
 * Chia máy giữa nhận xe và nhận làn: nhận xe luôn được ưu tiên. Mới mở thì đo nhận xe chạy một mình, rồi mới bật nhận làn; nhận làn chậm hoặc làm nhận xe chậm đi thì giãn nhịp ra,
 * thưa nhất là 900 ms một lần (0.9.6: màn xe của anh cần vạch làn để biết xe trước ở làn nào và để tự căn camera, nên không tắt hẳn như trước). Mỗi lần nhìn mất trên 600 ms thì mới tắt; khi đó mà camera chưa tự căn ([canCan]) thì chạy tạm thật thưa ([tam]) cho tới khi căn xong rồi mới nghỉ. [che] 0 tự động, 1 luôn bật (thưa nhất cũng còn 600 ms một lần), 2 tắt. [nho] kết quả lần trước: -1 chưa đo, 0 máy yếu, số khác = nhịp (ms).
 */
class NhipLan(private val che: Int, nho: Int, private val canCan: Boolean = false) {
    /** Máy yếu, chỉ chạy tạm để căn camera; không vẽ vạch làn. */
    @Volatile var tam = che == 0 && nho == 0 && canCan; private set
    @Volatile var ky = if (tam) KY_TAM else if (nho > 0) nho else 200; private set
    @Volatile var yeu = che == 0 && nho == 0; private set
    @Volatile var chay = tam || che != 2 && !yeu && nho > 0; private set
    /** Đã chạy đủ lâu để nhớ kết quả. */
    @Volatile var xong = false; private set
    private var goc = -1f; private var dau = 0L; private var n = 0; private var san = 0; private var boQua = 3; private val ms = ArrayList<Float>(); private var moc = 0L; private var nXe = 0

    /** Vừa nhận xe xong một hình. */
    @Synchronized fun xe(luc: Long) {
        nXe++; if (chay || yeu || che == 2 || goc > 0f) return
        n++; if (n == 3) dau = luc          // mấy hình đầu máy còn khởi động
        if (n >= 10 && luc - dau >= 3000) { goc = (n - 3) * 1000f / (luc - dau); chay = true }
    }
    /** Vừa nhận làn xong, mất [m] mili giây. */
    @Synchronized fun lan(m: Float, luc: Long) {
        if (tam) return
        if (boQua > 0) { boQua--; moc = luc; nXe = 0; ms.clear(); return }
        ms.add(m); if (luc - moc < 5000 || ms.size < 5) return
        val g = ms.sorted()[ms.size / 2]; val fps = nXe * 1000f / (luc - moc); ms.clear(); moc = luc; nXe = 0
        fun bac(k: Int) = when { k < 400 -> 400; k < 600 -> 600; else -> KY_THUA }
        if (goc > 0f && fps < 0.7f * goc && fps < 8f) san = bac(ky)          // nhận xe bị chậm đi rõ
        val k = maxOf(san, if (g <= 100f) 200 else if (g <= 220f) 400 else if (g <= 400f) 600 else if (g <= 600f) KY_THUA else 9999)
        if (k > KY_THUA && che == 0) { yeu = true; if (canCan) { tam = true; ky = KY_TAM } else chay = false } else ky = minOf(k, if (che == 0) KY_THUA else 600)
        xong = true
    }
    /** Đã căn xong camera (hoặc thôi không căn nữa): máy yếu thì nghỉ. */
    @Synchronized fun nghiTam() { if (tam) { tam = false; chay = false } }
    private companion object { const val KY_TAM = 1000; const val KY_THUA = 900 }
}
