package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** 0.9.0: hai dải xanh bám làn. Phần tính, không cần mô hình. */
class NhanLanTest {
    private fun s(p: Float) = kotlin.math.ln(p / (1 - p))
    /** Đầu ra giả của mô hình: vạch trái ở [t] mét, phải ở [p] mét, cong [c]·x². */
    private fun ra(t: Float, p: Float, c: Float = 0f, v: Float = 20f, xs: Float = 0.9f, yaw: Float = 0f, vy: Float = 0f, vz: Float = 0f): FloatArray {
        val o = FloatArray(2580); val g = floatArrayOf(-9f, t, p, 9f)
        for (k in 0..3) for (i in 0..32) { o[k * 66 + 2 * i] = g[k] + c * LanMau.X[i] * LanMau.X[i]; o[k * 66 + 2 * i + 1] = 1.2f }
        for (k in 0..3) o[528 + 2 * k + 1] = if (k == 1 || k == 2) s(xs) else s(0.1f)
        o[887] = v; o[888] = vy; o[889] = vz; o[892] = yaw; return o
    }
    private fun ket(t: Float = -1.8f, p: Float = 1.8f, c: Float = 0f, v: Float = 20f, xs: Float = 0.9f, yaw: Float = 0f, luc: Long = 1000, vy: Float = 0f, vz: Float = 0f) = LanMau.doc(ra(t, p, c, v, xs, yaw, vy, vz), luc)!!

    @Test fun docDungHaiVachCuaLanMinh() {
        val k = ket(xs = 0.8f); assertEquals(-1.8f, k.trai[16], 1e-4f); assertEquals(1.8f, k.phai[16], 1e-4f)
        assertEquals(0.8f, k.pTrai, 1e-3f); assertEquals(0.8f, k.pPhai, 1e-3f); assertEquals(20f, k.v, 1e-4f); assertEquals(1.2f, k.trai[17], 1e-4f)
    }
    @Test fun ketQuaHongThiBo() { val o = ra(-1.8f, 1.8f); o[70] = Float.NaN; assertNull(LanMau.doc(o, 0)) }
    @Test fun haiVachCheoNhauHoacLanQuaHepThiKhongTin() {
        assertEquals(0f, ket(1f, -1f).pTrai, 0f); assertEquals(0f, ket(-0.5f, 0.5f).pPhai, 0f); assertEquals(0f, ket(-5f, 5f).pPhai, 0f)
        assertTrue(ket(-1.4f, 1.4f).pPhai > 0.8f)
    }

    @Test fun goiAnhDungThuTuMoHinhCan() {
        val px = IntArray(512 * 256) { 0xFF000000.toInt() }; val b = ByteArray(6 * 128 * 256)
        px[1 * 512 + 0] = -1          // hàng lẻ, cột chẵn: mặt phẳng thứ hai
        px[0 * 512 + 3] = -1          // hàng chẵn, cột lẻ: mặt phẳng thứ ba, cột 1
        px[2 * 512 + 2] = 0xFFFF0000.toInt()          // đỏ: màu ở hàng 1, cột 1
        LanMau.goi(px, b, 0); val m = 128 * 256; fun g(i: Int) = b[i].toInt() and 255
        assertEquals(16, g(0)); assertEquals(235, g(m)); assertEquals(235, g(2 * m + 1)); assertEquals(16, g(3 * m)); assertEquals(82, g(257))
        assertEquals(90, g(4 * m + 257)); assertEquals(240, g(5 * m + 257)); assertEquals(128, g(4 * m))
    }

    @Test fun lichSuDienDungThoiGianDuNhipChayKhongDeu() {
        val l = LichSu(); val o = FloatArray(128 * 512)
        for (t in longArrayOf(1000, 1200, 1600, 2000)) l.them(t, FloatArray(512) { t.toFloat() })
        l.dien(2400, o)          // hàng i là đặc trưng của lúc 2400 - 50·(128 - i)
        fun h(tre: Int) = o[(128 - tre / 50) * 512 + 7]
        assertEquals(2000f, h(200), 0f); assertEquals(2000f, h(400), 0f); assertEquals(1600f, h(600), 0f); assertEquals(1600f, h(800), 0f); assertEquals(1200f, h(1200), 0f); assertEquals(0f, h(1600), 0f)
    }
    @Test fun lichSuMatHinhLauThiLamLai() { val l = LichSu(); val o = FloatArray(128 * 512); l.them(1000, FloatArray(512) { 5f }); l.dien(4000, o); assertTrue(o.all { it == 0f }) }

