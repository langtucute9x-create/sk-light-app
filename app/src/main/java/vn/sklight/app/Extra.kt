package vn.sklight.app

import androidx.compose.ui.text.style.TextAlign

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Các trang cài đặt bổ sung (ghép nối hộp phụ, hướng chạy, màu chào mừng, nhà máy, chức năng gốc xe, chẩn đoán). Chưa chạy thử trên hộp thật. */
object X {
    val ver = mutableIntStateOf(0)
    var pairRaw by mutableIntStateOf(-1)                 // byte trạng thái ghép nối đọc từ hộp (khối 03), -1 = chưa đọc
    var pairing by mutableStateOf(false)
    var pairLeft by mutableIntStateOf(0)
    var p09: IntArray? = null                            // khối 09: số ô trước, RGB, số ô sau, RGB
    val diag = mutableStateListOf<String>()               // dòng chữ chẩn đoán đã giải mã
    val diagRaw = mutableStateListOf<String>()            // khung thô (hex)
    private val diagParts = java.util.TreeMap<Int, java.util.TreeMap<Int, ByteArray>>()

    // loại xe: danh sách nằm trong hộp, mỗi loại hộp một danh sách riêng. (hãng, dòng, tên); dòng 0 = tên hãng
    val cars = mutableStateListOf<Triple<Int, Int, String>>()
    val carRaw = mutableStateListOf<String>()
    private val carParts = java.util.TreeMap<Int, java.util.TreeMap<Int, ByteArray>>()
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
            b == 0x08 -> { if (pairing) pairMsg = if (pairOk.isEmpty()) "Hộp báo đã xong nhưng chưa ghép được hộp phụ nào" else "Ghép xong"; pairing = false; S.ble.send(Protocol.query(0x0D)) }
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

