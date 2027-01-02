package vn.sklight.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Tìm và phân loại biển tròn viền đỏ trong ảnh màn hình app bản đồ. Chỉ tính trên mảng điểm ảnh để kiểm thử được. */
object TimBien {
    fun do_(c: Int): Boolean { val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255; return r >= 110 && r - g >= 60 && r - b >= 45 && g < 120 }

    /** Các vành đỏ hình vuông (biển tròn) có ruột sáng, mỗi cái là (trái, trên, phải, dưới) theo điểm ảnh; biển to, sáng đứng trước. */
    fun vanh(px: IntArray, w: Int, h: Int): List<IntArray> {
        val cell = 4; val cw = w / cell; val ch = h / cell
        val on = BooleanArray(cw * ch)
        for (cy in 0 until ch) for (cx in 0 until cw) {
            var n = 0
            for (y in cy * cell until cy * cell + cell) for (x in cx * cell until cx * cell + cell) if (do_(px[y * w + x])) n++
            on[cy * cw + cx] = n >= 3
        }
        val lab = IntArray(on.size); var id = 0
        val found = ArrayList<Pair<Int, IntArray>>()
        for (i in on.indices) {
            if (!on[i] || lab[i] != 0) continue
            id++
            var x0 = cw; var y0 = ch; var x1 = 0; var y1 = 0
            val st = ArrayDeque<Int>(); st.add(i); lab[i] = id
            while (st.isNotEmpty()) {
                val k = st.removeLast(); val x = k % cw; val y = k / cw
                x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx in 0 until cw && ny in 0 until ch && on[ny * cw + nx] && lab[ny * cw + nx] == 0) { lab[ny * cw + nx] = id; st.add(ny * cw + nx) }
                }
            }
            fun cot(x: Int) = (y0..y1).count { lab[it * cw + x] == id }
            fun hang(y: Int) = (x0..x1).count { lab[y * cw + it] == id }
            fun vuong(): Boolean { val a = (x1 - x0 + 1).toFloat() / (y1 - y0 + 1); return a in 0.8f..1.25f }
            // Gofa nối biển với chỗ đặt camera trên đường bằng một vạch đỏ có chấm ở đầu: cắt phần mảnh thò ra cho tới khi còn đúng cái vành
            while (!vuong() && x1 - x0 >= 3 && y1 - y0 >= 3) {
                if (x1 - x0 > y1 - y0) { if (cot(x0) <= cot(x1)) x0++ else x1-- }
                else { if (hang(y0) <= hang(y1)) y0++ else y1-- }
            }
            val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
            if (bw < 4 || bh < 4 || bw > cw / 3 || !vuong()) continue
            val cnt = (y0..y1).sumOf { hang(it) }
            if (cnt < bw + bh || cnt > bw * bh * 3 / 4) continue   // vành rỗng, không phải khối đặc
            // ruột phải sáng: trắng (biển tốc độ, camera) hoặc xanh dương (biển cấm dừng đỗ)
            var lit = 0; var tot = 0
            for (y in (y0 + bh / 4) * cell until minOf((y1 + 1 - bh / 4) * cell, h)) for (x in (x0 + bw / 4) * cell until minOf((x1 + 1 - bw / 4) * cell, w)) {
                val c = px[y * w + x]; tot++; val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                if ((r > 120 && g > 120 && b > 120) || (b > 150 && r < 90 && b - r > 90)) lit++
            }
            if (tot == 0 || lit * 100 / tot < 30) continue
            // gọt lại theo từng điểm ảnh: biển nhỏ mà lấy theo ô 4 điểm thì lệch tâm
            var l = x0 * cell; var r = (x1 + 1) * cell - 1; var tr = y0 * cell; var du = (y1 + 1) * cell - 1
            fun cotDo(x: Int) = (y0 * cell until (y1 + 1) * cell).count { do_(px[it * w + x]) } * 5 < bh * cell
            fun hangDo(y: Int) = (x0 * cell until (x1 + 1) * cell).count { do_(px[y * w + it]) } * 5 < bw * cell
            while (l < r && cotDo(l)) l++; while (r > l && cotDo(r)) r--
            while (tr < du && hangDo(tr)) tr++; while (du > tr && hangDo(du)) du--
            if (r - l < 12 || du - tr < 12) continue
            found.add(lit to intArrayOf(l, tr, r + 1, du + 1))
        }
        return found.sortedByDescending { it.first }.take(8).map { it.second }
    }

    /** Các mảng đỏ lớn (bong bóng Vietmap khi chạy quá tốc độ: cả nền chuyển đỏ), to đứng trước: (trái, trên, phải, dưới). */
    fun mangDo(px: IntArray, w: Int, h: Int): List<IntArray> {
        val cell = 4; val cw = w / cell; val ch = h / cell
        val on = BooleanArray(cw * ch) { i -> val x = i % cw * cell; val y = i / cw * cell; do_(px[(y + 2) * w + x + 2]) && do_(px[(y + 1) * w + x + 1]) }
        val ra = ArrayList<Pair<Int, IntArray>>()
        for (i in on.indices) {
            if (!on[i]) continue
            var x0 = cw; var y0 = ch; var x1 = 0; var y1 = 0; var n = 0
            val st = ArrayDeque<Int>(); st.add(i); on[i] = false
            while (st.isNotEmpty()) {
                val k = st.removeLast(); val x = k % cw; val y = k / cw; n++
                x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y)
                for ((dx, dy) in KE) { val nx = x + dx; val ny = y + dy; if (nx in 0 until cw && ny in 0 until ch && on[ny * cw + nx]) { on[ny * cw + nx] = false; st.add(ny * cw + nx) } }
            }
            val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
            if (bw < 6 || bh < 6 || maxOf(bw, bh) < 12 || bw > cw / 2 || n * 100 < bw * bh * 40) continue
            ra.add(n to intArrayOf(x0 * cell, y0 * cell, (x1 + 1) * cell, (y1 + 1) * cell))
        }
        return ra.sortedByDescending { it.first }.take(2).map { it.second }
    }
    private val KE = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

    /** Loại của biển không có số: 0 viền không tròn, 1 cấm dừng đỗ, 4 camera, 5 camera đèn đỏ, 6 cấm vượt; kèm phần nghìn điểm đỏ trong ruột. */
    fun loai(w: Int, h: Int, r: IntArray, diem: (Int, Int) -> Int): Pair<Int, Int> {
        val cx = (r[0] + r[2]) / 2f; val cy = (r[1] + r[3]) / 2f; val rad = minOf(r[2] - r[0], r[3] - r[1]) / 2f
        // 16 hướng quanh tâm đều phải gặp viền đỏ (biển tam giác thì không)
        var hits = 0
        for (a in 0 until 16) {
            val an = a * PI / 8; var q = 0.70; var ok = false
            while (q <= 1.06 && !ok) {
                val x = (cx + cos(an) * rad * q).toInt(); val y = (cy + sin(an) * rad * q).toInt()
                if (x in 0 until w && y in 0 until h && do_(diem(x, y))) ok = true
                q += 0.04
            }
            if (ok) hits++
        }
        if (hits < 13) return 0 to 0
        val ri = (rad * 0.62f).toInt(); var tot = 0; var green = 0; var red = 0; var blue = 0
        for (y in (cy - ri).toInt()..(cy + ri).toInt()) for (x in (cx - ri).toInt()..(cx + ri).toInt()) {
            if (x !in 0 until w || y !in 0 until h || (x - cx) * (x - cx) + (y - cy) * (y - cy) > ri * ri) continue
            val c = diem(x, y); val cr = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            tot++
            if (g >= 110 && g - cr >= 40 && g - b >= 30) green++          // xanh lá thật; nền xanh dương của biển cấm đỗ không tính
            if (b > 150 && cr < 90 && b - cr > 90) blue++
            if (do_(c)) red++
        }
        if (tot == 0) return 0 to 0
        val gp = green * 1000 / tot; val rp = red * 1000 / tot
        return (if (blue * 1000 / tot >= 300) 1 else if (rp >= 35) 6 else if (gp >= 2 || rp >= 2) 5 else 4) to rp
    }
}
