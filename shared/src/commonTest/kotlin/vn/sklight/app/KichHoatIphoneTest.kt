package vn.sklight.app

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** Kích hoạt trên iPhone, máy chủ giả trả lời đúng mẫu của Lệnh 750 SK Core. */
class KichHoatIphoneTest {
    private lateinit var g: HenGioGia
    private val cu = Act.luong
    @BeforeTest fun dat() {
        g = dungS(HopGia()); daBatThu = { g.bayGio }; MayGia.laIphone = true; MayGia.coMang = true; MayGia.khoDs.remove("act"); MayGia.daGoi.clear(); MayGia.daNoi.clear()
        Act.luong = CoroutineScope(Dispatchers.Unconfined); S.dev.value = false; Act.init()
    }
    @AfterTest fun tra() { Act.clearMaster(); MayGia.khoDs.remove("act"); MayGia.coMang = true; MayGia.mayChu = { throw IllegalStateException("khong co mang") }; daBatThu = null; Act.luong = cu; Act.ok.value = false; Act.gate.value = Gate.OPEN; traS() }

    private fun ok(state: String, skips: Int = 0, them: String = "") = TraLoi(200, """{"status":"ok","state":"$state","skips_left":$skips,"window_s":0,"need_customer":${state != "done"},"need_plate":false$them}""")
    private fun nhap(ma: String): String { var r = ""; Act.activate(ma) { r = it }; return r }

    @Test fun hopMoiHoiMaVaGuiMaHopCuaIphone() {
        MayGia.mayChu = { ok("none") }
        Act.onConnected("UUID-1"); assertEquals(Gate.ASK_CODE, Act.gate.value); assertFalse(Act.ok.value); assertTrue(canNhapMa())
        val q = MayGia.daGoi.single()
        assertEquals(listOf("check_box", "ios", "UUID-1", "i-thu", "2"), listOf("action", "platform", "peer_id", "device_id", "flow").map { q.optString(it) })
        assertFalse(q.has("box_id"))
        MayGia.mayChu = { ok("trial", 5) }
        assertEquals("ok", nhap("ab-c2 34")); assertEquals("ABC234", MayGia.daGoi.last().optString("code"))
        assertEquals(Gate.ASK_INFO, Act.gate.value); assertTrue(canNhapMa())
        Act.skip(); assertEquals(Gate.OPEN, Act.gate.value); assertFalse(canNhapMa())
    }

    @Test fun hetNamLanThiNhapLaiMotLanMoiNgay() {
        MayGia.mayChu = { ok("trial", 0) }
        assertEquals("ok", run { Act.onConnected("UUID-1"); nhap("ABC234") })
        assertEquals(Gate.OPEN_REMIND, Act.gate.value)
        g.qua(3_600_000); Act.onConnected("UUID-1"); assertEquals(Gate.OPEN_REMIND, Act.gate.value, "trong ngày không hỏi lại, câu trả lời của máy chủ không làm mất giờ nhập mã")
        g.qua(ActRule.DAY_MS); Act.refreshOnce(); assertEquals(Gate.OPEN_REMIND, Act.gate.value, "đang dùng thì không khóa giữa chừng")
        Act.onConnected("UUID-1"); assertEquals(Gate.ASK_CODE, Act.gate.value); assertTrue(Act.trial.value)
        // mất mạng: mã sai không mở, đúng mã cũ thì mở
        MayGia.coMang = false; MayGia.mayChu = { throw HetGio() }
        Act.onConnected("UUID-1"); assertEquals(Gate.ASK_CODE, Act.gate.value, "mất mạng cũng không khóa cứng")
        assertEquals("network", nhap("XYZ234")); assertEquals(Gate.ASK_CODE, Act.gate.value)
        assertEquals("ok", nhap("ABC234")); assertEquals(Gate.OPEN_REMIND, Act.gate.value)
    }

    @Test fun maBiTuChoiThiKhongMoBangMaCu() {
        MayGia.mayChu = { ok("trial", 0) }; Act.onConnected("U"); nhap("ABC234"); g.qua(ActRule.DAY_MS * 2); Act.onConnected("U")
        MayGia.mayChu = { TraLoi(409, """{"status":"limit_reached","reason":"phones"}""") }
        assertEquals("limit_reached", nhap("ABC234")); assertEquals(Gate.ASK_CODE, Act.gate.value)
    }