    private fun hex(d: ByteArray) = d.joinToString(" ") { "%02X".format(it) }
    /** Chữ từ hộp: cùng bảng mã "Unicode" (UTF-16) như app gốc. */
    private fun text(parts: java.util.TreeMap<Int, ByteArray>): String {
        var n = 0; for (b in parts.values) n += b.size
        val all = ByteArray(n); var o = 0
        for (b in parts.values) { System.arraycopy(b, 0, all, o, b.size); o += b.size }
        val cs = try { java.nio.charset.Charset.forName("Unicode") } catch (e: Exception) { Charsets.UTF_16 }
        return String(all, cs).trim { it <= ' ' || it == '\uFEFF' }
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
        val p = diagParts.getOrPut(series) { java.util.TreeMap() }
        p[p.size] = slice(d, 6, len)
        diagLines[series] = diagVi(text(p))           // đọc lại tự động: dòng cũ giữ tới khi nhóm đó có dữ liệu mới, không nhấp nháy
        diag.clear()
        for (t in diagLines.values) if (t.isNotEmpty()) diag.add(t)
        diagTick++
    }
    private val diagLines = java.util.TreeMap<Int, String>()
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
        carParts.getOrPut(ck) { java.util.TreeMap() }[fr] = slice(d, 7, len)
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
    private fun carPrefs() = S.app.getSharedPreferences("carkeep", Context.MODE_PRIVATE)
    /** Gọi khi nối xong hộp Pocket Link (không phải kết nối trần để nạp). Hỏi loại xe đang đặt để nhớ / đặt lại. */
    fun onConnect(mac: String) {
        curMac = mac.uppercase(); restoreTries = 0; blkTries = 0
        loadCarList(curMac)
        h.postDelayed({ if (S.connected.value && !S.txt.value && !S.commonBox() && !Iap.busy) S.ble.send(Protocol.query(0x0F)) }, 3000)
    }
    /** Hộp báo nạp CAN xong: lần nối sau đặt lại loại xe đã nhớ. */
    fun onIapDone() {
        val mac = curMac; if (mac.isEmpty()) return
        val p = carPrefs(); val e = p.edit()
        if (p.contains("car_$mac")) e.putBoolean("pend_$mac", true).remove("cl2_$mac")
        if (p.contains("blk_$mac")) e.putBoolean("pendBlk_$mac", true)
        e.apply()
    }
    // ---- Giữ công tắc chức năng xe (khối 05) qua lần nạp CAN: nạp xong hộp báo khối 05 mặc định (hộp bàn 23/12/2026: 80 04 00 18 78 00 -> 09 0C 00 10 78 00).
    private var blkTries = 0
    private var blkAt = 0L
    /** Bấm Bắt đầu nâng cấp: nhớ khối 05 đang đọc được. Lượt đặt lại trước chưa xong thì giữ bản nhớ cũ (hộp đang báo giá trị mặc định). */
    fun onIapStart() {
        val mac = curMac; if (mac.isEmpty() || S.commonBox()) return
        val p = carPrefs(); if (p.getBoolean("pendBlk_$mac", false)) return
        val b = S.blk
        if (b == null) p.edit().remove("blk_$mac").apply() else p.edit().putString("blk_$mac", b.joinToString(",")).apply()
    }
    /** Câu báo nạp xong theo những gì app đã nhớ cho hộp đang nối. */
    fun iapDoneNote(): String { val mac = curMac; val p = carPrefs(); return Upg.doneNote(mac.isNotEmpty() && p.contains("car_$mac"), mac.isNotEmpty() && p.contains("blk_$mac")) }
    /** Hộp vừa báo khối 05: đang chờ đặt lại sau nạp thì ghi lại bản đã nhớ (tối đa 2 lần), xong thì báo người dùng. */
    fun keepBlk() {
        val mac = curMac; val cur = S.blk ?: return
        if (mac.isEmpty() || Iap.busy || S.ble.rawNext || System.currentTimeMillis() - blkAt < 1000) return
        val p = carPrefs(); if (!p.getBoolean("pendBlk_$mac", false)) return
        val saved = p.getString("blk_$mac", null)?.split(",")?.mapNotNull { it.toIntOrNull() }?.toIntArray()
        // bản nhớ còn bit chào khi mở khóa (đã bỏ) thì đổi sang chào khi mở cửa lái như S.boChaoMoKhoa, để hai bên không ghi đè nhau
        if (saved != null && saved.size > 3 && unlockWelcome && saved[3] and 0x20 != 0) saved[3] = (saved[3] and 0x28.inv()) or 0x08
        val r = Upg.blkRestore(saved, cur, blkTries, p.getBoolean("pend_$mac", false))
        android.util.Log.i("SKBT", "DATLAI05 r=$r lan=$blkTries hop=${cur.joinToString(" ") { "%02X".format(it) }}")
        when (r) {
            1 -> { blkTries++; blkAt = System.currentTimeMillis(); S.ble.send(Protocol.block05(saved!!), 10, true)
                h.postDelayed({ if (S.connected.value && !Iap.busy) S.ble.send(Protocol.query(0x05)) }, 1200) }
            3 -> {}
            2 -> { p.edit().remove("pendBlk_$mac").remove("blk_$mac").apply()
                Notice.show(S.app, L.tr("Chưa đặt lại được các công tắc chức năng xe sau khi nạp. Nổ máy rồi vào Chức năng xe để bật lại.")) }
            else -> { p.edit().remove("pendBlk_$mac").remove("blk_$mac").apply()
                if (blkTries > 0) Notice.show(S.app, L.tr("Đã đặt lại các công tắc chức năng xe như trước khi nạp CAN.")) }
        }
    }
    private fun keepCar() {
        val mac = curMac; val cur = carCur; if (mac.isEmpty() || cur < 0 || Iap.busy) return
        if (Upg.staleCarReply(System.currentTimeMillis(), carSetAt)) return
        val p = carPrefs()
        if (p.getBoolean("pend_$mac", false)) {
            val keep = p.getInt("car_$mac", -1)
            val name = p.getString("name_$mac", "") ?: ""
            android.util.Log.i("SKBT", "DATLAIXE hop=%04X nho=%04X lan=%d".format(cur, keep, restoreTries))
            // loại xe đặt lại xong (hoặc thôi) thì hỏi lại khối 05 để keepBlk đặt lại công tắc chức năng xe
            if (keep < 0 || cur == keep || restoreTries >= 2) h.postDelayed({ if (S.connected.value && !Iap.busy) S.ble.send(Protocol.query(0x05)) }, 1500)
            when {
                keep < 0 -> p.edit().remove("pend_$mac").apply()
                cur == keep -> { p.edit().remove("pend_$mac").apply(); if (restoreTries > 0) Notice.show(S.app, L.tr("Đã đặt lại loại xe sau khi nạp CAN") + if (name.isNotEmpty()) ": $name" else "") }
                restoreTries < 2 -> { restoreTries++; setCar(keep shr 8, keep and 0xFF); h.postDelayed({ if (S.connected.value && !Iap.busy) S.ble.send(Protocol.query(0x0F)) }, 1800) }
                else -> { p.edit().remove("pend_$mac").apply(); Notice.show(S.app, L.tr("Chưa đặt lại được loại xe. Vào Cài đặt nhà máy > Chọn loại xe để chọn.")) }
            }
            return
        }
        // hộp tự quên loại xe (về mặc định Volkswagen 01 01) khi không nạp CAN: đặt lại loại xe đã nhớ, không ghi đè bằng giá trị mặc định
        val keep0 = p.getInt("car_$mac", -1)
        if (keep0 >= 0 && keep0 != cur && cur == 0x0101) {
            if (restoreTries < 2) { restoreTries++; setCar(keep0 shr 8, keep0 and 0xFF); h.postDelayed({ if (S.connected.value && !Iap.busy) S.ble.send(Protocol.query(0x0F)) }, 1800)
                Notice.show(S.app, L.tr("Hộp quên loại xe, đã đặt lại") + ": " + (p.getString("name_$mac", "") ?: "")); return }
            return
        }
        val e = p.edit().putInt("car_$mac", cur)
        if (cars.isNotEmpty()) { val nm = carName(cur); if (!nm.startsWith("hãng ")) e.putString("name_$mac", nm) }
        e.apply()
    }
    // Điện thoại hay rơi khung khi hộp gửi dồn 130 khung trong ~7 giây (mỗi lần rơi một chỗ khác nhau): đọc nhiều lần, GỘP khung, tới khi một lần đọc không thêm gì.
    private var carRound = 0
    private var carBase = 0
    private var carStall = 0
    private val carTotal = java.util.HashMap<Int, Int>()      // mục -> tổng số khung của tên (nửa cao byte 5)
    private fun carFrames() = carParts.values.sumOf { it.size }
    /** Mục nào đã nhận nhưng thiếu khung (tên bị cụt). */
    private fun carIncomplete() = carParts.any { (k, v) -> v.size < (carTotal[k] ?: 1) }
    private val carCheck: Runnable = Runnable {
        val n = carFrames()
        if (n > carBase) carStall = 0 else carStall++
        val more = (n > carBase || (carIncomplete() && carStall < 2)) && carRound < 8
        if (more && S.connected.value && !Iap.busy) {
            carRound++; carBase = n; carLoading = true; carTick++
            S.ble.send(Protocol.frame(Protocol.T_READ, 0x8C, 0x00))
            carWatch(3000)
        } else { carLoading = false; carTick++; saveCarList() }
    }
    private fun carWatch(ms: Long) { h.removeCallbacks(carCheck); h.postDelayed(carCheck, ms) }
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
        for ((k, fr) in carParts) for ((f, b) in fr) sb.append(k).append(',').append(f).append(',').append(b.joinToString("") { "%02X".format(it) }).append(',').append(carTotal[k] ?: 1).append(';')
        carPrefs().edit().putString("cl2_$mac", sb.toString()).apply()
    }
    private fun loadCarList(mac: String) {
        if (carParts.isNotEmpty()) return
        val t = carPrefs().getString("cl2_$mac", null) ?: return
        try {
            for (e in t.split(';')) {
                if (e.isEmpty()) continue
                val a = e.split(','); val h2 = a[2]
                val b = ByteArray(h2.length / 2) { i -> h2.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
                carParts.getOrPut(a[0].toInt()) { java.util.TreeMap() }[a[1].toInt()] = b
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
        val t = listOf(sName, mName).filter { it.isNotEmpty() }.joinToString(" · ")
        return if (t.isEmpty()) "hãng ${key shr 8}, dòng ${key and 0xFF}" else t
    }
    /** Đặt loại xe: 0F | hãng | dòng (mã lấy nguyên từ danh sách hộp gửi về). Sau đó hỏi lại hộp. */
    fun setCar(series: Int, model: Int) {
        S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x0F, series, model)); carSetAt = System.currentTimeMillis()
        if (curMac.isNotEmpty()) carPrefs().edit().putInt("car_$curMac", (series shl 8) or model).apply()   // chọn tay hoặc đặt lại: nhớ ngay
        carCur = -1; ver.intValue++
        h.postDelayed({ S.ble.send(Protocol.query(0x0F)) }, 700)
    }

    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    /** Khôi phục cài đặt gốc của hộp: 0E F1. Hộp trả lời 0E F1 khi xong. */
    fun factoryReset() {
        resetState = 1
        S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x0E, 0xF1))
        for (i in S.boxPos.indices) S.boxPos[i] = -1
        S.pickBox.intValue = 0
        S.saveSettings()
        h.postDelayed({ pairRaw = -1; carCur = -1; S.refreshBlocks(); S.ble.send(Protocol.query(0x03)) }, 2000)
        h.postDelayed({ resetState = Upg.resetTimeout(resetState) }, 15000)
    }
    fun onReset() { resetState = Upg.resetReply(resetState) }

    // ---- nhật ký khung hộp gửi về (40 khung gần nhất, kèm giờ): để dò hộp báo gì khi bấm nút đổi chế độ trên hộp ----
    val rxLog = mutableStateListOf<String>()
    private var rxLast = ""
    private var rxN = 1
    fun logRx(d: ByteArray) {
        val hex = d.joinToString(" ") { "%02X".format(it) }
        val tm = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        if (hex == rxLast && rxLog.isNotEmpty()) { rxN++; rxLog[0] = "$tm  $hex  x$rxN"; return }      // khung lặp lại (app hỏi 4 giây một lần): chỉ đếm
        rxLast = hex; rxN = 1
        rxLog.add(0, "$tm  $hex")
        while (rxLog.size > 40) rxLog.removeAt(rxLog.size - 1)
    }

    // ---- ghi dài khung thô (nhóm 3, 09/12/2026): mọi lần hộp báo về, không gộp khung lặp, có mili giây và ghi chú thao tác. Chỉ ghi, không gửi gì cho hộp ----
    @Volatile var recOn = false
    var recCount by mutableIntStateOf(0)
    private val recBuf = ArrayList<String>()
    private val recTf = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
    const val REC_MAX = 4000
    fun recStart() { recBuf.clear(); recCount = 0; recOn = true }
    fun recStop() { recOn = false }
    fun rec(d: ByteArray) {
        if (!recOn) return
        if (recBuf.size >= REC_MAX) { recOn = false; return }
        recBuf.add(recTf.format(java.util.Date()) + "  " + d.joinToString(" ") { "%02X".format(it) }); recCount = recBuf.size
    }
    /** Đánh dấu thao tác (ví dụ "xi-nhan trái") vào đúng chỗ trong bản ghi. */
    fun recMark(s: String) { if (recOn && recBuf.size < REC_MAX) { recBuf.add(recTf.format(java.util.Date()) + "  ## " + s); recCount = recBuf.size } }
    fun recText() = recBuf.joinToString("\n")

    // ---- chụp trạng thái hộp: hỏi mọi khối đọc được rồi ghi lại nguyên văn, để so trước / sau khi đổi một cài đặt ----
    @Volatile var snapOn = false
    private val snapCur = java.util.TreeMap<String, String>()
    /** Các lần chụp, mỗi lần: dòng đầu là giờ chụp, các dòng sau "khối: dữ liệu". Nhớ qua lần mở app, tối đa 12 lần. */
    val snaps = mutableStateListOf<String>()
    var snapBusy by mutableStateOf(false)
    // các khối hỏi thử. Chỉ là lệnh ĐỌC (90 7C xx); khối nào hộp không có thì hộp tự bỏ qua. Không hỏi 0E (khối khôi phục gốc).
    private val SNAP_SUBS = (0x00..0x20).filter { it != 0x0E } + listOf(0x8D, 0x8F, 0x90)

    fun onSnapFrame(d: ByteArray) {
        if (d.size < 5 || (d[0].toInt() and 0xFF) != 0x2E) return
        val t = d[1].toInt() and 0xFF
        if (t == 0x8C || t == 0xAC) return
        val key = "%02X %02X".format(t, d[3].toInt() and 0xFF)
        val body = d.copyOfRange(4, d.size - 1).joinToString(" ") { "%02X".format(it) }
        snapCur[key] = body
    }
    fun snapshot() {
        if (snapBusy) return
        snapBusy = true; snapCur.clear(); snapOn = true
        for (q in SNAP_SUBS) S.ble.send(Protocol.query(q))
        S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0x01))
        h.postDelayed({
            snapOn = false
            val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            while (snaps.size >= 12) snaps.removeAt(0)
            snaps.add(time + "\n" + snapCur.map { it.key + ": " + it.value }.joinToString("\n"))
            S.saveSnaps(snaps.joinToString("\u0001"))
            snapBusy = false
        }, 4500)
    }
    fun loadSnaps(text: String) { snaps.clear(); snaps.addAll(text.split("\u0001").filter { it.isNotBlank() }) }
    fun clearSnaps() { snaps.clear(); S.saveSnaps("") }
    private fun blocks(snap: String) = snap.split("\n").drop(1).filter { it.contains(": ") }.associate { it.substringBefore(": ") to it.substringAfter(": ") }
    /** Các khối khác nhau giữa lần chụp [i] và lần trước nó: "khối: trước -> sau". */
    fun snapDiff(i: Int): List<String> {
        if (i <= 0 || i >= snaps.size) return emptyList()
        val a = blocks(snaps[i - 1]); val b = blocks(snaps[i])
        return (a.keys + b.keys).toSortedSet().filter { a[it] != b[it] }.map { it + ": " + (a[it] ?: "(không có)") + "  ->  " + (b[it] ?: "(không có)") }
    }
    fun snapText(): String {
        val sb = StringBuilder("SK Light ${S.VER}, chụp trạng thái hộp ${S.devName.value}\n")
        snaps.forEachIndexed { i, sn ->
            sb.append("--- lần ${i + 1} lúc ").append(sn).append("\n")
            if (i > 0) { sb.append("--- khác lần ${i}:\n"); for (l in snapDiff(i)) sb.append(l).append("\n") }
        }
        return sb.toString()
    }

    private fun hx(v: IntArray?) = if (v == null) "Chưa đọc" else v.joinToString(" ") { "%02X".format(it) }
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
        if (S.navLog.isNotEmpty()) { sb.append("\n== Thông báo app dẫn đường (mới nhất) ==\n"); for (n in S.navLog.take(5)) sb.append(n).append("\n") }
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
        if (sig && !skSig && mac.isNotEmpty()) S.app.getSharedPreferences("sklight_fw", Context.MODE_PRIVATE).edit().putBoolean("sk_$mac", true).apply()
        sup = intArrayOf(b1, b2); fwFeat = feat; skSig = sig; CarLive.supAt = System.currentTimeMillis(); if (ch) ver.intValue++
        S.boChaoMoKhoa()
    }
    /** Hộp này (theo MAC) từng trả lời có dấu SK. Lúc đang nạp / vừa nạp xong chip Bluetooth trả lời 9C không kèm dữ liệu, giống hộp nguyên bản, nên phải nhớ để không báo nhầm. */
    private fun wasSk() = mac.isNotEmpty() && S.app.getSharedPreferences("sklight_fw", Context.MODE_PRIVATE).getBoolean("sk_$mac", false)
    val unlockWelcome get() = fwFeat and 1 != 0
    /** Số đời bản firmware SK (bit 4..7 byte tính năng 9C, từ MG5 v5w). 0 = bản SK cũ chưa báo số. */
    val fwGen get() = if (skSig) fwFeat shr 4 else 0
    val GEN_NAME = mapOf(1 to "v5w", 2 to "v5x", 3 to "v5y", 4 to "v5z", 5 to "v6a", 6 to "v6b")
    /** Dòng "Phần mềm hộp" cho Thông tin thiết bị: hộp đang chạy firmware SK bản nào, hay firmware nguyên bản. */
    fun fwText(): String = ver.intValue.let { when {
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
        h.postDelayed({ if (probing) { probing = false; doorProbe = if (acked) "Hộp chỉ báo đã nhận (FF), không gửi vị trí." else "Hộp không trả lời." } }, 1500)
    }
    fun onDoorRaw(d: ByteArray) { if (probing) { probing = false; doorProbe = hex(d) } }
    private var acked = false
    fun onNack(b: Int) {
        if (b != 0xFF) logRx(byteArrayOf(b.toByte()))          // F0 sai tổng kiểm, F3 không hỗ trợ, FC bận: ghi vào nhật ký để xem (1.4.170)
        if (!probing) return
        if (b == 0xFF) { acked = true; return }           // FF = đã nhận, chờ tiếp khung dữ liệu
        probing = false
        doorProbe = (if (b == 0xF3) "Hộp báo không hỗ trợ lệnh này" else if (b == 0xFC) "Hộp báo đang bận" else "Hộp báo lỗi") + " (%02X).".format(b)
    }

    fun paired() = if (pairRaw < 0 || (pairRaw and 0xC0) shr 6 > 1) -1 else
        (pairRaw and 1) or (((pairRaw shr 1) and 1) shl 1) or (((pairRaw shr 2) and 1) shl 2) or (((pairRaw shr 5) and 1) shl 3)
    fun pairState() = if (pairRaw < 0) -1 else (pairRaw and 0xC0) shr 6

    /** Ghép nối tự động tất cả hộp phụ (60 giây). 03 | 0x48. */
    fun startPair() { pairOk.clear(); pairMsg = "Đang ghép…"; pairing = true; pairLeft = 60; S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x03, 0x48)) }
    fun stopPair() { pairing = false }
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

