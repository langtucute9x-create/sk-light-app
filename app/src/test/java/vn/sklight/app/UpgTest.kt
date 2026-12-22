package vn.sklight.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Kiểm bước kiểm tệp .upg trước khi nạp (1.4.263). Tệp mẫu dựng bằng đúng cách đóng gói của can-tools/upgtool.py. */
class UpgTest {
    // ---- đóng gói tệp mẫu (chỉ dùng trong kiểm thử) ----
    private fun enc(u: ByteArray): ByteArray {
        val m = u.sumOf { Integer.bitCount(it.toInt() and 0xFF) } and 0x7F
        val s = (0 until 7).filter { m shr it and 1 == 1 } + 7
        val p = IntArray(8) { it }
        for (i in 0 until s.size - 1) p[s[i]] = s[i + 1]
        p[7] = s[0]
        return ByteArray(u.size) { i ->
            val x = u[i].toInt() and 0xFF
            var z = 0
            for (j in 0 until 8) if (x shr j and 1 == 1) z = z or (1 shl p[j])
            ((0x17 - z) and 0xFF).toByte()
        }
    }
    private fun pack(body: ByteArray, c: Int = 0xA0): ByteArray {
        val info = body.copyOfRange(0x1820, 0x1860)
        val h = IntArray(8)
        h[1] = body.size shr 16 and 0xFF; h[2] = body.size shr 8 and 0xFF; h[3] = body.size and 0xFF
        val sum = body.sumOf { (it.toInt() and 0xFF).toLong() } and 0xFFFFFFFFL
        for (i in 0 until 4) h[4 + i] = (sum shr (24 - 8 * i)).toInt() and 0xFF
        val hu = ByteArray(128)
        var chk = 0
        for (i in 0 until 8) { val v = (h[i] + c) and 0xFF; hu[0x20 + i] = v.toByte(); chk += v }
        chk += info.sumOf { it.toInt() and 0xFF }
        hu[0x28] = c.toByte(); hu[0x29] = ((chk and 0xFF) + c).toByte()
        for (i in 0 until 64) hu[0x40 + i] = ((info[i].toInt() and 0xFF) + c).toByte()
        var out = enc(hu)
        var i = 0
        while (i < body.size) { out += enc(body.copyOfRange(i, minOf(i + 64, body.size))); i += 64 }
        return out
    }
    private fun body(n: Int, model: String = "N12-ZHQ5-U-13"): ByteArray {
        val b = ByteArray(n) { (it * 31 + 7).toByte() }
        model.toByteArray().copyInto(b, 6145)
        return b
    }
    private val good = pack(body(8000))

    @Test fun tepDungThiQua() { assertNull(Upg.problem(good, "N12-ZHQ5-U-13")) }

    @Test fun docDuocMaDongTrongTep() { assertEquals("N12-ZHQ5-U-13", Upg.model(good)) }

    @Test fun tepThatV6bQua() {
        val f = File("../docs/can-fw/mg5-v6b.upg").readBytes()
        assertNull(Upg.problem(f, "N12-ZHQ5-U-13"))
        assertEquals("N12-ZHQ5-U-13", Upg.model(f))
    }

    @Test fun thanLeByteBiChan() {
        val p = Upg.problem(pack(body(8002)), "N12-ZHQ5-U-13")
        assertNotNull(p); assertTrue(p!!, p.contains("chia hết cho 4"))
    }

    @Test fun tepBiCatBiChan() { assertNotNull(Upg.problem(good.copyOf(good.size - 4), "N12-ZHQ5-U-13")) }

    @Test fun tepHongMotByteBiChan() {
        val d = good.copyOf(); d[128 + 3000] = (d[128 + 3000] + 1).toByte()
        assertNotNull(Upg.problem(d, "N12-ZHQ5-U-13"))
    }

    @Test fun tepKhongPhaiUpgBiChan() { assertNotNull(Upg.problem(ByteArray(9000) { (it * 7).toByte() }, "")) }

    @Test fun tepQuaNganBiChan() { assertNotNull(Upg.problem(ByteArray(100), "")) }

    @Test fun khacDongHopBiChan() {
        val p = Upg.problem(good, "N12-ZHQ5-T-11")
        assertNotNull(p); assertTrue(p!!, p.contains("N12-ZHQ5-U-13") && p.contains("N12-ZHQ5-T-11"))
    }

    @Test fun cungDongKhacSoVanQua() { assertNull(Upg.problem(good, "N05-ZHQ5-U-13")) }

    @Test fun chuaDocDuocMaCanVanChoNap() { assertNull(Upg.problem(good, "")) }      // hộp kẹt ở bộ nạp không báo Mã CAN: vẫn phải cứu được

    @Test fun maCanLaKhongSoDuocThiKhongChan() { assertNull(Upg.problem(good, "No")) }

    @Test fun dangNapThiGiuTrangNangCap() {
        assertTrue(Upg.keepPage(17, true))
        assertFalse(Upg.keepPage(17, false))
        assertFalse(Upg.keepPage(9, true))
    }

    @Test fun dangNapThiVuotTatAppKhongNgat() {
        assertFalse(Upg.stopOnSwipe(bgAlways = false, flashing = true))
        assertTrue(Upg.stopOnSwipe(bgAlways = false, flashing = false))
        assertFalse(Upg.stopOnSwipe(bgAlways = true, flashing = false))
    }
}