    @Test fun iphoneBiThayThiLanNoiSauHoiMa() {
        MayGia.mayChu = { ok("done", 0, ""","activated_at":"2027-01-01","warranty_until":"2029-01-01"""") }
        Act.onConnected("U"); assertEquals(Gate.OPEN, Act.gate.value); assertEquals("2029-01-01", Act.until.value)
        MayGia.coMang = false; MayGia.mayChu = { throw HetGio() }; Act.onConnected("U"); assertEquals(Gate.OPEN, Act.gate.value, "mất mạng vẫn dùng được")
        MayGia.coMang = true; MayGia.mayChu = { ok("none") }; Act.onConnected("U"); assertEquals(Gate.ASK_CODE, Act.gate.value)
    }

    private fun luuKhach(bien: String, tho: Boolean): String { var r = ""; Act.setCustomer(Js().put("phone", "0900000000").put("plate", bien), bien.isEmpty(), tho) { r = it }; return r }

    @Test fun thoDienHoVanDungDuocVaKhongLuuKhach() {
        MayGia.mayChu = { ok("trial", 5) }; Act.onConnected("U"); nhap("ABC234")
        MayGia.mayChu = { ok("done") }
        assertEquals("ok", luuKhach("30A12345", true)); assertTrue(MayGia.daGoi.last().optBoolean("tech")); assertEquals("0900000000", MayGia.daGoi.last().optJs("customer")!!.optString("phone"))
        assertEquals(Gate.OPEN, Act.gate.value); assertTrue(Act.mayTho()); assertEquals(null, Act.khachCu(), "máy thợ không giữ thông tin khách")
        Act.onConnected("U"); assertEquals(Gate.OPEN, Act.gate.value)
    }

    @Test fun hopThuHaiDungLaiThongTinDaKhai() {
        assertEquals(null, Act.khachCu())
        MayGia.mayChu = { ok("trial", 5) }; Act.onConnected("U"); nhap("ABC234")
        MayGia.mayChu = { TraLoi(400, """{"status":"invalid_input","field":"plate"}""") }; luuKhach("X", false); assertEquals(null, Act.khachCu(), "chưa lưu được thì không nhớ")
        MayGia.mayChu = { ok("done") }; assertEquals("ok", luuKhach("30A12345", false))
        Act.onConnected("V"); assertEquals("30A12345", Act.khachCu()!!.optString("plate")); assertEquals("0900000000", Act.khachCu()!!.optString("phone"))
        luuKhach("29B99999", true); assertEquals(null, Act.khachCu(), "đánh dấu máy thợ thì xóa")
        luuKhach("29B99999", false); assertFalse(Act.mayTho()); assertEquals("29B99999", Act.khachCu()!!.optString("plate"))
    }

    @Test fun maCuaHopKhacThiBaoRieng() {
        MayGia.mayChu = { ok("none") }; Act.onConnected("U")
        MayGia.mayChu = { TraLoi(409, """{"status":"limit_reached","reason":"other_box"}""") }
        assertEquals("other_box", nhap("ABC234")); assertEquals(Gate.ASK_CODE, Act.gate.value)
    }

    @Test fun maDaiLyBaMuoiPhut() {
        MayGia.mayChu = { TraLoi(200, """{"status":"ok","master":true,"label":"Đại lý A","seconds_left":1800}""") }
        Act.onConnected("U"); assertEquals("ok", nhap("ABCD2345")); assertEquals("Đại lý A", Act.master.value); assertTrue(Act.ok.value)
        g.qua(29 * 60_000L); assertTrue(Act.ok.value)
        MayGia.mayChu = { ok("none") }; g.qua(2 * 60_000L); assertFalse(Act.ok.value); assertTrue(Act.timeUp.value)
    }

    @Test fun androidVanGuiDiaChiHopVaVanKhoaKhiHetLan() {
        MayGia.laIphone = false
        try {
            MayGia.mayChu = { ok("trial", 0) }; Act.onConnected("AA:BB"); assertEquals(Gate.FORCE_INFO, Act.gate.value)
            val q = MayGia.daGoi.last(); assertEquals("AA:BB", q.optString("box_id")); assertFalse(q.has("peer_id")); assertFalse(q.has("platform"))
            MayGia.coMang = false; MayGia.mayChu = { throw HetGio() }; Act.onConnected("AA:BB"); assertEquals(Gate.NEED_NET, Act.gate.value)
        } finally { MayGia.laIphone = true }
    }

    @Test fun docGhiJson() {
        val j = Js.doc(""" {"a":"x\"\\\n\u1ec7","b":[1,2.5,null,{"c":true}],"d":-12,"e":null} """)
        assertEquals("x\"\\\nệ", j.optString("a")); assertEquals(-12, j.optInt("d")); assertTrue(j.isNull("e")); assertTrue(j.isNull("khong")); assertEquals("", j.optString("khong"))
        assertTrue((j.optList("b")[3] as Js).optBoolean("c")); assertEquals(j.toString(), Js.doc(j.toString()).toString())
        for (s in listOf("", "{", "{\"a\"}", "[1]", "{} x", "{\"a\":\"\\x\"}", "<html>")) assertTrue(runCatching { Js.doc(s) }.isFailure, s)
    }
}