// 10 màu chào mừng của app gốc: giá trị gửi cho hộp (đã cân theo LED) và màu hiện trên màn hình
private val PRE = intArrayOf(0xFF0000, 0xFFFF00, 0x00FF00, 0x00FFFF, 0x0000FF, 0xFF00FF, 0x8C01FC, 0xFF0020, 0x501000, 0x808080)
private val PRE_SHOW = intArrayOf(0xFF0000, 0xFFE600, 0x00D93A, 0x00D5E6, 0x1E4BFF, 0xFF2CD6, 0x8C01FC, 0xFF2E63, 0xFF7A00, 0xFFFFFF)

private fun need(ctx: Context) {
    S.refreshBlocks()
    Notice.show(ctx, L.tr("Chưa đọc được cài đặt từ hộp. Kiểm tra kết nối rồi thử lại."))
}

@Composable
fun BoxTestPage() {
    X.ver.intValue
    DisposableEffect(Unit) { onDispose { S.stopFlash() } }
    BackRow(20, "Khu kiểm tra")
    Card {
        GroupTitle(Icons.Filled.BluetoothSearching, "Thử hộp phụ", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Chạm một hộp phụ: đèn của hộp đó nháy, thợ nhìn xem hộp gắn ở cửa nào. Chạm lần nữa để bỏ chọn.", 12)
        Spacer(Modifier.height(10.dp))
        Grid((1..S.nBox().coerceAtLeast(1)).toList(), 2, 8.dp) { n, m ->
            val on = S.pickBox.intValue == n
            val p = S.boxPos[n - 1]
            val where = S.posName(p)
            Chip("Hộp phụ $n · $where", on, m, 52.dp, 12) {
                if (!S.connected.value) Notice.show(S.app, L.tr("Chưa kết nối hộp đèn.")) else S.flashBox(n)
            }
        }
        Spacer(Modifier.height(8.dp))
        T(if (S.pickBox.intValue in 1..4) "Hộp phụ ${S.pickBox.intValue} đang được chọn để nháy." else "Chưa chọn hộp nào.", 12, FontWeight.SemiBold, SubTxt)
    }
}

/** Trang Nâng cấp phần mềm CAN (tệp .upg) cho hộp Pocket Link. 14/12/2026: chủ dự án cho đưa ra bản chính thức (Cài đặt > Lắp đặt). */
@Composable
fun UpgradePage() {
    val ctx = LocalContext.current
    var kind by remember { mutableIntStateOf(0) }                 // 0 CAN, 1 RF
    var logOpen by remember { mutableStateOf(true) }
    var ask by remember { mutableStateOf(false) }
    var radarAsk by remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Iap.busy) { view.keepScreenOn = Iap.busy; onDispose { view.keepScreenOn = false } }
    // app chưa đọc được loại xe thì hỏi lại ngay khi mở trang, để nạp xong còn đặt lại được (thử máy thật 23/12/2026)
    LaunchedEffect(S.connected.value) { if (S.connected.value && X.carCur < 0 && !S.commonBox() && !S.txt.value && !Iap.active()) S.ble.send(Protocol.query(0x0F)) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri: android.net.Uri? ->
        if (uri != null) {
            val name = try {
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && i >= 0) c.getString(i) else uri.lastPathSegment ?: ""
                } ?: (uri.lastPathSegment ?: "")
            } catch (e: Exception) { uri.lastPathSegment ?: "" }
            val data = try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (e: Exception) { null }
            if (data == null || data.size > 4 * 1024 * 1024) { Iap.setFile(name, null); Notice.show(ctx, L.tr("Không đọc được tệp này.")) } else Iap.setFile(name, data)
        }
    }
    val can = kind == 0 && !S.commonBox()
    val upg = Iap.fileName.lowercase().endsWith(".upg")
    BackRow(8, "Cài đặt nhà máy")
    Card {
        GroupTitle(Icons.Filled.SystemUpdate, "Nâng cấp phần mềm", 16)
        Spacer(Modifier.height(10.dp))
        T("Loại nâng cấp", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (!S.commonBox()) Chip("Nâng cấp CAN", kind == 0, Modifier.weight(1f), 44.dp, 13) { if (!Iap.busy) kind = 0 }
            if (S.dev.value || S.commonBox()) Chip("Nâng cấp RF", kind == 1 || S.commonBox(), Modifier.weight(1f), 44.dp, 13) { if (!Iap.busy) kind = 1 }
        }
    }
    Card {
        GroupTitle(Icons.Filled.Info, "Thông tin thiết bị", 16)
        Spacer(Modifier.height(6.dp))
        DeviceInfoRows()
        if (can) { Spacer(Modifier.height(6.dp)); OutlineBtn("Đọc phiên bản CAN", Modifier.fillMaxWidth()) { if (!Iap.busy) Iap.askVersions() } }
    }
    Card {
        GroupTitle(Icons.Filled.Folder, "Tệp nâng cấp", 16)
        Spacer(Modifier.height(10.dp))
        FillBtn("Chọn tệp", Icons.Filled.Folder, Pink, Modifier.fillMaxWidth()) { if (!Iap.busy) try { pick.launch(arrayOf("*/*")) } catch (e: Exception) { Notice.show(ctx, L.tr("Máy không có trình chọn file.")) } }
        if (Iap.fileName.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Kv("Đã chọn", Iap.fileName) }
        if (can && Iap.fileName.isNotEmpty() && !upg) Hint("Nâng cấp CAN cần tệp đuôi .upg.", 11)
    }
    if (can) Card {
        GroupTitle(Icons.Filled.CloudDownload, "Firmware trên máy chủ", 16)
        Spacer(Modifier.height(6.dp))
        val off = FwUpdate.offer.value
        val have = FwUpdate.known(X.mac)
        Kv("Bản dựng đã biết của hộp", if (have > 0) "$have" else "Chưa rõ")
        if (off != null) {
            Kv("Bản mới", "${off.name} (bản dựng ${off.build})")
            if (off.notes.isNotBlank()) Hint(off.notes, 11)
            Spacer(Modifier.height(6.dp))
            val p = FwUpdate.progress.intValue
            FillBtn(if (p in 0..100) "Đang tải… $p%" else "Tải bản ${off.name}", Icons.Filled.CloudDownload, Pink, Modifier.fillMaxWidth()) { if (!Iap.busy && S.speedKmh.floatValue < 3f) FwUpdate.download() }
            if (FwUpdate.msg.value.isNotEmpty()) { Spacer(Modifier.height(6.dp)); T(FwUpdate.msg.value, 12, color = Pink) }
        } else FwUpdate.loaded?.let { if (Iap.fileName == it.id + ".upg") Kv("Đã tải sẵn", "${it.name} (bản dựng ${it.build})") }
        Spacer(Modifier.height(6.dp))
        OutlineBtn(if (FwUpdate.checking.value) "Đang kiểm tra…" else "Kiểm tra firmware mới", Modifier.fillMaxWidth()) { FwUpdate.fetch(true) }
        Spacer(Modifier.height(4.dp))
        Hint("App chỉ đưa ra bản đúng Mã CAN của hộp và kiểm tra tệp trước khi nạp. Tải xong vẫn phải bấm Bắt đầu nâng cấp bên dưới.", 11)
    }
    Card {
        if (can) {
            if (S.dev.value) SwitchRow("Nạp kiểu cũ (chậm)", "Mặc định app nạp nhanh. Chỉ bật mục này khi nạp nhanh bị lỗi giữa chừng, rồi nạp lại (khoảng 12 phút).", !Iap.fast) { if (!Iap.busy) Iap.fast = !it }
            if (Iap.busy) OutlineBtn("Dừng", Modifier.fillMaxWidth()) { Iap.cancel() }
            else Chip("Bắt đầu nâng cấp", S.connected.value && Iap.hasFile() && upg, Modifier.fillMaxWidth(), 48.dp, 14) {
                if (!S.connected.value) Notice.show(ctx, L.tr("Chưa kết nối hộp đèn."))
                else if (!Iap.hasFile() || !upg) Notice.show(ctx, L.tr("Hãy chọn tệp .upg trước."))
                else if (S.speedKmh.floatValue >= 3f) Notice.show(ctx, L.tr("Xe đang chạy. Dừng xe rồi mới nạp."))
                // 1.4.263: tệp hỏng, thân lẻ byte hoặc khác dòng hộp thì không cho nạp; chế độ nghiên cứu vẫn nạp được nhưng thấy cảnh báo trong hộp hỏi
                else if (!S.dev.value && Iap.fileProblem() != null) { val p = Iap.fileProblem() ?: ""; Iap.status = "Không nạp tệp này: $p"; Notice.show(ctx, p) }
                else if (S.blk == null || S.blkBit(0, 0x04)) radarAsk = true      // app SK Ambient Light bắt tắt công tắc radar trước khi nạp
                else ask = true
            }
            if (Iap.progress.intValue >= 0) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(ChipBg)) {
                    Box(Modifier.fillMaxWidth(Iap.progress.intValue / 100f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Pink))
                }
            }
            if (Iap.status.isNotEmpty()) { Spacer(Modifier.height(8.dp)); T(Iap.status, 13, FontWeight.SemiBold) }
            Spacer(Modifier.height(6.dp))
            Hint("Trong lúc nạp: giữ app mở, không tắt máy xe, không ngắt Bluetooth. App kiểm tệp trước khi nạp (tệp hỏng, thân lẻ byte, khác dòng hộp thì không cho nạp); khi app chưa đọc được Mã CAN của hộp thì phải tự kiểm tên tệp khớp chữ cái dòng (T, U…).", 11)
            Spacer(Modifier.height(6.dp))
            Hint("Theo hướng dẫn của app cũ: khi chạy tới 98–99% thì chờ vài giây rồi thoát ra, sau đó nối lại Bluetooth.", 11)
        } else {
            Chip("Bắt đầu nâng cấp", false, Modifier.fillMaxWidth(), 48.dp, 14) { Notice.show(ctx, L.tr("Chưa làm được nâng cấp RF trong app này.")) }
            Spacer(Modifier.height(6.dp))
            Hint("Nâng cấp RF (tệp .ufw của chip Bluetooth) cần bộ thư viện riêng của hãng chip, app này chưa có. Dùng app cũ cho việc này.", 11)
        }
    }
    Card {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable { logOpen = !logOpen }, verticalAlignment = Alignment.CenterVertically) {
            T("Nhật ký nâng cấp", 15, FontWeight.Bold, modifier = Modifier.weight(1f))
            T(if (logOpen) "Thu gọn" else "Mở rộng", 13, FontWeight.SemiBold, Pink)
        }
        if (logOpen) {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().heightIn(min = 140.dp).clip(RoundedCornerShape(Theme.r(8))).background(Color(0xFF202020)).padding(12.dp)) {
                if (Iap.log.isEmpty()) T("Chưa có nhật ký", 13, color = Color(0xFF6CC070))
                for (l in Iap.log.take(60)) T(l, 12, color = Color(0xFF6CC070))
            }
            Spacer(Modifier.height(8.dp))
            OutlineBtn("Sao chép nhật ký", Modifier.fillMaxWidth()) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("iap", "SK Light ${S.VER}, nâng cấp CAN (mới nhất ở trên):\n" + Iap.log.joinToString("\n")))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
        }
    }
    if (radarAsk) AlertDialog(
        onDismissRequest = { radarAsk = false },
        title = { T("Tắt Cảnh báo radar trước khi nạp", 16, FontWeight.ExtraBold) },
        text = {
            Column {
                T(if (S.blk == null) "Chưa đọc được cài đặt Đèn thích ứng môi trường của hộp, nên chưa biết công tắc Cảnh báo radar đang bật hay tắt." else "Công tắc Cảnh báo radar trong Đèn thích ứng môi trường đang bật.", 13, FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                T("App SK Ambient Light yêu cầu tắt công tắc này rồi mới cho nạp. Hãy tắt, nạp xong thì bật lại.", 13, color = Grey)
            }
        },
        confirmButton = { TextButton(onClick = { radarAsk = false; S.subPage.intValue = 9 }) { T("Tới Đèn thích ứng môi trường", 14, FontWeight.Bold, color = Pink) } },
        dismissButton = { TextButton(onClick = { radarAsk = false; ask = true }) { T("Vẫn nạp", 14, color = Grey) } }
    )
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { T("Nạp phần mềm CAN vào hộp?", 16, FontWeight.ExtraBold) },
        text = {
            Column {
                T("Tệp: ${Iap.fileName}", 13, FontWeight.Bold)
                if (X.canModel.isNotEmpty()) T("Mã CAN của hộp: ${X.canModel}", 13)
                Iap.fileProblem()?.let { Spacer(Modifier.height(8.dp)); T("CẢNH BÁO: $it", 13, FontWeight.Bold, Color(0xFFF44336)) }
                Spacer(Modifier.height(8.dp))
                T("Nạp sai tệp hoặc mất điện giữa chừng có thể làm hộp không chạy được. Chỉ nạp khi chắc tệp đúng loại hộp, xe đang cấp điện ổn định và điện thoại ở gần hộp.", 13, color = Grey)
            }
        },
        confirmButton = { TextButton(onClick = { ask = false; Iap.start() }) { T("Nạp", 14, FontWeight.Bold, color = Pink) } },
        dismissButton = { TextButton(onClick = { ask = false }) { T("Hủy", 14, color = Grey) } }
    )
}

