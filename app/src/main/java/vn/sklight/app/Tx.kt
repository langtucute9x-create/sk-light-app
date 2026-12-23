package vn.sklight.app

import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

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

    private fun h2(v: Int) = "%02X".format(v.coerceIn(0, 255))
    private fun cmd(body: String, key: Int = -1) = S.ble.sendText("<$body>", key)

    // 1.4.200 (lỗi 03/12/2026: nối một hộp ATW / RCH xong đèn tắt, app vẫn hiện đang bật và độ sáng cao nhất, bấm lại độ sáng mới sáng):
    // hộp báo đang bật mà độ sáng 0 ngay sau khi nối thì app tự gửi lại mức sáng đã nhớ trên máy này, một lần cho mỗi lần nối.
    private var connAt = 0L
    private var healed = false
    private fun loadBri() { try { val t = S.app.getSharedPreferences("sk", 0).getString("txBri", "") ?: ""; if (t.length == 3) for (i in 0..2) { val v = t[i] - '0'; if (v in 1..9) bri[i] = v } } catch (_: Exception) {} }
    private fun saveBri() { try { S.app.getSharedPreferences("sk", 0).edit().putString("txBri", "" + bri[0].coerceIn(1, 9) + bri[1].coerceIn(1, 9) + bri[2].coerceIn(1, 9)).apply() } catch (_: Exception) {} }
    /** Ghi lại lệnh app vừa gửi xuống hộp (dòng có mũi tên) cạnh các khung hộp trả lời, để xem lại khi có lỗi. */
    fun sent(c: String) { if (c == lastSent && log.firstOrNull() == "→ $c") return; lastSent = c; log.add(0, "→ $c"); while (log.size > 40) log.removeAt(log.size - 1) }
    private var lastSent = ""
    fun onConnected() { buf.setLength(0); log.clear(); nightWant = null; nightNote.value = false; for (i in 0..3) lamps[i] = 0; loadDial(); loadBri(); connAt = System.currentTimeMillis(); healed = false; dialCar.value = ""; dialFeat.value = ""; sentCar.value = ""; S.ble.sendText("<0A01>") }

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
    fun setNight(v: Boolean) { night.value = v; nightWant = v; nightAt = System.currentTimeMillis(); nightNote.value = false; cmd(if (v) "1A01" else "1A00", 910); h.postDelayed({ if (S.connected.value) ask() }, 1300) }
    fun setMode(c: String) { mode.value = c; S.ble.sendText(c, 911) }
    fun setRgbSpeed(v: Int) { val x = v.coerceIn(1, 10); rgbSpeed.intValue = x; cmd(if (x == 10) "3E0A" else "3E0$x", 912) }
    fun setFlowSpeed(v: Int) { val x = v.coerceIn(1, 5); flowSpeed.intValue = x; cmd("0B0$x", 913) }
    fun setFlowDir(v: Int) { val x = if (v == 0) 0 else 1; flowDir.intValue = x; cmd("0C0$x", 914) }
    fun ask() = S.ble.sendText("<0A01>")

    fun setFx(n: Int) { val x = n.coerceIn(1, 6); fx.intValue = x; cmd("290$x", 915) }
    private fun nib(l: List<Int>) = l.joinToString("") { Integer.toHexString(it.coerceIn(0, 15)).uppercase() }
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
    fun setWelCol(v: Int) { welCol.intValue = v; cmd("380" + Integer.toHexString(v.coerceIn(0, 15)).uppercase(), 924) }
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
    fun loadDial() { try { upOne.value = S.app.getSharedPreferences("sk", 0).getBoolean("txUpOne", true) } catch (_: Exception) {} }
    fun setUpOne(v: Boolean) { upOne.value = v; try { S.app.getSharedPreferences("sk", 0).edit().putBoolean("txUpOne", v).apply() } catch (_: Exception) {} }
    /** Đổi dãy theo bảng ("1" = LÊN) sang dãy gửi hộp, và ngược lại. */
    fun toRaw(up: String) = if (upOne.value) up else up.map { if (it == '1') '0' else '1' }.joinToString("")
    fun fromRaw(raw: String) = toRaw(raw)
    fun askDial() { cmd("2101"); h.postDelayed({ S.ble.sendText("<0A01>") }, 600) }
    /** Gửi mã gạt: [carUp] và [featUp] viết theo bảng ("1" = LÊN). */
    fun sendDial(carUp: String, featUp: String) {
        if (carUp.length != 8 || featUp.length != 8) return
        val raw = toRaw(carUp)
        sentCar.value = raw
        cmd("20" + raw + toRaw(featUp), 960)
        h.postDelayed({ askDial() }, 1200)
    }
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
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
                if (dark && on.value && !healed && System.currentTimeMillis() - connAt < 8000L) {
                    healed = true
                    h.postDelayed({
                        if (!S.connected.value || !on.value || S.alertKind.intValue != 0) return@postDelayed
                        if (split.value) { cmd("01010" + bri[1].coerceIn(1, 9)); cmd("01020" + bri[2].coerceIn(1, 9)) } else cmd("02000" + bri[0].coerceIn(1, 9))
                    }, 700)
                }
                dc(f, 27)?.let { if (it in 1..5) flowSpeed.intValue = it }
                dc(f, 29)?.let { flowDir.intValue = if (it == 0) 0 else 1 }
                lv(f, 33)?.let { if (it in 1..10) rgbSpeed.intValue = it }
            }
            "26" -> if (f.length >= 19) {
                hx(f, 3)?.let { welOn.value = it != 0 }
                listOf(5, 7, 9, 11, 13, 27).forEachIndexed { i, p -> if (f.length >= p + 2) { val t = f.substring(p, p + 2); act[i] = if (t == "FF") -1 else (t.toIntOrNull(16) ?: -1).coerceAtMost(1) } }
                val nr = f.substring(15, 17) == "01"; val nms = System.currentTimeMillis() - nightAt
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
                dialAt.longValue = System.currentTimeMillis()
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

/** 15 màu nhanh = đúng bảng màu của hộp (số 0..14 dùng cho dải màu tự chọn và màu chào mừng). */
val PAL = listOf(0xFF0000, 0xFF4000, 0xFFFF00, 0x00FF00, 0x46FFFF, 0x0000FF, 0x8B00FF, 0xFF0020, 0xFF00FF, 0xFFFFFF, 0x00FF80, 0x51FFAE, 0xFF2C40, 0xC1FF98, 0x596EFF)

/** Tên loại hộp đang nối (ATW / RCH), gắn vào tên các mục Cài đặt chỉ dành cho loại hộp này. */
private fun txKind() = if (S.devName.value.contains("ATW", true)) "ATW" else "RCH"

@Composable
private fun TxHeadKind(t: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(L.tr(t), 15, FontWeight.Bold, modifier = Modifier.weight(1f, fill = false)); Spacer(Modifier.width(8.dp))
        Box(Modifier.clip(RoundedCornerShape(99.dp)).background(Pink).padding(horizontal = 8.dp, vertical = 3.dp)) { T(L.tr("Hộp") + " " + txKind(), 11, FontWeight.ExtraBold, color = Color.White) }
    }
}

