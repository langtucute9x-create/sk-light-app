package vn.sklight.app

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

// ===================== HỘP ATW-FWD / RCH-SPK3: GIAO THỨC CHỮ (1.4.119, 29/11/2026) =====================
// Giải mã từ app SK Ambient Light (hồ sơ "atw", tệp module_protocol_adapter.dart). Lệnh là chữ ASCII bọc trong < >, không mã hóa.
// Chỉ gửi những lệnh có nguyên văn trong app gốc. Bảng lệnh đầy đủ: tài liệu claude/giao-thuc-hop-atw-rch.md.
// Chưa đọc trạng thái từ hộp (chưa giải hết vị trí từng ô của khung trả lời): trang hiện giá trị lần chỉnh gần nhất trên máy này.
object Tx {
    val on = mutableStateOf(true)
    val zone = mutableIntStateOf(0)                 // 0 cả xe, 1 khu 1, 2 khu 2
    val col = mutableStateListOf(0xFF2A48, 0xFF2A48, 0x4E78FF)
    val bri = mutableStateListOf(9, 9, 9)           // 0..9
    val mode = mutableStateOf("")                   // lệnh chế độ vừa chọn
    val rgbSpeed = mutableIntStateOf(5)             // 1..10
    val flowSpeed = mutableIntStateOf(3)            // 1..5
    val flowDir = mutableIntStateOf(0)              // 0 / 1
    val split = mutableStateOf(false)               // chia hai khu
    val night = mutableStateOf(false)               // giảm nửa độ sáng ban đêm
    val fw = mutableStateOf("")                     // phiên bản phần mềm hộp (khung 13)
    val group = mutableIntStateOf(0)                // nhóm chế độ đang xem: 0 cơ bản, 1 RGB, 2 ảo ảnh, 3 chạy
    val fx = mutableIntStateOf(1)                   // kiểu chuyển hiệu ứng ảo ảnh 1..6 (<290X>)
    // dải màu tự chọn: mỗi ô là số màu 0..14 trong bảng PAL, 15 = trống. qc = cho chế độ RGB (<2A…>, bật <2B01>), hc = cho chế độ ảo ảnh (<3A…>, bật <3B01>)
    val qc = mutableStateListOf(15, 15, 15, 15, 15, 15, 15, 15)
    val hc = mutableStateListOf(15, 15, 15, 15, 15, 15, 15, 15)
    val qcOn = mutableStateOf(false)
    val hcOn = mutableStateOf(false)
    val hcLen = mutableIntStateOf(5)                // 1..9 <3C0X>
    val hcGap = mutableIntStateOf(5)                // 0..9 <3D0X>
    // chào mừng: bật tắt <30HH> (0 tắt, 1 bật), kiểu <39HH> (0..5), màu <380X> (số màu trong PAL)
    val welOn = mutableStateOf(true)
    val welMode = mutableIntStateOf(0)
    val welCol = mutableIntStateOf(0)
    // nhạc: nguồn <1BHH> (0 micro hộp, 1 loa xe), độ nhạy <0300HH> 0..9
    val voiceSrc = mutableIntStateOf(0)
    val voiceSen = mutableIntStateOf(5)
    // chức năng gốc xe: mã 31 cửa, 32 radar, 33 tốc độ, 34 đánh lái, 35 điều hòa, 44 điểm mù. -1 = hộp báo không hỗ trợ (FF)
    val act = mutableStateListOf(-1, -1, -1, -1, -1, -1)
    val actCol = mutableStateListOf(0, 0, 0)        // màu cửa (46), đánh lái (45), điểm mù (47): thứ tự ô màu
    val lamps = mutableStateListOf(0, 0, 0, 0)      // số bóng: táp lô bên lái, bên phụ, cửa trước, cửa sau (chỉ đặt, chưa đọc từ hộp)
    val log = mutableStateListOf<String>()          // khung hộp trả lời gần nhất (để gửi cho người làm app giải mã tiếp)
    private val buf = StringBuilder()

    private fun h2(v: Int) = hex2(v.coerceIn(0, 255))
    private fun cmd(body: String, key: Int = -1) = S.ble.sendText("<$body>", key)

