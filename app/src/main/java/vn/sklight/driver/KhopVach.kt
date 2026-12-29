package vn.sklight.driver

import kotlin.math.abs
import kotlin.math.exp

/**
 * 0.9.2: kéo dải xanh về đúng nét sơn. Màn xe chỉ nhìn làn được chừng một lần mỗi giây, ở giữa là đoán nên vạch lệch dần; ở đây soi nét sơn ngay trên hình đang hiện, hình nào kéo hình đó.
 * Quanh chỗ đoán (1 mét mỗi bên) tìm vệt sáng hẹp hơn mặt đường hai bên, thẳng hàng qua nhiều hàng ảnh. Vạch đứt, bóng cây: hàng nào không có sơn thì không góp điểm. Không thấy sơn thì
 * giữ mức kéo cũ rồi thôi dần, không tự nghĩ ra vạch.
 */
class KhopVach {
    private val lech = FloatArray(2); private val xoay = FloatArray(2); private var luc = 0L
    /** Lần soi gần nhất có thấy nét sơn không, để thử. */
    val thay = BooleanArray(2)
    /** Phải cộng thêm bao nhiêu mét ngang cho vạch [k] ở cách [x] mét. */
    fun them(k: Int, x: Float) = lech[k] + xoay[k] * (x.coerceAtMost(45f) - MOC)

    private val hang = Array(SO_HANG) { FloatArray(SO_U) }; private var dong = IntArray(0); private var tong = FloatArray(0)

    /** [doc] chép n điểm ảnh của hàng y, từ cột x0, vào mảng. [xe]: khung các xe trên hình (trái, trên, phải, dưới). [ngang], [cao]: vạch đang đoán, theo mét. [ro]: độ rõ của từng vạch, 0 thì bỏ qua. */
    fun soi(w: Int, h: Int, c: CamLan, ms: Long, ro: (Int) -> Float, ngang: (Int, Float) -> Float, cao: (Int, Float) -> Float, xe: List<FloatArray> = emptyList(), doc: (x0: Int, y: Int, n: Int, ra: IntArray) -> Unit) {
        val dt = (ms - luc).coerceIn(0L, 500L) / 1000f; luc = ms
        for (k in 0..1) {
            thay[k] = false
            if (ro(k) <= 0f) { lech[k] = 0f; xoay[k] = 0f; continue }
            for (i in 0 until SO_HANG) hangAnh(i, w, h, c, ngang(k, D[i]), cao(k, D[i]), xe, doc)
            var tot = 0f; var ta = 0; var tb = 0
            for (b in -NB..NB) for (a in -NA..NA) {
                var s = diem(a * BA, b * BB)
                val da = a * BA - lech[k]; val db = b * BB - xoay[k]          // gần chỗ đang kéo thì được ưu tiên, để không nhảy sang vệt bên cạnh
                s -= 2.5f * (da / 0.4f) * (da / 0.4f) + 1.5f * (db / 0.012f) * (db / 0.012f) + (if ((a > 0) == (k == 1)) 3.5f else 1.5f) * (a * BA / 0.4f) * (a * BA / 0.4f)          // kéo ra ngoài làn thì khó hơn: ngoài đó có bó vỉa sơn trắng
                if (s > tot) { tot = s; ta = a; tb = b }
            }
            if (tot >= DU) { val e = 1f - exp(-dt / 0.10f); thay[k] = true
                var sw = 0f; var sx = 0f; for (j in -5..5) { val x = ta * BA + j * 0.02f; val v = (diem(x, tb * BB) - 0.5f * tot).coerceAtLeast(0f); sw += v; sx += v * x }          // giữa vệt sơn, không phải mép
                lech[k] += ((if (sw > 0f) sx / sw else ta * BA) - lech[k]) * e; xoay[k] += (tb * BB - xoay[k]) * e }
            else { val e = exp(-dt / 1.5f); lech[k] *= e; xoay[k] *= e }
        }
    }

    private fun diem(a: Float, b: Float): Float { var s = 0f
        for (i in 0 until SO_HANG) { val u = (a + b * (D[i] - MOC)) / BU + SO_U / 2; val j = u.toInt(); if (u >= 0f && j < SO_U - 1) s += hang[i][j] + (hang[i][j + 1] - hang[i][j]) * (u - j) }
        return s }

    /** Điểm "giống nét sơn" của từng vị trí ngang trên một hàng ảnh: sáng hơn cả hai bên bao nhiêu. */
    private fun hangAnh(i: Int, w: Int, h: Int, c: CamLan, y0: Float, z0: Float, xe: List<FloatArray>, doc: (Int, Int, Int, IntArray) -> Unit) {
        val r = hang[i]; java.util.Arrays.fill(r, 0f); val m = c.f * w / D[i]          // điểm ảnh cho một mét
        val y = (c.cy * h + z0 * m).toInt(); if (y < 0 || y >= h * 0.93f) return
        val giua = c.cx * w + y0 * m; if (xe.any { giua > it[0] && giua < it[2] && y > it[1] && y < it[3] }) return          // chỗ này đang bị xe che
        val nua = (SO_U / 2 * BU + 0.34f) * m; val x0 = maxOf(0, (giua - nua).toInt()); val x1 = minOf(w, (giua + nua).toInt() + 2); val n = x1 - x0; if (n < 12) return
        if (dong.size < n) { dong = IntArray(n + 64); tong = FloatArray(n + 65) }
        doc(x0, y, n, dong); for (j in 0 until n) { val p = dong[j]; tong[j + 1] = tong[j] + minOf(p shr 16 and 255, p shr 8 and 255) }          // sơn trắng, vàng: đỏ và lục đều sáng; vệt đèn đỏ, xanh trên đường ướt thì không
        fun tb(a: Float, b: Float): Float { val l = (a - x0 + 0.5f).toInt(); val q = maxOf(l + 1, (b - x0 + 0.5f).toInt()); return if (l < 0 || q > n) -1f else (tong[q] - tong[l]) / (q - l) }
        for (u in 0 until SO_U) { val x = giua + (u - SO_U / 2) * BU * m
            val s = tb(x - 0.055f * m, x + 0.055f * m); val a = tb(x - 0.32f * m, x - 0.13f * m); val b = tb(x + 0.13f * m, x + 0.32f * m)
            if (s >= 0f && a >= 0f && b >= 0f) { val nen = maxOf(a, b); r[u] = ((s - nen) / (16f + 0.10f * nen) - 0.35f).coerceIn(0f, 1f) } }
    }

    private companion object {
        const val MOC = 10f; const val SO_HANG = 44; const val BU = 0.04f; const val SO_U = 61          // mỗi bên 1,2 m
        const val NA = 25; const val BA = 0.04f; const val NB = 6; const val BB = 0.003f; const val DU = 4.5f
        val D = FloatArray(SO_HANG) { 5f * Math.pow(7.0, it / (SO_HANG - 1.0)).toFloat() }          // 5 tới 35 mét, dày ở gần
    }
}