@Composable
private fun TxHead(t: String, right: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) { T(L.tr(t), 15, FontWeight.Bold); Spacer(Modifier.weight(1f)); if (right.isNotEmpty()) T(right, 13, color = Grey) }
}

@Composable
private fun Dot(c: Int, sel: Boolean, size: Int = 36, onClick: () -> Unit) {
    // cùng kiểu bóng màu nổi khối như bảng màu của hộp Pocket Link (tắt "Giảm hiệu ứng" thì có hiệu ứng)
    if (Fx) ColorOrb(rgbColor(c), sel, Modifier.clickable(onClick = onClick)) {}
    else Box(Modifier.size(size.dp).clip(CircleShape).background(rgbColor(c)).border(if (sel) 3.dp else 1.dp, if (sel) Txt else Bd, CircleShape).clickable(onClick = onClick))
}

/** Ô màu vuông: có hiệu ứng thì nổi khối (chuyển sáng tối, ánh trên, quầng theo màu), đang chọn thì nổi cao hơn. */
@Composable
private fun Modifier.tile(c: Color, sel: Boolean, r: androidx.compose.ui.unit.Dp, selColor: Color = Txt): Modifier {
    val shape = RoundedCornerShape(r)
    return if (Fx) this.shadow(if (sel) 8.dp else 3.dp, shape, clip = false, ambientColor = c, spotColor = c).clip(shape)
        .drawBehind {
            drawRect(Brush.verticalGradient(listOf(lite(c, 0.45f), c, dim(c, 0.25f))))
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.Transparent), endY = size.height * 0.5f))
        }.border(if (sel) 3.dp else 1.dp, if (sel) selColor else Color.White.copy(alpha = 0.6f), shape)
    else this.clip(shape).background(c).border(if (sel) 3.dp else 1.dp, if (sel) selColor else Bd, shape)
}

