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
        val t = DEC[z.sumOf { it.countOneBits() } and 0x7F]
        return IntArray(z.size) { t[z[it]] }
    }

    private fun body(d: ByteArray): ByteArray {
        val out = ByteArray(d.size - HEAD)
        var i = HEAD
        while (i < d.size) { val e = minOf(i + 64, d.size); val b = dec(d, i, e); for (k in b.indices) out[i - HEAD + k] = b[k].toByte(); i = e }
        return out
    }

    /** Mỗi byte thành một chữ (ISO-8859-1). */
    private fun latin1(b: ByteArray) = CharArray(b.size) { (b[it].toInt() and 0xFF).toChar() }.concatToString()

    private val MODEL = Regex("[A-Z][0-9]{2}-[A-Z0-9]{3,5}-[A-Z]-[0-9]{2}")

    /** Mã dòng ghi trong thân firmware (đúng chuỗi hộp sẽ báo ở "Mã CAN" sau khi nạp), rỗng nếu không thấy. */
    fun model(d: ByteArray): String {
        if (d.size <= HEAD) return ""
        return MODEL.find(latin1(body(d)))?.value ?: ""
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
        val fm = MODEL.find(latin1(b))?.value ?: ""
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

    /** 1.4.268: tô đỏ tốc độ khi vượt giới hạn. Số từ bản đồ mở chỉ để tham khảo nên không tô đỏ, cùng lý do với [speedAlert]. */
    fun quaGioiHan(source: Int, limit: Int, speed: Int): Boolean = source != 2 && limit > 0 && speed > limit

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

    /**
     * Hộp đã có bản firmware này chưa. [knownBuild] = bản dựng app nhớ cho hộp (0 = chưa rõ), [boxGen] = số đời hộp tự báo qua 9C (0 = không báo),
     * [fwGen] = số đời của mục trên máy chủ (0 = không rõ). Thử máy thật 23/12/2026: hộp báo đời 6 (v6b) mà app vẫn mời nạp v6b vì điện thoại chưa từng nạp hộp đó.
     */
    fun boxHas(knownBuild: Int, build: Int, boxGen: Int, fwGen: Int): Boolean = knownBuild >= build || (fwGen > 0 && boxGen >= fwGen)

    /** Số đời đọc từ tên bản ("MG5 v6b" -> 6) theo bảng tên đời [names]; không thấy thì 0. */
    fun genOf(name: String, names: Map<Int, String>): Int {
        val last = name.trim().substringAfterLast(' ')
        return names.entries.firstOrNull { it.value.equals(last, true) }?.key ?: 0
    }

    /** Trang Nâng cấp chỉ mở được khi đã nối hộp và đã kích hoạt (chế độ nghiên cứu thì luôn mở được), xem điều kiện gated ở MainActivity. */
    fun canOpenFlash(connected: Boolean, activated: Boolean, dev: Boolean): Boolean = dev || (connected && activated)

    /**
     * Nạp CAN xong, hộp báo khối 05 (công tắc chức năng xe) về mặc định (đo trên hộp bàn 23/12/2026). [saved] = khối app nhớ lúc bấm Bắt đầu,
     * [cur] = khối hộp vừa báo, [tries] = số lần đã ghi lại. Trả 0 = không làm gì (đã đúng hoặc không có bản nhớ), 1 = ghi lại, 2 = thôi và báo người dùng,
     * 3 = chờ: [carPending] = loại xe còn chưa đặt lại xong (hộp đang ở loại xe mặc định thì chưa nhận ra ACC của xe nên bỏ qua lệnh ghi khối 05).
     */
    fun blkRestore(saved: IntArray?, cur: IntArray, tries: Int, carPending: Boolean = false): Int = when {
        saved == null || saved.size != cur.size || saved.contentEquals(cur) -> 0
        carPending -> 3
        tries < 2 -> 1
        else -> 2
    }

    /** Hộp trả lời một câu hỏi loại xe tới 4 lần liền nhau (hộp bàn 23/12/2026): trả lời tới trong 1,5 giây sau lệnh đặt xe là của câu hỏi cũ, không tính là một lần thử. */
    fun staleCarReply(now: Long, setAt: Long): Boolean = setAt > 0 && now - setAt < 1500

    /**
     * Nạp xong (hộp báo 85): app giữ kết nối [DONE_WAIT_MS] rồi ngắt, nghỉ [RECONNECT_GAP_MS] mới nối lại. Đo hộp bàn 23/12/2026: nối lại sau 0,5 giây thì
     * vi điều khiển CAN chưa khởi động xong, hộp kẹt ở trạng thái trả lời lặp 4 lần, trễ ~3 giây và bỏ lệnh đặt loại xe / công tắc cho tới khi ngắt nối lại;
     * máy tính nối lại sau 14 giây và app nghỉ 10 giây thì hộp nhận ngay. [DONE_HOLD_MS] = thời gian trang Nâng cấp được giữ mở sau khi xong.
     */
    const val DONE_WAIT_MS = 6_000L
    const val RECONNECT_GAP_MS = 10_000L
    const val DONE_HOLD_MS = 30_000L

    /**
     * Android Auto chỉ cho 5 màn mẫu lồng nhau (quá thì máy chủ màn xe từ chối). Danh sách [n] chế độ, mỗi màn tối đa [max] dòng, được chia thành
     * các khoảng vừa một màn để đường đi luôn là Trang chủ > Nhóm > Khoảng > Chế độ (4 màn), thay cho chuỗi "Xem thêm" dài tới 6 màn với nhóm 17 chế độ.
     */
    fun carPages(n: Int, max: Int): List<IntRange> { val per = max.coerceAtLeast(2); return (0 until n step per).map { it..minOf(it + per - 1, n - 1) } }

    /** Khôi phục cài đặt gốc: 0 chưa làm, 1 đã gửi đang chờ, 2 hộp báo xong, 3 hết giờ chưa thấy hộp trả lời (trả lời muộn vẫn tính là xong). */
    fun resetTimeout(state: Int): Int = if (state == 1) 3 else state
    fun resetReply(state: Int): Int = if (state == 1 || state == 3) 2 else state

    /** Tên loại xe hộp đang đặt ([key] = hãng << 8 | dòng, -1 = chưa đọc). Chưa tải danh sách xe từ hộp (tên rỗng) thì hiện mã, để các trang không mở danh sách xe vẫn có chữ. */
    fun carLabel(key: Int, series: String, model: String): String {
        if (key < 0) return "—"
        val t = listOf(series, model).filter { it.isNotEmpty() }.joinToString(" · ")
        return if (t.isEmpty()) "hãng ${key shr 8}, dòng ${key and 0xFF}" else t
    }

    /** Bấm "Thôi chờ" lúc đang ghép hộp phụ: app không biết lệnh dừng của hộp nên chỉ thôi đếm giờ, phải nói rõ. */
    const val PAIR_LEFT = "App đã thôi chờ. Hộp vẫn tự ghép tiếp cho tới khi xong; app không có lệnh bắt hộp dừng."
    /** Câu báo khi ghép hộp phụ kết thúc. [seen] = số hộp phụ hộp đã báo (49..4F). Có hộp bàn ghép được mà không báo tin nào
     *  (23/12/2026) và khối 03 cũng không cho biết số hộp đã ghép, nên không có tin báo thì không kết luận "chưa ghép được". */
    fun pairEnd(seen: Int, timedOut: Boolean): String = if (seen > 0) "Ghép xong" else "Hộp không báo đã ghép hộp phụ nào. Xem đèn hộp phụ: thôi nháy trắng đỏ là đã ghép, còn nháy thì xóa hộp phụ rồi ghép lại."

    /** Hộp ATW/RCH không báo số bóng đang đặt (đo hộp ATW-HB 23/12/2026). [cur] = số app đã đặt trong lần nối này, 0 = chưa biết.
     *  Chưa biết thì nút −/+ không được ghi gì (trước đây tự coi là 60 nên ghi 59 hoặc 61): trả null, giao diện mở ô nhập số. */
    fun lampStep(cur: Int, delta: Int): Int? = if (cur <= 0) null else (cur + delta).coerceIn(1, 200)
    fun lampTyped(s: String): Int? = s.toIntOrNull()?.takeIf { it in 1..200 }

    /** Khung <4F…> hộp ATW gửi khi vào chế độ nhà máy (<2101>): bốn số bóng, mỗi số thập phân 4 chữ số, ở ô 9, 15, 21, 27.
     *  Đo trên hộp ATW-HB 23/12/2026 bằng cách ghi 77 từng đoạn rồi trả lại: lệnh 1C và 0F đều đổi cả ô 9 và ô 15 (táp lô),
     *  lệnh 13 đổi ô 21 (cửa trước), lệnh 1D đổi ô 27 (cửa sau). Trả [táp lô lái, táp lô phụ, cửa trước, cửa sau]; khung khác / cụt / sai số thì null. */
    fun lampsOf(f: String): IntArray? {
        if (!f.startsWith("<4F") || f.length < 31) return null
        return IntArray(4) { f.substring(9 + it * 6, 13 + it * 6).toIntOrNull()?.takeIf { v -> v in 1..999 } ?: return null }
    }
    /** Số bóng app hiện sau khi ghi [x] cho đoạn [i]: hai ô táp lô đang bằng nhau thì hộp đổi cả hai (như đo ở trên). */
    fun lampsAfterSet(cur: List<Int>, i: Int, x: Int): List<Int> =
        cur.mapIndexed { k, v -> if (k == i || (i < 2 && k < 2 && cur[0] == cur[1] && cur[0] > 0)) x else v }

    /** Hộp ATW/RCH có nhận lệnh giảm sáng ban đêm không: [wanted] = điều app vừa đặt (null = không đặt gì), [reported] = khung 26 hộp báo lại,
     *  [ms] = thời gian từ lúc gửi. Hộp ATW-HB đo 23/12/2026 vẫn báo 00 sau khi nhận 1A01. Khung tới sớm hơn 1 giây thì chưa kết luận. */
    /** 1.4.266: chế độ demo không có hộp nên tự có một khối 05 mẫu (chào mừng bật, kiểu 1) để trang Chào mừng bấm được. */
    fun demoBlk(): IntArray = intArrayOf(0, 0x04, 0, 1, 0, 0, 0, 0)
    /** Dòng Trạng thái kết nối: đang demo thì luôn ghi Chế độ demo, không để báo trễ của Bluetooth ghi đè. */
    fun connLine(demo: Boolean, text: String): String = if (demo) "Chế độ demo" else text
    /** Cỡ chữ giờ ở màn chờ: không để 5 ký tự "01:21" rộng hơn màn (màn dọc, chữ hệ thống phóng to thì bị cắt còn "01:2"). */
    fun clockFit(want: Float, widthDp: Int, fontScale: Float): Float = minOf(want, (widthDp - 48) / (3.3f * fontScale))
    fun nightRefused(wanted: Boolean?, reported: Boolean, ms: Long): Boolean = wanted != null && ms >= 1000 && wanted != reported

    /** Câu báo khi nạp xong: chỉ hứa đặt lại những gì app thật sự đã nhớ cho hộp này. */
    fun doneNote(car: Boolean, blk: Boolean): String = "Nâng cấp xong. App tự nối lại hộp sau khoảng 15 giây" + when {
        car && blk -> " và đặt lại loại xe, các công tắc chức năng xe như trước khi nạp."
        car -> " và đặt lại loại xe. Các công tắc chức năng xe đã về mặc định, vào Chức năng xe để bật lại."
        blk -> " và đặt lại các công tắc chức năng xe. App chưa nhớ loại xe của hộp này, hãy chọn lại loại xe trong Cài đặt nhà máy."
        else -> ". App chưa nhớ cài đặt của hộp này: hãy chọn lại loại xe trong Cài đặt nhà máy và bật lại các công tắc chức năng xe."
    }

    /** Mật khẩu chế độ nghiên cứu: mã chỉ giữ mã băm SHA-256 (máy dựng đưa vào, không nằm trong kho). Bản dựng không có mã băm thì không ai vào bằng mật khẩu. */
    fun pwOk(pw: String, hash: String): Boolean {
        if (hash.isBlank()) return false
        val h = sha256Hex(pw.encodeToByteArray())
        return h.equals(hash.trim(), ignoreCase = true)
    }
}

/**
 * 1.4.263: id chế độ của một bối cảnh sau khi xoá "Chế độ của tôi" ở vị trí [deleted] (id = 200 + vị trí, xem Auto.SEQ_BASE; 299 là bản đang soạn).
 * Chế độ đứng sau bị dồn lên một bậc; bối cảnh dùng đúng chế độ vừa xoá thì về Đơn sắc (0).
 */
fun seqModeAfterDelete(mode: Int, deleted: Int): Int {
    val i = mode - 200
    return if (i < 0 || i >= 99) mode else if (i == deleted) 0 else if (i > deleted) mode - 1 else mode
}
