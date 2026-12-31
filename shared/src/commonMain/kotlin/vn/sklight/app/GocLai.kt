package vn.sklight.app


/**
 * 1.4.267: góc lái của xe (hộp MG5 v6c, 9C D3) cho SK Driver vẽ đường cong. Hộp trả thêm khung 2E 9C 09 S92 S93 S94 44 03 | góc i16 (1/16 độ, dương = trái) |
 * tuổi (10 ms, tối đa 255) | đã có. Chỉ hỏi khi SK Driver đang nối (hoặc trang Trạng thái xe đang mở) và máy nổ; hết thì vòng hỏi tự dừng, hộp đời cũ không bao giờ bị hỏi lệnh này.
 */
object GocLai {
    /** Góc vô lăng (độ, dương = trái). null = không phải khung góc lái; NaN = hộp chưa thấy góc lái hoặc góc đã cũ quá nửa giây. */
    fun giai(d: ByteArray): Float? {
        fun u(i: Int) = d[i].toInt() and 0xFF
        if (d.size < 12 || u(1) != 0x9C || u(2) != 9 || u(6) != 0x44 || u(7) != 3) return null
        return if (u(11) != 1 || u(10) > 50) Float.NaN else ((u(9) shl 8) or u(8)).toShort() / 16f
    }

    /** [doi] số đời bản hộp, [driverCach] / [hoiCach] số ms từ tin SK Driver gần nhất / câu hỏi trước, [daTraLoi] hộp đã trả lời câu hỏi trước chưa. */
    fun nenHoi(doi: Int, driverCach: Long, hoiCach: Long, daTraLoi: Boolean) = doi >= 7 && driverCach < 1500 && hoiCach >= (if (daTraLoi) 70 else 400)

    private var chay = false
    private var driverAt = -9999L
    private var xemAt = -9999L
    private var gocCuoi = Float.NaN
    private var hoiAt = 0L
    private var nhanAt = 0L
    private var gui: ((Float) -> Unit)? = null

    /** SK Driver vừa gửi tin: [g] là cách gửi góc lái trả lại cho nó. */
    fun driverCon(g: (Float) -> Unit) {
        gui = g; driverAt = daBat()
        if (!chay && X.fwGen >= 7) { chay = true; vong.sau(0) }
    }

    /** Trang Trạng thái xe đang mở: gọi mỗi nửa giây để hỏi góc lái như khi có SK Driver. */
    fun xem() { xemAt = daBat(); if (!chay && X.fwGen >= 7) { chay = true; vong.sau(0) } }
    /** Góc vô lăng còn mới (độ, dương = trái), null = hộp không báo. */
    fun gocMoi(): Float? = gocCuoi.takeIf { !it.isNaN() && daBat() - nhanAt < 1500 }

    fun on(goc: Float) { nhanAt = daBat(); gocCuoi = goc; if (!goc.isNaN()) gui?.invoke(goc) }

    private val vong: Viec = Viec { quay() }
    private fun quay() {
        val now = daBat()
        if (now - driverAt >= 1500) gui = null
        val canAt = maxOf(driverAt, xemAt)          // SK Driver hoặc trang Trạng thái xe, bên nào cần sau cùng
        if (X.fwGen < 7 || now - canAt >= 1500) { chay = false; return }
        if (S.connected.value && !Demo.on.value && !Cong.dangNap() && !Cong.dangGhiXe() && CarLive.fresh() && CarLive.acc == true && nenHoi(X.fwGen, now - canAt, now - hoiAt, nhanAt >= hoiAt)) {
            hoiAt = now; S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0xD3), 91)
        }
        vong.sau(25)
    }
}
