package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/** 0.9.1: app tự căn hướng, thước đo mét và độ cao camera trong lúc chạy. */
class TuCanTest {
    private fun ket(vy: Float, vz: Float, v: Float = 14f, yaw: Float = 0f, p: Float = 0.9f, t: FloatArray = vach(-1.7f), ph: FloatArray = vach(1.7f)) = KetLan(t, ph, p, p, v, vy, vz, yaw, 0L)
    private fun vach(y: Float, c: Float = 0f) = FloatArray(66) { val x = LanMau.X[it / 2]; if (it % 2 == 0) y + c * x * x else 1.25f }

    /** Camera thật ở (cx, cy, f). Mô hình chỉ báo được chừng [phan] độ lệch, như đo trên video thật khi lệch nhiều. */
    private fun chay(c: CanCam, cx: Float, cy: Float, f: Float, phan: Float, giay: Int, kmh: Float = 50f) {
        for (i in 0 until giay * 5) { val k = c.cam; val v = kmh / 3.6f * k.f / f; val r = 0.004f * sin(i * 2.4f)
            c.them(ket(v * (phan * (cx - k.cx) / k.f + r), v * (phan * (cy - k.cy) / k.f * 9f / 16f + r / 2), v), kmh) }
    }
    @Test fun lechNhieuVanTuVeDungTrongNuaPhut() {
        for ((dx, dy) in listOf(0.08f to 0.06f, -0.07f to -0.05f, 0.12f to -0.1f)) {
            val c = CanCam(CamLan(0.5f + dx, 0.5f + dy, 0.75f)); chay(c, 0.5f, 0.5f, 0.6f, 0.6f, 30)
            assertEquals(0.5f, c.cam.cx, 0.004f); assertEquals(0.5f, c.cam.cy, 0.006f); assertEquals(0.6f, c.cam.f, 0.02f); assertTrue(c.chac)
        }
    }
    @Test fun moiChayThiChuaTinSoTuCan() { val c = CanCam(CamLan(0.55f, 0.5f, 0.6f)); assertFalse(c.chac); chay(c, 0.5f, 0.5f, 0.6f, 0.6f, 2); assertFalse(c.chac) }
    @Test fun daCanXongMaCameraBiXeDichThiTuCanLai() {
        val c = CanCam(CamLan(0.5f, 0.5f, 0.6f)); chay(c, 0.5f, 0.5f, 0.6f, 0.8f, 40); val lan = c.xeDich; chay(c, 0.54f, 0.5f, 0.6f, 0.8f, 60)
        assertEquals(0.54f, c.cam.cx, 0.004f); assertTrue("phải báo để đo lại thước", c.xeDich > lan)
    }

    @Test fun mayBanTocDoLoanThiKhongDoiTieuCu() {
        val c = CanCam(CamLan(0.5f, 0.5f, 0.6f)); for (i in 0 until 200) c.them(ket(0f, 0f, v = if (i % 3 == 0) 8f else if (i % 3 == 1) 14f else 20f), 36f); assertEquals(0.6f, c.cam.f, 0f); assertFalse(c.coToc)
    }
    @Test fun haiHinhCachNhauLauHonThiTinhTheoGioThat() { val c = CanCam(CamLan(0.5f, 0.5f, 0.6f)); repeat(100) { c.them(ket(0f, 0f, v = 13f), 36f, cach = 260) }; assertEquals("đi 13 m/s vì hai hình cách 0,26 giây chứ không phải 0,2", 0.6f, c.cam.f, 0.005f) }

    @Test fun daOnDinhThiMotLuotDoLechKhongKeoThuocNhay() {
        val c = CanCam(CamLan(0.5f, 0.5f, 0.6f)); repeat(137) { c.them(ket(0f, 0f, v = 10f), 36f) }; repeat(25) { c.them(ket(0f, 0f, v = 13f), 36f) }
        assertTrue("${c.cam.f}", c.cam.f in 0.55f..0.6f)
    }

    /** Mặt đường giả: đá lốm đốm và vạch đứt, [thuoc] = độ cao nhân tiêu cự thật, xe đã đi [di] mét. */
    private fun duong(thuoc: Float, di: Float, f: Float = 760f, xoc: Float = 0f) = AnhDuong(FloatArray(AnhDuong.W * AnhDuong.H) {
        val x = it % AnhDuong.W - AnhDuong.W / 2f; val y = it / AnhDuong.W + AnhDuong.TREN + xoc; val d = thuoc / y; val s = d + di; val l = x * d / f
        val vach = if (abs(l - 1.3f) < 0.08f && s % 7f < 3f) 80f else 0f
        90f + vach + 12f * sin(s * 5.1f + l * 3f) + 9f * sin(s * 2.3f - l * 7f) + 7f * sin(s * 9.7f + 1.3f * l) })
    @Test fun thuocDoMetTuChinhTheoMatDuong() {
        for (that in listOf(760f, 950f, 1180f)) {
            val t = ThuocDuong(950f); var di = 0f
            for (i in 0 until 25) { val dt = 0.1f; val le = 0.012f * sin(i * 1.7f); t.them(duong(that, di), duong(that, di + 13f * (dt + le)), 13f * dt, 760f, 16f); di += 13f }
            assertEquals("thật $that", that, t.so, that * 0.03f)
        }
    }
    @Test fun itMauHoacMatDuongTronThiKhongDoan() {
        val t = ThuocDuong(950f); repeat(10) { t.them(duong(1100f, it * 3f), duong(1100f, it * 3f + 1.3f), 1.3f, 760f, 16f) }; assertEquals(-1f, t.so, 0f)
        val u = ThuocDuong(950f); val phang = AnhDuong(FloatArray(AnhDuong.W * AnhDuong.H) { 100f }); repeat(60) { u.them(phang, phang, 1.3f, 760f, 16f) }; assertEquals(-1f, u.so, 0f)
    }
    @Test fun coXeSatTruocThiKhongDo() { val t = ThuocDuong(950f); repeat(60) { t.them(duong(1100f, it * 3f), duong(1100f, it * 3f + 1.3f), 1.3f, 760f, 7f) }; assertEquals(-1f, t.so, 0f) }

