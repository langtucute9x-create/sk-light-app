package vn.sklight.driver

import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * 0.8.3: tách việc HIỆN hình khỏi việc NHẬN DIỆN. Trước đây mỗi hình phải nhận diện xong mới được hiện nên màn hình chỉ nhanh bằng bộ nhận diện.
 * Nguồn hình lấy khung trống bằng [lay], ghi hình vào rồi [dua]: hình hiện ngay ([dangHien]), còn bộ nhận diện rảnh lúc nào lấy hình mới nhất lúc đó
 * ([nhan] rồi [xong]). Khung dùng xoay vòng, không cấp bộ nhớ mới cho từng hình; khung đang hiện, vừa hiện hoặc đang nhận diện thì không bị ghi đè.
 */
class KhungHinh<T : Any>(private val n: Int) {
    private class Slot<T>(val t: T) { var luc = 0L }
    private val ds = ArrayList<Slot<T>>()
    private val khoa = Object()
    private var dem = 0L
    private var cho: T? = null
    private var dangNhin: T? = null
    private var dangMuon: T? = null; private var lucHien = 0L
    @Volatile var dangHien: T? = null; private set

    fun lay(hop: (T) -> Boolean, tao: () -> T): T = synchronized(khoa) {
        ds.removeAll { !hop(it.t) }
        val s = if (ds.size < n) Slot(tao()).also { ds.add(it) }
        else ds.filter { it.t !== dangHien && it.t !== cho && it.t !== dangNhin && it.t !== dangMuon }.minBy { it.luc }
        s.luc = ++dem; s.t
    }

    fun dua(t: T, luc: Long = 0L) = synchronized(khoa) {
        ds.firstOrNull { it.t === dangHien }?.luc = ++dem          // tính từ lúc thôi hiện: khung vừa thay còn có thể đang được vẽ nốt
        dangHien = t; lucHien = luc; cho = t; khoa.notifyAll()
    }

    /** Chờ tới [ms] mili giây lấy hình mới nhất chưa nhận diện. */
    fun nhan(ms: Long): T? = synchronized(khoa) {
        if (cho == null) khoa.wait(ms)
        cho.also { cho = null; if (it != null) dangNhin = it }
    }

    /** 0.9.0: mượn hình đang hiện (kèm lúc hình về) để nhìn làn, không ai ghi đè cho tới khi [traLai]. */
    fun muon(): Pair<T, Long>? = synchronized(khoa) { dangMuon = dangHien; dangHien?.let { it to lucHien } }
    fun traLai() = synchronized(khoa) { dangMuon = null }

    fun xong(t: T) = synchronized(khoa) { if (dangNhin === t) dangNhin = null }
    fun xoa() = synchronized(khoa) { dangHien = null; cho = null }
}

/** Đổi hình YUV của camera sang điểm ảnh, đủ từng điểm (trước đây bỏ bớt hoặc nén JPEG lại nên mờ). Chia ba phần chạy song song. */
object Yuv {
    private val tho = Executors.newFixedThreadPool(2) { r -> Thread(r, "yuv").apply { isDaemon = true } }

    /** [ra]: điểm ảnh theo thứ tự byte R G B A, chép thẳng được vào Bitmap ARGB_8888. [cPix]: cách nhau giữa hai số màu cùng loại (1 hoặc 2). */
    fun doi(y: ByteBuffer, yRow: Int, u: ByteBuffer, v: ByteBuffer, cRow: Int, cPix: Int, w: Int, h: Int, ra: IntArray) {
        val m = h / 2 / 3 * 2
        val a = tho.submit(Callable { phan(y, yRow, u, v, cRow, cPix, w, 0, m, ra) })
        val b = tho.submit(Callable { phan(y, yRow, u, v, cRow, cPix, w, m, 2 * m, ra) })
        phan(y, yRow, u, v, cRow, cPix, w, 2 * m, h, ra)
        a.get(); b.get()
    }

    private fun phan(y0: ByteBuffer, yRow: Int, u0: ByteBuffer, v0: ByteBuffer, cRow: Int, cPix: Int, w: Int, tu: Int, den: Int, ra: IntArray) {
        val y = y0.duplicate(); val u = u0.duplicate(); val v = v0.duplicate()
        val yb = ByteArray(w); val nc = ((w + 1) / 2 - 1) * cPix + 1; val ub = ByteArray(nc); val vb = ByteArray(nc)
        for (j in tu until den) {
            y.position(j * yRow); y.get(yb)
            if (j % 2 == 0 || j == tu) { val o = j / 2 * cRow; u.position(o); u.get(ub); v.position(o); v.get(vb) }
            var o = j * w; var i = 0; var c = 0
            while (i < w) {
                val uu = (ub[c].toInt() and 255) - 128; val vv = (vb[c].toInt() and 255) - 128; c += cPix
                val dr = (359 * vv) shr 8; val dg = (88 * uu + 183 * vv) shr 8; val db = (454 * uu) shr 8
                ra[o++] = diem(yb[i++].toInt() and 255, dr, dg, db)
                if (i < w) ra[o++] = diem(yb[i++].toInt() and 255, dr, dg, db)
            }
        }
    }

    private fun kep(x: Int) = if (x < 0) 0 else if (x > 255) 255 else x
    private fun diem(y: Int, dr: Int, dg: Int, db: Int) = (255 shl 24) or (kep(y + db) shl 16) or (kep(y - dg) shl 8) or kep(y + dr)
}

/** Hình chỉ nằm ở một góc khung lớn: dải bên phải và dải trên (hoặc dưới) phẳng một màu trong khi phần còn lại có hình. */
fun chiPhuMotGoc(w: Int, h: Int, diem: (Int, Int) -> Int): Boolean {
    fun phang(x0: Int, x1: Int, y0: Int, y1: Int): Boolean { val m = diem(x0, y0); for (i in 0..15) for (j in 0..15) if (diem(x0 + (x1 - x0 - 1) * i / 15, y0 + (y1 - y0 - 1) * j / 15) != m) return false; return true }
    return phang(w * 3 / 4, w, 0, h) && (phang(0, w, 0, h / 4) || phang(0, w, h * 3 / 4, h)) && !phang(0, w / 2, h * 3 / 8, h * 5 / 8)
}
