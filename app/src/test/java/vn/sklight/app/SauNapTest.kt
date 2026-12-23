package vn.sklight.app

import org.junit.Assert.*
import org.junit.Test

/** Ba lỗi thấy khi thử máy thật với hộp bàn 23/12/2026: lời mời nạp thừa, tải xong bị đẩy về màn Kích hoạt, nạp xong mất công tắc chức năng xe. */
class SauNapTest {
    private val names = mapOf(1 to "v5w", 4 to "v5z", 5 to "v6a", 6 to "v6b")

    // ---- hộp đã có bản này chưa
    @Test fun `hop bao doi 6 thi khong moi nap v6b du dien thoai chua tung nap hop do`() = assertTrue(Upg.boxHas(0, 6020, 6, 6))
    @Test fun `hop bao doi 5 thi van moi nap v6b`() = assertFalse(Upg.boxHas(0, 6020, 5, 6))
    @Test fun `hop doi cu khong bao so doi thi van moi`() = assertFalse(Upg.boxHas(0, 6020, 0, 6))
    @Test fun `muc khong ro doi thi chi so theo ban dung da nho`() { assertFalse(Upg.boxHas(0, 6020, 6, 0)); assertTrue(Upg.boxHas(6020, 6020, 0, 0)) }
    @Test fun `hop bao doi moi hon muc tren may chu thi khong moi ha cap`() = assertTrue(Upg.boxHas(0, 6020, 7, 6))

    @Test fun `doc doi tu ten ban`() { assertEquals(6, Upg.genOf("MG5 v6b", names)); assertEquals(5, Upg.genOf("mg5 V6A", names)) }
    @Test fun `ten khong co doi thi la 0`() { assertEquals(0, Upg.genOf("Honda 2024", names)); assertEquals(0, Upg.genOf("", names)) }

    // ---- mở trang nạp
    @Test fun `chua kich hoat thi khong mo duoc trang nap`() = assertFalse(Upg.canOpenFlash(connected = true, activated = false, dev = false))
    @Test fun `da kich hoat va dang noi thi mo duoc`() = assertTrue(Upg.canOpenFlash(true, true, false))
    @Test fun `che do nghien cuu thi mo duoc du chua kich hoat`() = assertTrue(Upg.canOpenFlash(true, false, true))
    @Test fun `chua noi hop thi khong mo duoc`() = assertFalse(Upg.canOpenFlash(false, true, false))

    // ---- đặt lại công tắc chức năng xe (khối 05) sau nạp: 0 = không làm gì, 1 = ghi lại, 2 = thôi và báo người dùng
    private val truoc = intArrayOf(0x80, 0x04, 0x00, 0x18, 0x78, 0x00)
    private val macDinh = intArrayOf(0x09, 0x0C, 0x00, 0x10, 0x78, 0x00)
    @Test fun `hop ve mac dinh thi ghi lai gia tri truoc khi nap`() = assertEquals(1, Upg.blkRestore(truoc, macDinh, 0))
    @Test fun `hop da dung gia tri thi khong ghi`() = assertEquals(0, Upg.blkRestore(truoc, truoc.copyOf(), 1))
    @Test fun `ghi hai lan chua duoc thi thoi`() = assertEquals(2, Upg.blkRestore(truoc, macDinh, 2))
    @Test fun `khong co ban nho thi khong ghi`() = assertEquals(0, Upg.blkRestore(null, macDinh, 0))
    @Test fun `khoi khac do dai thi khong ghi`() = assertEquals(0, Upg.blkRestore(truoc, IntArray(8), 0))

    @Test fun `loai xe chua dat lai xong thi cho, chua ghi cong tac`() = assertEquals(3, Upg.blkRestore(truoc, macDinh, 0, carPending = true))

    // ---- hộp trả lời một câu hỏi loại xe tới 4 lần liền nhau (đo 23/12/2026): trả lời tới ngay sau lệnh đặt xe là của câu hỏi cũ, không tính là một lần thử
    @Test fun `tra loi toi ngay sau lenh dat xe thi bo qua`() = assertTrue(Upg.staleCarReply(now = 10_200, setAt = 10_000))
    @Test fun `tra loi sau 1,5 giay thi tinh`() = assertFalse(Upg.staleCarReply(now = 11_600, setAt = 10_000))
    @Test fun `chua gui lenh dat xe thi tinh`() = assertFalse(Upg.staleCarReply(now = 500, setAt = 0))

