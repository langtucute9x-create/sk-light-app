package vn.sklight.driver

import org.junit.Assert.assertEquals
import org.junit.Test

/** Kiểm tra các con số cảnh báo. Chạy tự động mỗi lần build trên GitHub Actions; sai là build dừng, không phát hành. */
class RulesTest {
    private fun law(kmh: Float, start: Int = 40) = Rules.minDist(kmh, start, 0, 2f)

    @Test fun duoiTocDoBatDauThiChuaCanhBao() {
        assertEquals(-1f, law(39f), 0f)
        assertEquals(-1f, law(55f, 60), 0f)
        assertEquals(-1f, Rules.minDist(20f, 30, 1, 2f), 0f)
    }

    @Test fun theoQuyDinhThongTu38() {
        assertEquals(35f, law(60f), 0f)
        assertEquals(55f, law(61f), 0f)
        assertEquals(55f, law(80f), 0f)
        assertEquals(70f, law(81f), 0f)
        assertEquals(70f, law(100f), 0f)
        assertEquals(100f, law(101f), 0f)
        assertEquals(100f, law(120f), 0f)
        assertEquals(100f, law(140f), 0f) // trên 120 km/h app giữ mức 100 m
    }

    @Test fun gpsLechNuaKmVanDungMuc() {
        assertEquals(35f, law(59.6f), 0f)
        assertEquals(35f, law(60.4f), 0f)
        assertEquals(55f, law(80.4f), 0f)
        assertEquals(70f, law(100.4f), 0f)
    }

    @Test fun duoi60TinhTheoHaiGiay() {
        assertEquals(50f / 3.6f * 2f, law(50f), 0.01f)
        assertEquals(40f / 3.6f * 2f, law(40f), 0.01f)
    }

    @Test fun cheDoTheoGiay() {
        assertEquals(80f / 3.6f * 3f, Rules.minDist(80f, 40, 1, 3f), 0.01f)
        assertEquals(100f / 3.6f * 1.5f, Rules.minDist(100f, 40, 1, 1.5f), 0.01f)
    }

    @Test fun nguongGan() {
        assertEquals(35f, Rules.nearDist(35f), 0.01f)
        assertEquals(100f, Rules.nearDist(100f), 0.01f)
        assertEquals(20f, Rules.nearDist(20f), 0.01f)
    }

    @Test fun mucCanhBao() {
        assertEquals(0, Rules.level(-1f, 55f))    // không có vật phía trước
        assertEquals(4, Rules.level(30f, -1f))    // chưa đủ tốc độ
        assertEquals(2, Rules.level(54.9f, 55f, 1, 70f)); assertEquals(3, Rules.level(23f, 55f, 1, 70f)); assertEquals(2, Rules.level(23.6f, 55f, 1, 70f))  // vàng dưới mức tối thiểu, đỏ dưới 1,2 giây
        assertEquals(3, Rules.level(25f, 55f, 1, 70f, 3)); assertEquals(2, Rules.level(57f, 55f, 1, 70f, 2)); assertEquals(3, Rules.level(20f, 22f, 0, 50f))  // đang báo thì giữ thêm một chút
        assertEquals(1, Rules.level(55f, 55f))    // đúng mức tối thiểu: đạt
        assertEquals(2, Rules.level(63f, 55f, 0))    // báo sớm: 55 x 1,15 = 63,25
        assertEquals(1, Rules.level(63.3f, 55f))  // an toàn
    }

    @Test fun congThucKhoangCach() {
        // hình cao 480, góc nhìn dọc 50 độ → tiêu cự khoảng 514,7 điểm ảnh
        val f = Rules.focalPx(480f, 50f)
        assertEquals(514.7f, f, 0.5f)
        // camera cao 1,25 m, đáy khung dưới chân trời 32 điểm ảnh → khoảng 20,1 m
        assertEquals(20.1f, Rules.distance(1.25f, f, 32f), 0.1f)
        // gấp đôi số điểm ảnh thì gần còn một nửa
        assertEquals(Rules.distance(1.25f, f, 32f) / 2f, Rules.distance(1.25f, f, 64f), 0.01f)
        assertEquals(-1f, Rules.distance(1.25f, f, 1f), 0f) // sát chân trời: không tính
    }

    @Test fun khoangCachTinhTuDauXe() {
        assertEquals(18.5f, Rules.fromBumper(20f, 1.5f), 0.001f)   // camera cách đầu xe 1,5 m
        assertEquals(20f, Rules.fromBumper(20f, 0f), 0.001f)
        assertEquals(0.1f, Rules.fromBumper(1f, 1.5f), 0.001f)     // không xuống dưới 0,1 m
        assertEquals(-1f, Rules.fromBumper(-1f, 1.5f), 0f)          // không có vật thì giữ -1
    }

    @Test fun chanTroiSuyTuOToCon() {
        // ô tô rộng 1,8 m cách 20 m, camera cao 1,25 m, tiêu cự bất kỳ: suy ngược phải ra đúng chân trời, không phụ thuộc tiêu cự
        for (f in floatArrayOf(300f, 515f, 900f)) {
            val hy = 240f
            val widthPx = f * 1.8f / 20f
            val bottom = hy + Rules.focalPx(1f, 90f) * 0f + 1.25f * f / 20f
            assertEquals(hy, Rules.horizonFromCar(bottom, widthPx, 1.25f), 0.01f)
        }
    }

    // 0.7.4: tốc độ xe từ SK Light (hộp CAN) được dùng trước GPS; số R tạm dừng cảnh báo xe phía trước
    @Test fun tocDoXeTruocGps() {
        assertEquals(52f, Rules.pickSpeed(52, 48f), 0f)
        assertEquals(0f, Rules.pickSpeed(0, 30f), 0f)
        assertEquals(48f, Rules.pickSpeed(-1, 48f), 0f)
        assertEquals(-1f, Rules.pickSpeed(-1, -1f), 0f)
    }

    @Test fun soLuiTamDungCanhBao() {
        assertEquals(3, Rules.levelDrive(10f, 35f, 1, false, 60f))
        assertEquals(0, Rules.levelDrive(10f, 35f, 1, true))
        assertEquals(0, Rules.levelDrive(-1f, 35f, 1, true))
    }
}
