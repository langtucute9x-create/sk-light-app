package vn.sklight.app

import kotlin.test.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/** Nhóm nhiều hộp: hộp kèm giả ghi lại lệnh nhận được. */
class NhomHopTest {
    private class KemGia(val ma: String, val san: (Boolean) -> Unit, val rot: () -> Unit) : NoiKem {
        var lanMo = 0; var daDong = false; var ban = 0; val nhan = ArrayList<String>()
        override fun mo() { lanMo++ }
        override fun dong() { daDong = true }
        override fun ghi(d: ByteArray): Boolean { if (ban > 0) { ban--; return false }; nhan.add(if (d[0] == 0x3C.toByte()) d.decodeToString() else d.hexChu()); return true }
    }
    private lateinit var g: HenGioGia
    private val kem = ArrayList<KemGia>()
    private val cu = Act.luong

    @BeforeTest fun dat() {
        g = dungS(HopGia()); daBatThu = { g.bayGio }; MayGia.khoDs.remove("act"); MayGia.khoDs.remove("myboxes"); kem.clear()
        Act.luong = CoroutineScope(Dispatchers.Unconfined); Act.init()
        MayGia.mayChu = { TraLoi(200, """{"status":"ok","state":"done","skips_left":0,"window_s":0,"need_customer":false,"need_plate":false}""") }
        ganNhom(); Cong.noiKem = { m, s, r -> KemGia(m, s, r).also { kem.add(it) } }
        MayGia.khoDs["myboxes"] = KhoGia(hashMapOf(
            "boxes" to """[{"mac":"A","name":"CZH2-11","nick":"","type":"Pocket Link","last":5},{"mac":"B","name":"CZH2-13","nick":"Xe nhà","type":"Pocket Link","last":4},{"mac":"C","name":"ATW-7","nick":"","type":"ATW","last":3}]""",
            "groups" to """[{"name":"Hai hộp","macs":["A","B"]},{"name":"Lẫn","macs":["A","C"]}]"""))
        Group.init()
        for (m in listOf("A", "B")) Act.onConnected(m)
    }
    @AfterTest fun tra() {
        Group.stop(); Cong.noiKem = { _, _, _ -> null }; Cong.nhanBan = {}; Cong.noiNhom = { false }; Cong.hopDaCo = { false }; Cong.chamLogo = {}
        MayGia.khoDs.remove("act"); MayGia.khoDs.remove("myboxes"); MayGia.mayChu = { throw IllegalStateException("khong co mang") }; daBatThu = null; Act.luong = cu; Act.ok.value = false; Act.gate.value = Gate.OPEN; Group.init(); traS()
    }
    private fun chayNhom(): KemGia { Group.useGroup(0); g.qua(5000); return kem.single() }

    @Test fun docDungDanhSachBanCu() {
        assertEquals(listOf("A", "B", "C"), Group.boxes.map { it.mac }); assertEquals("Xe nhà", Group.title(Group.boxes[1])); assertEquals(listOf("A", "B"), Group.groups[0].macs)
        Group.rename(Group.boxes[0], "Camry \"đỏ\""); Group.init(); assertEquals("Camry \"đỏ\"", Group.boxes[0].nick)
    }
    @Test fun nhomLanHaiHoThiKhongChay() { Group.useGroup(1); g.qua(5000); assertEquals(-1, Group.active.intValue); assertTrue(kem.isEmpty()) }

    @Test fun chepLenhSangHopKem() {
        val k = chayNhom(); assertEquals("B", k.ma); assertEquals(1, k.lanMo); assertEquals(0, Group.state["B"])
        k.san(false); g.qua(200); assertEquals(1, Group.state["B"]); assertEquals(1, k.nhan.size, "vừa nối thì nhận màu đang chạy")
        k.nhan.clear()
        Group.mirror(Protocol.bright(true, true, 50, 50)); Group.mirror(Protocol.query(0x05)); g.qua(200)
        assertEquals(listOf(Protocol.bright(true, true, 50, 50).hexChu()), k.nhan, "chỉ chép độ sáng, màu, hiệu ứng")
        k.nhan.clear(); k.ban = 2; Group.mirror(Protocol.bright(true, true, 10, 10)); g.qua(400); assertEquals(1, k.nhan.size, "máy bận thì gửi lại")
    }
    @Test fun hopKemRotThiTuNoiLai() {
        val k = chayNhom(); k.san(false); k.rot(); assertEquals(2, Group.state["B"]); g.qua(3000); assertEquals(2, k.lanMo)
        Group.stop(); assertTrue(k.daDong); k.rot(); g.qua(5000); assertEquals(2, k.lanMo, "đã thôi nhóm thì không nối lại")
    }
    @Test fun hopKemChuaKichHoatThiBao() { MayGia.khoDs.remove("act"); Act.init(); Act.onConnected("A"); Group.useGroup(0); g.qua(5000); assertTrue(kem.isEmpty()); assertEquals(3, Group.state["B"]) }
    @Test fun moLaiAppThiNoiLaiCaNhom() { Group.useGroup(0); Group.active.intValue = -1; assertEquals(0, Group.lastGroup()); assertTrue(Cong.noiNhom()); assertEquals(0, Group.active.intValue) }
}