    @Test fun chieuLenHinhDungPhoiCanh() {
        val c = CamLan(0.5f, 0.45f, 0.6f)
        val o = FloatArray(2); c.chieu(-1.8f, 1.2f, 12f, 1280f, 720f, o)
        assertEquals(640f - 1.8f / 12f * 768f, o[0], 0.01f); assertEquals(324f + 1.2f / 12f * 768f, o[1], 0.01f)
    }

    @Test fun bamTheoChuyenDongGiuaHaiLanNhin() {
        val m = LanMuot(); val k = ket(c = 0.002f)          // đường cong, chạy 20 m/s
        for (t in 0..60) m.toi(k, 1000L + t * 16L)          // đứng yên thời gian nhìn để hội tụ
        val y0 = m.ngang(0, 12f)
        val m2 = LanMuot(); for (t in 0..60) m2.toi(LanMau.doc(ra(-1.8f, 1.8f, 0.002f), 1000L + t * 16L - 300L), 1000L + t * 16L)          // hình trễ 0,3 giây: xe đã tới thêm 6 m
        assertEquals(-1.8f + 0.002f * 18f * 18f, m2.ngang(0, 12f), 0.06f); assertNotNull(y0)
    }
    @Test fun xeXoayPhaiThiVachDatSangTrai() {
        val m = LanMuot(); for (t in 0..80) m.toi(ket(yaw = 0.1f, luc = 1000L + t * 16L - 200L), 1000L + t * 16L)
        assertEquals(-1.8f - 0.1f * 0.2f * 20f, m.ngang(0, 20f), 0.03f)
    }
    @Test fun muotKhongGiat() {          // 5 lần nhìn mỗi giây, sai lệch mỗi lần 10 cm, vẽ 60 hình mỗi giây
        val m = LanMuot(); var k = ket(); var truoc = Float.NaN; var max = 0f
        for (i in 0..300) { val t = 1000L + i * 16L; if (i % 12 == 0) k = ket(t = -1.8f + if (i / 12 % 2 == 0) 0.05f else -0.05f, luc = t); m.toi(k, t); val y = m.ngang(0, 12f); if (i > 60) max = maxOf(max, abs(y - truoc)); truoc = y }
        assertTrue("nhích $max m", max < 0.012f)
    }
    @Test fun hienRoKhiChacMoDanKhiKhong() {
        val m = LanMuot(); var t = 1000L; fun chay(ms: Int, xs: Float) { val h = t + ms; while (t < h) { m.toi(ket(xs = xs, luc = t), t); t += 16 } }
        chay(1500, 0.95f); assertTrue(m.ro(0) > 0.95f)
        chay(100, 0.1f); assertTrue("không tắt phụt", m.ro(0) > 0.3f)
        chay(1500, 0.1f); assertEquals(0f, m.ro(0), 0.001f)
    }
    @Test fun mayNgungNhinThiAnDi() { val m = LanMuot(); val k = ket(luc = 1000); var t = 1000L; while (t < 1800) { m.toi(k, t); t += 16 }; assertTrue(m.ro(1) > 0.6f); while (t < 4500) { m.toi(k, t); t += 16 }; assertEquals(0f, m.ro(1), 0.001f) }
    @Test fun khongCoKetQuaThiKhongHien() { val m = LanMuot(); for (i in 0..50) m.toi(null, 1000L + i * 16); assertEquals(0f, m.ro(0), 0f) }
    @Test fun doiLanThiKhongTruotNgangMotLan() {          // vạch trái nhảy 3,5 m: mờ đi rồi hiện lại ở chỗ mới, không bao giờ rõ ở giữa đường
        val m = LanMuot(); var t = 1000L; while (t < 3000) { m.toi(ket(luc = t), t); t += 16 }
        while (t < 6000) { m.toi(ket(-0.1f, 3.4f, luc = t), t); val y = m.ngang(0, 12f); if (m.ro(0) > 0.6f) assertTrue("rõ ở $y", abs(y + 1.8f) < 0.3f || abs(y + 0.1f) < 0.3f); t += 16 }
        assertEquals(-0.1f, m.ngang(0, 12f), 0.05f); assertTrue(m.ro(0) > 0.9f)
    }

