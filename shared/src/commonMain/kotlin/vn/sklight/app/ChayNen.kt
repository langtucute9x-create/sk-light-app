package vn.sklight.app

/**
 * iPhone chạy nền. iOS cho app ngủ khi không có việc Bluetooth nào, chỉ đánh thức khi hộp trả lời; app ngủ thì hiệu ứng app tự vẽ đứng lại.
 * Vì vậy khi app ở nền và đang vẽ hiệu ứng thì cứ 2 giây hỏi hộp một câu nhẹ để có câu trả lời về. Hiệu ứng có sẵn trong hộp tự chạy, không hỏi cho đỡ pin.
 * Đồng thời đo xem đèn có bị đứng không, để thử trên máy thật (xem ở Thông tin chẩn đoán).
 */
object ChayNen {
    const val NHIP = 2_000L
    /** App đang ở nền. Chỉ iPhone gán; Android có dịch vụ nền riêng. */
    var oNen = false
        private set
    /** Xin máy thêm ít giây lúc vừa ra nền, để câu hỏi đầu tiên kịp đi. */
    var xinThem: () -> Unit = {}
    private var vaoLuc = 0L; private var nhipTruoc = 0L
    private var lauNhat = 0L; private var soLan = 0; private var chay = 0L
    private val nhip: Viec = Viec { buoc() }

    /** Cần giữ app thức: đang ở nền, đã nối và đèn đang chạy theo app. */
    fun canGiuThuc() = oNen && S.connected.value && !Demo.on.value && S.on.value && Auto.running() && !S.txt.value && !Cong.dangNap()

    fun vao() {
        if (oNen) return
        oNen = true; vaoLuc = gio(); nhipTruoc = 0L; lauNhat = 0; soLan = 0; chay = 0
        xinThem(); nhip.sau(0)
    }
    fun ra() {
        if (!oNen) return
        if (nhipTruoc > 0) ghiKhoang()
        oNen = false; nhip.huy()
        may.kho("chaynen").ghi { xoa("main") }
        if (chay > 0) may.kho("chaynen").ghi { dat("luc", vaoLuc); dat("chay", chay); dat("lau", lauNhat); dat("lan", soLan) }
    }

    private fun ghiKhoang() {
        val k = gio() - nhipTruoc
        chay += k
        val tre = k - NHIP                                   // nhịp đến muộn bao lâu = app đã ngủ bấy lâu
        if (tre > lauNhat) lauNhat = tre
        if (tre > 2_000) soLan++
    }
    private fun buoc() {
        if (!oNen) return
        if (nhipTruoc > 0) ghiKhoang()
        nhipTruoc = 0L
        may.kho("chaynen").ghi { dat("main", Auto.main.intValue); dat("nho", gio()) }
        if (canGiuThuc()) {
            nhipTruoc = gio()
            S.ble.doSong(); S.ble.send(Protocol.query(0x00), 91)
            // ghi ngay từng đoạn: iOS tắt app giữa chừng thì vẫn còn số
            if (chay > 0) may.kho("chaynen").ghi { dat("luc", vaoLuc); dat("chay", chay); dat("lau", lauNhat); dat("lan", soLan) }
        }
        nhip.sau(NHIP)
    }

    /** iOS tắt app vì thiếu bộ nhớ rồi tự bật lại ở nền: chạy tiếp hiệu ứng đang dở. Quá 12 giờ thì thôi, xe đã nghỉ. */
    fun khoiPhuc() {
        val k = may.kho("chaynen"); val m = k.so("main")
        if (m != 0 && Auto.main.intValue == 0 && gio() - k.soLon("nho") < 12 * 3_600_000L) S.pickAuto(m)
    }

    /** Kết quả lần chạy nền gần nhất, rỗng khi chưa đo lần nào. */
    fun ketQua(): String {
        val k = may.kho("chaynen"); val c = k.soLon("chay") / 1000
        if (c <= 0) return ""
        return "${c / 60} phút ${c % 60} giây, đứng quá 2 giây ${k.so("lan")} lần, lâu nhất ${k.soLon("lau") / 1000} giây"
    }
}
