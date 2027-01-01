package vn.sklight.app

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlin.test.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** Trợ lý giọng nói dùng chung: câu nói vào, lệnh tới hộp giả và câu trả lời ra. Chạy như bản iPhone. */
class TroLyTest {
    private lateinit var hop: HopGia
    private lateinit var g: HenGioGia
    private val cu = Act.luong; private val ngheCu = mayNghe; private val docCu = boDoc
    private val doc = ArrayList<String>(); private var nghe = 0; private var tat = 0
    @BeforeTest fun dat() {
        hop = HopGia(); g = dungS(hop); Cong.ban = Ban.IPHONE; L.cur.intValue = 0
        Act.luong = CoroutineScope(Dispatchers.Unconfined); MayGia.daGoi.clear(); hop.daGui.clear()
        mayNghe = object : MayNghe { override fun coQuyen() = true; override fun nghe() { Voice.gen++; nghe++ }; override fun tat() { tat++ } }
        boDoc = object : BoDoc {
            override val state = mutableIntStateOf(2); override val note = mutableStateOf(""); override val talking = false
            override fun say(text: String, force: Boolean, then: (() -> Unit)?) { doc.add(text); then?.invoke() }
            override fun changeVoice(text: String) { doc.add("doi:$text") }
            override fun probe() {}; override fun reset() {}; override fun install() {}; override fun stop() {}
        }
        Voice.fresh(); Ai.on.value = true; Ai.deep.value = false; S.lat = Double.NaN; S.lon = Double.NaN
    }
    @AfterTest fun tra() {
        Voice.close(); Voice.fresh(); mayNghe = ngheCu; boDoc = docCu; Act.luong = cu
        S.lat = Double.NaN; S.lon = Double.NaN; MayGia.mayChu = { throw IllegalStateException("khong co mang") }; traS()
    }
    private fun noi(c: String) { doc.clear(); Voice.results(listOf(c)); g.qua(50) }

    @Test fun lenhDenChayNgayKhongHoiAi() {
        noi("tắt đèn"); assertFalse(S.on.value); assertEquals(listOf("Em đã tắt đèn rồi"), doc)
        noi("bật đèn"); assertTrue(S.on.value)
        noi("độ sáng ba mươi phần trăm"); assertEquals(30, S.bri[0])
        noi("màu xanh lá"); assertEquals(0x41E01F, S.col[0]); assertTrue(hop.daGui.isNotEmpty())
        noi("khu vực 2 màu đỏ và sáng hơn"); assertEquals(0xFF2A48, S.col[2]); assertEquals(0x41E01F, S.col[1])
        assertTrue(MayGia.daGoi.isEmpty()); assertEquals(2, S.voiceState.intValue)
    }
    @Test fun tenCheDoNgheSaiVanHieu() { noi("chế độ quận đủ màu"); assertEquals(12, S.mode.intValue); assertEquals(1, doc.size) }
    @Test fun goiSkOiThiHoiAiRoiChayLenh() {
        MayGia.mayChu = { TraLoi(200, """{"status":"ok","reply":"Em để màu tím cho dịu nhé","command":"màu tím"}""") }
        noi("ét ca ơi tôi hơi buồn ngủ"); assertEquals(1, MayGia.daGoi.size)
        val q = MayGia.daGoi[0]; assertEquals("chat", q.optString("action")); assertEquals("tôi hơi buồn ngủ", q.optString("text")); assertEquals(Act.ids().first, q.optString("device"))
        assertEquals(0x8A00FF, S.col[0]); assertEquals(listOf("Em để màu tím cho dịu nhé"), doc); assertTrue(Ai.active()); assertEquals(2, Voice.chat.size)
        noi("còn màu nào khác nữa không"); assertEquals(2, MayGia.daGoi.size); assertEquals(1, MayGia.daGoi[1].optList("history").size)
        g.qua(Ai.SESSION_MS + 1000); Ai.endIfExpired(); assertFalse(Ai.live.value)
    }
    @Test fun matMangThiNoiRo() { noi("SK ơi kể chuyện vui"); assertEquals(listOf("Em chưa nối được mạng để hỏi trợ lý AI."), doc); assertEquals(6, S.voiceState.intValue) }
    @Test fun mayChuChuaBatAi() { MayGia.mayChu = { TraLoi(404, "") }; noi("SK ơi kể chuyện vui"); assertEquals(listOf("Trợ lý AI chưa được bật trên máy chủ."), doc) }
    @Test fun goiTenTrongThiNgheTiep() { val n = nghe; noi("SK ơi"); assertEquals(listOf("Dạ, em nghe"), doc); assertEquals(n + 1, nghe) }
    @Test fun dongTrongLucChoAiThiBoCauTraLoi() {
        MayGia.mayChu = { Voice.close(); TraLoi(200, """{"status":"ok","reply":"muộn","command":"tắt đèn"}""") }
        noi("SK ơi kể chuyện vui"); assertTrue(doc.isEmpty()); assertTrue(S.on.value); assertEquals(0, S.voiceState.intValue)
    }
    @Test fun thuIphoneKhongCoThiNoiThang() {
        for (c in listOf("bật nút nổi", "tắt báo rẽ", "tắt lời chào", "bật báo camera")) { noi(c); assertEquals(listOf(KHONG_CO), doc, c) }
        assertTrue(MayGia.daGoi.isEmpty())
        noi("tắt hết cảnh báo"); assertEquals(1, doc.size)
        noi("bật tất cả cảnh báo"); assertFalse(S.warnOn.value || S.camWarn.value || S.redCamWarn.value || S.banWarn.value, "không bật thứ iPhone không có")
    }
    @Test fun khongBietLenhThiNoiChuaCo() { noi("abc xyz"); assertEquals(listOf("Em chưa có lệnh này"), doc); assertEquals(3, S.voiceState.intValue) }
    @Test fun khongNgheThayGiThiTuAn() { Voice.show(1); Voice.results(emptyList()); assertEquals(0, S.voiceState.intValue) }
    @Test fun hoiThoiTiet() {
        var xin = 0; val cuXin = Weather.xinViTri; Weather.xinViTri = { xin++ }
        try { noi("thời tiết"); g.qua(3000); assertEquals(1, xin); assertTrue(doc.last().startsWith("Em chưa biết vị trí xe")) } finally { Weather.xinViTri = cuXin }
        S.lat = 21.0278; S.lon = 105.8342; assertEquals("21.03", Weather.hai(S.lat)); assertEquals("-0.05", Weather.hai(-0.05))
        MayGia.mayChu = { TraLoi(200, """{"current":{"temperature_2m":24.6,"weather_code":61},"hourly":{"precipitation_probability":[10,55,null]}}""") }
        noi("thời tiết"); g.qua(3000); assertEquals("Thời tiết bây giờ: mưa nhẹ, 25 độ. Khả năng mưa trong 3 giờ tới là 55 phần trăm, anh nhớ mang ô.", doc.last())
    }
}