    // ---- nạp xong phải ngắt Bluetooth đủ lâu rồi mới nối lại (đo hộp bàn 23/12/2026: nghỉ 0,5 giây thì hộp kẹt, bỏ lệnh đặt loại xe; nghỉ 10 giây thì đạt)
    @Test fun `nghi it nhat 10 giay truoc khi noi lai sau nap`() = assertTrue(Upg.RECONNECT_GAP_MS >= 10_000)
    @Test fun `trang Nang cap duoc giu toi khi noi lai xong`() = assertTrue(Upg.DONE_HOLD_MS >= Upg.DONE_WAIT_MS + Upg.RECONNECT_GAP_MS + 10_000)

    // ---- tên loại xe hộp đang đặt: chưa tải danh sách xe từ hộp thì vẫn phải hiện được mã, không hiện gạch
    @Test fun `chua doc loai xe thi hien gach`() = assertEquals("—", Upg.carLabel(-1, "", ""))
    @Test fun `co ten hang va dong thi ghep lai`() = assertEquals("GM · Regal 2022", Upg.carLabel(0x0C01, "GM", "Regal 2022"))
    @Test fun `chi co ten hang`() = assertEquals("GM", Upg.carLabel(0x0C00, "GM", ""))
    @Test fun `chua co danh sach xe thi hien ma hang va dong`() = assertEquals("hãng 12, dòng 1", Upg.carLabel(0x0C01, "", ""))

    // ---- ghép hộp phụ: hộp không báo từng hộp (49..4F) thì app không biết kết quả, không được nói "chưa ghép được"
    @Test fun `co hop bao ghep thi noi ghep xong`() = assertEquals("Ghép xong", Upg.pairEnd(2, false))
    @Test fun `het gio khong co tin bao thi khong ket luan chua ghep`() = assertFalse(Upg.pairEnd(0, true).contains("chưa ghép được"))
    @Test fun `hop bao xong khong co tin bao thi khong ket luan chua ghep`() = assertFalse(Upg.pairEnd(0, false).contains("chưa ghép được"))
    @Test fun `khong co tin bao thi chi cach xem den`() = assertTrue(Upg.pairEnd(0, true).contains("thôi nháy"))
    @Test fun `bam thoi cho thi noi ro hop van ghep tiep`() = assertTrue(Upg.PAIR_LEFT.contains("Hộp vẫn tự ghép tiếp"))

    // ---- hộp ATW/RCH không báo số bóng đang đặt: chưa biết số thì nút −/+ không được ghi 59/61, phải nhập số
    @Test fun `chua biet so bong thi nut cong tru khong ghi gi`() { assertNull(Upg.lampStep(0, -1)); assertNull(Upg.lampStep(0, 1)) }
    @Test fun `da biet so bong thi cong tru mot`() { assertEquals(59, Upg.lampStep(60, -1)); assertEquals(61, Upg.lampStep(60, 1)) }
    @Test fun `so bong khong ra ngoai 1 den 200`() { assertEquals(1, Upg.lampStep(1, -1)); assertEquals(200, Upg.lampStep(200, 1)) }
    @Test fun `nhap so bong hop le`() = assertEquals(72, Upg.lampTyped("72"))
    @Test fun `nhap so bong sai thi bo`() { assertNull(Upg.lampTyped("")); assertNull(Upg.lampTyped("0")); assertNull(Upg.lampTyped("201")); assertNull(Upg.lampTyped("ab")) }

