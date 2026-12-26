package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.util.Random
import kotlin.concurrent.thread

/** 0.8.3: hình camera hiện ngay, không chờ nhận diện; đổi màu giữ nguyên độ nét. */
class KhungHinhTest {
    private class O { @Volatile var so = 0 }

    @Test fun hinhHienTheoCameraDuNhanDienCham() {
        val k = KhungHinh<O>(6); var nhin = 0; val het = java.util.concurrent.atomic.AtomicBoolean(); var sai = 0
        val t = thread { while (!het.get()) { val o = k.nhan(50) ?: continue; val a = o.so; Thread.sleep(60); if (o.so != a) sai++; nhin++; k.xong(o) } }
        val ganDay = ArrayDeque<O>(); var hien = 0
        for (i in 1..100) {
            val o = k.lay({ true }) { O() }
            assertFalse("ghi đè hình đang hiện hoặc vừa hiện", ganDay.any { it === o })
            o.so = i; k.dua(o); if (k.dangHien?.so == i) hien++
            ganDay.addLast(o); if (ganDay.size > 3) ganDay.removeFirst()
            Thread.sleep(10)
        }
        het.set(true); t.join()
        assertEquals("mọi hình đều được hiện", 100, hien)
        assertEquals("hình đang nhận diện bị ghi đè", 0, sai)
        assertTrue("nhận diện $nhin lần", nhin in 5..50)          // chậm hơn camera nhiều mà hình vẫn hiện đủ
    }

    @Test fun nhanDienLuonLayHinhMoiNhat() {
        val k = KhungHinh<O>(6)
        for (i in 1..4) { val o = k.lay({ true }) { O() }; o.so = i; k.dua(o) }
        assertEquals(4, k.nhan(1)!!.so); assertNull(k.nhan(1))
    }

    @Test fun doiCoHinhThiBoKhungCu() {
        val k = KhungHinh<O>(6); val a = k.lay({ true }) { O() }; k.dua(a)
        assertNotSame(a, k.lay({ it !== a }) { O() })
        k.xoa(); assertNull(k.dangHien); assertNull(k.nhan(1))
    }

    private fun mau(y: Int, u0: Int, v0: Int): Int { val u = u0 - 128; val v = v0 - 128
        val r = (y + ((359 * v) shr 8)).coerceIn(0, 255); val g = (y - ((88 * u + 183 * v) shr 8)).coerceIn(0, 255); val b = (y + ((454 * u) shr 8)).coerceIn(0, 255)
        return (255 shl 24) or (b shl 16) or (g shl 8) or r }

    /** Đủ từng điểm ảnh, không bỏ bớt, với cả hai kiểu xếp màu và dòng có phần đệm. */
    @Test fun doiMauDuTungDiemAnh() {
        val w = 1280; val h = 720; val rnd = Random(1)
        for (pix in intArrayOf(1, 2)) {
            val yr = w + 32; val cr = w / 2 * pix + 16
            val y = ByteArray(yr * h).also { rnd.nextBytes(it) }; val u = ByteArray(cr * h / 2).also { rnd.nextBytes(it) }; val v = ByteArray(cr * h / 2).also { rnd.nextBytes(it) }
            val ra = IntArray(w * h)
            Yuv.doi(ByteBuffer.wrap(y), yr, ByteBuffer.wrap(u), ByteBuffer.wrap(v), cr, pix, w, h, ra)
            for (j in 0 until h) for (i in 0 until w) {
                val c = j / 2 * cr + i / 2 * pix
                val m = mau(y[j * yr + i].toInt() and 255, u[c].toInt() and 255, v[c].toInt() and 255)
                if (ra[j * w + i] != m) fail("kiểu $pix, điểm $i,$j")
            }
        }
    }

    /** Mặt phẳng màu cuối của máy thật thường thiếu một byte ở dòng cuối: không được tràn. */
    @Test fun mangMauThieuByteCuoi() {
        val w = 64; val h = 32; val ra = IntArray(w * h)
        Yuv.doi(ByteBuffer.wrap(ByteArray(w * h) { 100 }), w, ByteBuffer.wrap(ByteArray(w * h / 2 - 1) { -128 }), ByteBuffer.wrap(ByteArray(w * h / 2 - 1) { -128 }), w, 2, w, h, ra)
        assertTrue(ra.all { it == mau(100, 128, 128) })
    }

    /** Màn hãng chỉ vẽ vào một góc của khung lớn: phần còn lại một màu phẳng thì phải nhận ra để xin lại khung nhỏ. */
    @Test fun nhanRaHinhChiPhuMotGoc() {
        val rnd = Random(2); val w = 1920; val h = 1080
        assertTrue(chiPhuMotGoc(w, h) { x, y -> if (x < 1280 && y >= 360) rnd.nextInt() else 0 })
        assertFalse(chiPhuMotGoc(w, h) { _, _ -> rnd.nextInt() })
        assertFalse("màn đen hẳn thì chưa kết luận", chiPhuMotGoc(w, h) { _, _ -> 0 })
    }
}
