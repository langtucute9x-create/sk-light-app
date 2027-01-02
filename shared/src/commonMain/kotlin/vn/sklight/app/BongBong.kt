package vn.sklight.app

import kotlin.math.abs

/**
 * Bong bóng nổi của Vietmap Live, đủ bốn kiểu trong cài đặt của Vietmap (ảnh chụp trên xe 02/01/2027): ngang gọn, cột dọc, ngang dài, ô vuông.
 * Kiểu nào cũng có tốc độ xe nằm ngay trên chữ "km/h" và biển giới hạn đang áp dụng ở cạnh; ba kiểu sau có thêm biển sắp tới và camera, số mét nằm ngay dưới hình.
 * Chạy quá tốc độ thì nền chuyển đỏ. Chỉ tính trên chữ và vị trí chữ để kiểm thử được.
 */
object BongBong {
    class Chu(val chu: String, val trai: Int, val tren: Int, val phai: Int, val duoi: Int) { val cx get() = (trai + phai) / 2; val cy get() = (tren + duoi) / 2 }
    /** [gioiHan] đang áp dụng, 0 = không có. [sapToi] giới hạn sắp tới, 0 = không có; [con] số mét tới biển đó. [hinh]: các hình không có số (camera...) kèm số mét: (số mét, tâm x, tâm y, bán kính dò) theo toạ độ chữ. */
    data class Kq(val gioiHan: Int, val tocDo: Int, val sapToi: Int, val con: Int, val hinh: List<List<Int>> = emptyList())

    private val KMH = Regex("^k[il1]?(?:m|n|rn)\\s?[/\\\\|il1]?\\s?[hn]$", RegexOption.IGNORE_CASE)
    private val SO = Regex("^\\d{1,3}$")
    private val MET = Regex("^(\\d{1,4})\\s?(?:m|rn|nn)$", RegexOption.IGNORE_CASE)
    private fun bien(s: String) = s.toIntOrNull()?.takeIf { it in 10..130 && it % 5 == 0 } ?: 0

    /** [laBien]: số này có nằm trên nền trắng của biển không (khi đọc từ ảnh). Không có thì vạch số trên đồng hồ tốc độ của chính SK Light cũng bị tưởng là biển. */
    fun doc(tho: List<Chu>, laBien: (Chu) -> Boolean = { true }): Kq? {
        // "200m 400m" nằm cùng hàng có lúc bị đọc thành một dòng: cắt ra theo khoảng trắng, chia bề ngang theo số chữ
        val ds = tho.flatMap { c ->
            val s = c.chu.trim(); val p = Regex("\\S+").findAll(s).toList()
            if (p.size < 2 || KMH.matches(s) || MET.matches(s)) listOf(Chu(s, c.trai, c.tren, c.phai, c.duoi))
            else p.map { m -> val w = (c.phai - c.trai).toFloat() / s.length; Chu(m.value, c.trai + (m.range.first * w).toInt(), c.tren, c.trai + ((m.range.last + 1) * w).toInt(), c.duoi) }
        }
        for (k in ds) {
            if (!KMH.matches(k.chu)) continue
            val h = (k.duoi - k.tren).coerceAtLeast(1)
            val so = ds.filter { SO.matches(it.chu) && abs(it.cx - k.cx) <= h * 16 && abs(it.cy - k.cy) <= h * 16 }
            val toc = so.filter { it.cy < k.cy - h / 2 && k.cy - it.cy <= h * 4 && abs(it.cx - k.cx) <= h * 3 / 2 }.maxByOrNull { it.cy } ?: continue
            val dung = hashSetOf(toc); var sapToi = 0; var con = -1; val hinh = ArrayList<List<Int>>()
            for (m in ds) {
                val d = MET.find(m.chu)?.groupValues?.get(1)?.toInt() ?: continue
                if (abs(m.cx - k.cx) > h * 18 || abs(m.cy - k.cy) > h * 24) continue
                val b = so.filter { it !== toc && it.cy < m.cy && m.cy - it.cy <= h * 5 && abs(it.cx - m.cx) <= h * 2 }.maxByOrNull { it.cy }
                if (b == null) hinh.add(listOf(d, m.cx, m.cy - h * 3, h)) else { dung.add(b); if (sapToi == 0 && bien(b.chu) > 0) { sapToi = bien(b.chu); con = d } }
            }
            // biển đang áp dụng nằm trên, bên trái hoặc bên phải tốc độ, không bao giờ nằm dưới
            val g = so.filter { it !in dung && bien(it.chu) > 0 && it.cy < k.cy + h / 2 && k.cy - it.cy <= h * 10 && abs(it.cx - k.cx) <= h * 9 && (abs(it.cx - k.cx) <= h * 2 || abs(it.cy - toc.cy) <= h * 3) }
                .filter(laBien).minByOrNull { abs(it.cx - toc.cx) + abs(it.cy - toc.cy) }
            return Kq(g?.let { bien(it.chu) } ?: 0, toc.chu.toInt(), sapToi, con, hinh)
        }
        return null
    }

    /** App gộp cả bong bóng thành một mô tả nhiều dòng thì không có vị trí từng chữ: dựa vào thứ tự dòng (kiểu cột dọc). */
    fun docDong(ds: List<String>): Kq? = doc(ds.mapIndexed { i, s -> Chu(s, 0, i * 30, 60, i * 30 + 12) })
}