@Composable
private fun Steps(n: Int, from: Int, to: Int, onPick: (Int) -> Unit) {
    SkSlider((n - from).toFloat() / (to - from), { f -> val v = from + Math.round(f * (to - from)); if (v != n) onPick(v) }, Pink, SoftTrack, Color.White, Modifier.fillMaxWidth(), dots = to - from + 1)
}

/** Trang Đèn: khu vực, độ sáng, vòng màu + 15 màu nhanh. Cùng kiểu với trang Đèn của hộp Pocket Link. */
@Composable
fun TxMain() {
    Card {
        ZoneTabs(Tx.zone.intValue) { Tx.zone.intValue = it; S.czone.intValue = it; S.col[it] = Tx.col[it]; if (it != 0 && !Tx.split.value) Tx.setSplit(true) }
        val z = Tx.zone.intValue
        TxHead("Độ sáng", "${Tx.bri[z]} / 9")
        Steps(Tx.bri[z], 0, 9) { Tx.bright(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorWheel()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(rgbColor(Tx.col[1]))); Spacer(Modifier.width(4.dp)); T(L.tr("Khu 1"), 12) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(rgbColor(Tx.col[2]))); Spacer(Modifier.width(4.dp)); T(L.tr("Khu 2"), 12) }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PAL.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { c -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Dot(c, Tx.col[z] == c) { Tx.color(c) } } } } }
            }
        }
    }
}

