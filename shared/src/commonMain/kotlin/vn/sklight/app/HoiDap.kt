package vn.sklight.app

const val KHONG_CO = "Bản trên điện thoại không có tính năng này, tính năng này dùng trên màn hình xe."

private val NHAC = listOf(
    listOf("man hinh cho") to TinhNang.MAN_HINH_CHO, listOf("nut noi", "nut no", "nut loi") to TinhNang.NUT_NOI, listOf("chia doi", "chia man hinh") to TinhNang.CHIA_DOI,
    listOf("sk driver") to TinhNang.SK_DRIVER, listOf("canh bao khoang cach", "bao khoang cach", "trang khoang cach") to TinhNang.KHOANG_CACH,
    listOf("camera vuot den do", "camera den do", "bao vuot den do", "bao den do") to TinhNang.CAMERA_DEN_DO, listOf("bao camera", "bat camera", "tat camera", "mo camera", "camera phat nguoi", "bao phat nguoi") to TinhNang.CAMERA_PHAT_NGUOI,
    listOf("bao re", "bao queo") to TinhNang.CANH_BAO_RE, listOf("bien cam", "cam vuot") to TinhNang.BIEN_CAM, listOf("bao gioi han toc do", "bao gioi han giam", "bat bao gioi han", "tat bao gioi han", "gioi han toc do giam") to TinhNang.GIOI_HAN_GIAM,
    listOf("qua toc do dan duong", "qua toc do theo dan duong", "qua toc do theo ban do", "qua toc do theo bien") to TinhNang.QUA_TOC_DO_BIEN,
    listOf("tu mo app", "tu mo ung dung") to TinhNang.TU_MO_APP, listOf("luon chay nen") to TinhNang.CHAY_NEN_BAT_MAY, listOf("trang dan duong", "mo dan duong") to TinhNang.MO_PHONG)

/** Câu nói nhắc tới tính năng nào trong số những tính năng không phải bản nào cũng có; null = không nhắc. Chào mừng của hộp thì bản nào cũng có, khác với lời chào. */
fun tinhNangCuaCau(cau: String): TinhNang? {
    val f = " " + HoiDap.boDau(cau) + " "
    if (" loi chao " in f && " chao mung " !in f) return TinhNang.LOI_CHAO
    return NHAC.firstOrNull { (tu, _) -> tu.any { " $it " in f } }?.second
}
/** Câu này chạy được ở [ban], tức là không nhắc tới tính năng bản đó thiếu. */
fun cauDungDuoc(cau: String, ban: Ban = Cong.ban) = tinhNangCuaCau(cau)?.let { co(it, ban) } != false

/**
 * 1.4.272: câu hay hỏi về cách dùng app thì trả lời ngay trên máy, không gửi lên trợ lý AI (nhanh hơn, không tốn tiền AI, không cần mạng).
 * Chỉ nhận câu có ý HỎI và nêu rõ chủ đề; không chắc thì trả null để đi tiếp như cũ. Câu trả lời theo Cẩm nang (Manual.kt): sửa Cẩm nang thì sửa cả đây.
 * Phần thuần, không đụng màn hình hay hộp đèn, để kiểm thử được (HoiDapTest).
 */
object HoiDap {
    private class Cau(val co: List<String>, val a: String, val khong: List<String> = emptyList())

    fun boDau(x: String): String =
        vn.sklight.app.boDau(x)
            .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun has(f: String, w: List<String>) = w.any { " $f ".contains(" $it ") }

    private val HOI = listOf("cach", "lam sao", "lam the nao", "the nao", "o dau", "cho nao", "muc nao", "huong dan", "kieu gi", "sao khong", "tai sao", "vi sao", "bi sao", "phai lam gi")
    private val HONG = listOf("khong thay", "khong tim thay", "khong sang", "khong noi duoc", "khong ket noi duoc", "khong bao re")