    // 1.4.200 (lỗi 03/12/2026: nối một hộp ATW / RCH xong đèn tắt, app vẫn hiện đang bật và độ sáng cao nhất, bấm lại độ sáng mới sáng):
    // hộp báo đang bật mà độ sáng 0 ngay sau khi nối thì app tự gửi lại mức sáng đã nhớ trên máy này, một lần cho mỗi lần nối.
    private var connAt = 0L
    private var healed = false
    private fun loadBri() { val t = kho.chuoi("txBri"); if (t.length == 3) for (i in 0..2) { val v = t[i] - '0'; if (v in 1..9) bri[i] = v } }
    private fun saveBri() = kho.ghi { dat("txBri", "" + bri[0].coerceIn(1, 9) + bri[1].coerceIn(1, 9) + bri[2].coerceIn(1, 9)) }
    /** Ghi lại lệnh app vừa gửi xuống hộp (dòng có mũi tên) cạnh các khung hộp trả lời, để xem lại khi có lỗi. */
    fun sent(c: String) { if (c == lastSent && log.firstOrNull() == "→ $c") return; lastSent = c; log.add(0, "→ $c"); while (log.size > 40) log.removeAt(log.size - 1) }
    private var lastSent = ""
    fun onConnected() { buf.setLength(0); log.clear(); nightWant = null; nightNote.value = false; for (i in 0..3) lamps[i] = 0; loadDial(); loadBri(); connAt = gio(); healed = false; dialCar.value = ""; dialFeat.value = ""; sentCar.value = ""; S.ble.sendText("<0A01>") }

    fun power(v: Boolean) { on.value = v; cmd(if (v) "0701" else "0700", 900) }
    fun color(rgb: Int) {
        val z = zone.intValue; col[z] = rgb and 0xFFFFFF; S.czone.intValue = z; S.col[z] = rgb and 0xFFFFFF
        if (z == 0) { col[1] = rgb and 0xFFFFFF; col[2] = rgb and 0xFFFFFF }
        val code = when (z) { 1 -> "10"; 2 -> "09"; else -> "06" }
        cmd(code + h2(rgb shr 16 and 255) + h2(rgb shr 8 and 255) + h2(rgb and 255), 901 + z)
    }
    /** Trạng thái đang đặt, để đưa hộp kèm vừa nối trong nhóm về giống hộp chính (nguồn, chia khu, chế độ, màu, độ sáng). */
    fun snapshot(): List<String> {
        fun c(code: String, rgb: Int) = "<" + code + h2(rgb shr 16 and 255) + h2(rgb shr 8 and 255) + h2(rgb and 255) + ">"
        val l = mutableListOf(if (on.value) "<0701>" else "<0700>", if (split.value) "<1401>" else "<1400>")
        if (mode.value.isNotEmpty()) l.add(mode.value)
        if (split.value) { l.add(c("10", col[1])); l.add(c("09", col[2])); l.add("<01010${bri[1].coerceIn(1, 9)}>"); l.add("<01020${bri[2].coerceIn(1, 9)}>") }
        else { l.add(c("06", col[0])); l.add("<02000${bri[0].coerceIn(1, 9)}>") }
        return l
    }
    fun bright(v: Int) {
        val z = zone.intValue; val x = v.coerceIn(0, 9); if (z == 0) { bri[0] = x; bri[1] = x; bri[2] = x } else bri[z] = x   // đồng nhất ghi nhớ cho cả hai khu
        cmd(when (z) { 1 -> "01010"; 2 -> "01020"; else -> "02000" } + x, 905 + z)
        if (x > 0) saveBri()
    }
    fun setSplit(v: Boolean) { split.value = v; if (!v) zone.intValue = 0; cmd(if (v) "1401" else "1400", 909) }
    var nightWant: Boolean? = null; var nightAt = 0L
    val nightNote = mutableStateOf(false)           // hộp không nhận lệnh giảm sáng ban đêm (báo lại khác điều vừa đặt)
    fun setNight(v: Boolean) { night.value = v; nightWant = v; nightAt = gio(); nightNote.value = false; cmd(if (v) "1A01" else "1A00", 910); henGio.sau(1300) { if (S.connected.value) ask() } }
    fun setMode(c: String) { mode.value = c; S.ble.sendText(c, 911) }
    fun setRgbSpeed(v: Int) { val x = v.coerceIn(1, 10); rgbSpeed.intValue = x; cmd(if (x == 10) "3E0A" else "3E0$x", 912) }
    fun setFlowSpeed(v: Int) { val x = v.coerceIn(1, 5); flowSpeed.intValue = x; cmd("0B0$x", 913) }
    fun setFlowDir(v: Int) { val x = if (v == 0) 0 else 1; flowDir.intValue = x; cmd("0C0$x", 914) }
    fun ask() = S.ble.sendText("<0A01>")

