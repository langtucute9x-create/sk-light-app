package vn.sklight.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.Volatile

/** Các trang cài đặt bổ sung (ghép nối hộp phụ, hướng chạy, màu chào mừng, nhà máy, chức năng gốc xe, chẩn đoán). Chưa chạy thử trên hộp thật. */
object X {
    val ver = mutableIntStateOf(0)
    var pairRaw by mutableIntStateOf(-1)                 // byte trạng thái ghép nối đọc từ hộp (khối 03), -1 = chưa đọc
    var pairing by mutableStateOf(false)
    var pairLeft by mutableIntStateOf(0)
    var p09: IntArray? = null                            // khối 09: số ô trước, RGB, số ô sau, RGB
    val diag = mutableStateListOf<String>()               // dòng chữ chẩn đoán đã giải mã
    val diagRaw = mutableStateListOf<String>()            // khung thô (hex)
    private val diagParts = BangXep<Int, BangXep<Int, ByteArray>>()

    // loại xe: danh sách nằm trong hộp, mỗi loại hộp một danh sách riêng. (hãng, dòng, tên); dòng 0 = tên hãng
    val cars = mutableStateListOf<Triple<Int, Int, String>>()
    val carRaw = mutableStateListOf<String>()
    private val carParts = BangXep<Int, BangXep<Int, ByteArray>>()
    var carCur by mutableIntStateOf(-1)                  // (hãng << 8) | dòng đang đặt trong hộp, -1 = chưa đọc
    var carTick by mutableIntStateOf(0)
    var carLoading by mutableStateOf(false)
    var resetState by mutableIntStateOf(0)               // 0 chưa làm, 1 đã gửi đang chờ, 2 hộp báo xong

    private val dirBit = intArrayOf(5, 4, 0, 1, 2, 3)    // đoạn -> bit, cùng thứ tự khối 08

    /** Kết nối mới (có thể là hộp khác): bỏ những gì đọc từ hộp trước. */
    fun clear() { rfModel = ""; canModel = ""; pairRaw = -1; p09 = null; sup = null; fwFeat = 0; skSig = false; cars.clear(); carRaw.clear(); carParts.clear(); carTotal.clear(); carCur = -1; diag.clear(); diagRaw.clear(); diagParts.clear(); diagLines.clear(); doorProbe = ""; resetState = 0; ver.intValue++ }
    // Trả lời ghép nối hộp phụ (giải mã app SK Ambient Light 30/11/2026): C8 = đang ghép, 49..4F = vừa ghép xong hộp phụ (giá trị − 0x48),
    // 08 = ghép xong / về chờ, 88 = ghép thất bại. Hộp tự gửi lên trong lúc ghép; app gốc KHÔNG hỏi lại khối 03 trong lúc chờ.
    val pairOk = mutableStateListOf<Int>()
    var pairMsg by mutableStateOf("")
    fun onPair(b: Int) {
        pairRaw = b
        when {
            b == 0xC8 -> pairMsg = "Đang ghép…"
            // ghép được là dừng quét luôn (hộp cũng thôi nháy trắng đỏ), chủ dự án yêu cầu 30/11/2026
            b in 0x49..0x4F -> { val n = b - 0x48; if (!pairOk.contains(n)) pairOk.add(n); pairMsg = "Đã ghép hộp phụ $n"; if (pairing) { pairing = false; S.ble.send(Protocol.query(0x0D)) } }
            b == 0x08 -> { if (pairing) pairMsg = Upg.pairEnd(pairOk.size, false); pairing = false; S.ble.send(Protocol.query(0x0D)) }
            b == 0x88 -> { pairMsg = "Ghép thất bại"; pairing = false }
        }
        ver.intValue++
    }
    // mã phiên bản do hộp gửi (app gốc gọi là "RF Model" = 7C 8F và "CAN Model" = 7C 90)
    var rfModel by mutableStateOf("")
    var canModel by mutableStateOf("")
    fun onModel(sub: Int, text: String) { val t = text.trim { it <= ' ' }; if (sub == 0x8F) rfModel = t else canModel = t }
    fun on09(v: IntArray) { p09 = v; ver.intValue++ }
    fun on07() { ver.intValue++ }

    private fun hex(d: ByteArray) = d.joinToString(" ") { hex2(it.toInt()) }
    /** Chữ từ hộp: cùng bảng mã "Unicode" (UTF-16) như app gốc. */
    private fun text(parts: BangXep<Int, ByteArray>): String {
        var n = 0; for (b in parts.values) n += b.size
        val all = ByteArray(n); var o = 0
        for (b in parts.values) { b.copyInto(all, o); o += b.size }
        return utf16(all).trim { it <= ' ' || it == '\uFEFF' }
    }
    private fun slice(d: ByteArray, from: Int, len: Int): ByteArray {
        val end = minOf(from + len, d.size - 1)          // byte cuối là ck
        return if (end > from) d.copyOfRange(from, end) else ByteArray(0)
    }

