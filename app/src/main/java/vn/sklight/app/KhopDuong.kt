package vn.sklight.app

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

/**
 * 1.4.268: xe đang ở đường nào trong bản đồ mở. Trước đây lấy đường CÓ GHI giới hạn gần nhất trong 30 m, không xét hướng, nên đường 70 mà lấy số 50
 * của đường cắt ngang, đường gom hoặc của đường bên khi chính đường đang đi không ghi số. Giờ:
 * - chỉ xét đoạn chạy cùng phương với xe (lệch tối đa 35 độ, đi ngược chiều vẫn tính);
 * - đường gần nhất không ghi số thì trả 0 (chưa có dữ liệu), không mượn số của đường bên;
 * - hai đường khác số sát nhau quá mức GPS phân biệt được: đang theo số nào thì giữ số đó, chưa theo số nào thì trả 0, không đoán.
 */
object KhopDuong {
    /** [v] = giới hạn km/h, 0 = đường không ghi; [g] = các điểm (vĩ, kinh). */
    class Duong(val v: Int, val g: List<DoubleArray>)
    private const val XA = 30.0
    private const val LECH_GPS = 10.0
    private const val SAT = 6.0

    fun chon(lat: Double, lon: Double, huong: Float?, ds: List<Duong>, dangTheo: Int): Int {
        val gan = ds.map { it.v to cach(lat, lon, huong, it.g) }.filter { it.second <= XA }
        val nhat = gan.minByOrNull { it.second } ?: return 0
        if (dangTheo > 0 && gan.any { it.first == dangTheo && it.second <= nhat.second + LECH_GPS }) return dangTheo
        if (gan.any { it.first > 0 && it.first != nhat.first && nhat.first > 0 && it.second <= nhat.second + SAT }) return 0
        return nhat.first
    }

    /** Khoảng cách (m) tới đoạn gần nhất chạy cùng phương với xe; [huong] = độ theo chiều kim đồng hồ từ hướng bắc, null = chưa biết. */
    private fun cach(lat: Double, lon: Double, huong: Float?, g: List<DoubleArray>): Double {
        val k = 111320.0; val kx = k * cos(Math.toRadians(lat)); var best = Double.MAX_VALUE
        for (j in 0 until g.size - 1) {
            val a = g[j]; val b = g[j + 1]
            val bx = (b[1] - a[1]) * kx; val by = (b[0] - a[0]) * k
            if (huong != null) {
                val d = abs(Math.toDegrees(atan2(bx, by)) - huong) % 180.0
                if (minOf(d, 180.0 - d) > 35.0) continue
            }
            val px = (lon - a[1]) * kx; val py = (lat - a[0]) * k
            val l2 = bx * bx + by * by
            val t = if (l2 < 1e-6) 0.0 else ((px * bx + py * by) / l2).coerceIn(0.0, 1.0)
            best = minOf(best, hypot(px - bx * t, py - by * t))
        }
        return best
    }
}