/** Các trang kiểm tra / thử nghiệm, chỉ có ở chế độ nghiên cứu. */
val TEST_PAGES = intArrayOf(3, 10, 16, 20, 21, 22, 23, 26)

// ===================== KHU KIỂM TRA (chỉ chế độ nghiên cứu) =====================
@Composable
fun TestHubPage() {
    BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.Science, "Khu kiểm tra", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Mọi trang thử nghiệm, đo đạc của kỹ thuật gom ở đây. Chỉ hiện ở chế độ nghiên cứu.", 12)
    }
    Card {
        SetTitle(Icons.Filled.Info, "Đọc từ hộp")
        Feature(Icons.Filled.Speed, "Trạng thái xe trực tiếp", "Tốc độ, số, cửa, dây an toàn. Cần firmware MG5 v5j trở lên") { S.subPage.intValue = 23 }
        Feature(Icons.Filled.Info, "Thông tin chẩn đoán", "ACC, đèn xe, cảnh báo đang chạy") { S.subPage.intValue = 10 }
        if (!S.commonBox()) Feature(Icons.Filled.Receipt, "Ghi lịch sử xe", if (GhiXe.on) "Đang ghi ${GhiXe.count} dòng" else "Khóa, mở khóa, cửa, lệnh chào. Gửi file") { S.subPage.intValue = 26 }
        Feature(Icons.Filled.Receipt, "Nhật ký khung và ghi dài trên xe", if (X.recOn) "Đang ghi ${X.recCount} dòng" else "") { S.subPage.intValue = 21 }
    }
    Card {
        SetTitle(Icons.Filled.Science, "Thử")
        Feature(Icons.Filled.BluetoothSearching, "Thử hộp phụ", "") { S.subPage.intValue = 16 }
        Feature(Icons.Filled.Science, "Thử chế độ tự tạo", "") { S.subPage.intValue = 3 }
        Feature(Icons.Filled.Navigation, "Đọc app dẫn đường", "Thông báo, chữ trên màn hình, ảnh mẫu") { S.subPage.intValue = 22 }
    }
}

@Composable
fun RxLogPage() {
    X.ver.intValue
    BackRow(20, "Khu kiểm tra")
    RxLogCard()
}

@Composable
private fun RxLogCard() {
    val ctx = LocalContext.current
    Card {
        T("Hộp gửi về (40 khung gần nhất)", 15, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        T("Bấm nút đổi chế độ trên hộp, chờ vài giây rồi bấm Sao chép nhật ký để gửi.", 12, color = SubTxt)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            OutlineBtn("Sao chép nhật ký", Modifier.weight(1.4f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("rx", "SK Light ${S.VER}, hộp gửi về (mới nhất ở trên):\n" + X.rxLog.joinToString("\n")))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
            OutlineBtn("Xóa hết", Modifier.weight(1f)) { X.rxLog.clear() }
        }
        Spacer(Modifier.height(8.dp))
        for (l in X.rxLog) T(l, 11, color = SubTxt)
    }
    Card {
        T("Ghi dài khung thô (đo trên xe)", 15, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        T("Ghi mọi khung hộp gửi về, kèm giờ tới mili giây, tối đa ${X.REC_MAX} dòng. Bấm Bắt đầu ghi, bấm nút đánh dấu ngay trước mỗi thao tác trên xe, xong thì Dừng rồi Sao chép. App chỉ ghi, không gửi thêm gì cho hộp.", 12, color = SubTxt)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (X.recOn) OutlineBtn("Dừng ghi", Modifier.weight(1f)) { X.recStop() }
            else FillBtn("Bắt đầu ghi", Icons.Filled.Refresh, Pink, Modifier.weight(1f)) { if (!S.connected.value) Notice.show(ctx, L.tr("Chưa kết nối hộp đèn.")) else X.recStart() }
            OutlineBtn("Sao chép bản ghi", Modifier.weight(1f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("rec", "SK Light ${S.VER}, ghi dài khung thô (cũ nhất ở trên), Mã CAN ${X.canModel}:\n" + X.recText()))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
        }
        Spacer(Modifier.height(6.dp))
        Kv("Số dòng đã ghi", "${X.recCount}" + if (X.recCount >= X.REC_MAX) " (đầy)" else "")
        if (X.recOn) {
            Spacer(Modifier.height(6.dp))
            Grid(listOf("Nền", "Xi-nhan trái", "Xi-nhan phải", "Hazard", "Mở cửa tài", "Đóng cửa", "Số R", "Số P", "Phanh tay", "Đèn demi", "ACC bật", "ACC tắt"), 3) { name, m -> Chip(name, false, m, 40.dp, 12) { X.recMark(name) } }
        }
    }
}

@Composable
fun BackRow(to: Int, label: String) {
    Row(
        Modifier.height(44.dp).block(false, RoundedCornerShape(Theme.r(8)), CardBg).clickable { S.subPage.intValue = to }.padding(start = 10.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.ArrowBack, null, tint = Txt, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        T(label, 13, FontWeight.Bold)
    }
}

@Composable
fun ExtraPage(sp: Int) {
    X.ver.intValue
    // trang kiểm tra / thử nghiệm: chỉ mở ở chế độ nghiên cứu
    if (sp in TEST_PAGES && !S.dev.value) { LaunchedEffect(sp) { S.subPage.intValue = 0 }; return }
    LaunchedEffect(sp) { if (!S.txt.value) { S.refreshBlocks(); S.ble.send(Protocol.query(0x03)) } }      // 1.4.208: không gửi lệnh hỏi của Pocket Link sang hộp ATW / RCH
    when (sp) {
        5 -> PairPage()
        6 -> FlowPage()
        7 -> WelcomeColorPage()
        8 -> if (S.txt.value) TxFactoryPage() else FactoryPage()
        9 -> CarFuncPage()
        11 -> if (S.txt.value) TxCarPage() else CarModelPage()
        12 -> ManualPage()
        13 -> ActivationPage(false)
        16 -> BoxTestPage()
        17 -> UpgradePage()
        18 -> GreetPage()
        19 -> FaultCheckPage()
        20 -> TestHubPage()
        21 -> RxLogPage()
        22 -> NavTestPage()
        23 -> LiveCarPage()
        24 -> CarStatusPage()
        25 -> IdleSettingsPage()
        26 -> GhiXePage()
        else -> DiagPage()
    }
}

// ===================== GHÉP NỐI HỘP PHỤ =====================
@Composable
fun PairPage() {
    val ctx = LocalContext.current
    X.ver.intValue
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(X.pairing) {
        // chỉ đếm giờ, không hỏi khối 03 mỗi giây (1.4.166: hỏi liên tục làm hộp không ghép được, app gốc chỉ chờ hộp tự báo)
        while (X.pairing && X.pairLeft > 0) { delay(1000); X.pairLeft-- }
        if (X.pairing) { X.pairing = false; if (X.pairOk.isEmpty()) X.pairMsg = "Hết 60 giây, chưa ghép được hộp phụ nào"; S.ble.send(Protocol.query(0x0D)) }
    }
    BackRow(8, "Cài đặt nhà máy")
    Card {
        GroupTitle(Icons.Filled.BluetoothSearching, "Ghép nối hộp phụ", 16)
        Spacer(Modifier.height(8.dp))
        val n = X.pairOk.size
        val dots = if (n > 0 || X.pairing) n else ((S.fac?.get(1) ?: 0) and 0x0F)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PairRadar(X.pairing, dots.coerceIn(0, 4), Modifier.size(104.dp))      // radar chỉ vẽ tối đa 4 chấm
            Column(Modifier.weight(1f)) {
                Kv("Số hộp phụ của xe", if (S.fac == null) "—" else "${S.fac!![1] and 0x0F}")
                if (n > 0) Kv("Hộp vừa ghép được", X.pairOk.sorted().joinToString(", "))
                Kv("Trạng thái", if (X.pairing) L.tr(X.pairMsg.ifEmpty { "Đang ghép…" }) + " · ${X.pairLeft}s" else L.tr(X.pairMsg.ifEmpty { "Chưa ghép" }))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn(if (X.pairing) "Dừng" else "Bắt đầu ghép nối", Icons.Filled.BluetoothSearching, if (X.pairing) Color(0xFFF44336) else Pink, Modifier.weight(1f)) {
                if (X.pairing) X.stopPair() else X.startPair()
            }
            FillBtn("Xóa hộp phụ", Icons.Filled.Delete, Color(0xFFF44336), Modifier.weight(1f)) { confirm = true }
        }
        Spacer(Modifier.height(8.dp))
        Hint("Bật nguồn hộp phụ cần ghép rồi bấm Bắt đầu. Đèn nháy trắng đỏ là hộp đang ghép; ghép được thì đèn thôi nháy và app tự dừng. Xóa hộp phụ: đèn nháy trắng đỏ, xóa xong đèn đứng màu đỏ.", 12)
    }
    Card {
        GroupTitle(Icons.Filled.Tune, "Số lượng hộp phụ", 16)
        Spacer(Modifier.height(10.dp))
        val cur = (S.fac?.get(1) ?: -1) and 0x0F
        Grid(listOf(0, 1, 2, 3, 4, 5, 6), 7) { v, m -> Chip("$v", S.fac != null && cur == v, m, 44.dp, 14) { if (!X.setFac(1, 0x0F, v)) need(ctx) } }
        Spacer(Modifier.height(8.dp))
        Hint("Xe 4 cửa đặt 4. Xe MPV 6 cửa đặt 6: sơ đồ xe ở trang Chào mừng sẽ có thêm cửa đuôi trái và đuôi phải để gán hộp phụ.", 12)
    }
    Card {
        GroupTitle(Icons.Filled.DirectionsCar, "Vị trí các hộp phụ", 16)
        Spacer(Modifier.height(6.dp))
        for (i in 0 until S.nBox()) {
            val p = S.boxPos[i]
            Kv("Hộp phụ ${i + 1}", S.posName(p, "Theo hộp"))
        }
        Spacer(Modifier.height(6.dp))
        Hint("Vị trí cửa đã học được lưu trong hộp điều khiển. Cài lại app hoặc đổi điện thoại thì hộp vẫn chạy đúng như đã học, app chỉ hiện \"Theo hộp\" vì không đọc lại được. Chỉ gán lại (tab Chào mừng, chạm hộp phụ trên sơ đồ xe) khi muốn đổi.", 12)
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(L.tr("Xóa hộp phụ?")) },
        text = { Text(L.tr("Tất cả hộp phụ đã ghép sẽ bị xóa khỏi hộp chính, phải ghép lại từ đầu.")) },
        confirmButton = { TextButton({ confirm = false; X.clearBoxes() }) { Text(L.tr("Xóa")) } },
        dismissButton = { TextButton({ confirm = false }) { Text(L.tr("Hủy")) } }
    )
}

// ===================== HƯỚNG ÁNH SÁNG CHẠY =====================
@Composable
fun FlowPage() {
    val ctx = LocalContext.current
    X.ver.intValue
    BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.ArrowForward, "Hướng ánh sáng chạy", 16)
        Spacer(Modifier.height(4.dp))
        val names = listOf("Bảng đồng hồ trái", "Bảng đồng hồ phải", "Cửa trước trái", "Cửa trước phải", "Cửa sau trái", "Cửa sau phải")
        for (s in 0 until 6) {
            Spacer(Modifier.height(10.dp))
            T(names[s], 14, FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                val known = S.p07 != null
                Chip("Thuận", known && !X.flow(s), Modifier.weight(1f), 44.dp, 13) { if (!X.setFlow(s, false)) need(ctx) }
                Chip("Ngược", known && X.flow(s), Modifier.weight(1f), 44.dp, 13) { if (!X.setFlow(s, true)) need(ctx) }
            }
        }
    }
}

