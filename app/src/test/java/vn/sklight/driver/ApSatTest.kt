package vn.sklight.driver

import java.util.Random
import org.junit.Assert.*
import org.junit.Test

/** Chênh lệch tốc độ với xe phía trước và báo sớm khi đang áp sát nhanh (0.8.5). */
class ApSatTest {
    private val f = 920f; private val hy = 540f; private val cao = 1.3f; private val vp = 960f; private val lk = 1.75f / 1.3f
    private class Luc(val t: Float, val d: Float, val toi: Float, val v: Vat)

    /**
     * Chạy [giay] giây sau một xe: [d0] mét lúc đầu, [vx] tốc độ xe kia (km/h, âm = ngược chiều), từ giây [phanhLuc] nó giảm tốc [phanh] m/s2 tới khi dừng.
     * Khung hình rung: bề ngang 3% và 1 điểm ảnh, đáy 1,6 điểm ảnh. Trả về mọi lần nhìn có chọn xe đó làm xe phía trước.
     */
    private fun canh(hat: Long, d0: Float, vx: Float, minh: Float = 60f, ngang: Float = 0f, lech: Float = 0f, cua: Float = 0f, phanh: Float = 0f, phanhLuc: Float = 0f, giay: Float = 8f, dt: Float = 0.2f): List<Luc> {
        val r = Random(hat); val theo = TheoXe(); var ms = 1000L; var d = d0; var v = vx / 3.6f; var t = 0f; val ra = ArrayList<Luc>()
        fun g() = r.nextGaussian().toFloat()
        while (t < giay && d > 2.5f) {
            val x = ngang + d * Math.tan(Math.toRadians(lech.toDouble())).toFloat() + (if (cua == 0f) 0f else d * d / 2f / cua)
            val w = 1.8f * f / d * (1f + 0.03f * g()) + g(); val day = hy + cao * f / d + 1.6f * g(); val tam = vp + x * f / d + 1.6f * g()
            val dist = metXa(day, hy, hy, w, cao, f)
            val vat = Vat(tam - w / 2, day - w * 0.85f, tam + w / 2, day, 0, dist, (tam - vp) / (lk * cao * f / dist) * 1.75f, true)
            theo.nhin(listOf(vat), minh, ms); theo.chon(listOf(vat))?.let { ra.add(Luc(t, d, minh / 3.6f - v, it)) }
            if (t >= phanhLuc && phanh > 0f) v = maxOf(0f, v - phanh * dt)
            d -= (minh / 3.6f - v) * dt; t += dt; ms += (dt * 1000).toLong()
        }
        return ra
    }
    private fun dem(n: Int = 200, g: (Long) -> Boolean) = (1L..n).count(g)