    /** Khung chẩn đoán: 2E AC dài | nhóm | (tổng khung << 4 | khung) | dài | chữ. */
    fun onDiagFrame(d: ByteArray) {
        if (d.size < 7) return
        if (diagRaw.size < 80) diagRaw.add(hex(d))
        val series = d[3].toInt() and 0xFF; val len = d[5].toInt() and 0xFF
        // Ghép theo thứ tự nhận, không theo số khung: firmware U-13 gửi trùng số khung ở nhóm 03, 04, 11 (khung sau sẽ đè khung trước).
        val p = diagParts.getOrPut(series) { BangXep() }
        p[p.size] = slice(d, 6, len)
        diagLines[series] = diagVi(text(p))           // đọc lại tự động: dòng cũ giữ tới khi nhóm đó có dữ liệu mới, không nhấp nháy
        diag.clear()
        for (t in diagLines.values) if (t.isNotEmpty()) diag.add(t)
        diagTick++
    }
    private val diagLines = BangXep<Int, String>()
    var diagTick by mutableIntStateOf(0)
    /** Nhãn trang chẩn đoán của hộp CAN (tiếng Trung, firmware U-13) → tiếng Việt. Giữ nguyên phần không có trong bảng. */
    private val DIAG_VI = listOf(
        "车系" to "Hãng xe", "车型" to "Dòng xe", "总线" to " bus ", "检测线" to " dây ", "ILL" to "Đèn xe (ILL)",
        "蓝牙开关" to "Công tắc Bluetooth", "任意CAN/想要CAN" to "Khung CAN nhận / khung dùng", "CAN模式" to "Chế độ CAN",
        "CAN线" to "Dây CAN", "接线正常" to "nối đúng", "接线异常" to "nối lỗi", "LIN接收" to "LIN nhận", "LIN检测" to "LIN",
        "提醒" to "Cảnh báo đang chạy", "副盒子连接数" to "Số hộp phụ", "禁止车机控制" to "Cấm màn hình xe điều khiển",
        "开关" to "Bật/tắt", "亮度" to "Độ sáng", "一区" to " vùng 1 ", "二区" to " vùng 2 ", "时间" to "Thời gian", "模式" to "Chế độ",
        "没有" to "không", "迎宾" to "chào mừng", "雷达" to "radar", "超速" to "quá tốc độ", "盲区" to "điểm mù", "安全带" to "dây an toàn",
        "手刹" to "phanh tay", "车门" to "cửa", "转向灯" to "xi-nhan", "胎压" to "áp suất lốp", "左右视" to "nhìn trái/phải", "按键" to "phím",
        "不存在" to "không rõ", "开" to "bật", "关" to "tắt", "：" to ": ")
    private fun diagVi(s: String): String { var t = s; for ((a, b) in DIAG_VI) t = t.replace(a, b); return t.replace(Regex(" {2,}"), " ").trim() }
    /** Hỏi trang chẩn đoán (lệnh AC). Hộp U-13 chụp trạng thái lúc nhận lệnh rồi gửi 73 khung trong khoảng 3–4 giây;
     *  lệnh AC đến lúc đang gửi bị hộp bỏ qua. keep = true: giữ dòng cũ trên màn hình tới khi có dòng mới. */
    fun readDiag(keep: Boolean = false) {
        if (!keep) { diag.clear(); diagLines.clear() }
        diagRaw.clear(); diagParts.clear(); S.ble.send(Protocol.frame(Protocol.T_READ, 0xAC, 0x00))
    }

    /** Khung danh sách loại xe: 2E 8C dài | hãng | dòng | (tổng khung << 4 | khung) | dài | tên. */
    fun onCarFrame(d: ByteArray) {
        if (d.size < 8) return
        if (carRaw.size < 400) carRaw.add(hex(d))
        val series = d[3].toInt() and 0xFF; val model = d[4].toInt() and 0xFF
        val fr = d[5].toInt() and 0x0F; val len = d[6].toInt() and 0xFF
        val ck = (series shl 8) or model
        carTotal[ck] = (d[5].toInt() and 0xFF) shr 4
        carParts.getOrPut(ck) { BangXep() }[fr] = slice(d, 7, len)
        cars.clear()
        for ((k, p) in carParts) cars.add(Triple(k shr 8, k and 0xFF, text(p)))
        carTick++
        carWatch(2000)
    }
    fun onCarCur(series: Int, model: Int) { carCur = (series shl 8) or model; ver.intValue++; keepCar() }