// ===================== MÀU CHÀO MỪNG TÙY CHỈNH =====================
/** Màu chào mừng Tùy chỉnh bằng bảng màu tròn. Tắt "Chào xung quanh xe": 1 bảng cho cả hai chiều; bật: 2 bảng (thuận, ngược). */
@Composable
fun WelcomeColors() {
    val ctx = LocalContext.current
    X.ver.intValue; S.blkVer.intValue
    LaunchedEffect(Unit) { if (X.p09 == null && S.connected.value) S.ble.send(Protocol.query(0x09)) }
    val around = S.blkBit(3, 0x10)
    Spacer(Modifier.height(12.dp))
    if (!around) {
        T("Màu chào mừng (dùng cho cả hai chiều)", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(8.dp))
        WelcomeWheel(ctx, 0) { rgb -> X.pickWelcomeRgb(false, rgb) && X.pickWelcomeRgb(true, rgb) }
    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {     // hai bảng màu cạnh nhau (chủ dự án yêu cầu 30/11/2026)
        for (rev in listOf(false, true)) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            T(if (rev) "Bảng màu 2: chiều ngược" else "Bảng màu 1: chiều thuận", 12, FontWeight.Bold, SubTxt, align = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            WelcomeWheel(ctx, if (rev) 4 else 0, small = true) { rgb -> X.pickWelcomeRgb(rev, rgb) }
        }
    }
}

@Composable
private fun WelcomeWheel(ctx: android.content.Context, off: Int, small: Boolean = false, send: (Int) -> Boolean) {
    // Màu hiện tại đọc từ khối 09 (đảo lại nếu app đang đảo màu); trong lúc kéo dùng màu tạm, thả tay mới gửi hộp.
    val p = X.p09
    var r = p?.get(off + 1) ?: 255; var g = p?.get(off + 2) ?: 0; var b = p?.get(off + 3) ?: 0
    if (S.invert.value) { r = 255 - r; g = 255 - g; b = 255 - b }
    val base = FloatArray(3).also { android.graphics.Color.colorToHSV(android.graphics.Color.rgb(r, g, b), it) }
    var tmp by remember { mutableStateOf<FloatArray?>(null) }
    val hsv = tmp ?: base
    fun pick(o: androidx.compose.ui.geometry.Offset, w: Float): FloatArray {
        val c = w / 2f; val dx = o.x - c; val dy = o.y - c
        var h = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat(); if (h < 0) h += 360f
        return floatArrayOf(h, (kotlin.math.sqrt(dx * dx + dy * dy) / c).coerceIn(0f, 1f), 1f)
    }
    fun commit(v: FloatArray) { tmp = null; if (!send(android.graphics.Color.HSVToColor(v) and 0xFFFFFF)) need(ctx) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(
            (if (small) Modifier.widthIn(max = 168.dp).fillMaxWidth().aspectRatio(1f) else Modifier.size(168.dp))
                .pointerInput(Unit) { detectTapGestures { o -> commit(pick(o, size.width.toFloat())) } }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { tmp?.let { commit(it) } }, onDragCancel = { tmp = null }
                    ) { ch, _ -> tmp = pick(ch.position, size.width.toFloat()) }
                }
        ) {
            val rad = minOf(size.width, size.height) / 2f
            val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
            val hues = (0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf((it * 60f) % 360f, 1f, 1f))) }
            drawCircle(androidx.compose.ui.graphics.Brush.sweepGradient(hues, c), rad, c)
            drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.White, Color.Transparent), c, rad * 0.72f), rad, c)
            val a = Math.toRadians(hsv[0].toDouble()); val k = rad * 0.93f * hsv[1]
            val pt = androidx.compose.ui.geometry.Offset(c.x + (kotlin.math.cos(a) * k).toFloat(), c.y + (kotlin.math.sin(a) * k).toFloat())
            drawCircle(Color(0xFF5A5A5A), 10.dp.toPx(), pt)
            drawCircle(Color.White, 8.dp.toPx(), pt)
        }
    }
}

@Composable
fun WelcomeColorPage() {
    BackRow(0, "Cài đặt")
    Card { GroupTitle(Icons.Filled.Palette, "Màu chào mừng tùy chỉnh", 16); WelcomeColors() }
}

// ===================== CÀI ĐẶT NHÀ MÁY =====================
/** 22/12/2026 (anh Sơn): thông tin hộp đầy đủ chỉ hiện trong Cài đặt nhà máy (và trang Nâng cấp), thẻ ngoài Cài đặt chỉ còn kết nối + tên. */
@Composable
fun DeviceInfoRows() {
    X.ver.intValue
    Kv("Trạng thái kết nối", if (S.connected.value) "Đã kết nối" else "Chưa kết nối")
    Kv("Tên thiết bị", S.devName.value.ifEmpty { "—" })
    Kv("ID thiết bị", S.savedMac.ifEmpty { "—" })
    if (X.rfModel.isNotEmpty()) Kv("Phiên bản hộp", X.rfModel)
    if (!S.commonBox() && X.canModel.isNotEmpty()) Kv("Phiên bản CAN", X.canModel)
    if (!S.commonBox() && S.connected.value) Kv("Phần mềm hộp", X.fwText())
    if (Iap.appVer.isNotEmpty() && Iap.appVer != "No") Kv("Phiên bản CAN (hộp báo)", Iap.appVer)
    if (Iap.iapVer.isNotEmpty()) Kv("Phiên bản bộ nạp", Iap.iapVer)
    if (!S.commonBox()) Kv("Mẫu xe đang chọn", if (X.carCur >= 0 && X.cars.isNotEmpty()) X.carName(X.carCur) else "—")
}

@Composable
fun FactoryPage() {
    val ctx = LocalContext.current
    X.ver.intValue; S.blkVer.intValue
    var reset by remember { mutableIntStateOf(0) }      // 0 không, 1 hỏi lần một, 2 hỏi lần hai
    BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.Build, "Cài đặt nhà máy", 16)
        Spacer(Modifier.height(6.dp))
        // Theo app gốc: bit 6 của b1 khối 0D = bản hộp ảo ảnh, 0 "Thể thao" (sport), 1 "Ánh sáng" (light & shadow).
        T("Phiên bản hộp ảo ảnh", 15, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            val known = S.fac != null
            Chip("Thể thao", known && X.facBits(0, 0x40) == 0, Modifier.weight(1f), 44.dp, 13) { if (!X.setFac(0, 0x40, 0)) need(ctx) }
            Chip("Ánh sáng", known && X.facBits(0, 0x40) != 0, Modifier.weight(1f), 44.dp, 13) { if (!X.setFac(0, 0x40, 0x40)) need(ctx) }
        }
    }
    Card {
        GroupTitle(Icons.Filled.Info, "Thông tin thiết bị", 16)
        Spacer(Modifier.height(6.dp))
        DeviceInfoRows()
    }
    Card {
        if (!S.commonBox()) Feature(Icons.Filled.DirectionsCar, "Chọn loại xe", if (X.carCur >= 0 && X.cars.isNotEmpty()) X.carName(X.carCur) else "") { S.subPage.intValue = 11 }
        Feature(Icons.Filled.BluetoothSearching, "Ghép nối hộp phụ", "") { S.subPage.intValue = 5 }
        // 14/12/2026 (chủ dự án): Nâng cấp phần mềm hộp nằm trong Cài đặt nhà máy. Chỉ hộp Pocket Link (trang này không mở cho ATW / RCH)
        if (!S.commonBox()) Feature(Icons.Filled.SystemUpdate, "Nâng cấp phần mềm hộp", "") { S.subPage.intValue = 17 }
        // 18/12/2026 (chủ dự án): bảng đồng hồ xe chuyển thành bố cục màn hình chờ "Mô phỏng xe 3D" (Cài đặt giao diện), không còn mục ở đây
    }
    Card {
        T("Đặt lại", 15, FontWeight.Bold)
        Feature(Icons.Filled.Refresh, "Khôi phục cài đặt gốc", "") {
            if (!S.connected.value) Notice.show(ctx, L.tr("Chưa kết nối hộp đèn.")) else reset = 1
        }
        if (X.resetState != 0) T(when (X.resetState) { 2 -> "Hộp báo đã khôi phục xong."; 3 -> "Hộp chưa trả lời sau 15 giây. Kiểm tra kết nối rồi xem lại cài đặt của hộp."; else -> "Đã gửi lệnh khôi phục, đang chờ hộp trả lời…" }, 12, FontWeight.SemiBold, SubTxt)
    }
    if (reset == 1) AlertDialog(
        onDismissRequest = { reset = 0 },
        title = { Text(L.tr("Khôi phục cài đặt gốc?")) },
        text = { Text(L.tr("Hộp sẽ xóa hết cài đặt: hộp phụ đã ghép, vị trí cửa, số LED, loại xe, chào mừng. Phải cài lại từ đầu.")) },
        confirmButton = { TextButton({ reset = 2 }) { Text(L.tr("Tiếp tục")) } },
        dismissButton = { TextButton({ reset = 0 }) { Text(L.tr("Hủy")) } }
    )
    if (reset == 2) AlertDialog(
        onDismissRequest = { reset = 0 },
        title = { Text(L.tr("Chắc chắn khôi phục?")) },
        text = { Text(L.tr("Không hoàn tác được. Giữ nguyên nguồn điện của hộp cho tới khi xong.")) },
        confirmButton = { TextButton({ reset = 0; X.factoryReset() }) { Text(L.tr("Khôi phục")) } },
        dismissButton = { TextButton({ reset = 0 }) { Text(L.tr("Hủy")) } }
    )
}