    @Test fun doDungChenhLechTocDo() {
        val sai = (1L..200L).flatMap { canh(it, 45f, 40f, giay = 5f) }.filter { it.t > 2.5f && !it.v.toi.isNaN() }.map { kotlin.math.abs(it.v.toi - it.toi) * 3.6f }.sorted()
        assertTrue("có số quá ít: ${sai.size}", sai.size > 1500)
        assertTrue("lệch giữa ${sai[sai.size / 2]} km/h, 90% dưới ${sai[sai.size * 9 / 10]}", sai[sai.size / 2] < 3f && sai[sai.size * 9 / 10] < 8f)
    }
    @Test fun xeTruocChayNhanhHonThiSoAm() {
        val c = canh(1, 15f, 55f, minh = 40f, giay = 4f).last { !it.v.toi.isNaN() }; assertTrue("${c.v.toi}", c.v.toi < -2f)
    }
    /** Số mét thật lúc luật khoảng cách báo "Phanh" (60 km/h: dưới 35 m) và lúc báo áp sát, đã xếp tăng dần qua 200 lượt. */
    private fun soLuat(g: (Long) -> List<Luc>): Pair<List<Float>, List<Float>> { val k = (1L..200L).map(g)
        return k.map { c -> c.firstOrNull { it.v.loc < 35f }?.d ?: -1f }.sorted() to k.map { c -> c.firstOrNull { it.v.apSat == 3 }?.d ?: -1f }.sorted() }
    @Test fun gapXeDungYenThiBaoSomHonLuatKhoangCach() {
        for (dt in listOf(0.1f, 0.2f, 0.25f)) { val (cu, moi) = soLuat { canh(it, 90f, 0f, dt = dt) }
            println("xe đứng yên, ${1 / dt} hình/s: luật cũ ${cu[10]} / ${cu[100]}, áp sát ${moi[10]} / ${moi[100]} / ${moi[199]}")
            assertTrue("$dt: cũ ${cu[100]}, mới ${moi[100]}", moi[100] > cu[100] + 8f && moi[10] > cu[10]); assertTrue("quá sớm ${moi[194]}", moi[194] < 65f) }
    }
    @Test fun xeTruocOXaPhanhGapThiBaoSomHonLuatKhoangCach() {
        for (dt in listOf(0.1f, 0.2f, 0.25f)) { val (cu, moi) = soLuat { canh(it, 70f, 60f, phanh = 7f, phanhLuc = 2f, dt = dt, giay = 12f) }
            println("xe trước phanh từ 70 m, ${1 / dt} hình/s: luật cũ ${cu[10]} / ${cu[100]}, áp sát ${moi[10]} / ${moi[100]} / ${moi[199]}")
            assertTrue("$dt: cũ ${cu[100]}, mới ${moi[100]}", moi[100] > cu[100] + 5f) }
    }
    @Test fun chayDeuNhauThiKhongBaoApSat() {
        for (d in listOf(20f, 40f, 60f)) { val k = dem { h -> canh(h, d, 60f, giay = 20f).any { it.v.apSat > 0 } }; assertTrue("cách $d m báo nhầm $k/200", k <= 4) }
    }
    @Test fun lenGanTuTuThiKhongBaoApSat() { val k = dem { h -> canh(h, 60f, 52f, giay = 10f).any { it.v.apSat > 0 } }; assertTrue("báo nhầm $k/200", k <= 4) }
    @Test fun xeNguocChieuVaXeDoLanBenThiKhongBaoApSat() {
        for (lech in listOf(0f, 1f, 2f)) { val k = dem { h -> canh(h, 90f, -50f, ngang = -3.2f, lech = lech).any { it.v.apSat > 0 } }; assertTrue("ngược chiều lệch $lech: $k/200", k <= 6) }
        for (lech in listOf(-1f, 0f, 1f)) { val k = dem { h -> canh(h, 90f, 0f, minh = 50f, ngang = 3f, lech = lech).any { it.v.apSat > 0 } }; assertTrue("xe đỗ lệch $lech: $k/200", k <= 6) }
        val k = dem { h -> canh(h, 80f, 0f, minh = 50f, ngang = 3f, cua = -600f).any { it.v.apSat > 0 } }; assertTrue("xe đỗ trong cua: $k/200", k <= 10)
    }
    @Test fun gopMucBao() {
        assertEquals("còn xa mà áp sát nhanh", 3, gopMuc(1, 3)); assertEquals(2, gopMuc(1, 2)); assertEquals("quá gần thì giữ nguyên", 3, gopMuc(3, 0)); assertEquals(3, gopMuc(2, 3))
        assertEquals("không có xe hoặc đang lùi", 0, gopMuc(0, 3)); assertEquals("chưa đủ tốc độ cảnh báo", 4, gopMuc(4, 3))
    }
    @Test fun chuChenhTocDo() {
        assertEquals("gần lại 22 km/h", chuChenh(22f / 3.6f)); assertEquals("xa dần 5 km/h", chuChenh(-5f / 3.6f)); assertEquals("đi đều", chuChenh(0.5f)); assertEquals("đi đều", chuChenh(-0.5f)); assertNull(chuChenh(Float.NaN))
    }
    @Test fun tocDoXeTruoc() {
        assertEquals(42, kmhXeTruoc(64f, 22f / 3.6f)); assertEquals("không ra số âm", 0, kmhXeTruoc(30f, 9f))
        assertNull(kmhXeTruoc(-1f, 2f)); assertNull(kmhXeTruoc(50f, Float.NaN)); assertNull("xe ngược chiều", kmhXeTruoc(50f, 25f))
    }
}