    // xếp từ cụ thể tới chung: câu khớp mục đứng trước thì lấy mục đó
    private fun ds(play: Boolean) = listOf(
        Cau(listOf("khong thay hop", "khong tim thay hop", "khong noi duoc hop", "khong ket noi duoc", "khong thay hop den"),
            "Anh kiểm tra hộp có điện, bật Bluetooth và vị trí, đứng gần xe, và tắt app đèn trên máy khác vì hộp chỉ nhận một kết nối một lúc."),
        Cau(listOf("mot cua khong sang", "canh cua khong sang", "cua khong sang", "ghep noi hop phu", "ghep hop phu"),
            "Anh bật nguồn xe, vào Cài đặt, Cài đặt nhà máy, Ghép nối hộp phụ, bấm Bắt đầu ghép nối và đợi tối đa 60 giây."),
        Cau(listOf("khong bao re"), "Anh kiểm tra đủ quyền ở trang Dẫn đường, và app bản đồ phải đang dẫn đường."),
        Cau(listOf("man hinh cho"), "Màn hình chờ tự mở khi xe chạy từ 10 km/h và 60 giây không chạm. Anh vào Cài đặt, Màn hình chờ khi xe chạy để bật tắt, đổi số giây và chọn bố cục, đồng hồ, hình nền."),
        Cau(listOf("luu boi canh", "tao boi canh", "them boi canh"), "Anh chỉnh đèn vừa ý rồi bấm Thêm ở đầu trang Đèn. Lưu được tối đa 12 bối cảnh."),
        Cau(listOf("xoa boi canh", "doi ten boi canh", "sua boi canh"), "Anh giữ lâu một bối cảnh ở trang Đèn để đổi tên, cập nhật hoặc xóa."),
        Cau(listOf("them mau rieng", "tao mau rieng", "them mau"), "Ở trang Đèn, anh chọn màu trên vòng màu rồi bấm dấu cộng cạnh các màu mẫu để thêm màu riêng."),
        Cau(listOf("doi ngon ngu", "chuyen ngon ngu", "cai dat ngon ngu"), "Anh vào Cài đặt, Cài đặt ngôn ngữ. App có tiếng Việt, Anh, Nhật, Hàn, Thái, Khmer và Lào."),
        Cau(listOf("doi giao dien", "giao dien toi", "giao dien sang", "doi co chu"), "Anh vào Cài đặt, Cài đặt giao diện để chọn Sáng, Tối hoặc Tự động, màu và cỡ chữ."),
        Cau(listOf("cap nhat app", "cap nhat ung dung", "cap nhat phien ban", "cap nhat sk light"),
            if (play) "Anh mở CH Play, tìm SK Light rồi bấm Cập nhật." else "Anh vào Cài đặt, Kiểm tra cập nhật, có bản mới thì bấm Cập nhật rồi Cài đặt."),
        Cau(listOf("ma kich hoat o dau", "ma tem o dau", "nhap ma tem", "nhap ma kich hoat"), "Mã nằm trên tem của hộp đèn. Lần đầu nối hộp, anh bật mạng rồi nhập mã đó."),
        Cau(listOf("xem bao hanh", "bao hanh o dau", "kiem tra bao hanh", "han bao hanh"), "Anh nối hộp đèn rồi vào Cài đặt, thẻ Bảo hành sẽ hiện ngày kích hoạt và ngày hết hạn."),
        Cau(listOf("doi huong chay", "huong anh sang chay", "den chay nguoc"), "Anh vào Cài đặt, Hướng ánh sáng chạy để đổi chiều."),
        Cau(listOf("chinh loi chao", "cai loi chao", "doi loi chao", "cai dat loi chao"), "Anh vào Cài đặt, Lời chào. Mỗi lời có công tắc riêng và chọn được file mp3 của anh."),
        Cau(listOf("chinh che do chao", "cai che do chao", "doi kieu chao", "che do chao cai", "cai dat che do chao"), "Anh vào tab Chào mừng, bật Hiệu ứng chào mừng rồi chọn kiểu từ 1 đến 6 hoặc Tùy chỉnh."),
        Cau(listOf("may bi giat", "app bi giat", "app giat", "chay giat"), "Anh vào Cài đặt, Cài đặt giao diện, bật Giảm hiệu ứng là app chạy nhẹ hơn."),
    )

    /** Câu trả lời có sẵn, hoặc null nếu không phải câu hỏi quen. */
    fun traLoi(raw: String, ban: Ban): String? {
        val f = boDau(raw)
        if (f.isEmpty() || f.split(" ").size > 14) return null
        if (!has(f, HOI) && !has(f, HONG)) return null
        if (!cauDungDuoc(raw, ban)) return KHONG_CO
        return ds(ban == Ban.CH_PLAY).firstOrNull { has(f, it.co) }?.a
    }

    private val LENH = Regex("^(bật|tắt|màu|độ sáng|tăng độ sáng|giảm độ sáng|sáng hơn|sáng lên|tối hơn|tối đi|nhanh lên|nhanh hơn|chậm lại|chậm hơn|chế độ|đổi hiệu ứng|khu vực|khu|vùng)(\\s|$)", RegexOption.IGNORE_CASE)
    private val Y_HOI = Regex("(^|\\s)(gì|nào|sao|không|hả|nhỉ|thế|cách|giúp|gợi ý|đâu|bao nhiêu)(\\s|$)", RegexOption.IGNORE_CASE)

    /** "SK ơi bật đèn": phần sau lời gọi là lệnh đèn ngắn, rõ ràng thì chạy trên máy trước, không hỏi AI. */
    fun lenhNgan(q: String): Boolean {
        val t = q.replace(Regex("[.,!?]"), " ").trim()
        return t.split(Regex("\\s+")).size <= 5 && LENH.containsMatchIn(t) && !Y_HOI.containsMatchIn(t)
    }
}