// ===================== CHỨC NĂNG GỐC XE =====================
@Composable
fun CarFuncPage() {
    val ctx = LocalContext.current
    S.blkVer.intValue
    BackRow(0, "Cài đặt")
    X.ver.intValue
    LaunchedEffect(Unit) {
        if (!S.connected.value) return@LaunchedEffect
        S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0x01))
        // khí hậu: hỏi khối 0A tách khỏi lệnh trên, hộp chưa trả lời thì hỏi lại (1.4.166: CZH2-12 không trả lời khi hỏi dồn)
        repeat(4) { delay(700L + it * 500L); if (S.clim == null && S.connected.value) S.ble.send(Protocol.query(0x0A)) }
    }
    val sup = X.sup
    /** Bảng hỗ trợ hộp gửi về (khung 9C). Chưa đọc được thì coi như có hết. */
    fun hasSup(i: Int, mask: Int): Boolean = when {
        sup == null -> true
        i == 0 -> sup[0] and mask != 0
        mask == 0x20 -> sup[0] and 0x10 != 0            // ẩn đèn gốc: đi kèm "đèn theo đèn xe"
        else -> sup[1] and mask != 0
    }
    val rows = listOf(
        Triple(0, 0x80, "Cảnh báo xi nhan") to "Nháy đèn theo xi nhan",
        Triple(1, 0x10, "Nhắc nhở đèn hazard") to "Nháy theo đèn khẩn cấp",
        Triple(0, 0x40, "Nhắc nhở phanh tay") to "Báo khi chưa nhả phanh tay",
        Triple(0, 0x20, "Nhắc nhở thắt dây an toàn") to "Báo khi chưa cài dây",
        Triple(0, 0x08, "Cảnh báo cửa") to "Báo khi cửa chưa đóng",
        Triple(0, 0x04, "Cảnh báo radar") to "Báo khi gần vật cản",
        Triple(1, 0x02, "Cảnh báo điểm mù") to "Báo khi có xe trong điểm mù. Dùng màu, vùng và nhịp của xi nhan (xa nháy chậm, gần nháy nhanh) nên luôn bật kèm Cảnh báo xi nhan",
        Triple(0, 0x01, "Cảnh báo quá tốc độ") to "Báo khi vượt ngưỡng tốc độ",
        Triple(1, 0x01, "Cảnh báo áp suất lốp") to "Báo khi lốp thiếu hơi",
        Triple(0, 0x02, "Hiệu ứng chế độ lái") to "Đèn chạy theo chế độ lái",
        Triple(1, 0x08, "Chế độ khí hậu") to "Đèn chạy theo điều hòa: giảm nhiệt độ màu xanh, tăng nhiệt độ màu đỏ",
        Triple(0, 0x10, "Đèn theo đèn xe") to "Đèn hộp sáng theo đèn pha/đèn vị trí",
        Triple(1, 0x20, "Ẩn đèn gốc của xe") to "Ẩn đèn gốc khi hộp đang chạy. Bật mục này thì các chức năng theo tín hiệu xe ở trên không chạy, nên để tắt"
    // 14/12/2026 (chủ dự án): mục xe không hỗ trợ thì ẩn hẳn, không ghi "Xe này không hỗ trợ". Mục đang bật vẫn hiện để còn tắt được.
    // (1.4.175 từng ẩn theo 9C làm mất Dây an toàn / Phanh tay trên CZH2-12: nếu hộp nào báo thiếu mục có thật thì sửa bảng hỗ trợ, không bỏ ẩn)
    ).filter { hasSup(it.first.first, it.first.second) || S.blkBit(it.first.first, it.first.second) }
    val bb = S.blk
    val known = bb != null
    // Kiểu 1..n ghi vào nửa byte / 2 bit của khối 05
    @Composable fun modes(title: String, idx: Int, shift: Int, mask: Int, n: Int, word: String = "Chế độ") {
        T(title, 13, FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        val cur = if (known) ((bb!![idx] and mask) shr shift) else -1
        Grid((0 until n).toList(), 4) { v, m -> Chip("$word ${v + 1}", cur == v, m, 42.dp, 12) { if (!S.setBlk(idx, mask, v shl shift)) need(ctx) } }
    }
    @Composable fun swap(mask: Int, name: String) {
        if (bb != null && bb.size >= 8) SwitchRow(name, "", bb[7] and mask != 0) { if (!S.setBlk(7, mask, if (it) mask else 0)) need(ctx) }
    }
    // Cài đặt của từng chức năng hiện ngay dưới công tắc khi bật (chủ dự án yêu cầu 30/11/2026)
    @Composable fun panel(i: Int, mask: Int) {
        val has = (i == 0 && mask in intArrayOf(0x80, 0x08, 0x04, 0x01, 0x20, 0x10)) || (i == 1 && mask in intArrayOf(0x08, 0x02, 0x20))
        if (!has) return
        if (i == 1 && mask == 0x20) {
            // Ẩn đèn gốc (S[0x2F] bit5): bật thì hộp không chạy chức năng theo CAN (thử trên hộp thật 14/12). Firmware CAN U-13 không đọc bit này
            // (giả lập v5r bật / tắt ra y hệt) nên chặn nằm ở phần đèn của hộp.
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Hint("Đang bật Ẩn đèn gốc: cảnh báo xi nhan, cửa, radar, dây an toàn, phanh tay, chào mừng… sẽ không sáng. Tắt mục này để dùng lại.", 12)
                Spacer(Modifier.height(6.dp))
                OutlineBtn("Tắt Ẩn đèn gốc", Modifier.fillMaxWidth()) { if (!S.setBlk(1, 0x20, 0)) need(ctx) }
            }
            return
        }
        if (i == 1 && mask == 0x02) {
            // Điểm mù (firmware MG5 v5p) vẽ đèn qua đường của xi nhan: chip đèn chỉ vẽ khi Cảnh báo xi nhan đang bật (đo trên bàn 14/12)
            if (!S.blkBit(0, 0x80)) Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Hint("Cảnh báo xi nhan đang tắt nên đèn điểm mù sẽ không sáng. Bật lại Cảnh báo xi nhan.", 12)
                Spacer(Modifier.height(6.dp))
                OutlineBtn("Bật Cảnh báo xi nhan", Modifier.fillMaxWidth()) { if (!S.setBlk(0, 0x80, 0x80)) need(ctx) }
            }
            return
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(Theme.r(10))).background(tint(0.08f)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                i == 0 && mask == 0x80 -> {
                    modes("Chế độ đèn xi-nhan", 5, 4, 0xF0, 2)
                    if (bb != null && bb.size >= 8) {
                        Spacer(Modifier.height(4.dp)); T("Hướng ánh sáng chạy", 13, FontWeight.SemiBold)
                        for ((k, name) in listOf(0 to "Cửa trước trái", 1 to "Cửa trước phải")) {
                            val fwd = (bb[6] shr k) and 1 == 1
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                T(name, 14, modifier = Modifier.weight(1f))
                                Chip("Thuận", fwd, Modifier.width(88.dp), 40.dp, 12) { if (!S.setBlk(6, 1 shl k, 1 shl k)) need(ctx) }
                                Spacer(Modifier.width(8.dp))
                                Chip("Ngược", !fwd, Modifier.width(88.dp), 40.dp, 12) { if (!S.setBlk(6, 1 shl k, 0)) need(ctx) }
                            }
                        }
                    }
                    swap(0x20, "Hoán đổi trái phải đèn xi-nhan")
                }
                i == 0 && mask == 0x08 -> { modes("Kiểu cảnh báo cửa", 2, 4, 0xF0, 2); swap(0x80, "Hoán đổi trái phải cửa trước"); swap(0x40, "Hoán đổi trái phải cửa sau") }
                i == 0 && mask == 0x04 -> modes("Kiểu cảnh báo radar", 2, 0, 0x0F, 2)
                i == 0 && mask == 0x01 -> {
                    modes("Kiểu cảnh báo quá tốc độ", 5, 0, 0x0F, 2)
                    val v = (bb?.get(4) ?: 0).coerceIn(30, 180)
                    Kv("Ngưỡng tốc độ", if (bb == null) "—" else "${bb[4]} km/h")
                    SkSlider((v - 30) / 150f, { f -> if (!S.setBlk(4, 0xFF, 30 + (f * 15).roundToInt() * 10)) need(ctx) }, Pink, SoftTrack, Color.White, Modifier.fillMaxWidth(), 8.dp, 21.dp, 15)
                }
                i == 0 && mask == 0x20 -> { swap(0x10, "Hoán đổi trái phải dây an toàn"); if (bb == null || bb.size < 8) Hint("Hộp chưa gửi đủ cài đặt, chưa chỉnh thêm được.", 12) }
                i == 0 && mask == 0x10 -> modes("Mức sáng theo đèn xe", 1, 6, 0xC0, 4, "Mức")      // app gốc chỉ ghi Chế độ 1–4, chưa rõ phần trăm từng mức
                i == 1 && mask == 0x08 -> ClimateBody(ctx)
            }
        }
    }
    // 15/12/2026 (chủ dự án): trang quá dài ở màn ngang -> tách thành 3 thẻ, WideSub (Masonry) tự xếp hai cột; điện thoại vẫn xếp dọc
    @Composable fun rowOf(k: Triple<Int, Int, String>, sub: String, first: Boolean) {
        val (i, mask, title) = k
        if (!first) Divider()
        val on = S.blkBit(i, mask)
        SwitchRow(title, sub, on) {
            val ok = if (i == 1 && mask == 0x02 && it) S.setBlkNhieu(listOf(Triple(1, 0x02, 0x02), Triple(0, 0x80, 0x80)))   // điểm mù bật kèm xi nhan
                     else S.setBlk(i, mask, if (it) mask else 0)
            if (!ok) need(ctx)
        }
        if (on) panel(i, mask)
    }
    val half = (rows.size + 1) / 2
    Card {
        GroupTitle(Icons.Filled.DirectionsCar, "Đèn thích ứng môi trường", 16)
        Hint("Bật chức năng nào thì cài đặt của chức năng đó hiện ngay bên dưới.", 12)
        rows.take(half).forEach { (k, sub) -> rowOf(k, sub, false) }
    }
    if (rows.size > half) Card {
        rows.drop(half).forEachIndexed { n, (k, sub) -> rowOf(k, sub, n == 0) }
    }
    Card {
        T("Chào mừng", 15, FontWeight.Bold)
        SwitchRow("Chào mừng khi mở cửa lái chính", "Xe chưa nổ máy mà mở cửa lái: đèn chạy hiệu ứng chào mừng. Tắt máy: đèn chạy hiệu ứng tạm biệt (ngược với chào). Màu, độ sáng, kiểu chạy theo cài đặt Chào mừng.", S.blkBit(3, 0x08)) { val m = if (X.unlockWelcome) 0x28 else 0x08; if (!S.setBlk(3, m, if (it) 0x08 else 0)) need(ctx) } // firmware MG5: ghi kèm bit 5 = 0 để tắt hẳn "chào khi mở khóa" đã bỏ
        // 23/12/2026: chủ dự án bỏ "Chào mừng khi mở khóa xe" (khối 05 b4 bit 5). Hộp đang bật cái cũ thì S.boChaoMoKhoa tự chuyển về mở cửa lái.
    }
}

