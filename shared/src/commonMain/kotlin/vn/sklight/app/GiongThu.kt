package vn.sklight.app

/** Các câu đã có giọng thu sẵn (chủ dự án gửi 2/1/2027), tệp nằm ở iosMain/composeResources/files/giong. Câu không có ở đây thì giọng máy đọc. */
object GiongThu {
    val TEP = mapOf(
        BaoNoi.DA_NOI to "ket-noi",
        BaoNoi.DA_NGAT to "ngat-ket-noi",
        "Mã đúng" to "ma-dung",
        "Đã mở bằng mã đại lý" to "ma-dai-ly",
        "Mã chưa đúng. Kiểm tra lại 6 ký tự trên tem." to "01",
        "Mã kích hoạt không đúng. Kiểm tra lại mã trên tem." to "02",
        "Tem cũ 4 ký tự thì thêm 00 ở đầu, ví dụ 00K7M2." to "03",
        "Mã cũ này chưa từng kích hoạt. Hãy liên hệ SK để được cấp mã mới." to "04",
        "Mã này đã dùng cho quá số iPhone hoặc quá số hộp cho phép." to "05",
        "Mã này đang bị khóa." to "06",
        "Nhập sai quá nhiều lần. Hãy thử lại sau 15 phút." to "07",
        "Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại." to "08",
        "Máy chủ đang bận. Hãy thử lại sau ít phút." to "09",
        "Số điện thoại chưa đúng." to "10",
        "Biển số xe chưa đúng." to "11",
        "Chưa chọn hãng xe và dòng xe." to "12",
        "Chưa chọn đời xe." to "13",
        "Chưa nhập đơn vị lắp đặt." to "14",
        "Hãy đánh dấu ô đồng ý trước khi lưu." to "15",
        "Hộp này chưa gắn mã kích hoạt." to "16",
    )
    /** Đường tới tệp trong composeResources, null = câu này chưa thu. */
    fun tep(cau: String): String? = TEP[cau]?.let { "files/giong/$it.mp3" }
}

/** Các câu chờ đọc nối nhau, để giọng thu và giọng máy không đè lên nhau. [phat] trả false khi không phát được câu đó. */
class HangCau(private val dangBan: () -> Boolean, private val phat: (String) -> Boolean) {
    private val cho = ArrayDeque<String>()
    fun them(cau: String) { if (dangBan()) cho.addLast(cau) else { cho.clear(); phat(cau) } }
    /** Vừa đọc xong một câu. */
    fun tiep() { while (!dangBan() && cho.isNotEmpty()) if (phat(cho.removeFirst())) return }
    fun bo() = cho.clear()
}
