package vn.sklight.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Vị trí chữ lấy theo hai ảnh bong bóng Vietmap Live chụp trên xe 02/01/2027. */
class BongBongTest {
    private fun c(s: String, x: Int, y: Int, w: Int, h: Int) = BongBong.Chu(s, x - w / 2, y - h / 2, x + w / 2, y + h / 2)
    private val thuong = listOf(c("80", 230, 110, 66, 46), c("75", 225, 252, 74, 52), c("km/h", 224, 317, 90, 32), c("50", 220, 495, 48, 34), c("352m", 217, 588, 112, 36))

    @Test fun duBienVaBienSapToi() = assertEquals(BongBong.Kq(80, 75, 50, 352), BongBong.doc(thuong.shuffled()))
    @Test fun nenDoKhongCoBienSapToi() = assertEquals(BongBong.Kq(50, 69, 0, -1), BongBong.doc(listOf(c("50", 238, 130, 62, 44), c("69", 231, 268, 70, 48), c("km/h", 231, 328, 86, 30), c("--", 228, 500, 24, 8))))
    @Test fun chuaCoGioiHan() = assertEquals(0, BongBong.doc(listOf(c("--", 230, 110, 30, 8), c("42", 225, 252, 74, 52), c("km/h", 224, 317, 90, 32)))!!.gioiHan)
    @Test fun bienSapToiKhongCoSo() = assertEquals(BongBong.Kq(80, 75, 0, -1, listOf(listOf(200, 217, 480, 36))), BongBong.doc(thuong.filter { it.chu != "50" && it.chu != "352m" } + c("200 m", 217, 588, 112, 36))?.let { it.copy(hinh = listOf(listOf(it.hinh[0][0], it.hinh[0][1], 480, 36))) })
    @Test fun docSaiChuThiBo() { assertEquals(0, BongBong.doc(thuong.map { if (it.chu == "80") c("83", 230, 110, 66, 46) else it })!!.gioiHan); assertNull(BongBong.doc(thuong.filter { it.chu != "km/h" })) }
    /** Màn SK Driver có biển 80, dưới xa là "68 km/h" nằm ngang: không phải bong bóng. */
    @Test fun manSkDriverKhongPhaiBongBong() = assertNull(BongBong.doc(listOf(c("80", 320, 550, 26, 20), c("68", 322, 885, 44, 36), c("km/h", 364, 896, 28, 12))))
    /** Máy đọc chữ hay nhầm dấu gạch chéo: lấy từ lần đọc ảnh thật. */
    @Test fun chuKmhDocLech() { for (s in listOf("kimh", "km/n", "kmh", "KM/H", "krn/h")) assertEquals(80, BongBong.doc(thuong.map { if (it.chu == "km/h") c(s, 224, 317, 90, 32) else it })!!.gioiHan, s) }
    @Test fun gopMotMoTa() = assertEquals(BongBong.Kq(80, 75, 50, 352), BongBong.docDong(listOf("80", "75", "km/h", "50", "352m")))

    // ba kiểu còn lại và kiểu dọc có camera, toạ độ theo ảnh trang cài đặt của Vietmap
    @Test fun ngangGon() = assertEquals(BongBong.Kq(60, 0, 0, -1), BongBong.doc(listOf(c("00", 318, 910, 54, 32), c("km/h", 317, 947, 52, 20), c("60", 420, 929, 48, 30))))
    @Test fun cotDocCoCamera() { val k = BongBong.doc(listOf(c("60", 747, 805, 26, 18), c("00", 746, 862, 32, 18), c("km/h", 746, 884, 30, 12), c("80", 745, 950, 22, 15), c("200m", 745, 986, 42, 15), c("400m", 744, 1068, 42, 15)))!!
        assertEquals(listOf(60, 0, 80, 200), listOf(k.gioiHan, k.tocDo, k.sapToi, k.con)); assertEquals(400, k.hinh.single()[0]) }
    @Test fun ngangDai() { for (met in listOf(listOf(c("200m", 1197, 983, 52, 17), c("400m", 1269, 984, 52, 17)), listOf(c("200m 400m", 1233, 983, 124, 17)))) {
        val k = BongBong.doc(listOf(c("VIETMAP LIVE", 1165, 894, 134, 18), c("00", 1025, 944, 40, 22), c("km/h", 1025, 970, 38, 15), c("60", 1099, 955, 32, 20), c("80", 1195, 943, 26, 17)) + met)!!
        assertEquals(listOf(60, 0, 80, 200), listOf(k.gioiHan, k.tocDo, k.sapToi, k.con)); assertEquals(400, k.hinh.single()[0]) } }
    @Test fun oVuong() { val k = BongBong.doc(listOf(c("60", 1535, 865, 50, 34), c("00", 1661, 847, 60, 34), c("km/h", 1660, 886, 54, 20), c("80", 1537, 987, 34, 22), c("200m", 1538, 1042, 74, 24), c("400m", 1656, 1043, 74, 24)))!!
        assertEquals(listOf(60, 0, 80, 200), listOf(k.gioiHan, k.tocDo, k.sapToi, k.con)); assertEquals(400, k.hinh.single()[0]) }
    @Test fun oVuongMatBienDangApDung() = assertEquals(0, BongBong.doc(listOf(c("00", 1661, 847, 60, 34), c("km/h", 1660, 886, 54, 20), c("80", 1537, 987, 34, 22)))!!.gioiHan)
    @Test fun dongHoCuaSkLightKhongPhaiBien() {
        // ảnh xe thật 02/01/2027: vạch 80 và 120 trên mặt đồng hồ tốc độ nằm sát "69 km/h"
        fun c(s: String, x: Int, y: Int, w: Int, h: Int) = BongBong.Chu(s, x - w / 2, y - h / 2, x + w / 2, y + h / 2)
        val ds = listOf(c("69", 215, 590, 70, 46), c("km/h", 215, 645, 46, 18), c("80", 160, 525, 18, 14), c("120", 235, 510, 28, 14))
        assertEquals(0, BongBong.doc(ds) { false }!!.gioiHan); assertEquals(69, BongBong.doc(ds) { false }!!.tocDo)
    }
}