    // ---- khung 4F hộp ATW gửi khi vào chế độ nhà máy, đo 23/12/2026 bằng cách ghi 77 từng đoạn rồi trả lại:
    //      ô 9..12 và 15..18 = táp lô (lệnh 1C và 0F đều đổi cả hai ô), 21..24 = cửa trước (13), 27..30 = cửa sau (1D)
    @Test fun `doc du bon so bong tu khung 4F`() = assertArrayEquals(intArrayOf(180, 180, 3, 3), Upg.lampsOf("<4F0055AA0180010180000003010003010101>"))
    @Test fun `khung 4F sau khi ghi cua sau 77`() = assertArrayEquals(intArrayOf(180, 180, 3, 77), Upg.lampsOf("<4F0055AA0180010180000003010077010101>"))
    @Test fun `khung khac hoac cut thi khong doc`() { assertNull(Upg.lampsOf("<230000000000000100>")); assertNull(Upg.lampsOf("<4F0055AA0180010180000003>")); assertNull(Upg.lampsOf("<4F0055AAZZZZ010180000003010003010101>")) }
    @Test fun `hai o tap lo dang bang nhau thi ghi mot ben doi ca hai`() = assertEquals(listOf(77, 77, 3, 3), Upg.lampsAfterSet(listOf(180, 180, 3, 3), 1, 77))
    @Test fun `hai o tap lo khac nhau thi chi doi ben duoc ghi`() = assertEquals(listOf(77, 90, 3, 3), Upg.lampsAfterSet(listOf(180, 90, 3, 3), 0, 77))
    @Test fun `ghi cua thi chi doi doan do`() = assertEquals(listOf(180, 180, 3, 12), Upg.lampsAfterSet(listOf(180, 180, 3, 3), 3, 12))

    // ---- hộp ATW-HB không nhận lệnh giảm sáng ban đêm (đo 23/12/2026: gửi 1A01, khung 26 vẫn báo 00): phải báo, không lặng lẽ tắt lại
    @Test fun `hop bao khac dieu vua dat thi la khong nhan`() = assertTrue(Upg.nightRefused(true, false, 1500))
    @Test fun `hop bao dung dieu vua dat thi khong bao`() = assertFalse(Upg.nightRefused(true, true, 1500))
    @Test fun `khong vua dat gi thi khong bao`() = assertFalse(Upg.nightRefused(null, false, 1500))
    @Test fun `khung den som hon 1 giay thi chua ket luan`() = assertFalse(Upg.nightRefused(true, false, 400))

    // ---- câu báo nạp xong phải nói đúng việc app sẽ làm
    @Test fun `nho ca hai thi bao dat lai ca hai`() { val s = Upg.doneNote(car = true, blk = true); assertTrue(s.contains("loại xe")); assertTrue(s.contains("công tắc")); assertFalse(s.contains("chọn lại")) }
    @Test fun `chua nho loai xe thi dan nguoi dung chon lai`() = assertTrue(Upg.doneNote(car = false, blk = true).contains("chọn lại loại xe"))
    @Test fun `chua nho cong tac thi dan bat lai`() = assertTrue(Upg.doneNote(car = true, blk = false).contains("bật lại"))

    // 1.4.266: chế độ demo và màn chờ
    @Test fun demoCoKhoiCaiDatDeTrangChaoMungDungDuoc() {
        val b = Upg.demoBlk()
        assertEquals(8, b.size)
        assertTrue(b[1] and 0x04 != 0)          // Hiệu ứng chào mừng đang bật
        assertEquals(1, b[3] and 0x07)          // kiểu chào 1
    }
    @Test fun demoLuonGhiCheDoDemoODongTrangThai() {
        assertEquals("Chế độ demo", Upg.connLine(true, "Chưa kết nối"))
        assertEquals("Chế độ demo", Upg.connLine(true, "Mất kết nối"))
        assertEquals("Đã kết nối", Upg.connLine(false, "Đã kết nối"))
    }
    @Test fun gioManChoKhongRongHonManHinh() {
        // màn dọc 380 dp, chữ cỡ thường: 5 ký tự "01:21" phải nằm trong bề ngang
        val a = Upg.clockFit(118.6f, 380, 1f)
        assertTrue(a * 3.3f <= 380 - 48 + 0.01f)
        // chữ hệ thống phóng 1,3 lần thì cỡ gốc phải nhỏ lại tương ứng
        val b = Upg.clockFit(118.6f, 380, 1.3f)
        assertTrue(b * 1.3f * 3.3f <= 380 - 48 + 0.01f)
        // màn ngang rộng: giữ nguyên cỡ muốn
        assertEquals(120f, Upg.clockFit(120f, 1280, 1f), 0.001f)
    }
}