/** Các thẻ chế độ (tách khỏi TxMain để màn ngang đặt sang cột phải). */
@Composable
fun TxModes(per: Int = 3) {
    // các chế độ của hộp, xếp theo hàng như app gốc của hộp: mỗi hàng một kiểu, các ô là biến thể màu
    TX_SECTIONS.forEachIndexed { gi, (title, rows) ->
        Card {
            TxHead(title)
            rows.forEach { (label, items) ->
                Row(verticalAlignment = Alignment.Top) {
                    T(L.tr(label), 13, FontWeight.Bold, modifier = Modifier.width(84.dp).padding(top = 12.dp))
                    Column(Modifier.weight(1f).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.chunked(per).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { (n, c) -> Chip(L.tr(n), Tx.mode.value == c, Modifier.weight(1f), h = 44.dp, size = 12) { Tx.setMode(c) } }
                                repeat(per - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            if (gi == 2) {
                T(L.tr("Kiểu chuyển hiệu ứng"), 13, FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { (1..6).forEach { n -> Chip("0$n", Tx.fx.intValue == n, Modifier.weight(1f)) { Tx.setFx(n) } } }
                TxStrip(true)
            }
            if (gi == 1) {
                TxStrip(false)
                TxHead("Tốc độ đổi màu", "${Tx.rgbSpeed.intValue} / 10")
                Steps(Tx.rgbSpeed.intValue, 1, 10) { Tx.setRgbSpeed(it) }
            }
        }
    }
}

/** Chế độ theo nhóm và hàng (lệnh giữ nguyên như Tx.BASIC / RGB / MAGIC / FLOW). */
internal val TX_SECTIONS: List<Pair<String, List<Pair<String, List<Pair<String, String>>>>>> = listOf(
    "Chế độ cơ bản" to listOf(
        "Cơ bản" to listOf("Đơn sắc" to "<0800>", "Thở" to "<0802>", "Chuyển màu" to "<0803>", "Nhấp nháy" to "<0806>", "Tự động" to "<0804>", "Theo nhạc" to "<0801>")),
    "Chế độ RGB" to listOf(
        "Một màu" to listOf("Màu đang chọn" to "<0400>", "Nhiều màu" to "<0401>", "Ngẫu nhiên" to "<0402>"),
        "Thở" to listOf("Màu đang chọn" to "<0403>", "Nhiều màu" to "<0404>", "Ngẫu nhiên" to "<0405>"),
        "Chuyển màu" to listOf("Nhiều màu" to "<0406>", "Lam vàng tím" to "<0407>", "Hồng vàng" to "<0408>", "Đỏ lam" to "<0409>", "Lục lam" to "<040A>", "Ngẫu nhiên" to "<040B>"),
        "Nhấp nháy" to listOf("Nhiều màu" to "<040C>", "Đỏ lục lam" to "<040D>", "Lam vàng tím" to "<040E>"),
        "Nhịp điệu" to listOf("Nhiều màu" to "<040F>", "Hồng vàng" to "<0410>", "Lam vàng tím" to "<0411>"),
        "Thể thao" to listOf("Lam đỏ" to "<0412>", "Lục đỏ" to "<0413>", "Ngọc đỏ" to "<0414>")),
    "Chế độ ảo ảnh" to listOf(
        "Hiệu ứng" to listOf("Ảo ảnh" to "<1E00>", "Ánh bóng" to "<1E01>", "Thở" to "<1E02>", "Dòng chảy" to "<1E03>", "Mở đóng" to "<1E04>", "Sóng sáng" to "<1E05>",
            "Mở màn" to "<1E06>", "Khép màn" to "<1E07>", "Bóng bàn" to "<1E19>", "Đuổi sáng" to "<1E09>", "Ma thuật" to "<1E0A>", "Sao băng" to "<1E0B>",
            "Xếp chồng" to "<1E08>", "Chất đống" to "<1E1A>", "Tụ lại" to "<1E1B>"),
        "Kéo đuôi" to listOf("Nhiều màu" to "<1E0C>", "Đa sắc" to "<1E0D>", "Một màu" to "<1E0E>"),
        "Nhịp điệu" to listOf("Quang phổ" to "<1E0F>", "Co giãn" to "<1E10>", "Sóng nhạc" to "<1E11>", "Hấp thụ" to "<1E12>", "Cột ánh sáng" to "<1E13>", "Một màu" to "<1E14>"),
        "Thể thao" to listOf("Kéo dài" to "<1E15>", "Hấp thụ" to "<1E16>", "Đỏ và lam" to "<1E17>"),
        "Đồng bộ" to listOf("Đồng bộ RGB" to "<1E18>")),
    "Chế độ dòng chạy" to listOf(
        "Dòng chạy" to listOf("Đơn sắc" to "<1100>", "Ảo ảnh" to "<1101>", "Theo nhạc" to "<1102>", "Kéo đuôi" to "<1103>", "Năng động" to "<1104>", "Ánh bóng" to "<1105>")))

/** Ô chọn màu cho dải tự chọn / màu chào: 15 màu của hộp + ô Trống. */
@Composable
private fun PalPick(sel: Int, withEmpty: Boolean, onPick: (Int) -> Unit) {
    // 6 ô mỗi hàng, cách nhau rộng để các ô nổi khối không dính vào nhau (chủ dự án góp ý 29/11)
    val cells = PAL.indices.toList() + (if (withEmpty) listOf(15) else emptyList())
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cells.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { i ->
                    Box(Modifier.weight(1f).height(36.dp).let { if (i < 15) it.tile(rgbColor(PAL[i]), sel == i, 10.dp) else it.clip(RoundedCornerShape(10.dp)).background(CardBg).border(if (sel == i) 3.dp else 1.dp, if (sel == i) Txt else Bd, RoundedCornerShape(10.dp)) }.clickable { onPick(i) }, contentAlignment = Alignment.Center) {
                        if (i == 15) T(L.tr("Trống"), 10, color = Grey)
                    }
                }
                repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Dải màu tự chọn của một nhóm chế độ: hcSet = nhóm ảo ảnh (<3A…>, có độ dài + khoảng cách), ngược lại nhóm RGB (<2A…>). */
@Composable
private fun TxStrip(hcSet: Boolean) {
    var slot by remember { mutableIntStateOf(0) }
    T(L.tr("Dải màu tự chọn"), 13, FontWeight.Bold)
    PowerRow(L.tr("Dùng dải màu tự chọn"), if (hcSet) Tx.hcOn.value else Tx.qcOn.value) { Tx.setCustomOn(hcSet, it) }
    val l = if (hcSet) Tx.hc else Tx.qc
    Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 0 until 8) {
            val c = l[i]
            Box(Modifier.weight(1f).height(40.dp).let { if (c in 0..14) it.tile(rgbColor(PAL[c]), slot == i, 10.dp, Pink) else it.clip(RoundedCornerShape(10.dp)).background(CardBg).border(if (slot == i) 3.dp else 1.dp, if (slot == i) Pink else Bd, RoundedCornerShape(10.dp)) }.clickable { slot = i }, contentAlignment = Alignment.Center) {
                if (c !in 0..14) T("+", 16, color = Grey)
            }
        }
    }
    Hint(L.tr("Chọn một ô ở trên rồi chọn màu cho ô đó."), 12)
    PalPick(l[slot], true) { Tx.setSlot(hcSet, slot, it); if (slot < 7 && it != 15) slot++ }
    OutlineBtn(L.tr("Xóa hết màu"), Modifier.fillMaxWidth()) { Tx.clearSlots(hcSet); slot = 0 }
    if (hcSet) {
        TxHead("Độ dài mỗi khối màu", "${Tx.hcLen.intValue} / 9")
        Steps(Tx.hcLen.intValue, 1, 9) { Tx.setHcLen(it) }
        TxHead("Khoảng cách giữa khối", "${Tx.hcGap.intValue} / 9")
        Steps(Tx.hcGap.intValue, 0, 9) { Tx.setHcGap(it) }
    }
}

/** Trang Đèn phần dưới: dải màu tự chọn, dòng chạy, nhạc, khung hộp trả lời. */
@Composable
fun TxEffects(cols: Int = 2) {
    Card {
        TxHead("Dòng chạy")
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(L.tr("Hướng chạy"), 14, FontWeight.Bold, modifier = Modifier.weight(1f))
            Chip(L.tr("Thuận"), Tx.flowDir.intValue == 0, Modifier.width(96.dp)) { Tx.setFlowDir(0) }
            Spacer(Modifier.width(8.dp))
            Chip(L.tr("Ngược"), Tx.flowDir.intValue == 1, Modifier.width(96.dp)) { Tx.setFlowDir(1) }
        }
        TxHead("Tốc độ chạy", "${Tx.flowSpeed.intValue} / 5")
        Steps(Tx.flowSpeed.intValue, 1, 5) { Tx.setFlowSpeed(it) }
        PowerRow(L.tr("Chia hai khu vực"), Tx.split.value) { Tx.setSplit(it) }
        PowerRow(L.tr("Giảm nửa độ sáng ban đêm"), Tx.night.value) { Tx.setNight(it) }
        if (Tx.nightNote.value) Hint(L.tr("Hộp này không nhận cài đặt giảm sáng ban đêm."), 12)
    }
    Card {
        TxHead("Độ nhạy", "${Tx.voiceSen.intValue} / 9")
        Steps(Tx.voiceSen.intValue, 0, 9) { Tx.setVoiceSen(it) }
    }
}

@Composable
private fun TxReplies() {
    var open by remember { mutableStateOf(false) }
    Card {
        val clip = LocalClipboardManager.current
        val ctx = LocalContext.current
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            T(L.tr("Hộp trả lời"), 15, FontWeight.Bold); Spacer(Modifier.weight(1f)); T(if (open) "▲" else "▼", 13, color = Grey)
        }
        if (open) {
            if (Tx.log.isEmpty()) T(L.tr("Chưa nhận được gì từ hộp."), 12, color = Grey)
            else Row(Modifier.horizontalScroll(rememberScrollState())) { Column { Tx.log.take(16).forEach { T(it, 11, color = Grey, maxLines = 1) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineBtn(L.tr("Hỏi lại hộp"), Modifier.weight(1f)) { Tx.ask() }
                OutlineBtn(L.tr("Sao chép"), Modifier.weight(1f)) { clip.setText(AnnotatedString(S.devName.value + "\n" + Tx.log.joinToString("\n"))); Notice.show(ctx, L.tr("Đã sao chép")) }
            }
        }
    }
}

private val WEL_MODES = listOf("Quanh táp lô", "Quanh cửa", "Cửa quay về", "Đồng bộ 4 cửa 1", "Đồng bộ 4 cửa 2", "Đồng bộ 4 cửa 3")

/** Trang Chào mừng với hộp ATW / RCH. */
@Composable
fun TxWelcome() {
    Card {
        TxHead("Chào mừng khi mở cửa")
        PowerRow(L.tr("Bật chào mừng"), Tx.welOn.value) { Tx.setWelOn(it) }
        T(L.tr("Kiểu chào"), 13, FontWeight.Bold)
        Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WEL_MODES.chunked(2).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { row.forEachIndexed { k, n -> val i = r * 2 + k; Chip(L.tr(n), Tx.welMode.intValue == i, Modifier.weight(1f)) { Tx.setWelMode(i) } } }
            }
        }
        T(L.tr("Màu chào"), 13, FontWeight.Bold)
        PalPick(Tx.welCol.intValue, false) { Tx.setWelCol(it) }
    }
    TxInstallCard()
}

private val ACT_NAMES = listOf("Cửa mở", "Radar lùi", "Quá tốc độ", "Đánh lái", "Điều hòa", "Điểm mù")
private val ACT_COLS = listOf("Màu cửa" to listOf(0xFF0000, 0xFFFF00, 0xFF00FF, 0x0000FF), "Màu đánh lái" to listOf(0xFF0000, 0xFFFF00, 0xFF00FF, 0x0000FF), "Màu điểm mù" to listOf(0xFF0000, 0xFFFF00))

/** Cài đặt: chức năng gốc xe (hộp tự đổi màu theo tín hiệu xe). Mục hộp báo không hỗ trợ thì mờ. */
@Composable
fun TxCarCard() {
    Card {
        TxHeadKind("Đèn thích ứng môi trường")
        if (Tx.act.all { it < 0 }) Hint(L.tr("Hộp này chưa đọc được tín hiệu xe (chưa nối CAN hoặc xe không hỗ trợ)."), 12)
        ACT_NAMES.forEachIndexed { i, n -> SwitchRow(L.tr(n), "", Tx.act[i] == 1, Tx.act[i] >= 0) { Tx.setAct(i, it) } }
        ACT_COLS.forEachIndexed { r, (n, cs) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(L.tr(n), 13, FontWeight.Bold, modifier = Modifier.width(104.dp))
                cs.forEachIndexed { j, c -> Box(Modifier.weight(1f).height(34.dp).tile(rgbColor(c), Tx.actCol[r] == j, 10.dp).clickable { Tx.setActCol(r, j) }) }
                repeat(4 - cs.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val LAMP_NAMES = listOf("Táp lô bên lái", "Táp lô bên phụ", "Cửa trước", "Cửa sau")

/** Cài đặt: thông tin hộp, đặt lại, cài đặt lắp đặt (cho thợ). */
@Composable
fun TxBoxCard() {
    var ask by remember { mutableStateOf(false) }
    Card {
        TxHeadKind("Thông tin hộp")
        Row { T(L.tr("Tên"), 13, color = Grey, modifier = Modifier.weight(1f)); T(S.devName.value, 13, FontWeight.Bold) }
        if (Tx.fw.value.isNotEmpty()) Row { T(L.tr("Phần mềm"), 13, color = Grey, modifier = Modifier.weight(1f)); T(Tx.fw.value, 13, FontWeight.Bold) }
        if (!ask) OutlineBtn(L.tr("Đặt lại cài đặt của hộp"), Modifier.fillMaxWidth()) { ask = true }
        else {
            Hint(L.tr("Hộp sẽ về cài đặt gốc của nhà sản xuất. Bấm Đồng ý để làm."), 12)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineBtn(L.tr("Hủy"), Modifier.weight(1f)) { ask = false }
                OutlineBtn(L.tr("Đồng ý"), Modifier.weight(1f)) { ask = false; Tx.restore(); S.ble.sendText("<0A01>") }
            }
        }
    }
}

/** Trang Chào mừng: cài đặt lắp đặt (cho thợ) — chủ dự án chuyển từ Cài đặt sang Chào mừng 29/11/2026. */
@Composable
fun TxInstallCard() {
    var inst by remember { mutableStateOf(false) }
    var edit by remember { mutableIntStateOf(-1) }      // đoạn đang nhập số bóng, -1 = không
    DisposableEffect(Unit) { onDispose { if (inst) Tx.factory(false) } }
    if (edit >= 0) {
        val i = edit
        var txt by remember(i) { mutableStateOf(if (Tx.lamps[i] == 0) "" else Tx.lamps[i].toString()) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { edit = -1 },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { Upg.lampTyped(txt)?.let { Tx.setLamps(i, it) }; edit = -1 }) { T("Xong", 14, FontWeight.Bold, Pink) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { edit = -1 }) { T("Hủy", 14, FontWeight.Bold) } },
            title = { T(L.tr("Số bóng") + ": " + L.tr(LAMP_NAMES[i]), 16, FontWeight.Bold) },
            text = { androidx.compose.material3.OutlinedTextField(txt, { v -> txt = v.filter { it.isDigit() }.take(3) }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)) }
        )
    }
    Card {
        Row(Modifier.fillMaxWidth().clickable { inst = !inst; Tx.factory(inst) }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { TxHeadKind("Cài đặt lắp đặt") }; T(if (inst) "▲" else "▼", 13, color = Grey)
        }
        Hint(L.tr("Dành cho thợ lắp. Đổi sai có thể làm đèn chạy sai đoạn."), 12)
        if (inst) {
            LAMP_NAMES.forEachIndexed { i, n ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(L.tr(n), 14, FontWeight.Bold, modifier = Modifier.weight(1f))
                    OutlineBtn("−", Modifier.width(48.dp)) { Upg.lampStep(Tx.lamps[i], -1)?.let { Tx.setLamps(i, it) } ?: run { edit = i } }
                    T(if (Tx.lamps[i] == 0) "–" else "${Tx.lamps[i]}", 15, FontWeight.Bold, modifier = Modifier.width(44.dp).clickable { edit = i }, align = androidx.compose.ui.text.style.TextAlign.Center)
                    OutlineBtn("+", Modifier.width(48.dp)) { Upg.lampStep(Tx.lamps[i], 1)?.let { Tx.setLamps(i, it) } ?: run { edit = i } }
                }
            }
            Hint(L.tr("Số bóng của từng đoạn (1–200). Chạm vào số để nhập. Hộp không báo số đang đặt thì hiện gạch: nhập số bóng thật của đoạn đó."), 12)
            OutlineBtn(L.tr("Nháy thử đèn nguyên bản của xe"), Modifier.fillMaxWidth()) { Tx.originalLights() }
            Hint(L.tr("Mã xe công tắc gạt nằm ở Cài đặt › Cài đặt nhà máy › Chọn loại xe."), 12)
        }
    }
}

/** 1.4.208: Cài đặt nhà máy của hộp ATW / RCH: chỉ có Chọn loại xe (mã xe công tắc gạt); các mục còn lại là của hộp Pocket Link nên ẩn. */
@Composable
fun TxFactoryPage() {
    BackRow(0, "Cài đặt")
    Card {
        TxHeadKind("Cài đặt nhà máy")
        Feature(androidx.compose.material.icons.Icons.Filled.DirectionsCar, "Chọn loại xe", "Mã xe công tắc gạt") { S.subPage.intValue = 11 }
    }
}

/** 1.4.208: Chọn loại xe của hộp ATW / RCH = mã xe công tắc gạt (trước nằm trong Cài đặt lắp đặt ở trang Chào mừng). */
@Composable
fun TxCarPage() {
    BackRow(8, "Cài đặt nhà máy")
    Card {
        TxHeadKind("Chọn loại xe")
        Hint(L.tr("Dành cho thợ lắp. Chọn sai mã xe thì hộp đọc sai tín hiệu xe."), 12)
        TxDial()
    }
}

/** Trang Dẫn đường / Khoảng cách khi đang nối hộp loại này. */
@Composable
fun TxNotYet() {
    Card {
        TxHead("Chưa dùng được với loại hộp này")
        Hint(L.tr("Trang này mới chạy với hộp Pocket Link. Với hộp đang nối, hãy dùng trang Đèn."), 13)
    }
}