    @Test fun tuCanHuongCamera() {          // camera lệch: mô hình thấy xe trôi ngang 2% và dọc 1%
        val c = CanCam(CamLan(0.5f, 0.5f, 0.6f)); repeat(12) { c.them(ket(vy = 0.4f, vz = -0.2f), 72f) }
        assertEquals(0.5f + 0.02f * 0.6f, c.cam.cx, 1e-3f); assertEquals(0.5f - 0.01f * 0.6f * 16f / 9f, c.cam.cy, 2e-3f)
    }
    @Test fun chayChamHoacDangCuaThiKhongCan() {
        val c = CanCam(CamLan(0.5f, 0.5f, 0.6f)); repeat(100) { c.them(ket(v = 3f, vy = 1f), 10f); c.them(ket(yaw = 0.1f, vy = 1f), 72f); c.them(ket(xs = 0.1f, vy = 1f), 72f) }
        assertEquals(0.5f, c.cam.cx, 0f)
    }
    @Test fun gocNhinTheoTocDoThatCoGioiHan() {
        val c = CanCam(CamLan(0.5f, 0.5f, 0.6f)); repeat(12) { c.them(ket(v = 24f), 72f) }; assertEquals("mô hình thấy nhanh hơn thật: tiêu cự đang để dài quá", 0.5f, c.cam.f, 0.01f)
        repeat(4000) { c.them(ket(v = 40f), 72f) }; assertTrue(c.cam.f >= 0.6f * 0.55f - 1e-3f)
        val d = CanCam(CamLan(0.5f, 0.5f, 0.6f)); repeat(400) { d.them(ket(v = 24f), -1f) }; assertEquals("không có tốc độ thật thì giữ", 0.6f, d.cam.f, 0f)
    }

    @Test fun daiXanhDungLaiTruocXeKhongVeDeLenXe() {
        val d = floatArrayOf(3f, 6f, 12f, 24f, 48f); val x = floatArrayOf(100f, 200f, 300f, 350f, 375f); val y = floatArrayOf(700f, 550f, 450f, 400f, 380f)
        assertEquals(75f, toiXe(d, x, y, emptyList(), 75f), 0f)
        assertEquals("điểm 24 m nằm trong khung xe", 12f, toiXe(d, x, y, listOf(floatArrayOf(330f, 300f, 450f, 420f)), 75f), 0f)
        assertEquals("xe ở bên cạnh", 75f, toiXe(d, x, y, listOf(floatArrayOf(500f, 300f, 600f, 420f)), 75f), 0f)
        assertEquals("khung che cả gốc dải", 3f, toiXe(d, x, y, listOf(floatArrayOf(0f, 300f, 600f, 720f)), 75f), 0f)
    }

    @Test fun thamCuNhuongChoNhanhNhungHienLaiCham() {          // vạch chập chờn thì thảm cũ không nhấp nháy theo
        val m = LanMuot(); var t = 1000L; while (t < 3000) { m.toi(ket(luc = t), t); t += 16 }; assertTrue(m.nhuong > 0.95f)
        var h = t + 700; while (t < h) { m.toi(ket(xs = 0.1f, luc = t), t); t += 16 }; assertTrue("${m.nhuong}", m.nhuong > 0.7f)
        h = t + 6000; while (t < h) { m.toi(ket(xs = 0.1f, luc = t), t); t += 16 }; assertTrue(m.nhuong < 0.05f)
    }

