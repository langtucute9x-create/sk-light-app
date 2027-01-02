package vn.sklight.app

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Biển camera của Gofa (ảnh chụp trên xe 02/01/2027): vành đỏ dính vạch nối tới chỗ đặt camera. */
class TimBienTest {
    private fun tim(im: BufferedImage): List<Pair<Int, IntArray>> {
        val px = im.getRGB(0, 0, im.width, im.height, null, 0, im.width)
        return TimBien.vanh(px, im.width, im.height).map { TimBien.loai(im.width, im.height, it) { x, y -> px[y * im.width + x] }.first to it }
    }
    private fun nen(w: Int, h: Int, ve: (java.awt.Graphics2D) -> Unit) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { im ->
        val g = im.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.color = Color(0xE8E0DE); g.fillRect(0, 0, w, h); ve(g); g.dispose()
    }

    @Test fun anhThatTrenXe() {
        val goc = ImageIO.read(javaClass.getResource("/gofa-camera.png"))
        for (rong in 90..220 step 10) {
            val im = nen(720, 400) { it.drawImage(goc, 101, 103, rong, goc.height * rong / goc.width, null) }
            val k = tim(im); assertEquals(listOf(4), k.map { it.first }, "viên thuốc rộng $rong")
            val b = k[0].second; val giua = (b[0] + b[2]) / 2f - 101
            assertTrue(giua / rong in 0.36f..0.50f, "tâm biển $giua của $rong")
        }
    }

    @Test fun vachNoiMoiHuong() {
        for (r in 11..26) for ((dx, dy) in listOf(0 to 0, -1 to 0, 1 to 0, 0 to 1, 0 to -1, -1 to 1, 1 to -1)) {
            val im = nen(360, 300) { g ->
                val cx = 180; val cy = 150; g.color = Color(0xE5353A)
                g.stroke = java.awt.BasicStroke(2.4f); g.drawLine(cx, cy, cx + dx * r * 2, cy + dy * r * 2); if (dx != 0 || dy != 0) g.fillOval(cx + dx * r * 2 - 3, cy + dy * r * 2 - 3, 6, 6)
                g.fillOval(cx - r, cy - r, 2 * r, 2 * r); g.color = Color.WHITE; val i = (r * 0.8).toInt(); g.fillOval(cx - i, cy - i, 2 * i, 2 * i)
                g.color = Color(0x222222); g.fillRect(cx - r / 3, cy - r / 5, r * 2 / 3, r * 2 / 5)
            }
            val k = tim(im); assertEquals(listOf(4), k.map { it.first }, "bán kính $r, vạch $dx,$dy")
            val b = k[0].second; assertTrue(kotlin.math.abs((b[0] + b[2]) / 2 - 180) <= 5 && kotlin.math.abs((b[1] + b[3]) / 2 - 150) <= 5, "lệch tâm $r $dx,$dy ${b.toList()}")
        }
    }

    @Test fun xeDoVaVachDoKhongPhaiBien() {
        val im = nen(360, 300) { g -> g.color = Color(0xE5353A); g.fillRoundRect(40, 40, 40, 60, 10, 10); g.fillRect(120, 200, 200, 5); g.fillRect(300, 20, 6, 120) }
        assertEquals(emptyList(), tim(im).map { it.first })
    }

    @Test fun anhCaManHinhNeuCo() {
        val f = File(System.getenv("ANH_MAN_HINH") ?: return)
        val goc = ImageIO.read(f); val im = nen(720, goc.height * 720 / goc.width) { it.drawImage(goc, 0, 0, 720, goc.height * 720 / goc.width, null) }
        println("ANH: " + tim(im).joinToString { "${it.first} ${it.second.toList()}" })
    }
}
