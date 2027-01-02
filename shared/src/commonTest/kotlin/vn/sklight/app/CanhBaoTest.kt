package vn.sklight.app

import kotlin.test.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** Bộ cảnh báo bằng đèn, mô phỏng và tra giới hạn tốc độ, chạy trên hộp giả. */
class CanhBaoTest {
    private lateinit var hop: HopGia
    private lateinit var g: HenGioGia
    private val cu = Act.luong
    @BeforeTest fun dat() {
        hop = HopGia(); g = dungS(hop); S.connected.value = true; S.on.value = true; S.txt.value = false; Cong.ban = Ban.APK; ganCanhBao()
        S.warnOn.value = true; S.speedWarn.value = true; S.limitOsm.value = true; S.alertDist.intValue = 100; S.mode.intValue = 0
        Act.luong = CoroutineScope(Dispatchers.Unconfined); Limit.luongNen = Dispatchers.Unconfined; hop.daGui.clear()
    }
    @AfterTest fun tra() {
        Sim.stop(); AlertBridge.navOff(); AlertBridge.evClear(); Limit.clearScreen(); Limit.clearOsm(); g.qua(3000)
        S.speedLimit.intValue = 0; S.speedKmh.floatValue = 0f; S.gpsAt = 0; S.warnOn.value = false; S.speedWarn.value = false; S.alertKind.intValue = 0
        Cong.ban = Ban.IPHONE; Cong.denBao = { false }; Cong.mauBao = { 0xFF9600 }; Cong.dangMoPhong = { false }; Cong.nguonGioiHan = { 0 }
        Act.luong = cu; Limit.luongNen = Dispatchers.Default; MayGia.mayChu = { throw IllegalStateException("khong co mang") }; traS()
    }

    @Test fun baoReKhiToiGanRoiTat() {
        AlertBridge.nav("L", 300, "Lê Lợi", "maps"); g.qua(50); assertEquals(0, S.alertKind.intValue)
        AlertBridge.nav("L", 90, "Lê Lợi", "maps"); g.qua(50); assertEquals(1, S.alertKind.intValue); assertTrue(hop.daGui.isNotEmpty())
        AlertBridge.nav("R", 90, "", "maps"); g.qua(50); assertEquals(2, S.alertKind.intValue)
        AlertBridge.navOff(); g.qua(50); assertEquals(0, S.alertKind.intValue)
    }
    @Test fun moPhongQuaTocDoThiDenNhayRoiVeCu() {
        Sim.start(3); g.qua(2000); assertEquals(0, S.alertKind.intValue)
        g.qua(3000); assertEquals(3, S.alertKind.intValue); assertTrue(AlertBridge.lit(1)); val n = hop.daGui.size; g.qua(1000); assertTrue(hop.daGui.size > n, "đèn phải nháy liên tục")
        g.qua(12_000); assertFalse(Sim.running.value); assertEquals(0, S.alertKind.intValue)
    }
    @Test fun lechLanNhayCamRoiVeCu() {
        var can = 10; AlertBridge.baoDriver = { can }
        try {
            AlertBridge.refresh(); g.qua(50); assertEquals(10, S.alertKind.intValue); assertEquals(0xFF4000, AlertBridge.colorOf(10)); assertTrue(AlertBridge.lit(1) && AlertBridge.lit(2))
            val n = hop.daGui.size; g.qua(1000); assertTrue(hop.daGui.size > n, "đèn phải nháy liên tục")
            AlertBridge.nav("L", 90, "", "maps"); g.qua(50); assertEquals(1, S.alertKind.intValue, "nhường báo rẽ"); AlertBridge.navOff(); g.qua(50); assertEquals(10, S.alertKind.intValue)
            can = 8; g.qua(700); assertEquals(8, S.alertKind.intValue, "quá gần chen trước"); can = 0; g.qua(700); assertEquals(0, S.alertKind.intValue)
        } finally { AlertBridge.baoDriver = { 0 }; AlertBridge.refresh(); g.qua(50) }
    }
    @Test fun iphoneMoPhongKhongNhayDenThat() {
        Cong.ban = Ban.IPHONE; assertEquals(listOf(3), loaiMoPhong().map { it.second }); hop.daGui.clear()
        Sim.start(3); g.qua(6000); assertTrue(Sim.speed.floatValue > Sim.LIMIT); assertEquals(0, S.alertKind.intValue); assertTrue(hop.daGui.isEmpty())
    }
    @Test fun gioiHanTuBanDoMoChiHienBien() {
        val goi = ArrayList<Pair<String, String?>>()
        val cuOsm = Limit.goiOsm; Limit.goiOsm = { u, t -> goi.add(u to t); if (goi.size == 1) TraLoi(429, "") else TraLoi(200, """{"elements":[{"tags":{"maxspeed":"50"},"geometry":[{"lat":21.0,"lon":105.8},{"lat":21.002,"lon":105.8}]},{"tags":{}}]}""") }
        try {
            S.speedKmh.floatValue = 70f; S.gpsAt = gio()
            Limit.onLocation(21.001, 105.8, 70f, 0f); g.qua(100)
            assertEquals(2, goi.size, "máy chủ đầu bận thì hỏi máy chủ sau"); assertTrue(goi[0].second!!.startsWith("data=%5Bout%3Ajson%5D"), goi[0].second)
            assertEquals(50, S.speedLimit.intValue); assertEquals(2, Limit.source); assertEquals(0, S.alertKind.intValue, "số bản đồ mở không được nháy đèn")
            Limit.onLocation(21.0011, 105.8, 70f, 0f); g.qua(100); assertEquals(2, goi.size, "trong vùng đã tải thì không hỏi lại")
            Limit.setScreen(50); g.qua(100); assertEquals(1, Limit.source); S.gpsAt = gio(); AlertBridge.refresh(); g.qua(50); assertEquals(3, S.alertKind.intValue, "biển đọc từ app bản đồ thì nháy")
        } finally { Limit.goiOsm = cuOsm }
    }
}