    fun setFx(n: Int) { val x = n.coerceIn(1, 6); fx.intValue = x; cmd("290$x", 915) }
    private fun nib(l: List<Int>) = l.joinToString("") { it.coerceIn(0, 15).toString(16).uppercase() }
    fun setSlot(hcSet: Boolean, i: Int, c: Int) {
        val l = if (hcSet) hc else qc
        l[i] = c
        cmd((if (hcSet) "3A" else "2A") + nib(l), if (hcSet) 916 else 917)
    }
    fun clearSlots(hcSet: Boolean) { val l = if (hcSet) hc else qc; for (i in 0 until 8) l[i] = 15; cmd((if (hcSet) "3A" else "2A") + nib(l), if (hcSet) 916 else 917) }
    fun setCustomOn(hcSet: Boolean, v: Boolean) { if (hcSet) hcOn.value = v else qcOn.value = v; cmd((if (hcSet) "3B0" else "2B0") + (if (v) 1 else 0), if (hcSet) 918 else 919) }
    fun setHcLen(v: Int) { val x = v.coerceIn(1, 9); hcLen.intValue = x; cmd("3C0$x", 920) }
    fun setHcGap(v: Int) { val x = v.coerceIn(0, 9); hcGap.intValue = x; cmd("3D0$x", 921) }
    fun setWelOn(v: Boolean) { welOn.value = v; cmd("30" + h2(if (v) 1 else 0), 922) }
    fun setWelMode(v: Int) { welMode.intValue = v; cmd("39" + h2(v), 923) }
    fun setWelCol(v: Int) { welCol.intValue = v; cmd("380" + v.coerceIn(0, 15).toString(16).uppercase(), 924) }
    fun setVoiceSrc(v: Int) { voiceSrc.intValue = v; cmd("1B" + h2(v), 925) }
    fun setVoiceSen(v: Int) { val x = v.coerceIn(0, 9); voiceSen.intValue = x; cmd("0300" + h2(x), 926) }
    val ACT_CODES = listOf("31", "32", "33", "34", "35", "44")
    fun setAct(i: Int, v: Boolean) { if (act[i] < 0) return; act[i] = if (v) 1 else 0; cmd(ACT_CODES[i] + h2(act[i]), 930 + i) }
    val ACT_COL_CODES = listOf("46", "45", "47")
    fun setActCol(r: Int, j: Int) { actCol[r] = j; cmd(ACT_COL_CODES[r] + h2(j), 940 + r) }
    // cài đặt lắp đặt: vào / ra chế độ nhà máy <2101>/<2100>, số bóng <1C|0F|13|1D 0NNN>, đèn nguyên bản <4100>, khôi phục gốc <4200>
    fun factory(on: Boolean) = cmd(if (on) "2101" else "2100")

    // ---- mã xe công tắc gạt (1.4.180) ----
    // Lệnh theo app gốc (ModuleProtocolAdapter.buildFactoryCodes): <20 + 8 số mã xe + 8 số chức năng>, mỗi số "1" / "0".
    // Hộp báo mã đang đặt trong khung <23 + 8 số mã xe + 8 số chức năng …> (_parseFactoryFrame: carCodes 3..11, featureCodes 11..19).
    // Chưa biết công tắc gạt LÊN (上) trong bảng PDF là "1" hay "0": mặc định LÊN = 1, anh thợ đối chiếu với xe rồi đảo nếu sai (lưu lại).
    val dialCar = mutableStateOf("")                // 8 số mã xe hộp báo (nguyên văn)
    val dialFeat = mutableStateOf("")               // 8 số chức năng hộp báo (nguyên văn)
    val dialAt = mutableLongStateOf(0L)             // lúc nhận khung 23 gần nhất
    val sentCar = mutableStateOf("")                // mã xe vừa gửi (nguyên văn), để so với khung hộp báo lại
    val upOne = mutableStateOf(true)                // true: gạt LÊN = "1"
    fun loadDial() { upOne.value = kho.co("txUpOne", true) }
    fun setUpOne(v: Boolean) { upOne.value = v; kho.ghi { dat("txUpOne", v) } }
    /** Đổi dãy theo bảng ("1" = LÊN) sang dãy gửi hộp, và ngược lại. */
    fun toRaw(up: String) = if (upOne.value) up else up.map { if (it == '1') '0' else '1' }.joinToString("")
    fun fromRaw(raw: String) = toRaw(raw)
    fun askDial() { cmd("2101"); henGio.sau(600) { S.ble.sendText("<0A01>") } }
    /** Gửi mã gạt: [carUp] và [featUp] viết theo bảng ("1" = LÊN). */
    fun sendDial(carUp: String, featUp: String) {
        if (carUp.length != 8 || featUp.length != 8) return
        val raw = toRaw(carUp)
        sentCar.value = raw
        cmd("20" + raw + toRaw(featUp), 960)
        henGio.sau(1200) { askDial() }
    }
    private val kho get() = may.kho("sk")
    private val LAMP_CODES = listOf("1C", "0F", "13", "1D")
    fun setLamps(i: Int, n: Int) { val x = n.coerceIn(1, 200); val nw = Upg.lampsAfterSet(lamps.toList(), i, x); for (k in 0..3) lamps[k] = nw[k]; cmd(LAMP_CODES[i] + "0" + x.toString().padStart(3, '0'), 950 + i) }
    fun originalLights() = cmd("4100")
    fun restore() = cmd("4200")