    // ---- Giữ loại xe qua lần nạp CAN (nạp xong hộp về Volkswagen 01 01): nhớ theo MAC hộp, nối lại sau khi nạp thì tự đặt lại.
    private var curMac = ""
    /** MAC hộp đang nối (chữ hoa), rỗng nếu chưa nối. */
    val mac get() = curMac
    private var restoreTries = 0
    private var carSetAt = 0L
    private fun carPrefs() = may.kho("carkeep")
    /** Gọi khi nối xong hộp Pocket Link (không phải kết nối trần để nạp). Hỏi loại xe đang đặt để nhớ / đặt lại. */
    fun onConnect(mac: String) {
        curMac = mac.uppercase(); restoreTries = 0; blkTries = 0
        loadCarList(curMac)
        henGio.sau(3000) { if (S.connected.value && !S.txt.value && !S.commonBox() && !Cong.dangNap()) S.ble.send(Protocol.query(0x0F)) }
    }
    /** Hộp báo nạp CAN xong: lần nối sau đặt lại loại xe đã nhớ. */
    fun onIapDone() {
        val mac = curMac; if (mac.isEmpty()) return
        val p = carPrefs()
        val coXe = p.coKhoa("car_$mac"); val coBlk = p.coKhoa("blk_$mac")
        p.ghi { if (coXe) { dat("pend_$mac", true); xoa("cl2_$mac") }; if (coBlk) dat("pendBlk_$mac", true) }
    }
    // ---- Giữ công tắc chức năng xe (khối 05) qua lần nạp CAN: nạp xong hộp báo khối 05 mặc định (hộp bàn 23/12/2026: 80 04 00 18 78 00 -> 09 0C 00 10 78 00).
    private var blkTries = 0
    private var blkAt = 0L
    /** Bấm Bắt đầu nâng cấp: nhớ khối 05 đang đọc được. Lượt đặt lại trước chưa xong thì giữ bản nhớ cũ (hộp đang báo giá trị mặc định). */
    fun onIapStart() {
        val mac = curMac; if (mac.isEmpty() || S.commonBox()) return
        val p = carPrefs(); if (p.co("pendBlk_$mac", false)) return
        val b = S.blk
        if (b == null) p.ghi { xoa("blk_$mac") } else p.ghi { dat("blk_$mac", b.joinToString(",")) }
    }
    /** Câu báo nạp xong theo những gì app đã nhớ cho hộp đang nối. */
    fun iapDoneNote(): String { val mac = curMac; val p = carPrefs(); return Upg.doneNote(mac.isNotEmpty() && p.coKhoa("car_$mac"), mac.isNotEmpty() && p.coKhoa("blk_$mac")) }
    /** Hộp vừa báo khối 05: đang chờ đặt lại sau nạp thì ghi lại bản đã nhớ (tối đa 2 lần), xong thì báo người dùng. */
    fun keepBlk() {
        val mac = curMac; val cur = S.blk ?: return
        if (mac.isEmpty() || Cong.dangNap() || Cong.choNap() || gio() - blkAt < 1000) return
        val p = carPrefs(); if (!p.co("pendBlk_$mac", false)) return
        val saved = if (p.coKhoa("blk_$mac")) p.chuoi("blk_$mac").split(",").mapNotNull { it.toIntOrNull() }.toIntArray() else null
        // bản nhớ còn bit chào khi mở khóa (đã bỏ) thì đổi sang chào khi mở cửa lái như S.boChaoMoKhoa, để hai bên không ghi đè nhau
        if (saved != null && saved.size > 3 && unlockWelcome && saved[3] and 0x20 != 0) saved[3] = (saved[3] and 0x28.inv()) or 0x08
        val r = Upg.blkRestore(saved, cur, blkTries, p.co("pend_$mac", false))
        Cong.nhatKy("DATLAI05 r=$r lan=$blkTries hop=${cur.joinToString(" ") { hex2(it.toInt()) }}")
        when (r) {
            1 -> { blkTries++; blkAt = gio(); S.ble.send(Protocol.block05(saved!!), 10, true)
                henGio.sau(1200) { if (S.connected.value && !Cong.dangNap()) S.ble.send(Protocol.query(0x05)) } }
            3 -> {}
            2 -> { p.ghi { xoa("pendBlk_$mac"); xoa("blk_$mac") }
                Notice.show(L.tr("Chưa đặt lại được các công tắc chức năng xe sau khi nạp. Nổ máy rồi vào Chức năng xe để bật lại."), false) }
            else -> { p.ghi { xoa("pendBlk_$mac"); xoa("blk_$mac") }
                if (blkTries > 0) Notice.show(L.tr("Đã đặt lại các công tắc chức năng xe như trước khi nạp CAN."), false) }
        }
    }
    private fun keepCar() {
        val mac = curMac; val cur = carCur; if (mac.isEmpty() || cur < 0 || Cong.dangNap()) return
        if (Upg.staleCarReply(gio(), carSetAt)) return
        val p = carPrefs()
        if (p.co("pend_$mac", false)) {
            val keep = p.so("car_$mac", -1)
            val name = p.chuoi("name_$mac")
            Cong.nhatKy("DATLAIXE hop=${hex(cur, 4)} nho=${hex(keep, 4)} lan=$restoreTries")
            // loại xe đặt lại xong (hoặc thôi) thì hỏi lại khối 05 để keepBlk đặt lại công tắc chức năng xe
            if (keep < 0 || cur == keep || restoreTries >= 2) henGio.sau(1500) { if (S.connected.value && !Cong.dangNap()) S.ble.send(Protocol.query(0x05)) }
            when {
                keep < 0 -> p.ghi { xoa("pend_$mac") }
                cur == keep -> { p.ghi { xoa("pend_$mac") }; if (restoreTries > 0) Notice.show(L.tr("Đã đặt lại loại xe sau khi nạp CAN") + if (name.isNotEmpty()) ": $name" else "", false) }
                restoreTries < 2 -> { restoreTries++; setCar(keep shr 8, keep and 0xFF); henGio.sau(1800) { if (S.connected.value && !Cong.dangNap()) S.ble.send(Protocol.query(0x0F)) } }
                else -> { p.ghi { xoa("pend_$mac") }; Notice.show(L.tr("Chưa đặt lại được loại xe. Vào Cài đặt nhà máy > Chọn loại xe để chọn."), false) }
            }
            return
        }
        // hộp tự quên loại xe (về mặc định Volkswagen 01 01) khi không nạp CAN: đặt lại loại xe đã nhớ, không ghi đè bằng giá trị mặc định
        val keep0 = p.so("car_$mac", -1)
        if (keep0 >= 0 && keep0 != cur && cur == 0x0101) {
            if (restoreTries < 2) { restoreTries++; setCar(keep0 shr 8, keep0 and 0xFF); henGio.sau(1800) { if (S.connected.value && !Cong.dangNap()) S.ble.send(Protocol.query(0x0F)) }
                Notice.show(L.tr("Hộp quên loại xe, đã đặt lại") + ": " + (p.chuoi("name_$mac")), false); return }
            return
        }
        val nm = if (cars.isNotEmpty()) carName(cur) else null
        p.ghi { dat("car_$mac", cur); if (nm != null && !nm.startsWith("hãng ")) dat("name_$mac", nm) }
    }
    // Điện thoại hay rơi khung khi hộp gửi dồn 130 khung trong ~7 giây (mỗi lần rơi một chỗ khác nhau): đọc nhiều lần, GỘP khung, tới khi một lần đọc không thêm gì.
    private var carRound = 0
    private var carBase = 0
    private var carStall = 0
    private val carTotal = HashMap<Int, Int>()      // mục -> tổng số khung của tên (nửa cao byte 5)
    private fun carFrames() = carParts.values.sumOf { it.size }
    /** Mục nào đã nhận nhưng thiếu khung (tên bị cụt). */
    private fun carIncomplete() = carParts.any { (k, v) -> v.size < (carTotal[k] ?: 1) }
    private val carCheck: Viec = Viec { kiemXe() }
    private fun kiemXe() {
        val n = carFrames()
        if (n > carBase) carStall = 0 else carStall++
        val more = (n > carBase || (carIncomplete() && carStall < 2)) && carRound < 8
        if (more && S.connected.value && !Cong.dangNap()) {
            carRound++; carBase = n; carLoading = true; carTick++
            S.ble.send(Protocol.frame(Protocol.T_READ, 0x8C, 0x00))
            carWatch(3000)
        } else { carLoading = false; carTick++; saveCarList() }
    }
    private fun carWatch(ms: Long) { carCheck.sau(ms) }
    fun readCars() {
        carRaw.clear(); carLoading = true; carTick++; carRound = 0; carStall = 0; carBase = carFrames()
        S.ble.send(Protocol.frame(Protocol.T_READ, 0x8C, 0x00))
        S.ble.send(Protocol.query(0x0F))
        carWatch(3000)
    }
    /** Nhớ danh sách đã gộp theo MAC hộp (đổi hộp / nạp CAN thì bỏ). */
    private fun saveCarList() {
        val mac = curMac; if (mac.isEmpty() || carParts.isEmpty()) return
        val sb = StringBuilder()
        for ((k, fr) in carParts) for ((f, b) in fr) sb.append(k).append(',').append(f).append(',').append(b.joinToString("") { hex2(it.toInt()) }).append(',').append(carTotal[k] ?: 1).append(';')
        carPrefs().ghi { dat("cl2_$mac", sb.toString()) }
    }
    private fun loadCarList(mac: String) {
        if (carParts.isNotEmpty()) return
        if (!carPrefs().coKhoa("cl2_$mac")) return
        val t = carPrefs().chuoi("cl2_$mac")
        try {
            for (e in t.split(';')) {
                if (e.isEmpty()) continue
                val a = e.split(','); val h2 = a[2]
                val b = ByteArray(h2.length / 2) { i -> h2.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                carParts.getOrPut(a[0].toInt()) { BangXep() }[a[1].toInt()] = b
                if (a.size > 3) carTotal[a[0].toInt()] = a[3].toInt()
            }
            cars.clear(); for ((k, p) in carParts) cars.add(Triple(k shr 8, k and 0xFF, text(p)))
            carTick++
        } catch (e: Exception) { carParts.clear(); cars.clear() }
    }
    fun carName(key: Int): String {
        if (key < 0) return "—"
        val sName = CarNames.tr(cars.firstOrNull { it.first == key shr 8 && it.second == 0 }?.third ?: "")
        val mName = if (key and 0xFF == 0) "" else CarNames.tr(cars.firstOrNull { it.first == key shr 8 && it.second == key and 0xFF }?.third ?: "")
        return Upg.carLabel(key, sName, mName)
    }
    /** Đặt loại xe: 0F | hãng | dòng (mã lấy nguyên từ danh sách hộp gửi về). Sau đó hỏi lại hộp. */
    fun setCar(series: Int, model: Int) {
        S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x0F, series, model)); carSetAt = gio()
        if (curMac.isNotEmpty()) carPrefs().ghi { dat("car_$curMac", (series shl 8) or model) }   // chọn tay hoặc đặt lại: nhớ ngay
        carCur = -1; ver.intValue++
        henGio.sau(700) { S.ble.send(Protocol.query(0x0F)) }
    }

    /** Khôi phục cài đặt gốc của hộp: 0E F1. Hộp trả lời 0E F1 khi xong. */
    fun factoryReset() {
        resetState = 1
        S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x0E, 0xF1))
        for (i in S.boxPos.indices) S.boxPos[i] = -1
        S.pickBox.intValue = 0
        S.saveSettings()
        henGio.sau(2000) { pairRaw = -1; carCur = -1; S.refreshBlocks(); S.ble.send(Protocol.query(0x03)) }
        henGio.sau(15000) { resetState = Upg.resetTimeout(resetState) }
    }
    fun onReset() { resetState = Upg.resetReply(resetState) }

    // ---- nhật ký khung hộp gửi về (40 khung gần nhất, kèm giờ): để dò hộp báo gì khi bấm nút đổi chế độ trên hộp ----
    val rxLog = mutableStateListOf<String>()
    private var rxLast = ""
    private var rxN = 1
    fun logRx(d: ByteArray) {
        val hex = d.joinToString(" ") { hex2(it.toInt()) }
        val tm = gioChu()
        if (hex == rxLast && rxLog.isNotEmpty()) { rxN++; rxLog[0] = "$tm  $hex  x$rxN"; return }      // khung lặp lại (app hỏi 4 giây một lần): chỉ đếm
        rxLast = hex; rxN = 1
        rxLog.add(0, "$tm  $hex")
        while (rxLog.size > 40) rxLog.removeAt(rxLog.size - 1)
    }

    // ---- ghi dài khung thô (nhóm 3, 09/12/2026): mọi lần hộp báo về, không gộp khung lặp, có mili giây và ghi chú thao tác. Chỉ ghi, không gửi gì cho hộp ----
    @Volatile var recOn = false
    var recCount by mutableIntStateOf(0)
    private val recBuf = ArrayList<String>()
    const val REC_MAX = 4000
    fun recStart() { recBuf.clear(); recCount = 0; recOn = true }
    fun recStop() { recOn = false }
    fun rec(d: ByteArray) {
        if (!recOn) return
        if (recBuf.size >= REC_MAX) { recOn = false; return }
        recBuf.add(gioChu(true) + "  " + d.joinToString(" ") { hex2(it.toInt()) }); recCount = recBuf.size
    }
    /** Đánh dấu thao tác (ví dụ "xi-nhan trái") vào đúng chỗ trong bản ghi. */
    fun recMark(s: String) { if (recOn && recBuf.size < REC_MAX) { recBuf.add(gioChu(true) + "  ## " + s); recCount = recBuf.size } }
    fun recText() = recBuf.joinToString("\n")

    // ---- chụp trạng thái hộp: hỏi mọi khối đọc được rồi ghi lại nguyên văn, để so trước / sau khi đổi một cài đặt ----
    @Volatile var snapOn = false
    private val snapCur = BangXep<String, String>()
    /** Các lần chụp, mỗi lần: dòng đầu là giờ chụp, các dòng sau "khối: dữ liệu". Nhớ qua lần mở app, tối đa 12 lần. */
    val snaps = mutableStateListOf<String>()
    var snapBusy by mutableStateOf(false)
    // các khối hỏi thử. Chỉ là lệnh ĐỌC (90 7C xx); khối nào hộp không có thì hộp tự bỏ qua. Không hỏi 0E (khối khôi phục gốc).
    private val SNAP_SUBS = (0x00..0x20).filter { it != 0x0E } + listOf(0x8D, 0x8F, 0x90)

    fun onSnapFrame(d: ByteArray) {
        if (d.size < 5 || (d[0].toInt() and 0xFF) != 0x2E) return
        val t = d[1].toInt() and 0xFF
        if (t == 0x8C || t == 0xAC) return
        val key = hex2(t) + " " + hex2(d[3].toInt())
        val body = d.copyOfRange(4, d.size - 1).joinToString(" ") { hex2(it.toInt()) }
        snapCur[key] = body
    }
    fun snapshot() {
        if (snapBusy) return
        snapBusy = true; snapCur.clear(); snapOn = true
        for (q in SNAP_SUBS) S.ble.send(Protocol.query(q))
        S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0x01))
        henGio.sau(4500) {
            snapOn = false
            val time = gioChu()
            while (snaps.size >= 12) snaps.removeAt(0)
            snaps.add(time + "\n" + snapCur.map { it.key + ": " + it.value }.joinToString("\n"))
            S.saveSnaps(snaps.joinToString("\u0001"))
            snapBusy = false
        }
    }
    fun loadSnaps(text: String) { snaps.clear(); snaps.addAll(text.split("\u0001").filter { it.isNotBlank() }) }
    fun clearSnaps() { snaps.clear(); S.saveSnaps("") }
    private fun blocks(snap: String) = snap.split("\n").drop(1).filter { it.contains(": ") }.associate { it.substringBefore(": ") to it.substringAfter(": ") }
    /** Các khối khác nhau giữa lần chụp [i] và lần trước nó: "khối: trước -> sau". */
    fun snapDiff(i: Int): List<String> {
        if (i <= 0 || i >= snaps.size) return emptyList()
        val a = blocks(snaps[i - 1]); val b = blocks(snaps[i])
        return (a.keys + b.keys).sorted().filter { a[it] != b[it] }.map { it + ": " + (a[it] ?: "(không có)") + "  ->  " + (b[it] ?: "(không có)") }
    }
    fun snapText(): String {
        val sb = StringBuilder("SK Light ${S.VER}, chụp trạng thái hộp ${S.devName.value}\n")
        snaps.forEachIndexed { i, sn ->
            sb.append("--- lần ${i + 1} lúc ").append(sn).append("\n")
            if (i > 0) { sb.append("--- khác lần ${i}:\n"); for (l in snapDiff(i)) sb.append(l).append("\n") }
        }
        return sb.toString()
    }

    private fun hx(v: IntArray?) = if (v == null) "Chưa đọc" else v.joinToString(" ") { hex2(it.toInt()) }
    /** Tổng quan hộp, lấy từ các khối app đã đọc (không gửi lệnh mới). */
    fun overview(): List<Pair<String, String>> {
        val l = ArrayList<Pair<String, String>>()
        l.add("Kết nối" to (if (S.connected.value) S.devName.value.ifEmpty { "Đã kết nối" } else "Chưa kết nối"))
        if (!S.commonBox()) l.add("Loại xe" to (if (carCur >= 0 && cars.isNotEmpty()) carName(carCur) else "Chưa đọc"))
        if (rfModel.isNotEmpty()) l.add("Mã điều khiển" to rfModel)
        if (canModel.isNotEmpty()) l.add("Mã CAN" to canModel)
        for (i in 0 until S.nBox()) {
            val p = S.boxPos[i]
            l.add("Hộp phụ ${i + 1}" to S.posName(p))
        }
        l.add("Khối 05 (chức năng)" to hx(S.blk))
        l.add("Khối 0D (nhà máy)" to hx(S.fac))
        l.add("Khối 07 (hướng chạy)" to hx(S.p07))
        l.add("Khối 09 (màu chào mừng)" to hx(p09))
        if (!S.commonBox()) l.add("Đèn thích ứng môi trường hỗ trợ" to hx(sup))
        return l
    }
    /** Báo cáo kỹ thuật: gộp tổng quan, chẩn đoán, ảnh chụp trạng thái và số seri để gửi một lần. */
    fun report(): String {
        val sb = StringBuilder("SK Light ${S.VER} · báo cáo kỹ thuật · ${S.devName.value} · ID ${S.savedMac}\n")
        sb.append("\n== Tổng quan ==\n"); for ((k, v) in overview()) sb.append(k).append(": ").append(v).append("\n")
        sb.append("\n== Chẩn đoán ==\n")
        if (diag.isEmpty() && diagRaw.isEmpty()) sb.append("(chưa đọc)\n") else { for (d in diag) sb.append(d).append("\n"); for (d in diagRaw) sb.append(d).append("\n") }
        sb.append("\n== Chụp trạng thái ==\n")
        if (snaps.isEmpty()) sb.append("(chưa chụp)\n") else sb.append(snapText())
        if (laIphone && ChayNen.ketQua().isNotEmpty()) sb.append("\n== Lần chạy nền gần nhất ==\n").append(ChayNen.ketQua()).append("\n")
        sb.append(Cong.baoCaoThem())
        return sb.toString()
    }

    /** Hộp báo xe hỗ trợ chức năng gốc nào (trả lời 9C 01): b1 cùng thứ tự bit với b1 khối 05; b2: bit4 đèn khẩn cấp, bit3 điều hòa, bit2 chào mừng, bit1 điểm mù, bit0 áp suất lốp. */
    var sup: IntArray? = null
    /** Tính năng riêng của firmware MG5 (v5g trở lên): trả lời 9C dài 5 byte, byte 4 = 0x4D ('M'), byte 5: bit0 chào khi mở khóa, bit1 tắt cả 2 công tắc chào thì không tạm biệt. Hộp gốc = 0. */
    var fwFeat = 0
    // 1.4.224: hộp trả 9C 2 lần mỗi giây (CarLive), chỉ báo giao diện vẽ lại khi giá trị đổi
    /** Hộp đang chạy firmware SK (trả lời 9C có dấu 0x4D). Dùng để chỉ báo firmware SK cho đúng hộp SK. */
    var skSig = false
    fun onSup(b1: Int, b2: Int, feat: Int = 0, sig: Boolean = false) {
        val o = sup; val ch = o == null || o[0] != b1 || o[1] != b2 || feat != fwFeat || sig != skSig
        if (sig && !skSig && mac.isNotEmpty()) may.kho("sklight_fw").ghi { dat("sk_$mac", true) }
        sup = intArrayOf(b1, b2); fwFeat = feat; skSig = sig; CarLive.supAt = gio(); if (ch) ver.intValue++
        S.boChaoMoKhoa()
    }
    /** Hộp này (theo MAC) từng trả lời có dấu SK. Lúc đang nạp / vừa nạp xong chip Bluetooth trả lời 9C không kèm dữ liệu, giống hộp nguyên bản, nên phải nhớ để không báo nhầm. */
    private fun wasSk() = mac.isNotEmpty() && may.kho("sklight_fw").co("sk_$mac")
    /** Hộp từng chạy firmware SK nhưng lần nối này mới trả lời 9C thiếu dữ liệu (vừa nạp xong, hộp bàn 2/1/2027): phải hỏi lại. */
    val choBaoBan get() = sup != null && !skSig && wasSk()
    val unlockWelcome get() = fwFeat and 1 != 0
    /** Số đời bản firmware SK (bit 4..7 byte tính năng 9C, từ MG5 v5w). 0 = bản SK cũ chưa báo số. */
    val fwGen get() = if (skSig) fwFeat shr 4 else 0
    val GEN_NAME = mapOf(1 to "v5w", 2 to "v5x", 3 to "v5y", 4 to "v5z", 5 to "v6a", 6 to "v6b", 7 to "v6c", 8 to "v6d")
    /** Dòng "Phần mềm hộp" cho Thông tin thiết bị: hộp đang chạy firmware SK bản nào, hay firmware nguyên bản. */
    fun fwText(): String = ver.intValue.let { when {
        Demo.on.value -> "Chế độ demo"
        sup == null -> "Đang hỏi hộp…"
        !skSig && wasSk() -> "Hộp chưa báo số bản (đã từng chạy firmware SK)"
        !skSig -> "Nguyên bản nhà cung cấp (chưa nạp firmware SK)"
        fwGen == 0 -> "SK MG5 bản cũ (v5j–v5v, không báo số bản)"
        else -> "SK MG5 " + (GEN_NAME[fwGen] ?: "đời $fwGen")
    } }      // đọc ver để màn hình vẽ lại khi trả lời 9C tới

    // Thử hỏi hộp vị trí cửa của hộp phụ (7C 04). App gốc không có lệnh đọc này, nên chỉ ghi lại hộp trả lời gì.
    var doorProbe by mutableStateOf("")
    private var probing = false
    fun probeDoor() {
        probing = true; acked = false; doorProbe = "Đang hỏi hộp…"
        S.ble.send(Protocol.query(0x04))
        henGio.sau(1500) { if (probing) { probing = false; doorProbe = if (acked) "Hộp chỉ báo đã nhận (FF), không gửi vị trí." else "Hộp không trả lời." } }
    }
    fun onDoorRaw(d: ByteArray) { if (probing) { probing = false; doorProbe = hex(d) } }
    private var acked = false
    fun onNack(b: Int) {
        if (b != 0xFF) logRx(byteArrayOf(b.toByte()))          // F0 sai tổng kiểm, F3 không hỗ trợ, FC bận: ghi vào nhật ký để xem (1.4.170)
        if (!probing) return
        if (b == 0xFF) { acked = true; return }           // FF = đã nhận, chờ tiếp khung dữ liệu
        probing = false
        doorProbe = (if (b == 0xF3) "Hộp báo không hỗ trợ lệnh này" else if (b == 0xFC) "Hộp báo đang bận" else "Hộp báo lỗi") + " (" + hex2(b) + ")."
    }

    fun paired() = if (pairRaw < 0 || (pairRaw and 0xC0) shr 6 > 1) -1 else
        (pairRaw and 1) or (((pairRaw shr 1) and 1) shl 1) or (((pairRaw shr 2) and 1) shl 2) or (((pairRaw shr 5) and 1) shl 3)
    fun pairState() = if (pairRaw < 0) -1 else (pairRaw and 0xC0) shr 6

    /** Ghép nối tự động tất cả hộp phụ (60 giây). 03 | 0x48. */
    fun startPair() { pairOk.clear(); pairMsg = "Đang ghép…"; pairing = true; pairLeft = 60; S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x03, 0x48)) }
    fun stopPair() { pairing = false; pairMsg = Upg.PAIR_LEFT; ver.intValue++ }
    /** Xóa hộp phụ: 03 | 0xC0 (đúng như app gốc gửi khi không chọn ghép tự động). */
    fun clearBoxes() { S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x03, 0xC0)); pairRaw = -1; ver.intValue++; S.ble.send(Protocol.query(0x03)) }

    /** Đọc-sửa-ghi khối 0D, trả về false nếu chưa đọc được khối từ hộp. */
    fun setFac(i: Int, mask: Int, value: Int): Boolean {
        val f = S.fac ?: return false
        val n = f.copyOf(); n[i] = (n[i] and mask.inv()) or (value and mask)
        S.fac = n; ver.intValue++
        if (i == 0) S.z2.intValue = ((n[0] shr 3) and 3).coerceAtMost(2)
        S.ble.send(Protocol.factory(n[0], n[1]), 22, true)
        return true
    }
    fun facBits(i: Int, mask: Int) = (S.fac?.get(i) ?: 0) and mask

    /** Bit của đoạn [seg] trong byte hướng chạy của khối 07 (thứ tự đoạn như trang Hướng ánh sáng chạy). */
    fun dirMask(seg: Int) = 1 shl dirBit[seg]
    /** Hướng ánh sáng chạy từng đoạn (khối 07). true = bit bật. */
    fun flow(seg: Int): Boolean = ((S.p07?.get(0) ?: 0) shr dirBit[seg]) and 1 == 1
    fun setFlow(seg: Int, on: Boolean): Boolean {
        val p = S.p07 ?: return false
        var d = p[0]
        d = if (on) d or (1 shl dirBit[seg]) else d and (1 shl dirBit[seg]).inv()
        val n = intArrayOf(d, p[1], p[2]); S.p07 = n; ver.intValue++
        S.ble.send(Protocol.block07(n[0], n[1], n[2]), 23, true)
        return true
    }

    /** Mô-đun giọng nói của hộp: byte giữa khối 07, bit0 = thông báo chi tiết (0 = im lặng), bit1 = giọng (0 nữ, 1 nam). Đọc-sửa-ghi. */
    fun voiceBit(mask: Int): Boolean = (S.p07?.get(1) ?: 0) and mask != 0
    fun setVoiceBit(mask: Int, on: Boolean): Boolean {
        val p = S.p07 ?: return false
        val n = intArrayOf(p[0], if (on) p[1] or mask else p[1] and mask.inv(), p[2]); S.p07 = n; ver.intValue++
        S.ble.send(Protocol.block07(n[0], n[1], n[2]), 23, true)
        return true
    }

    fun send09() {
        val p = p09 ?: return
        S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x09, p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]), 24, true)
    }
    /** Đọc-sửa-ghi: chưa đọc được khối 09 thì không gửi (tránh xóa màu của chiều còn lại). */
    /** Màu bất kỳ từ bảng tròn (hộp nhận mọi màu RGB). Số ô đặt 11 = màu riêng, ngoài 10 ô mẫu. */
    fun pickWelcomeRgb(reverse: Boolean, rgb: Int): Boolean = pickWelcome(reverse, 10, rgb)
    fun pickWelcome(reverse: Boolean, idx: Int, argb: Int): Boolean {
        val p = (p09 ?: run { S.ble.send(Protocol.query(0x09)); return false }).copyOf()
        val o = if (reverse) 4 else 0
        // Cùng cách gửi màu với lệnh màu 01 (đảo 255-x chỉ khi S.invert). 00 00 00 = tắt nên tránh.
        var r = (argb shr 16) and 0xFF; var g = (argb shr 8) and 0xFF; var b = argb and 0xFF
        if (S.invert.value) { r = 255 - r; g = 255 - g; b = 255 - b }
        if (r == 0 && g == 0 && b == 0) { r = 1; g = 1; b = 1 }
        p[o] = idx + 1; p[o + 1] = r; p[o + 2] = g; p[o + 3] = b
        p09 = p; ver.intValue++
        send09()
        return true
    }
}