// Chế độ khí hậu đầy đủ (giải mã app SK Ambient Light 30/11/2026): khối 0A = phong cách | hướng 1 | hướng 2.
// Ghi: 2E 8D 04 0A kiểu h1 h2 ck. Phong cách 1 = Thay đổi chính (chỉ 2 đoạn bảng đồng hồ), 2 = Chính + phụ đồng bộ, 3 = Chính + phụ liền mạch (đủ 6 đoạn).
// Đoạn 0..7 nằm ở hướng 1 (bit bật = Thuận, hộp mới đọc ra 3F = cả 6 đoạn Thuận). Thứ tự và tên đoạn theo app gốc: 0..3 bốn cửa, 5 bảng đồng hồ trái, 4 bảng đồng hồ phải.
private val CLIM_SEGS = listOf(0 to "Cửa trước trái", 1 to "Cửa trước phải", 2 to "Cửa sau trái", 3 to "Cửa sau phải", 5 to "Bảng đồng hồ trái", 4 to "Bảng đồng hồ phải")

@Composable
private fun ClimateBody(ctx: Context) {
    S.blkVer.intValue          // vẽ lại khi chọn (lỗi 1.4.171: bấm không đổi trên màn hình)
    // Hộp CZH2-12 không trả lời câu hỏi khối 0A (thử 30/11/2026: trả 06,07,08,09,0D,03,9C nhưng không có 0A) mà vẫn nhận lệnh ghi.
    // Chờ 3 giây không có trả lời thì hiện cài đặt đã ghi lần trước trên máy này (chưa ghi thì mặc định: chưa chọn kiểu, 6 đoạn Thuận).
    val sp = ctx.getSharedPreferences("clim", Context.MODE_PRIVATE)
    val key = S.savedMac.uppercase()
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(key) { delay(3000); waited = true }
    val c = S.clim ?: if (waited) (sp.getString(key, null)?.split(",")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }?.toIntArray() ?: intArrayOf(0, 0x3F, 0)) else null
    val guess = S.clim == null && c != null
    fun put(st: Int, d1: Int, d2: Int) {
        if (!S.connected.value) { need(ctx); return }
        S.clim = intArrayOf(st, d1 and 0xFF, d2 and 0xFF); S.blkVer.intValue++
        sp.edit().putString(key, "$st,${d1 and 0xFF},${d2 and 0xFF}").apply()
        S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x0A, st and 7, d1 and 0xFF, d2 and 0xFF), 70, true)
        Notice.show(ctx, L.tr("Đã gửi cài đặt khí hậu xuống hộp"))
    }
    Column {
        T("Phong cách khí hậu", 13, FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        if (c == null) {
            Hint("Đang đọc cài đặt khí hậu từ hộp… Hộp không trả lời thì hộp này không có phần khí hậu.", 12); Spacer(Modifier.height(8.dp))
            OutlineBtn(L.tr("Đọc lại"), Modifier.fillMaxWidth()) { S.ble.send(Protocol.query(0x0A)) }
            // 1.4.170: hiện các khung hộp vừa gửi về để biết hộp trả lời gì (chụp màn hình gửi kỹ thuật)
            Spacer(Modifier.height(8.dp)); T("Hộp vừa gửi về:", 12, FontWeight.Bold, color = SubTxt)
            for (l in X.rxLog.take(8)) T(l, 11, color = SubTxt)
            return@Column
        }
        if (guess) Hint("Hộp này không gửi lại cài đặt khí hậu đang dùng, app hiện cài đặt đã chọn lần trước trên máy này. Chọn lại là app ghi xuống hộp.", 12)
        Spacer(Modifier.height(8.dp))
        // tên theo chủ dự án giải thích 30/11/2026: 1 = chỉ chạy vùng táp lô (hộp chính), 2 = chạy từ táp lô ra cánh cửa, 3 = liền mạch cả xe (chưa xác nhận)
        Hint("Bật chế độ này, khi chỉnh điều hòa: giảm nhiệt độ đèn chạy màu xanh, tăng nhiệt độ đèn chạy màu đỏ.", 12)
        Spacer(Modifier.height(6.dp))
        // 11/12/2026: đặt tên đúng như app SK Ambient Light cũ (anh Sơn gửi ảnh): 1 chỉ hộp chính, 2 hộp chính + hộp phụ ở cửa cùng chạy, 3 chạy nối tiếp như một dải
        val styles = listOf(1 to "Thay đổi chính", 2 to "Chính + phụ đồng bộ", 3 to "Chính + phụ liền mạch")
        for ((v, n) in styles) { Chip(n, c[0] == v, Modifier.fillMaxWidth(), 44.dp, 13) { put(v, c[1], c[2]) }; Spacer(Modifier.height(6.dp)) }
        Hint(when (c[0]) { 1 -> "Chỉ đèn hộp chính (táp lô) chạy, đèn cửa không chạy."; 2 -> "Đèn hộp chính và đèn các cửa cùng chạy."; 3 -> "Đèn chạy nối tiếp từ đoạn này sang đoạn kia như một dải dài; cần đúng số LED từng đoạn ở dưới."; else -> "Muốn đèn cửa chạy theo, chọn Chính + phụ đồng bộ hoặc liền mạch." }, 12)
        Kv("Hộp đang lưu", if (guess) "chưa đọc được" else "%02X %02X %02X".format(c[0], c[1], c[2]))
        Spacer(Modifier.height(14.dp))
        T("Cài đặt hướng khí hậu", 15, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        val segs = if (c[0] == 1) CLIM_SEGS.filter { it.first >= 4 } else CLIM_SEGS
        for ((i, name) in segs) {
            val fwd = (c[1] shr i) and 1 == 1
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                T(name, 14, modifier = Modifier.weight(1f))
                Chip("Thuận", fwd, Modifier.width(92.dp), 40.dp, 12) { put(c[0], c[1] or (1 shl i), c[2]) }
                Spacer(Modifier.width(8.dp))
                Chip("Ngược", !fwd, Modifier.width(92.dp), 40.dp, 12) { put(c[0], c[1] and (1 shl i).inv(), c[2]) }
            }
        }
        if (c[0] == 3) {
            Spacer(Modifier.height(14.dp))
            T("Số lượng LED", 15, FontWeight.Bold)
            // Số LED từng đoạn là khối 06 của hộp, dùng chung với Chào mừng liền mạch (chưa kiểm app cũ có dùng khối khác cho khí hậu không)
            Hint("Dùng chung với số LED của Chào mừng liền mạch. Đổi ở đây là đổi cả ở đó.", 12)
            for ((i, name) in CLIM_SEGS.sortedBy { if (it.first >= 4) 5 - it.first else it.first + 2 }) {
                val seg = if (i >= 4) 5 - i else i + 2      // đoạn khí hậu -> chỉ số S.leds (0 đồng hồ trái, 1 đồng hồ phải, 2..5 bốn cửa)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(name, 14, modifier = Modifier.weight(1f))
                    RepeatBtn(Icons.Filled.Remove, "Giảm số LED $name") { if (S.connected.value) S.setLed(seg, S.leds[seg] - 1) else need(ctx) }
                    T("${S.leds[seg]}", 16, FontWeight.ExtraBold, Pink, modifier = Modifier.width(52.dp), align = TextAlign.Center)
                    RepeatBtn(Icons.Filled.Add, "Tăng số LED $name") { if (S.connected.value) S.setLed(seg, S.leds[seg] + 1) else need(ctx) }
                }
            }
        }
        if (c[0] == 0) Hint("Hộp chưa đặt phong cách nào. Chọn một phong cách ở trên.", 12)
    }
}

