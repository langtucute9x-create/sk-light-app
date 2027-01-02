package vn.sklight.app

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrangThaiTest {
    private val h = HopGia(); private val g = dungS(h)
    @AfterTest fun tra() = traS()

    /** Tệp cài đặt của người đang dùng 1.4.271: mỗi khóa một giá trị khác mặc định. */
    private val cu: Map<String, Any> = mapOf(
        "mac" to "AA:BB:CC:DD:EE:01", "invert2" to true, "warnOn" to true, "turnStyle" to 1, "turnFlip" to true, "txTurnRev" to true, "turnDir" to 21, "turnFx" to 2, "turnSpd" to "3,4,5",
        "alertDist" to 200, "alertMaxSec" to 9, "speedWarn" to true, "camWarn" to true, "redCamWarn" to true, "banWarn" to true, "limitChgWarn" to true, "camDist" to 250,
        "alertZone" to "1,2,0,1,2,0,1,2,0,1", "alertCol" to "6,5,4,3,2,1,0,6,5,4", "drvOn" to true, "drvYield" to false, "drvLostOff" to false, "drvAuto" to true, "drvStyle" to "1,0", "speedZoneB" to 2,
        "bri" to "70,60,50", "on" to false, "dayBri" to "90,80,70", "nightOn" to true, "nightMode" to 1, "nightFrom" to 1100, "nightTo" to 350, "nightBri" to 20,
        "idleOn" to true, "idleDelay" to 30, "limitOsm" to false, "idleStyle" to 2, "idleClock" to 3, "idleBg" to 4, "menuTop2" to false, "voiceReply" to false, "z2Speed" to 8, "voiceQuiet" to true,
        "lang" to 0, "themeMode2" to 1, "themeAccent" to 1, "themeFont2" to 1, "themeStyle2" to 1, "uiGlass1" to true, "themeCorner" to 0, "themeFx2" to false, "themeScale" to 2,
        "customs" to "1122867,4478310", "pins" to "7,12", "boxPos" to "1,2,3,4", "boxPosMac" to "AA:BB:CC:DD:EE:01", "autoZ2" to 2, "alertsFold" to true, "drvFold" to true,
        "screenAuto2" to false, "floatSize" to 200, "khoaLa" to "giu", "p07Hold" to "")

    @Test fun lenBanMoiGiuNguyenCaiDatCu() {
        val k = MayGia.kho("sklight"); val truoc = HashMap(k.d)
        try {
            k.d.clear(); k.d.putAll(cu); S.customs.clear(); S.pins.clear()
            S.docCaiDat(); S.saveSettings()
            for ((ten, v) in cu) {
                val moi = k.d[ten]
                if (v is String && ten in listOf("boxPos", "alertZone", "alertCol", "drvStyle")) assertTrue((moi as String).startsWith(v), "$ten: $moi") else assertEquals(v, moi, ten)
            }
        } finally { k.d.clear(); k.d.putAll(truoc); S.customs.clear(); S.pins.clear(); Theme.style.intValue = Theme.GLASS }
    }
    @Test fun caiMoiThiMacDinhDung() {
        val k = MayGia.kho("sklight"); val truoc = HashMap(k.d)
        try { k.d.clear(); S.docCaiDat(); assertEquals(Theme.GLASS, Theme.style.intValue); assertEquals(true, k.d["uiGlass1"]); assertEquals(6, listOf(S.turnDir.intValue).first().countOneBits()) }
        finally { k.d.clear(); k.d.putAll(truoc) }
    }
    @Test fun caiMoiBatSanDiuDenVaManHinhCho() {
        val k = MayGia.kho("sklight"); val truoc = HashMap(k.d)
        try {
            k.d.clear(); S.docCaiDat()
            assertTrue(S.nightOn.value); assertEquals(0, S.nightMode.intValue); assertTrue(S.idleOn.value); assertEquals(60, S.idleDelay.intValue)
            k.d.putAll(mapOf("nightOn" to false, "idleOn" to false, "idleDelay" to 10)); S.docCaiDat()
            assertEquals(listOf(false, false, 10), listOf(S.nightOn.value, S.idleOn.value, S.idleDelay.intValue), "máy đang dùng thì giữ nguyên")
        } finally { k.d.clear(); k.d.putAll(truoc); S.docCaiDat() }
    }
    @Test fun gioMatTroi() {
        val cu = S.lat to S.lon
        try {
            S.lat = 21.03; S.lon = 105.83; val (moc, lan) = Night.sunToday()!!
            if (lich().lechPhut == 420) {
                assertTrue(moc in 300..410 && lan in 1030..1130, "Hà Nội: ${Night.hm(moc)} ${Night.hm(lan)}")
                S.lat = Double.NaN; S.lon = Double.NaN; assertTrue(Night.tamTinh()); val (m2, l2) = Night.sunToday()!!
                assertTrue(kotlin.math.abs(m2 - moc) <= 45 && kotlin.math.abs(l2 - lan) <= 45, "tạm tính: ${Night.hm(m2)} ${Night.hm(l2)}")
            }
        } finally { S.lat = cu.first; S.lon = cu.second }
    }
    @Test fun chuaDocKhoiThiKhongGhi() {
        S.blk = null; S.got06 = false; S.got08 = false
        S.setBlk(4, 0x80, 0x80); S.setLed(1, 77); S.setWDir(2, true); g.qua(3000)
        assertEquals(emptyList(), h.daGui.filter { it.startsWith("2E8D") }, "chưa đọc được khối thì chỉ được hỏi lại, không được ghi đè")
    }
    @Test fun keoMauChiLuuMotLanSauCung() {
        val k = MayGia.kho("sklight"); k.d.remove("col")
        for (i in 1..20) { S.setColor(i * 1000); g.qua(20) }
        assertEquals(null, k.d["col"]); g.qua(600); assertTrue((k.d["col"] as String).startsWith("20000"))
    }
    @Test fun demoKhongDungHopThatVaNhoQuaLanMo() {
        Demo.start(); assertEquals(Demo.NAME, S.devName.value); assertTrue(S.connected.value); S.setPower(true); g.qua(500); assertEquals(0, h.daGui.size)
        Demo.on.value = false; Demo.restore(); assertTrue(Demo.on.value); Demo.stop(); Demo.restore(); assertEquals(false, Demo.on.value)
    }
}
