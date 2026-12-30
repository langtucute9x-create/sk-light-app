package vn.sklight.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** docs/tinh-nang.tsv chép từ trang "Tính năng" của file Excel anh Sơn quản lý (cong-cu/bang-tinh-nang.py). */
class TinhNangTest {
    private class Dong(val ten: String, val cot: Map<Ban, String>, val conLam: String)
    private val bang = File("../docs/tinh-nang.tsv").readLines().drop(1).filter { it.isNotBlank() }.map { l ->
        val c = l.split('\t'); Dong(c[0], mapOf(Ban.CH_PLAY to c[1], Ban.IPHONE to c[2], Ban.APK to c[3]), c.getOrElse(4) { "" })
    }
    private val theoTen = bang.associateBy { it.ten }

    @Test fun moiDongKhacNhauDeuCoTrongEnum() {
        val khac = bang.filter { d -> d.cot.values.any { it != "Có" } && d.ten != "Cập nhật app" }.map { it.ten }.toSet()
        assertEquals(khac, TinhNang.entries.map { it.ten }.toSet())
    }

    @Test fun enumKhopBang() {
        for (t in TinhNang.entries) for (b in Ban.entries) {
            val o = theoTen.getValue(t.ten).cot.getValue(b)
            val dung = o == "Có" || (o == "Một phần" && t == TinhNang.GIOI_HAN_OSM)
            assertEquals(dung, b in t.co, "${t.ten} trên $b: bảng ghi $o")
        }
    }

    @Test fun apkDuTinhNang() = assertEquals(listOf(TinhNang.CARPLAY), TinhNang.entries.filter { Ban.APK !in it.co })

    @Test fun chuaLamKhopCotConPhaiLam() =
        assertEquals(bang.filter { "iPhone: chưa có" in it.conLam }.map { it.ten }.toSet(), CHUA_LAM.getValue(Ban.IPHONE))

    @Test fun chuaLamLaTenCoThat() {
        for ((b, ds) in CHUA_LAM) for (ten in ds) assertTrue(theoTen[ten]?.cot?.get(b) in listOf("Có", "Một phần"), "$ten trên $b")
    }

    @Test fun phanChuaLamThiChuaCo() {
        assertTrue(co(TinhNang.GIOI_HAN_OSM, Ban.CH_PLAY)); assertEquals(false, co(TinhNang.GIOI_HAN_OSM, Ban.IPHONE))
        assertTrue(co(TinhNang.CANH_BAO_RE, Ban.CH_PLAY)); assertEquals(false, co(TinhNang.NUT_NOI, Ban.CH_PLAY))
    }
}
