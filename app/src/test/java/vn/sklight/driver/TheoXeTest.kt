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
        val r = Random(hat); val theo = TheoXe(); var ms = 1000L; var n = 0; var dau = -1f; var mm: Float; val dt = 0.11f
        val min = Rules.minDist(minh, 40, 0, 2f); var d = d0; var i = 0
        while (i * dt < giay && d > 2.5f) {
            val x = ngang + d * Math.tan(Math.toRadians(lech.toDouble())).toFloat() + (if (cua == 0f) 0f else d * d / 2f / cua)
            val on = if (i % 2 == 1) 0.7f else 1.6f          // ô nhìn xa đo chính xác hơn toàn cảnh
            val day = hy + cao * f / d + r.nextGaussian().toFloat() * on; val tam = vp + x * f / d + r.nextGaussian().toFloat() * on; val w = (if (kind == 1) 0.8f else 1.8f) * f / d
            val duoi = maxOf(day - hy, 2.1f)
            val v = Vat(tam - w / 2, day - w * 0.85f, tam + w / 2, day, kind, cao * f / duoi, (tam - vp) / (lk * duoi) * 1.75f, true)
            theo.nhin(listOf(v), minh, ms); val l = theo.chon(listOf(v))
            mm = l?.loc ?: -1f
            if (Rules.level(mm, min) >= 2) { n++; if (dau < 0) dau = d }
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
    /** Cảnh trong video 25/12: đứng yên sau một xe, máy nhận diện 3 hình mỗi giây, khung lúc đúng lúc kéo dài, tên lúc ô tô lúc xe tải, có lần không thấy. */
    @Test fun dungYenSauMotXeThiSoMetVaTenXeKhongNhay() {
        var saiTen = 0; var troi = 0
        for (hat in 1L..100L) {
            val r = Random(hat); val t = TheoXe(); val met = ArrayList<Float>(); val ten = ArrayList<String>(); var mat = 0; val ma = HashSet<Int>(); var cu: Vat? = null
            for (i in 0..60) {
                val ms = 330L * i; var ds = emptyList<Vat>()
                val toan = i % 2 == 0; val thay = r.nextFloat() > 0.1f
                if (toan && thay) { val d = if (r.nextFloat() < 0.2f) 6f else 4f + r.nextGaussian().toFloat() * 0.3f; val b = hy + cao * f / d
                    cu = Vat(vp - 90f, 200f, vp + 90f, b, 0, d, 0f, true, if (r.nextFloat() < 0.3f) "truck" else "car", 0.6f) } 
                cu?.let { ds = listOf(if (toan && thay) it else Vat(it.l, it.t, it.r, it.b, 0, it.dist, it.x, false, it.ten, it.diem)) }
                if (toan && !thay) { ds = emptyList(); cu = null }
                t.nhin(ds, 0f, ms); val l = t.chon(ds)
                if (i > 12) { if (l == null) mat++ else { met.add(l.loc); if (ten.lastOrNull() != l.tenChac) ten.add(l.tenChac); ma.add(l.ma) } }
            }
            assertEquals("lượt $hat mất xe", 0, mat); assertEquals("lượt $hat đổi xe", 1, ma.size)
            assertTrue("lượt $hat nhảy", met.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) < 0.6f })
            val sau = met.drop(8); if (sau.max() - sau.min() >= 1.2f) troi++          // sau khoảng 7 giây thì đứng hẳn
            if (ten.size > 2 || ten.last() != "car") saiTen++          // mới thấy vài hình có thể nhầm, sau đó không đổi qua đổi lại
        }
        println("sai tên $saiTen/100, số mét còn trôi $troi/100"); assertTrue("sai tên $saiTen/100", saiTen <= 3); assertTrue("còn trôi $troi/100", troi <= 3)
    }
    @Test fun xeTruocChayDiThiSoMetTangTheo() {
        val t = TheoXe(); var l: Vat? = null
        for (i in 0..40) { val d = if (i < 15) 4f else 4f + (i - 15) * 0.4f; val b = hy + cao * f / d; val w = 0.9f * f / d; val v = Vat(vp - w, b - 1.6f * w, vp + w, b, 0, d, 0f, true); t.nhin(listOf(v), 0f, 200L * i); l = t.chon(listOf(v)) }
        assertTrue("đo ${l!!.loc}, thật 14", l!!.loc > 11f)
    }
    @Test fun giuXeDangTheoNhungNhuongVatGanHonRo() {
        val t = TheoXe(); fun v(x: Float, d: Float, k: Int = 0) = Vat(400f + x, 250f, 480f + x, 330f, k, d, 0f, true)
        var a = 0; for (i in 0..9) { val ds = listOf(v(0f, 10f), v(200f, if (i < 5) 11f else 9.6f)); t.nhin(ds, 40f, 110L * i); val l = t.chon(ds); if (i == 9) { assertSame(ds[0], l); a = l!!.ma } }
        for (i in 10..15) { val ds = listOf(v(0f, 10f), v(-200f, 5f, 3)); t.nhin(ds, 40f, 110L * i); val l = t.chon(ds); if (i == 15) { assertSame(ds[1], l); assertNotEquals(a, l!!.ma) } }
    }
    @Test fun gopKhungTrungCuaMotXeGiuXeMayBenCanh() {
        assertTrue(cungXe(300f, 610f, 435f, 735f, 320f, 612f, 428f, 668f))          // cả xe và nửa trên (video, giây 3,8)
        assertTrue(cungXe(15f, 40f, 205f, 160f, 40f, 75f, 200f, 158f))          // "xe tải" trùm lên ô tô (giây 0,2)
        assertFalse(cungXe(300f, 610f, 435f, 735f, 295f, 625f, 335f, 680f))          // xe máy đứng cạnh
        assertFalse(cungXe(0f, 0f, 50f, 50f, 60f, 0f, 110f, 50f))
    }
    @Test fun xeSatBiONhinXaCatThiBo() { assertTrue(biCat(60f, 300f, 206f, 426f, 213f)); assertFalse(biCat(60f, 300f, 150f, 426f, 213f)); assertTrue(biCat(3f, 200f, 150f, 426f, 213f)) }
    /** Đo trên hình trong video 25/12 (đổi về hình cao 1080): chân trời đã căn 551, thật 610, đáy xe 655, xe rộng 62. */
    @Test fun xeOXaKhongBiBaoGanKhiChanTroiCanLech() {
        val f = 920f; assertTrue("cách cũ", Rules.distance(1.3f, f, 655f - 551f) < 12f)
        assertEquals("theo bề ngang", 26.7f, metXa(655f, 551f, -1f, 62f, 1.3f, f), 0.5f)
        assertEquals("theo chân trời đã học", 26.6f, metXa(655f, 551f, 610f, -1f, 1.3f, f), 0.8f)
    }
    @Test fun xeGanGiuDungSoDaCanLucDo() {
        val f = 920f; val d = 6f; val day = 551f + 1.3f * f / d
        assertEquals(d, metXa(day, 551f, 610f, 1.8f * f / d, 1.3f, f), 0.01f); assertEquals(d, metXa(day, 551f, -1f, -1f, 1.3f, f), 0.01f)
        assertEquals("vật khác ở gần", d, metXa(day, 551f, 610f, -1f, 1.3f, f), 1f)
    }
    @Test fun chayMotLucThiTuTimRaChanTroiDung() {
        for (hat in 1L..50L) { val r = Random(hat); val c = CanLai(); val f = 920f
            for (i in 0..60) { val d = 12f + r.nextFloat() * 50f; val ngang = 1.8f + r.nextGaussian().toFloat() * 0.1f; val chui = r.nextGaussian().toFloat() * 4f
                val rong = ngang * f / d + r.nextGaussian().toFloat() * 2f; val day = 610f + chui + 1.3f * f / d + r.nextGaussian().toFloat() * 2f
                c.them(Rules.horizonFromCar(day, rong, 1.3f) / 1080f, rong / 1920f, 551f / 1080f, 250L * i) }
            assertEquals("lượt $hat", 610f / 1080f, c.hz, 0.006f) }
        val c = CanLai(); for (i in 0..60) c.them(0.5f, 0.3f, 0.5f, 250L * i); assertEquals("xe sát thì không học", -1f, c.hz, 0f)
    }
    @Test fun dungYenThiKhongNhaySangXeDoLanBen() {
        val t = TheoXe(); val r = Random(3); val ma = HashSet<Int>(); fun xe(x: Float, d: Float, tam: Float) = Vat(tam - 250f, 340f, tam + 250f, 600f, 0, d, x, true)
        for (i in 0..40) { val ds = ArrayList<Vat>(); if (i % 4 != 3) ds.add(xe(0.1f, 5f + r.nextFloat(), 960f)); ds.add(xe(1.5f, 2.7f, 1600f)); if (i < 3) ds.removeAt(ds.size - 1)
            t.nhin(ds, 0f, 330L * i); t.chon(ds)?.let { ma.add(it.ma); assertTrue(it.x < 1f) } }
        assertEquals(1, ma.size)
    }
    @Test fun gamXeToiThiTinBeNgangKhiCham() {
        assertEquals(4.1f, metCham(12.5f, 510f, 2.2f, 0.1f, 0f, 1158f), 0.1f)
        assertEquals("đang chạy nhanh: có thể là xe đi ngang", 12.5f, metCham(12.5f, 510f, 2.2f, 0.1f, 50f, 1158f), 0f)
        assertEquals("số gần đúng thì giữ", 4.5f, metCham(4.5f, 510f, 1.2f, 0f, 0f, 1158f), 0f)
    }
    /** Khung đọc được khi phát lại video: xe thật và khung "xe tải" trùm cả cảnh, xen kẽ nhau. */
    @Test fun khungXeTaiTrumCaCanhThiBo() {
        val t = TheoXe(); fun xe() = Vat(721f, 339f, 1244f, 558f, 0, 4f, 0.1f, true, be = 1.8f)
        fun gia() = Vat(280f, 237f, 1849f, 1021f, 0, 2.6f, 0.2f, true, "truck", 0.5f, be = 3.5f)
        for (i in 0..30) { val ds = when (i % 3) { 0 -> listOf(xe()); 1 -> listOf(gia()); else -> listOf(gia(), xe()) }; t.nhin(ds, 0f, 300L * i); val l = t.chon(ds)
            if (i > 3) { assertEquals("lần $i", 4f, l!!.loc, 0.2f); assertEquals("car", l.tenChac) } }
        val t3 = TheoXe(); for (i in 0..5) { val ds = listOf(gia()); t3.nhin(ds, 0f, 300L * i); assertNull("khung ma đứng một mình lúc xe đỗ", t3.chon(ds)) }
        val t2 = TheoXe(); var l: Vat? = null; for (i in 0..5) { val ds = listOf(Vat(280f, 237f, 1849f, 1021f, 0, 1.9f, 0.2f, true, "truck", 0.5f, be = 2.5f)); t2.nhin(ds, 50f, 300L * i); l = t2.chon(ds) }
        assertEquals("xe tải thật vẫn báo", "truck", l!!.tenChac)
    }
    /** Chạy một vật qua [so] lần nhìn, 4 lần mỗi giây: tên và số mét của từng lần do [g] cho; trả về vật đang được chọn ở mỗi lần. */
    private fun chuoi(so: Int, kmh: Float, g: (Int) -> List<Vat>): List<Vat?> { val t = TheoXe(); return (0 until so).map { val ds = g(it); t.nhin(ds, kmh, 220L * it); t.chon(ds) } }
    private fun vatO(d: Float, kind: Int, ten: String, rong: Float, cao1: Float, diem: Float = 0.5f): Vat { val b = hy + cao * f / d; return Vat(vp - rong * f / d / 2, b - cao1 * f / d, vp + rong * f / d / 2, b, kind, d, 0f, true, ten, diem) }

    @Test fun xeBanTaiVaOToConNhinTuSauKhongPhaiXeTai() {
        assertEquals("car", suaTen("truck", 97f, 105f, 9f, true, false, f)); assertEquals("car", suaTen("bus", 100f, 85f, 20f, true, false, f))
        assertEquals("truck", suaTen("truck", 100f, 140f, 15f, true, false, f)); assertEquals("bus", suaTen("bus", 100f, 128f, 15f, true, false, f))
        assertEquals("xe tải nhìn chéo ở làn bên: dài hơn cao nhưng cao trên 2,1 m", "truck", suaTen("truck", 200f, 100f, 20f, false, false, f))
        assertEquals("ô tô con làn bên", "car", suaTen("truck", 90f, 45f, 20f, false, false, f))
        assertEquals("bị cắt thì giữ tên", "truck", suaTen("truck", 97f, 60f, 5f, true, true, f)); assertEquals("person", suaTen("person", 20f, 60f, 9f, true, false, f))
    }
    @Test fun oToMotLanBiGoiLaXeMayThiVanLaOTo() {
        val k = chuoi(30, 50f) { listOf(if (it % 6 == 5) vatO(10f, 1, "motorcycle", 1.8f, 1.8f) else vatO(10f, 0, "car", 1.8f, 1.8f)) }
        assertTrue(k.drop(4).all { it != null && it.tenChac == "car" && it.loai == 0 })
    }
    @Test fun nguoiDiXeMayChiThayNguoiMaChayCungXeMinhThiLaXeMay() {
        val r = Random(5); val k = chuoi(24, 45f) { listOf(vatO(14f + r.nextGaussian().toFloat() * 0.7f, 3, "person", 0.7f, 1.6f)) }
        assertTrue(k.drop(10).all { it != null && it.loai == 1 && it.tenChac == "motorcycle" })
    }
    @Test fun thinhThoangThayChiecXeThiNguoiDoLaXeMay() {
        val k = chuoi(20, 0f) { listOf(if (it % 4 == 1) vatO(9f, 1, "motorcycle", 0.8f, 1.7f) else vatO(9f, 3, "person", 0.7f, 1.6f)) }
        assertTrue(k.drop(3).all { it != null && it.tenChac == "motorcycle" })
    }
    @Test fun nguoiDiBoThiVanLaNguoi() {
        for (hat in 1L..100L) { val r = Random(hat); val k = chuoi(14, 40f) { listOf(vatO(45f - 40 / 3.6f * 0.22f * it + r.nextGaussian().toFloat() * 0.5f, 3, "person", 0.6f, 1.7f)) }; assertTrue("lượt $hat", k.drop(2).all { it != null && it.loai == 3 && it.tenChac == "person" }) }
        val yen = chuoi(20, 0f) { listOf(vatO(8f, 3, "person", 0.6f, 1.7f)) }; assertTrue(yen.drop(2).all { it!!.loai == 3 })
    }
    @Test fun khongThayNuaGiayThiBoVet() {
        val t = TheoXe(); fun v() = Vat(400f, 250f, 460f, 300f, 0, 12f, -1f, true)
        val a = v(); t.nhin(listOf(a), 60f, 0); val b = v(); t.nhin(listOf(b), 60f, 110); assertEquals(a.ma, b.ma)
        t.nhin(emptyList(), 60f, 900); val c = v(); t.nhin(listOf(c), 60f, 1000); assertNotEquals(a.ma, c.ma)
    }
}
