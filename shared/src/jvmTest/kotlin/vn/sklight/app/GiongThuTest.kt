package vn.sklight.app

import java.io.File
import kotlin.test.*

class GiongThuTest {
    private val tep = File("src/iosMain/composeResources/files/giong")
    private val ma = listOf("ActUi", "Act", "BaoNoi").joinToString("") { File("src/commonMain/kotlin/vn/sklight/app/$it.kt").readText() }

    @Test fun cauNaoCungCoTep() {
        assertEquals(20, GiongThu.TEP.size)
        assertEquals(GiongThu.TEP.values.map { "$it.mp3" }.sorted(), tep.list()!!.sorted())
        assertTrue(tep.listFiles()!!.all { it.length() > 5_000 })
    }
    /** Đổi chữ trong app mà quên đổi ở bảng giọng thì câu đó lặng lẽ về lại giọng máy. */
    @Test fun cauKhopChuTrongApp() = GiongThu.TEP.keys.forEach { assertTrue("\"$it\"" in ma, it) }
    @Test fun cauLa() { assertNull(GiongThu.tep("Em chưa có lệnh này")); assertEquals("files/giong/ket-noi.mp3", GiongThu.tep("Đã kết nối với hộp đèn")) }

    @Test fun docNoiNhau() {
        var ban = false; val ra = mutableListOf<String>()
        val h = HangCau({ ban }) { c -> if (c == "hong") false else { ra += c; ban = true; true } }
        h.them("a"); h.them("b"); h.them("hong"); h.them("c"); assertEquals(listOf("a"), ra)
        ban = false; h.tiep(); assertEquals(listOf("a", "b"), ra)
        ban = false; h.tiep(); assertEquals(listOf("a", "b", "c"), ra)
        h.them("d"); h.bo(); ban = false; h.tiep(); assertEquals(3, ra.size)
    }
    /** Câu bị cắt ngang (có cuộc gọi) không báo xong: câu cũ còn chờ phải bỏ, không đọc muộn. */
    @Test fun boCauCuKhiBiCatNgang() {
        var ban = false; val ra = mutableListOf<String>()
        val h = HangCau({ ban }) { ra += it; ban = true; true }
        h.them("a"); h.them("cu"); ban = false; h.them("moi"); ban = false; h.tiep()
        assertEquals(listOf("a", "moi"), ra)
    }
}
