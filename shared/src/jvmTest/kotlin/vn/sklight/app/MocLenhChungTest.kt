package vn.sklight.app

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Cùng kịch bản với MocLenhTest của app Android, chạy trên phần chung với hộp giả: lệnh phải khớp tệp mốc từng dòng. Lệch thì sửa mã, không sửa tệp mốc. */
class MocLenhChungTest {
    private val h = HopGia(); private val ra = ArrayList<String>(); private val khung = ArrayList<String>()
    @AfterTest fun tra() { h.ngheLenh = null; Auto.leave(); traS() }

    private fun kichBan(ten: String, cho: Long = 0, viec: () -> Unit) {
        h.datTxt(false); Cong.duocGui = { true }
        val g = dungS(h); h.ngheLenh = { khung.add(it.hexChu()) }
        g.qua(0); khung.clear()
        viec(); if (cho > 0) g.qua(cho) else { val n = khung.toList(); Auto.leave(); khung.clear(); khung.addAll(n) }
        if (khung.isEmpty()) ra.add("$ten|0|-") else khung.forEachIndexed { i, k -> ra.add("$ten|$i|$k") }
    }

    @Test fun khopMoc() {
        kichBan("bat") { S.setPower(true) }
        kichBan("tat") { S.setPower(false) }
        kichBan("do-sang-30") { S.setBright(30) }
        kichBan("do-sang-khu-1") { S.setZoneSel(1); S.setBright(45) }
        kichBan("mau-do-dong-nhat") { S.setColor(0xFF0000) }
        kichBan("mau-khu-2") { S.setColorZone(2); S.setColor(0x17F4EA) }
        kichBan("mau-khi-dang-hieu-ung", 1300) { S.pickEffect(Effects.byId(7)!!); S.setColor(0x4E78FF) }
        kichBan("mau-khi-chay-duoi", 1300) { S.pickEffect(Effects.byId(12)!!); S.setColor(0x4E78FF) }
        kichBan("dao-mau") { S.setInvert(true) }
        for (e in Effects.groups.flatMap { it.items }.distinctBy { it.id }) {
            kichBan("hieu-ung-${e.id}") { S.pickEffect(e) }
            if (e.subs.size > 1) kichBan("kieu-con-${e.id}") { S.pickEffect(e); S.pickSub(e, e.subs.size - 1) }
        }
        kichBan("toc-do") { S.speed.intValue = 9; S.pickEffect(Effects.byId(7)!!) }
        for (i in Scenes.presets.indices) kichBan("boi-canh-$i") { Scenes.apply(i) }
        kichBan("vung-2-nhap-nhay") { S.setZ2(2) }
        kichBan("chao-mung-khoi-05", 1300) { S.setBlk(4, 0x80, 0x80) }
        kichBan("chua-doc-khoi-05") { S.blk = null; S.setBlk(4, 0x80, 0x80) }
        kichBan("so-led-06") { S.setLed(1, 77) }
        kichBan("chua-doc-khoi-06") { S.got06 = false; S.setLed(1, 77) }
        kichBan("huong-chay-08", 1500) { S.setWDir(2, true); S.setWSpeed(3); S.setWStart(4) }
        kichBan("chua-doc-khoi-08") { S.got08 = false; S.setWDir(2, true) }
        kichBan("hop-chu") {
            S.txt.value = true; h.datTxt(true)
            S.setPower(false); S.setPower(true); S.setColor(0xFF2A48); Tx.bright(4); Tx.setSplit(true); Tx.setRgbSpeed(10)
            S.sendBright(); S.sendEffect(); S.ble.send(Protocol.query(0x05))          // khung của Pocket Link không được đi xuống hộp chữ
        }
        kichBan("chua-kich-hoat") { Cong.duocGui = { false }; S.setPower(true); S.setColor(0xFF0000); S.ble.send(Protocol.query(0x05)) }

        val moc = javaClass.classLoader.getResource("moc-lenh.txt")!!.readText().replace("\r\n", "\n").trim().lines()
        assertEquals(moc.map { it.substringBefore('|') }.distinct(), ra.map { it.substringBefore('|') }.distinct(), "đủ kịch bản")
        for ((ten, m) in moc.groupBy { it.substringBefore('|') }) assertEquals(m, ra.filter { it.startsWith("$ten|") }, ten)
    }
}