    /** Dữ liệu hộp báo về: ghép thành từng khung <...> và giữ 12 khung gần nhất. */
    fun rx(v: ByteArray) {
        for (b in v) {
            val ch = (b.toInt() and 0xFF).toChar()
            if (ch == '<') buf.setLength(0)
            if (buf.length < 400) buf.append(ch)
            if (ch == '>') { val s = buf.toString(); buf.setLength(0); if (s.startsWith("<")) { log.add(0, s); while (log.size > 40) log.removeAt(log.size - 1); parse(s) } }
        }
    }

    // ---- đọc khung trả lời, vị trí từng ô theo app gốc (_parseAtwSettingFrame / _parseAtwOtherSettingFrame / _parseVersionFrame), vị trí tính trên cả chuỗi kể cả dấu < ----
    private fun hx(f: String, i: Int): Int? = if (f.length >= i + 2) f.substring(i, i + 2).toIntOrNull(16) else null
    private fun dc(f: String, i: Int): Int? = if (f.length >= i + 2) f.substring(i, i + 2).toIntOrNull() else null
    private fun lv(f: String, i: Int): Int? = if (f.length >= i + 2) { val t = f.substring(i, i + 2); t.toIntOrNull() ?: t.toIntOrNull(32) } else null
    private fun rgb(f: String, i: Int): Int? { val r = hx(f, i) ?: return null; val g = hx(f, i + 2) ?: return null; val b = hx(f, i + 4) ?: return null; return (r shl 16) or (g shl 8) or b }

    private fun parse(f: String) {
        val head = if (f.length >= 3) f.substring(1, 3) else return
        when (head) {
            "12", "1F", "4E" -> if (f.length >= 35) {
                hx(f, 7)?.let { on.value = it != 0; S.on.value = it != 0 }
                rgb(f, 9)?.let { col[0] = it; col[1] = it }
                rgb(f, 15)?.let { col[2] = it }
                // đọc độ sáng từ hộp: số 0 không tin (hộp đang sáng mà khung trả 0, lỗi 1.4.159: nối xong / hết cảnh báo thì đèn tắt)
                lv(f, 21)?.let { if (it in 1..9) bri[1] = it }
                lv(f, 23)?.let { if (it in 1..9) bri[2] = it }
                (lv(f, 31)?.takeIf { it in 1..9 } ?: lv(f, 21)?.takeIf { it in 1..9 })?.let { bri[0] = it }
                val dark = listOfNotNull(lv(f, 21), lv(f, 23), lv(f, 31)).let { it.isNotEmpty() && it.all { v -> v == 0 } }
                if (dark && on.value && !healed && gio() - connAt < 8000L) {
                    healed = true
                    henGio.sau(700) {
                        if (!S.connected.value || !on.value || S.alertKind.intValue != 0) return@sau
                        if (split.value) { cmd("01010" + bri[1].coerceIn(1, 9)); cmd("01020" + bri[2].coerceIn(1, 9)) } else cmd("02000" + bri[0].coerceIn(1, 9))
                    }
                }
                dc(f, 27)?.let { if (it in 1..5) flowSpeed.intValue = it }
                dc(f, 29)?.let { flowDir.intValue = if (it == 0) 0 else 1 }
                lv(f, 33)?.let { if (it in 1..10) rgbSpeed.intValue = it }
            }
            "26" -> if (f.length >= 19) {
                hx(f, 3)?.let { welOn.value = it != 0 }
                listOf(5, 7, 9, 11, 13, 27).forEachIndexed { i, p -> if (f.length >= p + 2) { val t = f.substring(p, p + 2); act[i] = if (t == "FF") -1 else (t.toIntOrNull(16) ?: -1).coerceAtMost(1) } }
                val nr = f.substring(15, 17) == "01"; val nms = gio() - nightAt
                if (Upg.nightRefused(nightWant, nr, nms)) nightNote.value = true
                if (nms >= 1000) nightWant = null
                night.value = nr
                dc(f, 17)?.let { split.value = it != 0; if (it == 0) zone.intValue = 0 }
                hx(f, 19)?.let { if (it in 0..5) welMode.intValue = it }
                hx(f, 21)?.let { if (it in 0..15) welCol.intValue = it }
                hx(f, 23)?.let { if (it in 0..1) voiceSrc.intValue = it }
            }
            "27" -> if (f.length >= 23) {
                for (i in 0 until 8) { f.substring(3 + i, 4 + i).toIntOrNull(16)?.let { qc[i] = it }; f.substring(13 + i, 14 + i).toIntOrNull(16)?.let { hc[i] = it } }
                qcOn.value = f.substring(11, 13) == "01"
                hcOn.value = f.substring(21, 23) == "01"
                hx(f, 23)?.let { if (it in 1..9) hcLen.intValue = it }
                hx(f, 25)?.let { if (it in 0..9) hcGap.intValue = it }
                dc(f, 31)?.let { fx.intValue = it.coerceIn(1, 6) }
            }
            "23" -> if (f.length >= 19) {
                val c = f.substring(3, 11); val ft = f.substring(11, 19)
                if (c.all { it == '0' || it == '1' }) dialCar.value = c
                if (ft.all { it == '0' || it == '1' }) dialFeat.value = ft
                dialAt.longValue = gio()
            }
            "4F" -> Upg.lampsOf(f)?.let { for (i in 0..3) lamps[i] = it[i] }
            "13" -> {
                val body = f.trim('<', '>').drop(2)
                val sb = StringBuilder()
                var i = 0
                while (i + 1 < body.length) { val c = body.substring(i, i + 2).toIntOrNull(16) ?: break; if (c in 32..126) sb.append(c.toChar()); i += 2 }
                if (sb.isNotEmpty()) fw.value = sb.toString()
            }
        }
    }

