package vn.sklight.driver

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

/** Thảm xanh phải trôi đều dù hộp chỉ trả góc lái khoảng 10 lần mỗi giây (0.8.2). */
class LaiMuotTest {
    /** Đánh lái đều [doGiay] độ mỗi giây, góc tới mỗi 100 ms, vẽ mỗi [ve] ms: trả về góc đã vẽ từng khung. */
    private fun danh(doGiay: Float, ve: Long, giay: Int = 2): List<Float> {
        val m = LaiMuot(); val ra = ArrayList<Float>(); var t = 1000L
        while (t < 1000L + giay * 1000) { val moc = (t - 1000) / 100 * 100; m.toi(moc / 1000f * doGiay, 5f, t); ra.add(m.goc); t += ve }
        return ra
    }

    @Test fun danhLaiDeuThiThamTroiDeuKhongKhung() {
        val b = danh(200f, 16).zipWithNext { a, c -> c - a }.drop(40)          // bỏ lúc mới bắt đầu
        val deu = 200f * 0.016f
        assertTrue("bước nhỏ nhất ${b.min()}, lớn nhất ${b.max()}", b.min() > deu * 0.6f && b.max() < deu * 1.4f)
    }
    @Test fun khongTreQuaMotPhanNamGiay() { val g = danh(200f, 16); assertTrue(1.984f * 200f - g.last() < 200f * 0.2f) }
    @Test fun manVeChamVanTheoKipNhuManVeNhanh() { assertEquals(danh(200f, 16)[100], danh(200f, 50)[32], 10f) }          // vẽ mỗi 50 ms thì biết số mới muộn hơn tới 50 ms = 10 độ
    @Test fun dungTayThiThamDungKhongLoQua() {
        val m = LaiMuot(); m.toi(0f, 5f, 0); var t = 16L; var max = 0f
        while (t < 1500) { m.toi(90f, 5f, t); max = maxOf(max, m.goc); t += 16 }
        assertTrue(max <= 90.01f); assertEquals(90f, m.goc, 0.1f)
    }
    @Test fun matTinHieuThiMoDanChuKhongGiatVeThang() {
        val m = LaiMuot(); var t = 0L; while (t < 1000) { m.toi(120f, 5f, t); t += 16 }
        assertEquals(1f, m.ro, 0.01f); m.toi(Float.NaN, 5f, t)
        assertTrue(m.ro > 0.7f); assertEquals(120f, m.goc, 0.5f)
        repeat(60) { t += 16; m.toi(Float.NaN, 5f, t) }
        assertEquals(0f, m.ro, 0.01f); assertEquals(0f, m.cong, 0f)
        m.toi(-80f, 5f, t + 16); assertEquals(-80f, m.goc, 0.01f); assertTrue(m.ro < 0.4f)          // có lại thì hiện dần đúng chỗ, không quét ngang màn
    }
    @Test fun tocDoNhayMotSoThiDoRoKhongNhay() {
        val m = LaiMuot(); var t = 0L; while (t < 2000) { m.toi(10f, 30f, t); t += 16 }
        val a = m.ro; m.toi(10f, 34f, t); assertTrue(abs(m.ro - a) < 0.03f)
    }
    @Test fun quaKhoangLechNhoThiCongTangDanKhongNhay() {
        var g = 0f; while (g < 20f) { assertTrue(abs(DuongLai.doCong(g + 0.1f, 0f) - DuongLai.doCong(g, 0f)) < 0.0001f); g += 0.1f }
        assertEquals(20f * 0.000417f, DuongLai.doCong(20f, 0f), 1e-6f)
    }
}