    @Test fun doCaoCameraSuyTuBeNgangOToCon() {
        val c = CaoCam(); for (i in 0 until 30) { val d = 8f + i; val f = 800f; c.them(1.42f * f / d, (1.8f + 0.08f * sin(i * 1.9f)) * f / d) }
        assertEquals(1.42f, c.so, 0.04f)
        val it = CaoCam(); repeat(8) { _ -> it.them(100f, 120f) }; assertEquals(-1f, it.so, 0f)
        val loan = CaoCam(); for (i in 0 until 40) loan.them(100f, if (i % 2 == 0) 60f else 240f); assertEquals("số quá loạn thì không tin", -1f, loan.so, 0f)
    }

    @Test fun lechLanTinhTheoVachThatKeCaDuongCong() {
        val c = CamLan(0.5f, 0.4f, 0.6f); val cong = 0.004f; val k = ket(0f, 0f, t = vach(-1.7f, cong), ph = vach(1.7f, cong)); val o = FloatArray(2)
        fun x(y: Float, d: Float): Float? { c.chieu(y + cong * d * d, 1.25f, d, 1280f, 720f, o); return lechLan(k, c, o[0], o[1], 1280f, 720f) }
        assertEquals("xe giữa làn mình ở 30 m, trong cua", 0f, x(0f, 30f)!!, 0.05f); assertEquals("xe làn bên phải", 3.6f, x(3.5f, 20f)!!, 0.15f); assertEquals(-3.6f, x(-3.5f, 9f)!!, 0.15f)
        assertNull("trên chân trời", lechLan(k, c, 640f, 200f, 1280f, 720f)); assertNull("vạch không chắc", lechLan(ket(0f, 0f, p = 0.4f), c, 640f, 400f, 1280f, 720f))
    }

    @Test fun gocNguoiDungCanVanGiuOGanConXaTheoTuCan() {
        val day = 560f          // người dùng căn: chân trời 360, cao 1,25, tiêu cự 770; tự căn: chân trời 370, thước 1100
        assertEquals(1.25f * 770f / 200f, metXa(day, 360f, 370f, -1f, 1.25f, 770f, 1.4f, 1100f / 1.4f), 0.05f)
        assertEquals("xa", 1100f / 30f, metXa(400f, 360f, 370f, -1f, 1.25f, 770f, 1.4f, 1100f / 1.4f), 0.05f)
        assertEquals("xa, ô tô con", 1.8f * (1100f / 1.4f) / 40f, metXa(400f, 360f, 370f, 40f, 1.25f, 770f, 1.4f, 1100f / 1.4f), 0.05f)
    }

    private val tu = TuCan(CamLan(0.52f, 0.38f, 0.56f), 0.75f, 1.4f)
    @Test fun chuaCanTayThiDungHetSoTuCan() {
        val s = soCan(0.5f, 0f, 1.4f, 1.25f, 50f, -1f, tu, 1280f, 720f)
        assertEquals(0.38f * 720, s.hy, 0.1f); assertEquals(0.52f * 1280, s.vpx, 0.1f); assertEquals(960f, s.hf, 0.1f); assertEquals(1.25f, s.laneK, 0.01f); assertEquals(s.hy, s.goc, 0f); assertEquals(1.4f, s.camH, 0f); assertEquals(960f / 1.4f, s.f, 0.1f)
        // xe cách 5 m và 40 m đo đúng, dù chưa ai căn gì
        for (d in listOf(5f, 40f)) assertEquals(d, metXa(s.hy + 960f / d, s.goc, s.hoc, 1.8f * 960f / 1.4f / d, s.camH, s.f, s.caoXa, s.fXa), 0.02f * d)
    }
    @Test fun daCanTayThiOGanGiuSoCuaNguoiDung() {
        val s = soCan(0.42f, 0f, 1.4f, 1.3f, 48f, -1f, tu, 1280f, 720f); assertEquals(0.42f * 720, s.goc, 0.1f); assertEquals(1.3f, s.camH, 0f); assertEquals(Rules.focalPx(720f, 48f), s.f, 0.1f)
        assertEquals("xa thì theo tự căn", 0.38f * 720, s.hoc, 0.1f); assertEquals(1.4f, s.caoXa, 0f)
    }
    @Test fun chuaTuCanXongThiNhuTruoc() {
        val s = soCan(0.42f, 0.01f, 1.5f, 1.3f, 48f, 300f, null, 1280f, 720f); val f = Rules.focalPx(720f, 48f)
        assertEquals(0.42f * 720, s.hy, 0.1f); assertEquals(652.8f, s.vpx, 0.1f); assertEquals(1.5f, s.laneK, 0f); assertEquals(1.3f * f, s.hf, 0.1f); assertEquals(300f, s.hoc, 0f); assertEquals(f, s.fXa, 0f); assertEquals(1.3f, s.caoXa, 0f)
    }
    @Test fun khongCoTocDoThiGiuThuocCu() { val s = soCan(0.5f, 0f, 1.4f, 1.25f, 50f, -1f, TuCan(tu.cam, -1f, -1f), 1280f, 720f); assertEquals(1.25f * Rules.focalPx(720f, 50f), s.hf, 0.1f); assertEquals(0.38f * 720, s.hoc, 0.1f) }
}
