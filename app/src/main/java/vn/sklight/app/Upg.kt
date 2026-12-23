package vn.sklight.app

/**
 * 1.4.263: kiểm tệp .upg trước khi nạp, và hai quyết định an toàn quanh việc nạp. Không dùng gì của Android để kiểm thử được trên máy tính
 * (app/src/test/.../UpgTest.kt).
 *
 * Cấu trúc tệp (theo can-tools/upgtool.py, đã đóng gói lại ra đúng từng byte tệp gốc N12-ZHQ5-U-13):
 *   tệp = 128 byte đầu + thân. Mỗi khối (đầu 128 byte, thân 64 byte) mã hóa riêng: M = tổng số bit 1 của khối & 0x7F,
 *   byte trong tệp = 0x17 − (hoán vị bit của byte rõ theo M).
 *   Phần đầu sau giải mã: 0x20..0x29 và 0x40..0x7F cộng khóa c (= byte 0x28), còn lại 0.
 *     0x21..0x23 độ dài thân, 0x24..0x27 tổng byte thân (byte cao trước), 0x29 tổng kiểm phần đầu.
 * Hộp tự kiểm tổng nhưng vẫn nhận tệp thân lẻ byte và tệp khác dòng, nên app phải chặn trước.
 */
object Upg {
    private const val HEAD = 128
    private val DEC: Array<IntArray> = Array(128) { m ->
        val s = (0 until 7).filter { m shr it and 1 == 1 } + 7
        val p = IntArray(8) { it }
        for (i in 0 until s.size - 1) p[s[i]] = s[i + 1]
        p[7] = s[0]
        IntArray(256) { z -> var x = 0; for (j in 0 until 8) if (z shr p[j] and 1 == 1) x = x or (1 shl j); x }
    }

    /** Giải mã một khối [from, to) của tệp. */
    private fun dec(d: ByteArray, from: Int, to: Int): IntArray {
        val z = IntArray(to - from) { (0x17 - (d[from + it].toInt() and 0xFF)) and 0xFF }
        val t = DEC[z.sumOf { Integer.bitCount(it) } and 0x7F]
        return IntArray(z.size) { t[z[it]] }
    }

    private fun body(d: ByteArray): ByteArray {
        val out = ByteArray(d.size - HEAD)
        var i = HEAD
        while (i < d.size) { val e = minOf(i + 64, d.size); val b = dec(d, i, e); for (k in b.indices) out[i - HEAD + k] = b[k].toByte(); i = e }
        return out
    }

    private val MODEL = Regex("[A-Z][0-9]{2}-[A-Z0-9]{3,5}-[A-Z]-[0-9]{2}")

    /** Mã dòng ghi trong thân firmware (đúng chuỗi hộp sẽ báo ở "Mã CAN" sau khi nạp), rỗng nếu không thấy. */
    fun model(d: ByteArray): String {
        if (d.size <= HEAD) return ""
        return MODEL.find(String(body(d), Charsets.ISO_8859_1))?.value ?: ""
    }

    /** Phần phải khớp giữa tệp và hộp: loại hộp và chữ cái dòng (ZHQ5-U). Số đầu và số cuối được khác. Null = chuỗi lạ, không so được. */
    private fun line(m: String): String? = MODEL.matchEntire(m.trim())?.value?.split('-')?.let { it[1] + "-" + it[2] }

    /**
     * Null nếu nạp được, không thì lý do để hiện cho người dùng. [boxModel] = Mã CAN hộp đang báo; rỗng hoặc chuỗi lạ thì không so dòng
     * (hộp kẹt ở bộ nạp sau một lần nạp hỏng không báo Mã CAN, vẫn phải nạp lại được).
     */
    fun problem(d: ByteArray, boxModel: String): String? {
        val notUpg = "Tệp không đúng định dạng .upg của hộp CAN."
        if (d.size < HEAD + 1024) return notUpg
        val h = dec(d, 0, HEAD)
        val c = h[0x28]
        fun u(i: Int) = (h[i] - c) and 0xFF
        if ((0 until 0x20).any { h[it] != 0 } || (0x2A until 0x40).any { h[it] != 0 } || u(0x20) != 0) return notUpg
        val chk = ((0x20 until 0x28).sumOf { h[it] } + (0x40 until 0x80).sumOf { u(it) }) and 0xFF
        if (chk != u(0x29)) return notUpg
        val n = (u(0x21) shl 16) or (u(0x22) shl 8) or u(0x23)
        if (n != d.size - HEAD) return "Tệp bị cắt hoặc thừa dữ liệu (thân ${d.size - HEAD} byte, phần đầu ghi $n byte). Tải hoặc chép lại tệp."
        val b = body(d)
        val sum = (u(0x24).toLong() shl 24) or (u(0x25).toLong() shl 16) or (u(0x26).toLong() shl 8) or u(0x27).toLong()
        if (b.sumOf { (it.toInt() and 0xFF).toLong() } and 0xFFFFFFFFL != sum) return "Tệp bị hỏng (tổng kiểm không khớp). Tải hoặc chép lại tệp."
        if (n % 4 != 0) return "Thân firmware $n byte, không chia hết cho 4. Nạp tệp này có thể làm treo hộp."
        val fm = MODEL.find(String(b, Charsets.ISO_8859_1))?.value ?: ""
        val fl = line(fm); val bl = line(boxModel)
        if (fl != null && bl != null && fl != bl) return "Tệp dành cho hộp dòng $fm, hộp đang nối là ${boxModel.trim()}. Nạp sai dòng có thể làm hộp không chạy."
        return null
    }

