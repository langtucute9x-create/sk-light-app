package vn.sklight.app

/**
 * Bản điện thoại (CH Play, iPhone) không có lời chào: chỉ nói đã kết nối và đã ngắt kết nối. Bản APK dùng lời chào riêng nên phần này im.
 * Hộp mất sóng rồi nối lại trong [CHO_MS] thì không nói gì, để đi đường không bị nhắc liên tục. Giọng đọc là tiếng Việt nên ngôn ngữ khác thì im.
 */
object BaoNoi {
    const val DA_NOI = "Đã kết nối với hộp đèn"
    const val DA_NGAT = "Đã ngắt kết nối với hộp đèn"
    private const val CHO_MS = 10_000L
    private var hop: String? = null                 // hộp đã báo là đang nối
    private val cho = Viec { xong() }

    /** Đang nạp hộp hoặc app tự nối lại để đổi hộp: ngắt nối là việc của app, không phải tin cho người dùng. */
    private fun im() = S.quiet() || Cong.dangNap() || Cong.giuDuong()
    private fun noi(cau: String) { if (!co(TinhNang.LOI_CHAO) && L.cur.intValue == 0) may.noi(cau) }

    /** Vừa nối xong hộp [mac]. [im] = lần nối do app tự làm. */
    fun ketNoi(mac: String, im: Boolean = false) {
        cho.huy()
        val moi = hop != mac; hop = mac
        if (moi && !im && !im()) noi(DA_NOI)
    }
    /** Vừa mất kết nối. [bam] = người dùng tự bấm ngắt: nói ngay, khỏi chờ xem có nối lại không. */
    fun ngat(bam: Boolean = false) { if (hop == null) return; if (bam) { cho.huy(); xong() } else cho.sau(CHO_MS) }
    private fun xong() { hop = null; if (!im()) noi(DA_NGAT) }
    fun quen() { cho.huy(); hop = null }
}
