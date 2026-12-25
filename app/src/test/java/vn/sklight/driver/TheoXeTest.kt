package vn.sklight.driver

import java.util.Random
import org.junit.Assert.*
import org.junit.Test

/** Xe phía trước thật thì báo, xe ngược chiều sắp lướt qua bên trái thì không (lỗi gặp trên xe 25/12/2026). */
class TheoXeTest {
    private val f = 579f; private val hy = 237f; private val cao = 1.3f; private val vp = 480f; private val lk = 1.75f / 1.3f

    /**
     * Dựng cảnh một xe rồi đếm số khung bị báo "Phanh". [d0] mét lúc đầu, [vx] tốc độ xe kia (km/h, âm = ngược chiều), [ngang] lệch tim làn (mét, âm = trái),
     * [lech] camera lệch hướng (độ), [cua] bán kính cua (mét, dương = cua phải, 0 = thẳng). Trả về (số khung báo, khoảng cách lúc báo đầu, -1 = không báo).
     */
    private fun canh(hat: Long, d0: Float, vx: Float, ngang: Float, lech: Float = 0f, cua: Float = 0f, minh: Float = 60f, kind: Int = 0, giay: Float = 6f): Pair<Int, Float> {
        val r = Random(hat); val theo = TheoXe(); var ms = 1000L; var n = 0; var dau = -1f; var mm = -1f; var ma = -1; val dt = 0.11f
        val min = Rules.minDist(minh, 40, 0, 2f); var d = d0; var i = 0
        while (i * dt < giay && d > 2.5f) {
            val x = ngang + d * Math.tan(Math.toRadians(lech.toDouble())).toFloat() + (if (cua == 0f) 0f else d * d / 2f / cua)
            val on = if (i % 2 == 1) 0.7f else 1.6f          // ô nhìn xa đo chính xác hơn toàn cảnh
            val day = hy + cao * f / d + r.nextGaussian().toFloat() * on; val tam = vp + x * f / d + r.nextGaussian().toFloat() * on; val w = (if (kind == 1) 0.8f else 1.8f) * f / d
            val duoi = maxOf(day - hy, 2.1f)
            val v = Vat(tam - w / 2, day - w * 0.85f, tam + w / 2, day, kind, cao * f / duoi, (tam - vp) / (lk * duoi) * 1.75f, true)
            theo.nhin(listOf(v), minh, ms); val l = theo.chon(listOf(v))
            mm = if (l == null) -1f else if (mm < 0f || l.ma != ma) l.dist else mm * 0.6f + l.dist * 0.4f; ma = l?.ma ?: -1
            if (Rules.level(mm, min) == 3) { n++; if (dau < 0) dau = d }
            d -= (minh - vx) / 3.6f * dt; ms += 110; i++
        }
        return n to dau
    }
    private fun lan(so: Int = 200, g: (Long) -> Pair<Int, Float>) = (1L..so).map(g)

    @Test fun xeNguocChieuLanBenCameraLechHuongThiKhongBao() {
        for (lech in listOf(0f, 1f, 2f, 3f)) for (vx in listOf(-40f, -60f)) {
            val b = lan { canh(it, 90f, vx, -3.2f, lech) }.count { it.first > 0 }
            assertTrue("lệch $lech độ, xe kia $vx: báo nhầm $b/200 lượt", b <= 6)
        }
    }
    @Test fun xeNguocChieuTrongCuaPhaiThiKhongBao() { val b = lan { canh(it, 90f, -50f, -3.2f, 0f, 350f) }.count { it.first > 0 }; assertTrue("báo nhầm $b/200", b <= 6) }
    @Test fun xeMayNguocChieuSatVachThiKhongBao() { val b = lan { canh(it, 80f, -40f, -2.4f, 1f, kind = 1) }.count { it.first > 0 }; assertTrue("báo nhầm $b/200", b <= 10) }

    @Test fun xeChayTruocCungLanQuaGanThiVanBao() { assertEquals(200, lan { canh(it, 22f, 58f, 0f, 1f) }.count { it.first > 5 }) }
    @Test fun xeDungYenGiuaLanThiBaoKhongTreQuaNuaGiay() {
        for (lech in listOf(-1f, 0f, 1f)) { val k = lan { canh(it, 70f, 0f, 0f, lech) }; assertTrue(k.all { it.second > 24f }) }          // mức tối thiểu ở 60 km/h là 35 m
    }
    @Test fun xeTatDauVaoTruocMuiThiBaoTrongNuaGiay() { assertTrue(lan { canh(it, 15f, 50f, 0.3f) }.all { it.second > 13f }) }
    @Test fun xeNguocChieuLanSangDungLanMinhThiVanBao() { val k = lan { canh(it, 90f, -50f, 0f) }; assertTrue("bỏ sót ${k.count { it.first == 0 }}/200", k.all { it.first > 0 }) }
    @Test fun nguoiBangNgangThiVanBao() { assertTrue(lan { canh(it, 40f, 0f, 0f, kind = 3) }.all { it.first > 0 }) }
    @Test fun khongThayNuaGiayThiBoVet() {
        val t = TheoXe(); fun v() = Vat(400f, 250f, 460f, 300f, 0, 12f, -1f, true)
        val a = v(); t.nhin(listOf(a), 60f, 0); val b = v(); t.nhin(listOf(b), 60f, 110); assertEquals(a.ma, b.ma)
        t.nhin(emptyList(), 60f, 900); val c = v(); t.nhin(listOf(c), 60f, 1000); assertNotEquals(a.ma, c.ma)
    }
}