    /** Trang Nâng cấp (17) không bị đóng khi app tạm ngắt Bluetooth để nối lại nạp, hay khi mất kết nối giữa lúc nạp (người dùng phải thấy thông báo). */
    fun keepPage(page: Int, flashing: Boolean): Boolean = page == 17 && flashing

    /** Vuốt tắt app: chỉ ngắt hộp và dừng chạy nền khi không bật luôn chạy nền VÀ không đang nạp. */
    fun stopOnSwipe(bgAlways: Boolean, flashing: Boolean): Boolean = !bgAlways && !flashing

    /**
     * Có nháy đèn quá tốc độ không. [source] = Limit.source (1 biển đọc từ app bản đồ, 2 bản đồ mở). Giới hạn từ bản đồ mở có thể lấy nhầm
     * đường bên cạnh nên chỉ hiện biển, không nháy. Vượt quá 3 km/h thì báo, về bằng giới hạn mới tắt.
     */
    fun speedAlert(source: Int, limit: Int, speed: Int, already: Boolean): Boolean = source != 2 && limit > 0 && speed > (if (already) limit else limit + 3)

    /**
     * Mất kết nối giữa lúc nạp CAN: hộp đang ở bộ nạp, nối lại kiểu thường sẽ gửi cả chuỗi lệnh hỏi vào bộ nạp. Còn tệp và chưa quá 3 lần
     * thì nối lại "trần" rồi nạp tiếp (công cụ bàn thử hop_ble.py làm đúng cách này, hộp bị ngắt giữa chừng nạp lại vẫn được).
     */
    fun resumeAfterLoss(busy: Boolean, hasFile: Boolean, tries: Int): Boolean = busy && hasFile && tries < 3

    /**
     * Thử máy thật 23/12/2026: vừa nối lại để nạp tiếp thì hộp báo lỗi 1 (chờ dữ liệu quá 5 giây). Đó là hết giờ của lượt nạp bị ngắt,
     * không phải của lượt mới. [resumed] = đang ở lượt tự nạp tiếp, [sinceBeginMs] = thời gian từ lúc xin nạp lại. Đúng thì xin nạp lại lần nữa.
     */
    fun staleTimeout(resumed: Boolean, err: Int, sinceBeginMs: Long, tries: Int): Boolean = resumed && err == 1 && sinceBeginMs < 10_000 && tries < 3

    /**
     * Sơ đồ ghép cửa của hộp vừa nối. Hộp không trả vị trí cửa (hỏi 7C 04 hộp chỉ báo FF, đo trên hộp bàn 23/12/2026) nên app phải tự nhớ,
     * riêng từng hộp: [own] = bản đã lưu cho hộp này, [shared] = bản đang giữ trong máy, [sharedIsThisBox] = bản đó thuộc đúng hộp này.
     * Hộp khác chưa có bản riêng thì trả rỗng (chưa gán cửa nào), không lấy sơ đồ của xe khác.
     */
    fun doorMap(own: String?, shared: String, sharedIsThisBox: Boolean): String = own ?: if (sharedIsThisBox) shared else ""

    /** Mật khẩu chế độ nghiên cứu: mã chỉ giữ mã băm SHA-256 (máy dựng đưa vào, không nằm trong kho). Bản dựng không có mã băm thì không ai vào bằng mật khẩu. */
    fun pwOk(pw: String, hash: String): Boolean {
        if (hash.isBlank()) return false
        val h = java.security.MessageDigest.getInstance("SHA-256").digest(pw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        return h.equals(hash.trim(), ignoreCase = true)
    }
}

/**
 * 1.4.263: id chế độ của một bối cảnh sau khi xoá "Chế độ của tôi" ở vị trí [deleted] (id = 200 + vị trí, xem Auto.SEQ_BASE; 299 là bản đang soạn).
 * Chế độ đứng sau bị dồn lên một bậc; bối cảnh dùng đúng chế độ vừa xoá thì về Đơn sắc (0).
 */
internal fun seqModeAfterDelete(mode: Int, deleted: Int): Int {
    val i = mode - 200
    return if (i < 0 || i >= 99) mode else if (i == deleted) 0 else if (i > deleted) mode - 1 else mode
}