    private fun nhip(che: Int = 0, xe0: Float, xeCung: Float, lan: Float): NhipLan {
        val n = NhipLan(che, -1); var t = 0L
        while (t < 6000) { n.xe(t); t += (1000 / xe0).toLong() }
        var sau = t; while (t < 90_000) { n.xe(t); if (n.chay && t >= sau) { n.lan(lan, t); sau = t + n.ky }; t += (1000 / xeCung).toLong() }
        return n
    }
    @Test fun doNhanXeMotMinhTruocRoiMoiBatLan() { val n = NhipLan(0, -1); assertFalse(n.chay); var t = 0L; while (t < 1000) { n.xe(t); t += 50 }; assertFalse(n.chay); while (t < 5000) { n.xe(t); t += 50 }; assertTrue(n.chay) }
    @Test fun mayManhNhinLan5LanMoiGiay() { val n = nhip(xe0 = 26f, xeCung = 24.8f, lan = 32f); assertTrue(n.chay); assertEquals(200, n.ky) }
    @Test fun mayVuaGiamNhip() { val n = nhip(xe0 = 12f, xeCung = 10f, lan = 160f); assertTrue(n.chay); assertEquals(400, n.ky) }
    @Test fun manXeYeuVanNhinLanNhungThua() { for (ms in listOf(180f, 246f, 500f)) { val n = nhip(xe0 = 4.9f, xeCung = 2.4f, lan = ms); assertTrue(n.chay); assertFalse(n.yeu); assertEquals(900, n.ky) } }
    @Test fun lanQuaChamThiTat() { assertTrue(nhip(xe0 = 12f, xeCung = 12f, lan = 700f).yeu) }
    @Test fun nguoiDungBatThiVanChayNhungThuaNhat() { val n = nhip(1, 4.9f, 2.4f, 300f); assertTrue(n.chay); assertEquals(600, n.ky) }
    @Test fun nguoiDungTatThiKhongChay() { assertFalse(nhip(2, 26f, 26f, 30f).chay) }
    @Test fun mayYeuChuaCanThiChayTamRoiNghi() {
        val n = NhipLan(0, 0, true); assertTrue(n.yeu); assertTrue(n.tam); assertTrue(n.chay); assertEquals(1000, n.ky)
        var t = 0L; repeat(60) { t += 1000; n.lan(900f, t) }; assertTrue(n.chay); assertEquals(1000, n.ky)          // chậm mấy cũng không tự tắt giữa chừng
        n.nghiTam(); assertFalse(n.chay); assertFalse(n.tam); assertTrue(n.yeu)
        val m = NhipLan(0, 400, true); assertFalse(m.tam); m.nghiTam(); assertTrue(m.chay)          // máy khoẻ không bị ảnh hưởng
    }
    @Test fun dangChayMaThayMayYeuThiChuyenSangChayTam() {
        fun lam(can: Boolean): NhipLan { val n = NhipLan(0, 200, can); var t = 0L; repeat(30) { t += 1000; n.lan(700f, t) }; return n }
        lam(true).let { assertTrue(it.tam); assertTrue(it.chay); assertTrue(it.yeu) }; lam(false).let { assertFalse(it.chay); assertTrue(it.yeu) }
    }
    @Test fun dichVachTheoQuangDaDi() {          // đường cong đều: nhìn lại sau 1,5 giây ở 25 m/s thì vạch phải khớp với chỗ mới
        val a = FloatArray(66); val b = FloatArray(66); fun y(x: Float) = x * x / 2000f
        for (i in 0..32) { a[2 * i] = y(LanMau.X[i]) - 1.75f; b[2 * i] = y(LanMau.X[i]) + 1.75f }
        val k = KetLan(a, b, 0.9f, 0.9f, 25f, 0f, 0f, 0f, 0L).dich(1.5f); assertEquals(y(37.5f + 30f) - 1.75f, LanMau.tai(k.trai, 30f, 0), 0.06f); assertEquals(3.5f, LanMau.tai(k.phai, 50f, 0) - LanMau.tai(k.trai, 50f, 0), 0.02f)
    }
    /** Hai ảnh trên cao tốc 02/01/2027: xe buýt và ô tô con ở xa bị đo còn một nửa vì chân trời căn lệch. */
    @Test fun xeOXaKhongBiDoGanHonBeNgangChoPhep() {
        val f = 820f; assertEquals(46.3f, metRong(25f, 39f, "bus", true, f), 0.2f); assertEquals(20.2f, metRong(14f, 65f, "car", true, f), 0.2f)
        assertEquals("số đo hợp lý thì giữ", 50f, metRong(50f, 39f, "bus", true, f), 0f); assertEquals("đo xa quá", 54.7f, metRong(90f, 39f, "bus", true, f), 0.2f)
        assertEquals("nhìn chéo sườn xe thì không chặn trên", 90f, metRong(90f, 39f, "bus", false, f), 0f); assertEquals("sát xe theo số căn tay", 5f, metRong(5f, 250f, "car", true, f), 0f)
    }
    @Test fun chuaCanCameraThiKhongHoPhanhViXeLanBen() {
        assertEquals(2, mucRoLan(3, false, 0, 0)); assertEquals(3, mucRoLan(3, true, 0, 0)); assertEquals("áp sát nhanh", 3, mucRoLan(3, false, 3, 0)); assertEquals("người", 3, mucRoLan(3, false, 0, 3)); assertEquals("người ngoài làn", 2, mucRoLan(3, true, 3, 3, -2.3f)); assertEquals("người trong làn", 3, mucRoLan(3, true, 0, 3, 1.2f)); assertEquals(1, mucRoLan(1, false, 0, 0))
    }
    /** Xe làn bên ở 20 m: hướng camera đã căn thì vạch thật cho thấy nó lệch hơn nửa làn, không phải xe phía trước. */
    @Test fun xeLanBenTinhTheoVachThat() {
        val k = ket(); val w = 1280f; val h = 720f; val cam = CamLan(0.56f, 0.45f, 0.62f); val o = FloatArray(2); val z = LanMau.tai(k.trai, 20f, 1)
        cam.chieu(-3.5f, z, 20f, w, h, o); val x = lechLan(k, cam, o[0], o[1], w, h)!!; assertTrue("$x", x < -2.5f)
        cam.chieu(0f, z, 20f, w, h, o); assertEquals(0f, lechLan(k, cam, o[0], o[1], w, h)!!, 0.3f)
    }
    @Test fun nhacGanKeoDaiThiThoi() {
        val n = NhacGan(); assertFalse(n.hien(1, false, 0)); assertTrue(n.hien(2, false, 1000)); assertTrue(n.hien(2, false, 2800)); assertTrue(n.hien(2, false, 4500)); assertFalse(n.hien(2, false, 5200)); assertTrue("áp sát nhanh vẫn nhắc", n.hien(2, true, 5400))
        assertFalse(n.hien(1, false, 6000)); assertFalse("rung quanh ngưỡng", n.hien(2, false, 7000)); assertTrue(n.hien(3, false, 7500)); assertTrue(n.hien(2, false, 8000)); assertTrue(n.hien(2, false, 20_000))
    }
    @Test fun chinhGocNhinTheoSoMet() {
        val v = Rules.vfovTheoMet(50f, 16.5f, 13f); assertEquals(13f, 1.8f * Rules.focalPx(720f, v) / (1.8f * Rules.focalPx(720f, 50f) / 16.5f), 0.02f)
        assertEquals(50f, Rules.vfovTheoMet(50f, -1f, 10f), 0f)
    }
    @Test fun khopMotXeThiSoDoRaDung() {          // camera thật nhìn rộng 62 độ, app đang để 50: khớp ở 10 m thì 10 m và 25 m đều đúng
        val f = Rules.focalPx(720f, 62f)
        val cam = 1.45f
        fun day(d: Float): Float { return 340f + cam * f / d }
        fun rong(d: Float): Float { return 1.8f * f / d }
        fun soDo(d: Float, hz: Float, v: Float) = Rules.focalPx(720f, v).let { k -> metXa(day(d), hz * 720f, -1f, rong(d), cam, k) }
        assertTrue(soDo(25f, 340f / 720f, 50f) > 31f)
        val r = Rules.calFromCar(day(10f), rong(10f), 640f, 1280f, 720f, 10f, cam)!!
        assertEquals(10f, soDo(10f, r.horizon, r.vfov), 0.05f); assertEquals(25f, soDo(25f, r.horizon, r.vfov), 0.1f)
    }
    @Test fun nhoKetQuaLanTruoc() { assertTrue(NhipLan(0, 400).chay); assertEquals(400, NhipLan(0, 400).ky); assertTrue(NhipLan(0, 0).yeu); assertFalse(NhipLan(0, 0).chay) }

    @Test fun hinhDangMuonDeNhinLanKhongBiGhiDe() {
        val k = KhungHinh<IntArray>(6); fun moi() = k.lay({ true }) { IntArray(1) }
        val a = moi(); k.dua(a, 111); val (m, luc) = k.muon()!!; assertSame(a, m); assertEquals(111L, luc)
        repeat(20) { val o = moi(); assertNotSame(a, o); k.dua(o, 0); k.nhan(1)?.let { x -> assertNotSame(a, moi()); k.xong(x) } }
        k.traLai(); var gap = false; repeat(10) { val o = moi(); if (o === a) gap = true; k.dua(o, 0) }; assertTrue(gap)
    }
}
