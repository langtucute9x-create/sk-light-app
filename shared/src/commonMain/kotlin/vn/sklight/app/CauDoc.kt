package vn.sklight.app

/**
 * Chọn câu và thứ tiếng cho giọng máy. Tiếng Việt: đọc nguyên câu. Ngôn ngữ khác: đọc câu đã dịch bằng giọng của đúng thứ tiếng đó,
 * máy không có giọng (Khmer, Lào) hoặc câu chưa dịch thì đọc tiếng Anh. Giọng thu sẵn (mp3) là tiếng Việt nên chỉ phát khi [tiengViet].
 */
object CauDoc {
    /** Mã giọng, cùng thứ tự với [L.NAMES]. */
    val MA = listOf("vi-VN", "en-US", "ja-JP", "ko-KR", "th-TH", "km-KH", "lo-LA")
    val tiengViet: Boolean get() = L.cur.intValue == 0

    /** (câu, mã giọng); null = chưa có bản dịch nào, hoặc máy không có giọng nào đọc được. */
    fun chon(cau: String, coGiong: (String) -> Boolean): Pair<String, String>? {
        val i = L.cur.intValue
        if (i == 0) return cau to MA[0]
        val anh = L.dich(cau, 1)
        val rieng = L.dich(cau, i)                       // thiếu bản dịch thì bảng trả về tiếng Anh
        if (i != 1 && rieng != cau && rieng != anh && coGiong(MA[i])) return rieng to MA[i]
        return if (anh != cau && coGiong(MA[1])) anh to MA[1] else null
    }
}
