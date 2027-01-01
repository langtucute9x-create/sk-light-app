package vn.sklight.app

import java.io.File
import kotlin.test.*

class LangTest {
    private val bang = File("src/commonMain/composeResources/files/lang.tsv").readText()
    @BeforeTest fun nap() { L.nap(bang) }
    @AfterTest fun tra() { L.set(0) }

    @Test fun dongNaoCungCoTiengAnh() {
        val dong = bang.lines().filter { it.isNotBlank() }.map { it.split("\t") }
        assertTrue(dong.size > 1400)
        assertEquals(emptyList(), dong.filter { it.size < 2 || it[1].isBlank() }.map { it[0] })
        val thieu = dong.count { c -> (2..6).any { c.getOrElse(it) { "" }.isBlank() } }
        assertTrue(thieu <= 418, "$thieu dòng thiếu thứ tiếng khác, bản 1.4.273 là 418")
    }
    @Test fun dichDung() {
        L.set(1); assertEquals("Alerts", L.tr("Cảnh báo")); assertEquals("Try again", L.tr("Nói lại"))
        L.set(2); assertEquals("警告", L.tr("Cảnh báo"))
        L.set(3); assertEquals("경고", L.tr("Cảnh báo"))
        L.set(5); assertEquals("Alerts", L.tr("Cảnh báo"))          // Khmer chưa có câu này: ra tiếng Anh
        L.set(0); assertEquals("Cảnh báo", L.tr("Cảnh báo"))
    }
    @Test fun cauCoSoVaDoanThayDoi() {
        val so = bang.lines().map { it.split("\t") }.first { it.size == 7 && it[0].count { c -> c == '#' } == 1 && it[1].count { c -> c == '#' } == 1 && "%s" !in it[0] }
        val doan = bang.lines().map { it.split("\t") }.first { it.size == 7 && it[0].endsWith("%s") && it[0].length > 6 && "#" !in it[0] }
        for (i in 1..6) {
            L.set(i)
            assertEquals(so[i].replace("#", "17"), L.tr(so[0].replace("#", "17")))
            assertEquals(doan[i].replace("%s", "Zqx"), L.tr(doan[0].replace("%s", "Zqx")))
        }
    }
    /** Ngôn ngữ khác tiếng Việt: câu nào có giọng thu cũng phải có lời dịch để giọng máy đọc. */
    @Test fun cauNoiCoBanDich() {
        for (i in 1..6) { L.set(i); for (c in GiongThu.TEP.keys) { val r = CauDoc.chon(c) { true }; assertNotNull(r, "$i $c"); assertNotEquals(c, r.first) } }
        L.set(2); assertEquals("ライトコントローラーに接続しました" to "ja-JP", CauDoc.chon(BaoNoi.DA_NOI) { true })
        L.set(6); assertEquals("Connected to the light controller" to "en-US", CauDoc.chon(BaoNoi.DA_NOI) { it != "lo-LA" })      // máy không có giọng Lào
        assertNull(CauDoc.chon("câu không có trong bảng") { true }); assertNull(CauDoc.chon(BaoNoi.DA_NOI) { false })
        L.set(0); assertEquals(BaoNoi.DA_NOI to "vi-VN", CauDoc.chon(BaoNoi.DA_NOI) { false })
    }
}