    val BASIC = listOf("Đơn sắc" to "<0800>", "Thở" to "<0802>", "Chuyển màu" to "<0803>", "Chớp" to "<0806>", "Tự động" to "<0804>", "Theo nhạc" to "<0801>")
    val RGB = listOf(
        "Đơn sắc" to "<0400>", "Đơn sắc nhiều màu" to "<0401>", "Đơn sắc ngẫu nhiên" to "<0402>",
        "Thở một màu" to "<0403>", "Thở nhiều màu" to "<0404>", "Thở ngẫu nhiên" to "<0405>",
        "Chuyển nhiều màu" to "<0406>", "Chuyển lam vàng tím" to "<0407>", "Chuyển đỏ vàng hồng" to "<0408>", "Chuyển đỏ lam" to "<0409>", "Chuyển lục lam" to "<040A>", "Chuyển ngẫu nhiên" to "<040B>",
        "Chớp nhiều màu" to "<040C>", "Chớp đỏ lục lam" to "<040D>", "Chớp lam vàng tím" to "<040E>",
        "Nhạc nhiều màu" to "<040F>", "Nhạc đỏ vàng hồng" to "<0410>", "Nhạc lam vàng tím" to "<0411>",
        "Thể thao lam đỏ" to "<0412>", "Thể thao lục đỏ" to "<0413>", "Thể thao ngọc đỏ" to "<0414>")
    val MAGIC = listOf(
        "Ảo ảnh" to "<1E00>", "Ánh bóng" to "<1E01>", "Thở" to "<1E02>", "Dòng chảy" to "<1E03>", "Mở đóng" to "<1E04>", "Sóng sáng" to "<1E05>",
        "Mở màn" to "<1E06>", "Khép màn" to "<1E07>", "Bóng bàn" to "<1E19>", "Đuổi sáng" to "<1E09>", "Ma thuật" to "<1E0A>", "Sao băng" to "<1E0B>",
        "Xếp chồng" to "<1E08>", "Chất đống" to "<1E1A>", "Tụ lại" to "<1E1B>", "Đuôi nhiều màu" to "<1E0C>", "Đuôi đa sắc" to "<1E0D>", "Đuôi một màu" to "<1E0E>",
        "Quang phổ" to "<1E0F>", "Co giãn" to "<1E10>", "Sóng nhạc" to "<1E11>", "Hút sáng" to "<1E12>", "Cột sáng" to "<1E13>", "Nhạc một màu" to "<1E14>",
        "Thể thao co giãn" to "<1E15>", "Thể thao hút sáng" to "<1E16>", "Thể thao đỏ lam" to "<1E17>", "Đồng bộ RGB" to "<1E18>")
    val FLOW = listOf("Đơn sắc" to "<1100>", "Ảo ảnh" to "<1101>", "Theo nhạc" to "<1102>", "Đuôi" to "<1103>", "Năng động" to "<1104>", "Ánh bóng" to "<1105>")
}
