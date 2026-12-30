package vn.sklight.app

import android.content.Intent
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Mở từng trang ở chế độ Demo rồi chụp, để so giao diện trước và sau khi chuyển mã. Đặt màn máy ảo thật cao thì một ảnh đủ cả trang. */
@RunWith(AndroidJUnit4::class)
class ChupTrangTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    /** tên, trang chính, trang con */
    private val trang = listOf(
        Triple("01-den", 0, 0), Triple("02-chao-mung", 1, 0), Triple("03-dan-duong", 2, 0), Triple("04-cai-dat", 3, 0),
        Triple("05-giao-dien", 3, 1), Triple("06-ngon-ngu", 3, 2), Triple("07-ghep-hop-phu", 3, 5), Triple("08-huong-sang", 3, 6),
        Triple("09-mau-chao", 3, 7), Triple("10-nha-may", 3, 8), Triple("11-chuc-nang-xe", 3, 9), Triple("12-loai-xe", 3, 11),
        Triple("13-cam-nang", 3, 12), Triple("14-nang-cap", 3, 17), Triple("15-trang-thai-xe", 3, 24), Triple("16-man-cho", 3, 25)
    )

    @Test fun chup() {
        val ctx = ins.targetContext
        val ten = InstrumentationRegistry.getArguments().getString("ten") ?: "chup"
        val thu = File(ctx.getExternalFilesDir(null), ten).apply { deleteRecursively(); mkdirs() }
        val lac = ArrayList<String>()
        val ghi = java.util.concurrent.Executors.newFixedThreadPool(4)
        ins.runOnMainSync {
            SA.init(ctx); Setup.markAsked(ctx); splashDone = true
            S.savedMac = "00:00:00:00:00:01"                 // có hộp đã nhớ thì app không bật bảng Tìm hộp đèn che trang
            Theme.fx.value = InstrumentationRegistry.getArguments().getString("hieuung") == "1"                           // tắt nền chuyển động để hai lần chụp giống nhau
            S.on.value = true; S.mode.intValue = 0; S.speed.intValue = 5; S.sceneSel.intValue = -1; S.customs.clear(); S.pins.clear()
            for (i in 0..2) { S.bri[i] = 100; S.col[i] = 0xFF2A48 }
            Scenes.load(null)
            if (!Demo.on.value) Demo.start()
        }
        ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(3000)
        for (t in 1..4) { ins.runOnMainSync { S.goTab.intValue = t % 4 }; Thread.sleep(1200) }      // mở qua một lượt cho máy nạp xong mã, tránh chụp trúng trang trước
        ins.runOnMainSync { S.goTab.intValue = 3; S.subPage.intValue = 1 }; Thread.sleep(3500)      // trang Giao diện lần đầu phải nạp hình robot, khựng hơn 1 giây
        for (toi in listOf(false, true)) {
            ins.runOnMainSync { Theme.mode.intValue = if (toi) 1 else 0 }
            for ((t, tab, con) in trang) {
                ins.runOnMainSync { S.subPage.intValue = 0; S.goTab.intValue = tab }
                Thread.sleep(150)
                ins.runOnMainSync { S.subPage.intValue = con }
                Thread.sleep(1200)
                val b = ins.uiAutomation.takeScreenshot()
                if (S.subPage.intValue != con) lac.add("$t-$toi: đang ở ${S.subPage.intValue}")      // app tự rời trang là lỗi, không phải máy vẽ chậm
                val f = File(thu, "$t-${if (toi) "toi" else "sang"}.png")
                ghi.execute { f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
        }
        ghi.shutdown(); ghi.awaitTermination(60, java.util.concurrent.TimeUnit.SECONDS)
        ins.runOnMainSync { Demo.stop(false); S.savedMac = "" }
        org.junit.Assert.assertTrue("Tự rời trang: $lac", lac.isEmpty())
    }
}