// ===================== THÔNG TIN CHẨN ĐOÁN =====================
@Composable
fun DiagPage() {
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var asked by remember { mutableIntStateOf(0) }
    fun read() {
        if (!S.connected.value) { Notice.show(ctx, L.tr("Chưa kết nối hộp đèn.")); return }
        busy = true; asked++; X.readDiag()
    }
    var auto by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (S.connected.value) read() }      // mở trang là tự đọc
    LaunchedEffect(asked) { if (asked > 0) { delay(5000); busy = false } }   // hộp U-13 gửi trọn trang mất khoảng 3–4 giây
    // Đọc lại mỗi 6 giây để xem ACC, đèn xe, cảnh báo đang chạy thay đổi theo xe (chỉ dùng lệnh chẩn đoán có sẵn, không lệnh mới).
    LaunchedEffect(auto) { while (auto) { delay(6000); if (S.connected.value) { asked++; X.readDiag(keep = true) } } }
    BackRow(20, "Khu kiểm tra")
    Card {
        GroupTitle(Icons.Filled.Info, "Thông tin chẩn đoán", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Chỉ đọc. Thông tin do hộp gửi về, sao chép gửi cho kỹ thuật khi cần.", 12)
        Spacer(Modifier.height(10.dp))
        Kv("Kết nối", if (S.connected.value) (S.devName.value.ifEmpty { "Đã kết nối" }) else "Chưa kết nối")
        if (X.rfModel.isNotEmpty()) Kv("Mã điều khiển", X.rfModel)
        if (X.canModel.isNotEmpty()) Kv("Mã CAN", X.canModel)
        if (X.canModel.isNotEmpty() && S.connected.value) Kv("Phần mềm hộp", X.fwText())
        Kv("Phiên bản app", S.VER)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn(if (busy) "Đang đọc…" else "Đọc dữ liệu", Icons.Filled.Refresh, Pink, Modifier.weight(1f)) { read() }
            FillBtn("Sao chép", Icons.Filled.ContentCopy, Color(0xFFFE9700), Modifier.weight(1f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("diag", (listOf("SK Light ${S.VER} · ${S.devName.value}") + X.diag + listOf("--- khung thô ---") + X.diagRaw).joinToString("\n")))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
        }
        Spacer(Modifier.height(6.dp))
        SwitchRow("Tự đọc lại mỗi 6 giây", "Xem ACC, đèn xe và cảnh báo hộp đang chạy thay đổi khi thao tác trên xe. Hộp chụp trạng thái lúc được hỏi nên chậm vài giây.", auto) { auto = it }
        Spacer(Modifier.height(10.dp))
        if (X.diag.isNotEmpty()) X.diag.forEachIndexed { k, l -> T("${k + 1}. $l", 12, color = Txt) }
        else if (X.diagRaw.isNotEmpty()) T("Đã nhận ${X.diagRaw.size} khung nhưng chưa đọc được chữ. Bấm Sao chép để gửi.", 13, color = SubTxt)
        else if (busy) T("Đang chờ hộp trả lời…", 13, color = SubTxt)
        else if (asked > 0) T("Hộp không trả lời sau 3 giây. Có thể hộp này không hỗ trợ lệnh chẩn đoán, hoặc kết nối đang yếu. Thử đọc lại.", 13, color = SubTxt)
        else T("Chưa có dữ liệu.", 13, color = SubTxt)
    }
    X.ver.intValue; S.blkVer.intValue
    // ---- trạng thái kết nối (1.4.181, như thẻ "Trạng thái kết nối" của app gốc: Bluetooth, thời gian kết nối, cường độ tín hiệu) ----
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    Card {
        GroupTitle(Icons.Filled.BluetoothSearching, "Trạng thái kết nối", 16)
        Spacer(Modifier.height(6.dp))
        val btOn = try { (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager).adapter?.isEnabled == true } catch (_: Exception) { false }
        Kv("Bluetooth của máy", if (btOn) "Đang bật" else "Đang tắt")
        Kv("Trạng thái", S.conn.value)
        Kv("Tên hộp", S.devName.value.ifEmpty { "—" })
        Kv("ID hộp", S.savedMac.ifEmpty { "—" })
        val up = if (S.connected.value && S.ble.connAt > 0) (now - S.ble.connAt) / 1000 else -1
        Kv("Thời gian kết nối", if (up < 0) "—" else if (up >= 3600) "%d giờ %02d phút".format(up / 3600, up / 60 % 60) else "%d phút %02d giây".format(up / 60, up % 60))
        val r = S.rssi.intValue
        Kv("Cường độ tín hiệu", if (r == 0) "Chưa đo" else "$r dBm · " + L.tr(when { r >= -50 -> "Tín hiệu rất mạnh"; r >= -60 -> "Tín hiệu mạnh"; r >= -70 -> "Tín hiệu tốt"; r >= -80 -> "Tín hiệu bình thường"; else -> "Tín hiệu yếu" }))
        Spacer(Modifier.height(8.dp))
        OutlineBtn(L.tr("Đo sóng Bluetooth"), Modifier.fillMaxWidth()) {
            if (!S.connected.value) Notice.show(ctx, L.tr("Chưa kết nối hộp đèn.")) else if (!S.ble.readRssi()) Notice.show(ctx, L.tr("Máy chưa đo được sóng, thử lại sau."))
        }
        Hint("Sóng yếu (dưới −80 dBm) dễ làm rớt kết nối, chuyển hộp chậm: đặt màn hình / điện thoại gần hộp hơn hoặc đổi chỗ dây ăng-ten của hộp.", 11)
    }
    Card {
        GroupTitle(Icons.Filled.Tune, "Tổng quan hộp", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Lấy từ những gì app đã đọc được, không gửi lệnh mới.", 12)
        Spacer(Modifier.height(6.dp))
        for ((k, v) in X.overview()) Kv(k, v)
    }
    Card {
        GroupTitle(Icons.Filled.Send, "Báo cáo kỹ thuật", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Gộp tổng quan, chẩn đoán và các lần chụp trạng thái thành một bản để gửi.", 12)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn("Gửi", Icons.Filled.Send, Pink, Modifier.weight(1f)) {
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, X.report()) }
                ctx.startActivity(android.content.Intent.createChooser(i, "SK Light").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            FillBtn("Sao chép", Icons.Filled.ContentCopy, Color(0xFFFE9700), Modifier.weight(1f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("report", X.report()))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
        }
    }
}

// ===================== CHỌN LOẠI XE =====================
@Composable
fun CarModelPage() {
    val ctx = LocalContext.current
    X.ver.intValue
    var open by remember { mutableIntStateOf(-1) }       // hãng đang mở
    var ask by remember { mutableIntStateOf(-1) }        // (hãng << 8) | dòng đang hỏi xác nhận
    LaunchedEffect(Unit) { if (S.connected.value) X.readCars() }
    LaunchedEffect(X.carTick) { delay(1500); X.carLoading = false }      // hết 1,5 giây không có khung mới = xong, như app gốc
    BackRow(8, "Cài đặt nhà máy")
    Card {
        GroupTitle(Icons.Filled.DirectionsCar, "Chọn loại xe", 16)
        Spacer(Modifier.height(6.dp))
        Kv("Loại xe đang đặt", if (X.carCur < 0) "—" else X.carName(X.carCur))
        val series = X.cars.count { it.second == 0 }
        Kv("Danh sách", if (X.carLoading) "Đang đọc từ hộp…" else if (X.cars.isEmpty()) "Hộp chưa gửi danh sách" else "$series hãng, ${X.cars.size - series} dòng xe")
        Spacer(Modifier.height(4.dp))
        Hint("Danh sách này nằm trong hộp đang kết nối: mỗi loại hộp hỗ trợ một nhóm xe riêng. Hộp gửi tên tiếng Trung, app đổi sang tên quốc tế; tên nào còn chữ Trung thì bấm Sao chép gửi SK để bổ sung.", 12)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FillBtn("Đọc lại", Icons.Filled.Refresh, Pink, Modifier.weight(1f)) {
                if (!S.connected.value) Notice.show(ctx, L.tr("Chưa kết nối hộp đèn.")) else X.readCars()
            }
            FillBtn("Sao chép", Icons.Filled.ContentCopy, Color(0xFFFE9700), Modifier.weight(1f)) {
                val lines = X.cars.map { "${it.first}/${it.second}: ${it.third} = ${CarNames.tr(it.third)}" } + listOf("đang đặt: ${X.carCur}", "--- khung thô ---") + X.carRaw
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("cars", lines.joinToString("\n")))
                Notice.show(ctx, L.tr("Đã sao chép"))
            }
        }
    }
    val ids = X.cars.map { it.first }.distinct()
    if (ids.isNotEmpty()) Card {
        for ((n, sId) in ids.withIndex()) {
            if (n > 0) Divider()
            val name = X.cars.firstOrNull { it.first == sId && it.second == 0 }?.third?.ifEmpty { null }?.let { CarNames.tr(it) } ?: "Hãng $sId"
            val models = X.cars.filter { it.first == sId && it.second != 0 }
            val cur = X.carCur >= 0 && X.carCur shr 8 == sId
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable { if (models.isEmpty()) ask = sId shl 8 else open = if (open == sId) -1 else sId },
                verticalAlignment = Alignment.CenterVertically
            ) {
                T(name, 15, FontWeight.Bold, if (cur) Pink else Txt, Modifier.weight(1f))
                if (models.isNotEmpty()) Icon(if (open == sId) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = SubTxt, modifier = Modifier.size(22.dp))
                else if (cur) Icon(Icons.Filled.Check, null, tint = Pink, modifier = Modifier.size(20.dp))
            }
            if (open == sId) for (m in models) {
                val on = X.carCur == (sId shl 8) or m.second
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { ask = (sId shl 8) or m.second }.padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    T(if (m.third.isEmpty()) "Dòng ${m.second}" else CarNames.tr(m.third), 14, if (on) FontWeight.Bold else FontWeight.Normal, if (on) Pink else Txt, Modifier.weight(1f))
                    if (on) Icon(Icons.Filled.Check, null, tint = Pink, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    if (ask >= 0) AlertDialog(
        onDismissRequest = { ask = -1 },
        title = { Text(L.tr("Đặt loại xe?")) },
        text = { Text(X.carName(ask)) },
        confirmButton = { TextButton({ val k = ask; ask = -1; X.setCar(k shr 8, k and 0xFF) }) { Text(L.tr("Đặt")) } },
        dismissButton = { TextButton({ ask = -1 }) { Text(L.tr("Hủy")) } }
    )
}

// ===================== GIỌNG NÓI CỦA HỘP =====================
/** Cài đặt mô-đun giọng nói cắm trong hộp điều khiển: giọng nữ / nam, im lặng / thông báo chi tiết. */
@Composable
fun BoxVoiceCard() {
    val ctx = LocalContext.current
    X.ver.intValue
    LaunchedEffect(Unit) { if (S.p07 == null && S.connected.value) S.ble.send(Protocol.query(0x07)) }
    val known = S.p07 != null
    Card {
        GroupTitle(Icons.Filled.RecordVoiceOver, "Bạn đồng hành giọng nói", 16)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((male, face, label) in listOf(Triple(false, "👩", "Giọng nữ tiêu chuẩn"), Triple(true, "👨", "Giọng nam tiêu chuẩn"))) {
                val on = known && X.voiceBit(0x02) == male
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(Theme.r(10))).background(if (on) tint(0.1f) else ChipBg)
                        .border(if (on) 2.dp else 1.dp, if (on) Pink else Bd, RoundedCornerShape(Theme.r(10)))
                        .clickable { if (!X.setVoiceBit(0x02, male)) need(ctx) }.padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(face, fontSize = 30.sp)
                    Spacer(Modifier.height(4.dp))
                    T(label, 13, if (on) FontWeight.Bold else FontWeight.SemiBold, if (on) Pink else SubTxt, align = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Divider(14.dp, 12.dp)
        GroupTitle(Icons.Filled.VolumeUp, "Phương thức thông báo", 16)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Chip("Im lặng", known && !X.voiceBit(0x01), Modifier.weight(1f), 44.dp, 13) { if (!X.setVoiceBit(0x01, false)) need(ctx) }
            Chip("Thông báo chi tiết", known && X.voiceBit(0x01), Modifier.weight(1f), 44.dp, 13) { if (!X.setVoiceBit(0x01, true)) need(ctx) }
        }
        Spacer(Modifier.height(8.dp))
        T(if (!known) "Chưa đọc được cài đặt giọng nói từ hộp."
          else if (X.voiceBit(0x01)) "Thông báo chi tiết: thiết bị sẽ thông báo phản hồi và gợi ý trạng thái."
          else "Im lặng: thiết bị làm theo lệnh nhưng không nói lại.", 12, color = SubTxt)
    }
}
