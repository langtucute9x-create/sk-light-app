package vn.sklight.driver

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** 0.9.2: dải xanh phải nằm trên nét sơn, không chỉ nằm gần. Đường vẽ giả: vạch trái ở -1,8 m, vạch phải ở 1,8 m. */
class KhopVachTest {
    private val cam = CamLan(0.5f, 0.45f, 0.6f); private val W = 1280; private val H = 720
    /** Mặt đường xám [nen], sơn [son] ở các vị trí ngang [vach] (mét), đứt đoạn nếu [dut]. */
    private fun duong(vach: (Float) -> List<Float>, nen: Int = 90, son: Int = 0xC8C8C8, dut: Boolean = false): (Int, Int, Int, IntArray) -> Unit = { x0, y, n, ra ->
        val d = 1.25f * cam.f * W / (y - cam.cy * H); val co = !dut || (d % 9f) < 3f; val v = vach(d)
        for (j in 0 until n) { val m = (x0 + j - cam.cx * W) * d / (cam.f * W); val nhieu = ((x0 + j) * 31 + y * 17) % 13 - 6
            ra[j] = if (co && v.any { abs(m - it) < 0.07f }) son or (255 shl 24) else (nen + nhieu).let { (255 shl 24) or (it shl 16) or (it shl 8) or it } } }
    private fun chay(k: KhopVach, anh: (Int, Int, Int, IntArray) -> Unit, sai: (Float) -> Float, lan: Int = 20, tu: Long = 1000, xe: List<FloatArray> = emptyList()) { for (i in 0 until lan) k.soi(W, H, cam, tu + i * 40L, { 1f }, { s, x -> (if (s == 0) -1.8f else 1.8f) + sai(x) }, { _, _ -> 1.25f }, xe, doc = anh) }
    private fun lech(k: KhopVach, sai: (Float) -> Float, that: (Float) -> Float = { 0f }) = listOf(6f, 10f, 20f, 30f).maxOf { x -> (0..1).maxOf { abs(k.them(it, x) + sai(x) - that(x)) } }

    @Test fun keoVeDungNetSonKhiDoanLechSangBen() { val k = KhopVach(); val sai = { _: Float -> 0.35f }; chay(k, duong({ listOf(-1.8f, 1.8f) }), sai); assertTrue("còn ${lech(k, sai)} m", lech(k, sai) < 0.07f) }
    @Test fun keoVeDungKhiDoanSaiHuong() { val k = KhopVach(); val sai = { x: Float -> 0.1f + 0.012f * (x - 10f) }; chay(k, duong({ listOf(-1.8f, 1.8f) }), sai); assertTrue("còn ${lech(k, sai)} m", lech(k, sai) < 0.09f) }
    @Test fun vachDutMauVangVanKhop() { val k = KhopVach(); val sai = { _: Float -> -0.25f }; chay(k, duong({ listOf(-1.8f, 1.8f) }, son = 0xB08A30, dut = true), sai); assertTrue("còn ${lech(k, sai)} m", lech(k, sai) < 0.09f) }
    @Test fun khongCoSonThiKhongKeo() { val k = KhopVach(); chay(k, duong({ emptyList() }), { 0f }); assertEquals(0f, k.them(0, 10f), 0.001f); assertFalse(k.thay[0]) }
    @Test fun mepDuongSangMotBenKhongPhaiVach() { val k = KhopVach(); val le: (Int, Int, Int, IntArray) -> Unit = { x0, y, n, ra -> val d = 1.25f * cam.f * W / (y - cam.cy * H); for (j in 0 until n) { val m = (x0 + j - cam.cx * W) * d / (cam.f * W); val v = if (m > 2.0f) 190 else 90; ra[j] = (v shl 16) or (v shl 8) or v } }
        chay(k, le, { 0f }); assertEquals(0f, k.them(1, 10f), 0.001f) }
    @Test fun haiVetSongSongThiGiuVetDangBam() { val k = KhopVach(); val sai = { _: Float -> 0.05f }; chay(k, duong({ listOf(-1.8f, -1.35f, 1.8f, 2.25f) }), sai); assertTrue(lech(k, sai) < 0.07f) }
    @Test fun matSonThiThoiKeoDan() { val k = KhopVach(); val sai = { _: Float -> 0.3f }; chay(k, duong({ listOf(-1.8f, 1.8f) }), sai); val a = abs(k.them(0, 10f)); chay(k, duong({ emptyList() }), sai, 5, 1800); val b = abs(k.them(0, 10f)); chay(k, duong({ emptyList() }), sai, 200, 2000); assertTrue(b > 0.8f * a); assertTrue(abs(k.them(0, 10f)) < 0.02f) }
    @Test fun lechGanMotMetVanKeoVe() { val k = KhopVach(); val sai = { _: Float -> 0.8f }; chay(k, duong({ listOf(-1.8f, 1.8f) }), sai); assertTrue("còn ${lech(k, sai)} m", lech(k, sai) < 0.09f) }
    @Test fun vetDenDoTrenDuongUotKhongPhaiVach() { val k = KhopVach(); chay(k, duong({ listOf(-1.5f, 2.1f) }, nen = 30, son = 0xD02020), { 0f }); assertEquals(0f, k.them(1, 10f), 0.001f) }
    @Test fun choXeCheThiKhongSoi() { val k = KhopVach(); chay(k, duong({ listOf(-1.5f, 2.1f) }), { 0f }, xe = listOf(floatArrayOf(0f, 0f, 1280f, 720f))); assertEquals(0f, k.them(1, 10f), 0.001f) }
    @Test fun boViaTrangBenNgoaiKhongHutMatVach() {          // vạch sơn mờ, bó vỉa trắng rõ hơn nằm ngoài 0,55 m: vẫn phải bám vạch
        val k = KhopVach(); val ve = duong({ listOf(-1.8f, 1.8f) }, son = 0x909090); val via = duong({ listOf(2.35f, -2.35f) }); val b = IntArray(4000)
        chay(k, { x0, y, n, ra -> ve(x0, y, n, ra); via(x0, y, n, b); for (i in 0 until n) if (b[i] and 0xFFFFFF == 0xC8C8C8) ra[i] = b[i] }, { 0f }); assertTrue("lệch ${lech(k, { 0f })} m", lech(k, { 0f }) < 0.07f) }
}
