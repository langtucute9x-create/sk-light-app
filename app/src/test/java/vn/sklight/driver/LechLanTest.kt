package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test

/** Cảnh báo lệch làn và xe đi sát bên cạnh (0.9.5). */
class LechLanTest {
    /** Làn rộng [rong], tim xe lệch khỏi tim làn [lech] mét (dương = sang phải). */
    private fun ket(lech: Float, luc: Long, rong: Float = 3.5f, pT: Float = 0.9f, pP: Float = 0.9f): KetLan {
        val a = FloatArray(66); val b = FloatArray(66); for (i in 0..32) { a[2 * i] = -rong / 2 - lech; b[2 * i] = rong / 2 - lech; a[2 * i + 1] = 1.2f; b[2 * i + 1] = 1.2f }
        return KetLan(a, b, pT, pP, 16f, 0f, 0f, 0f, luc)
    }
    /** Chạy [giay] giây, [nhip] ms một lần nhìn; trả về các lần báo (giây, bên). */
    private fun chay(giay: Float, nhip: Long = 300, kmh: Float = 60f, tu: Int = 50, xi: (Float) -> Int = { 0 }, rong: Float = 3.5f, p: Float = 0.9f, lech: (Float) -> Float): List<Pair<Float, Int>> {
        val m = LechLan(); val ra = ArrayList<Pair<Float, Int>>(); var t = 10_000L
        while (t < 10_000 + giay * 1000) { val g = (t - 10_000) / 1000f; val b = m.nhin(ket(lech(g), t - 120, rong, p, p), kmh, tu, xi(g), t); if (m.vua) ra.add(g to b); t += nhip }
        return ra
    }
    /** Đi giữa làn 10 giây rồi trôi [v] m/s; sang nửa làn thì mô hình nhận làn mới. */
    private fun troi(v: Float) = { g: Float -> val x = maxOf(0f, g - 10f) * v; val y = if (kotlin.math.abs(x) > 1.75f) x - 3.5f * kotlin.math.sign(x) else x; if (kotlin.math.abs(x) > 3.5f) 0f else y }

    @Test fun troiSangPhaiBaoMotLanQuanhLucChamVach() {
        for (nhip in longArrayOf(200, 400, 1000)) { val r = chay(21f, nhip, lech = troi(0.4f)); assertEquals("nhịp $nhip $r", 1, r.size); assertEquals(2, r[0].second)
            assertTrue("$nhip ${r[0].first}", r[0].first in 10.9f..13.2f) }          // hông chạm vạch ở giây 12,07
    }
    @Test fun troiSangTraiBaoTrai() { val r = chay(19f, lech = troi(-0.5f)); assertEquals(listOf(1), r.map { it.second }) }
    @Test fun diGiuaLanLacNheKhongBao() { assertTrue(chay(60f, lech = { 0.35f * kotlin.math.sin(it * 0.9f) }).isEmpty()) }
    @Test fun soDoRungKhongBao() { val r = java.util.Random(5); assertTrue(chay(120f, lech = { 0.2f + 0.08f * r.nextGaussian().toFloat() }).isEmpty()) }
    @Test fun nhichChamToiGanVachRoiGiuNguyenThiKhongBao() { assertTrue(chay(30f, lech = { minOf(0.7f, it * 0.05f) }).isEmpty()) }
    /** Mô hình thu nhỏ mọi số mét còn 70% (làn 3,3 m thấy thành 2,3 m, như video cầu): vẫn báo đúng lúc và không báo khi đi giữa làn. */
    @Test fun moHinhThayLanHepHonThatVanBaoDung() {
        val r = chay(6.5f, rong = 2.31f, lech = { maxOf(0f, it - 3f) * 0.4f * 0.7f }); assertEquals(listOf(2), r.map { it.second }); assertTrue("$r", r[0].first in 3.6f..5.4f)          // chạm vạch ở giây 4,83
        assertTrue(chay(60f, rong = 2.31f, lech = { 0.2f * kotlin.math.sin(it * 0.9f) }).isEmpty())
    }
    /** Vạch khuất nửa giây rồi hiện lại ở chỗ khác hẳn: là làn khác, không phải xe trôi. */
    @Test fun vachKhuatRoiHienOChoKhacKhongBao() {
        val m = LechLan(); var t = 10_000L; var n = 0
        for (i in 0..80) { val mo = i in 50..51; m.nhin(ket(if (i < 50) -0.9f else 0.9f, t - 100, 3.5f, if (mo) 0.2f else 0.9f, if (mo) 0.2f else 0.9f), 60f, 50, 0, t); if (m.vua && i > 12) n++; t += 250 }
        assertEquals(0, n)
    }
    @Test fun diSatVachSoDoRungKhongBao() { val r = java.util.Random(7); assertTrue(chay(120f, lech = { minOf(0.72f, it * 0.06f) + 0.04f * r.nextGaussian().toFloat() }).size <= 1) }
    @Test fun batXiNhanThiThoi() { assertTrue(chay(19f, xi = { if (it in 9f..14f) 2 else 0 }, lech = troi(0.5f)).isEmpty()) }
    @Test fun denKhanCapThiThoi() { assertTrue(chay(19f, xi = { 3 }, lech = troi(0.5f)).isEmpty()) }
    @Test fun diChamHoacTatThiThoi() { assertTrue(chay(19f, kmh = 45f, lech = troi(0.5f)).isEmpty()); assertTrue(chay(19f, tu = 0, lech = troi(0.5f)).isEmpty()) }
    @Test fun lanHepHoacVachMoThiThoi() { assertTrue(chay(9f, rong = 1.95f, lech = { minOf(0.3f, it * 0.1f) }).isEmpty()); assertTrue(chay(19f, p = 0.4f, lech = troi(0.5f)).isEmpty()) }
    @Test fun lechHaiLanCachNhauThiBaoHaiLan() { assertEquals(2, chay(26f, lech = { val x = it % 13f; if (x < 3f) 0f else if (x < 5.2f) (x - 3f) * 0.45f else maxOf(0f, 1f - (x - 5.2f) * 0.5f) }).size) }

    private fun xe(l: Float, r: Float, x: Float, be: Float, canh: Boolean, d: Float = 2.6f) = Vat(l, 450f, r, 965f, 0, d, x, true, "car", 0.7f, canh, be, canh)
    private fun chon(ds: List<Vat>): Vat? { val t = TheoXe(); var k: Vat? = null; ds.forEachIndexed { i, v -> t.nhin(listOf(v), 45f, 200L * i); k = t.chon(listOf(v)) }; return k }
    /** Số đo thật trong video ban ngày: xe con vượt bên phải, bị mép hình cắt, từng bị báo PHANH. */
    @Test fun xeDiSatBenCanhKhongPhaiXeTruoc() { assertNull(chon(List(10) { xe(1260f + 12 * it, 1919f, 1.5f, 1.3f, true) })) }
    /** Tiến sát xe trước mũi tới khi khung bị cắt một bên thì vẫn phải giữ. */
    @Test fun xeTruocMuiBiCatMotBenVanGiu() { assertNotNull(chon(List(6) { xe(700f, 1500f, 0.3f, 1.8f, false, 3f) } + List(6) { xe(980f, 1910f, 1.0f, 1.5f, true) })) }
    @Test fun xeTrumQuaTimDuongVanLaXeTruoc() { assertNotNull(chon(List(8) { xe(756f, 1886f, 0.7f, 2.4f, true) })) }
}
