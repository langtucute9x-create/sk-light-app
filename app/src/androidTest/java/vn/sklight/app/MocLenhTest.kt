package vn.sklight.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Mốc lệnh đèn: chạy các thao tác trên trang Đèn và Chào mừng, chép từng khung app định gửi xuống hộp.
 * Tệp mốc nằm ở shared/src/commonTest/resources/moc-lenh.txt. Chuyển mã sang phần chung mà lệch mốc thì sửa mã, không sửa tệp mốc.
 */
@RunWith(AndroidJUnit4::class)
class MocLenhTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ra = ArrayList<String>()
    private val khung = java.util.Collections.synchronizedList(ArrayList<String>())

    @Before fun mo() = ins.runOnMainSync {
        SA.init(ins.targetContext)
        // 2E90029C.. = CarLive tự hỏi trạng thái xe theo đồng hồ riêng, không do thao tác nào nên không vào mốc
        SA.ble.ngheLenh = { d -> d.joinToString("") { "%02X".format(it) }.let { if (!it.startsWith("2E90029C")) khung.add(it) } }
    }

    @After fun dong() = ins.runOnMainSync { SA.ble.ngheLenh = null; Auto.leave(); S.connected.value = false; Act.ok.value = false }

    private fun hopChu(v: Boolean) { val f = HopChung::class.java.getDeclaredField("txt"); f.isAccessible = true; f.setBoolean(S.ble, v) }

    private fun datLai() {
        S.txt.value = false; hopChu(false); S.connected.value = true; Act.ok.value = true; S.syncUntil = 0L
        Auto.z2.intValue = 0; Auto.leave()
        S.on.value = true; S.zone.intValue = 0; S.czone.intValue = 0
        for (i in 0..2) { S.bri[i] = 100; S.col[i] = 0xFF2A48 }
        S.customs.clear(); S.mode.intValue = 0; for (i in S.sub.indices) S.sub[i] = 0
        S.speed.intValue = 5; S.sens.intValue = 6; S.m1 = 0; S.z2.intValue = 0; S.invert.value = false
        S.onFactory(0x05, 0x04); S.blk = intArrayOf(0x11, 0x44, 0x22, 1, 0x08, 0, 0, 0)
        S.onLeds(intArrayOf(50, 40, 41, 30, 31, 20)); S.on08(0, 0, 0)
        S.sceneSel.intValue = -1; Scenes.load(null)
    }

    /** [cho] = ms chờ các lệnh gửi trễ (gửi lại màu, đọc lại khối). */
    private fun kichBan(ten: String, cho: Long = 0, viec: () -> Unit) {
        ins.runOnMainSync { datLai() }
        ins.waitForIdleSync()
        khung.clear()
        var ngay = emptyList<String>()
        ins.runOnMainSync { viec(); ngay = khung.toList(); if (cho == 0L) Auto.leave() }
        if (cho > 0) { Thread.sleep(cho); ngay = khung.toList() }
        if (ngay.isEmpty()) ra.add("$ten|0|-") else ngay.forEachIndexed { i, k -> ra.add("$ten|$i|$k") }
    }

    @Test fun chepLenh() {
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
            S.txt.value = true; hopChu(true)
            S.setPower(false); S.setPower(true); S.setColor(0xFF2A48); Tx.bright(4); Tx.setSplit(true); Tx.setRgbSpeed(10)
            S.sendBright(); S.sendEffect(); S.ble.send(Protocol.query(0x05))          // khung của Pocket Link không được đi xuống hộp chữ
        }
        kichBan("chua-kich-hoat") { Act.ok.value = false; S.dev.value = false; S.setPower(true); S.setColor(0xFF0000); S.ble.send(Protocol.query(0x05)) }

        val chu = ra.joinToString("\n", postfix = "\n")
        File(ins.targetContext.getExternalFilesDir(null), "moc-lenh.txt").writeText(chu)
        val moc = try { ins.context.assets.open("moc-lenh.txt").bufferedReader().use { it.readText() }.replace("\r\n", "\n") } catch (_: java.io.IOException) { null }
        if (moc != null) assertEquals(moc, chu)
    }
}
