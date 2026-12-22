package vn.sklight.app

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ghi lịch sử xe (22/12/2026, yêu cầu chủ dự án): từ lúc bấm Bắt đầu đến lúc Dừng, ghi mọi thay đổi xe gửi về hộp và lệnh hộp ra cho đèn, rồi gửi file.
 * Firmware MG5 v6a (fwGen >= 5): app hỏi 9C D1 thay 9C 01 -> hộp không ngủ, Bluetooth luôn phát (đèn vẫn tắt) và trả thêm khung chẩn đoán có dấu 'D' (0x44).
 * Hộp tự ngủ lại 10 phút sau lần hỏi cuối; bấm Dừng thì app gửi 9C D0 để hộp ngủ như thường. Firmware cũ hơn vẫn ghi được, chỉ mất đoạn hộp ngủ.
 */
object GhiXe {
    var on by mutableStateOf(false)
        private set
    var count by mutableIntStateOf(0)
        private set
    val recent = mutableStateListOf<String>()
    private const val MAX_LINES = 20000
    private const val MAX_MS = 60 * 60_000L          // hộp thức suốt lúc ghi: tự dừng sau 60 phút để không hao ắc quy
    private val tf = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private var t0 = 0L
    private var file: File? = null
    private var st: IntArray? = null
    private var dg: IntArray? = null
    private var conn = false
    private var beatAt = 0L
    private var rxAt = 0L            // lần cuối nhận khung của hộp: Android chỉ báo mất kết nối sau khoảng 20 giây, nên tự báo hộp im sớm hơn
    private var silent = false
    private var whyAsk = 0           // v6b: số lần còn hỏi "lần trước hộp dừng vì sao" (9C D2) sau mỗi lần nối
    private val h = android.os.Handler(android.os.Looper.getMainLooper())

    val stayAwake get() = X.fwGen >= 5
    /** Tham số câu hỏi 9C của vòng đọc nền. */
    fun askParam(): Int {
        if (!on || !stayAwake) return 0x01
        if (X.fwGen >= 6 && whyAsk > 0) { whyAsk--; return 0xD2 }
        return 0xD1
    }

    fun path(c: Context) = File(File(c.cacheDir, "update").apply { mkdirs() }, "ghi-lich-su-xe.txt")
    fun hasFile(c: Context) = path(c).let { it.exists() && it.length() > 0 }

    fun start(c: Context) {
        if (on) return
        val f = path(c)
        try {
            f.writeText("SK Light ${S.VER}, ghi lịch sử xe ${SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(Date())}\n" +
                "Hộp ${S.devName.value} · ${X.fwText()} · Mã CAN ${X.canModel} · Xe ${if (X.carCur >= 0) X.carName(X.carCur) else "chưa đọc"}\n" +
                (if (stayAwake) "Hộp được giữ thức trong lúc ghi\n" else "Hộp chưa có chế độ đọc lỗi: lúc hộp ngủ sẽ mất dữ liệu\n"))
        } catch (_: Exception) { return }
        file = f; st = null; dg = null; conn = S.connected.value; count = 0; recent.clear()
        t0 = System.currentTimeMillis(); beatAt = t0; rxAt = t0; silent = false; whyAsk = 8; on = true
        add("BẮT ĐẦU GHI")
        h.removeCallbacks(tick); h.post(tick)
    }

    fun stop() {
        if (!on) return
        add("DỪNG GHI"); on = false; h.removeCallbacks(tick)
        if (stayAwake && S.connected.value) { S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0xD0)) }      // không dùng key 90: câu hỏi 9C kế tiếp sẽ thay mất gói này
    }

    fun mark(s: String) { if (on) add("## $s") }

    private val tick = object : Runnable {
        override fun run() {
            if (!on) return
            val now = System.currentTimeMillis()
            val c = S.connected.value
            if (c != conn) { conn = c; if (c) whyAsk = 8; add(if (c) "Bluetooth nối lại" else "MẤT Bluetooth") }
            if (!silent && now - rxAt >= 3000) { silent = true; add("HỘP NGỪNG TRẢ LỜI, gói cuối lúc " + tf.format(Date(rxAt)) + raw()) }
            if (now - beatAt >= 30_000) { beatAt = now; add("còn ghi" + (if (silent) ", hộp không trả lời ${(now - rxAt) / 1000} giây, trạng thái cũ: " else ", ") + (st?.let { car(it) } ?: "chưa có dữ liệu xe") + raw()) }
            if (now - t0 >= MAX_MS || count >= MAX_LINES) { add("Tự dừng: đủ 60 phút hoặc đầy"); stop(); return }
            h.postDelayed(this, 500)
        }
    }

    private fun add(s: String) {
        val l = tf.format(Date()) + "  " + s
        try { file?.appendText(l + "\n") } catch (_: Exception) {}
        count++; recent.add(0, l); while (recent.size > 30) recent.removeAt(recent.size - 1)
    }

    /** Có khung từ hộp. Nếu vừa im thì ghi mốc hộp trả lời lại. */
    private fun seen() {
        rxAt = System.currentTimeMillis()
        if (silent) { silent = false; add("HỘP TRẢ LỜI LẠI") }
    }

    private fun hx(v: IntArray?) = v?.joinToString(" ") { "%02X".format(it) } ?: "-"
    private fun raw() = "  [" + hx(st) + " | " + hx(dg) + "]"
    private fun yn(b: Boolean, a: String, z: String) = if (b) a else z
    private val DOOR = listOf("cửa lái", "cửa phụ trước", "cửa sau 1", "cửa sau 2")
    private fun greet(p: IntArray) = when { p[17] and 8 != 0 -> "chào khi mở cửa lái"; p[17] and 0x20 != 0 -> "chào khi mở khóa"; else -> "không bật chào riêng" }
    private fun car(p: IntArray) = yn(p[2] and 0x80 != 0, "máy bật", "máy tắt") + ", " + greet(p) + ", đèn đang chạy: " + MODS.getOrElse(p[10] and 0x3F) { "?" }

    /** 20 ô trạng thái (CarLive.on). */
    fun onStatus(p: IntArray) {
        if (!on || p.size < 20) return
        seen()
        val o = st; st = p.copyOf()
        if (o == null) { add("Trạng thái đầu: " + car(p) + raw()); return }
        val e = ArrayList<String>()
        if ((o[2] xor p[2]) and 0x80 != 0) e.add(yn(p[2] and 0x80 != 0, "MÁY BẬT", "MÁY TẮT"))
        for (i in 0..3) if ((o[5] xor p[5]) and (1 shl i) != 0) e.add(yn(p[5] and (1 shl i) != 0, "MỞ ", "ĐÓNG ") + DOOR[i])
        if (o[10] and 0x3F != p[10] and 0x3F) e.add("LỆNH ĐÈN: " + MODS.getOrElse(p[10] and 0x3F) { "?" })
        if ((o[2] xor p[2]) and 3 != 0) e.add("cờ chào ${p[2] and 3}")
        if ((14..19).any { o[it] != p[it] }) e.add("CÀI ĐẶT ĐỔI: " + greet(p))
        if ((o[3] > 0) != (p[3] > 0)) e.add(yn(p[3] > 0, "xe chạy", "xe dừng"))
        if ((o[6] xor p[6]) and 15 != 0) e.add("số ${p[6] and 15}")
        if (e.isNotEmpty()) add(e.joinToString("; ") + raw())
    }

    /** Khung chẩn đoán v6a (d nguyên khung 25 byte): 8 cờ xe thô, 9 cờ trong, 10-11 cửa sổ, 12-13 pha, 14-16 đồng hồ 10 ms, 17 số lần khởi động, 18 điện chip đèn, 19 S3, 20 vùng, 21 sáng, 22 giữ thức, 23 khóa nhớ. */
    fun onDiag(d: ByteArray) {
        if (!on || d.size < 24) return
        seen()
        if (d[7].toInt() == 2) { whyAsk = 0; add(why(IntArray(16) { d[8 + it].toInt() and 0xFF })); return }
        val v = IntArray(16) { d[8 + it].toInt() and 0xFF }
        val o = dg; dg = v
        fun up(x: IntArray) = x[6] or (x[7] shl 8) or (x[8] shl 16)
        if (o == null) { add("Hộp đang " + yn(v[0] and 0x10 != 0, "khóa xe", "không khóa") + ", chạy được ${up(v) / 100} giây" + raw()); return }
        val e = ArrayList<String>()
        if (v[9] != o[9]) e.add("HỘP TỰ KHỞI ĐỘNG LẠI")
        if ((o[0] xor v[0]) and 0x10 != 0) e.add(yn(v[0] and 0x10 != 0, "KHÓA XE", "MỞ KHÓA"))
        if ((o[0] xor v[0]) and 1 != 0) e.add(yn(v[0] and 1 != 0, "mở cốp", "đóng cốp"))
        if ((o[1] xor v[1]) and 0x1F != 0) e.add("cờ hộp %02X".format(v[1]))
        val w0 = o[2] or (o[3] shl 8); val w1 = v[2] or (v[3] shl 8)
        if ((w0 > 0) != (w1 > 0) || w1 > w0) e.add(yn(w1 > 0, "bắt đầu giữ điện để chào ${w1 / 100} giây", "hết giờ chào"))
        if (((o[4] or o[5]) > 0) != ((v[4] or v[5]) > 0)) e.add(yn((v[4] or v[5]) > 0, "BẮT ĐẦU CHÀO", "xong lượt chào"))
        if (o[10] != v[10]) e.add(yn(v[10] != 0, "cấp điện chip đèn", "cắt điện chip đèn"))
        if ((o[11] xor v[11]) and 4 != 0) e.add(yn(v[11] and 4 != 0, "chip đèn sẵn sàng", "chip đèn chưa sẵn sàng"))
        if ((o[12] != 0 && o[13] != 0) != (v[12] != 0 && v[13] != 0) && (o[4] or o[5] or v[4] or v[5]) != 0) e.add("độ sáng gửi đèn ${v[13]}, vùng %02X".format(v[12]))
        if (e.isNotEmpty()) add(e.joinToString("; ") + raw())
    }

    /** v6b, trả lời 9C D2: lý do hộp dừng ở lần chạy trước (bố cục: can-tools/mg5v4/build_v6b.py). Thời gian đơn vị 160 ms từ lúc hộp khởi động. */
    private fun why(v: IntArray): String {
        fun w(i: Int) = v[i] or (v[i + 1] shl 8)
        fun s(i: Int) = "%.1f giây".format(Locale.US, w(i) * 0.16)
        fun a(i: Int) = "0x%08X".format(0x08000000 + w(i) * 2)
        val csr = listOf(2 to "chân reset", 3 to "cấp nguồn", 4 to "phần mềm", 5 to "watchdog riêng", 6 to "watchdog", 7 to "nguồn thấp").filter { v[0] and (1 shl it.first) != 0 }.joinToString(", ") { it.second }
        val t = when (v[1]) {
            0xFF -> "bộ nhớ tạm đã bị xóa"
            2 -> "phần mềm lỗi tại ${a(2)}, gọi từ ${a(4)}, lúc ${s(6)}"
            3 -> "phần mềm bị treo tại ${a(2)}, gọi từ ${a(4)}, lúc ${s(6)}"
            4 -> "có lỗi đường CAN lúc ${s(6)}"
            else -> "không ghi nhận lỗi"
        }
        return "LẦN CHẠY TRƯỚC: $t" + (if (v[1] == 0xFF) "" else "; chạy tới ${s(14)}" + (if (w(8) != 0) "; cắt điện chip đèn lúc ${s(10)} từ ${a(8)}" else "") + (if (w(12) != 0) "; vào ngủ lúc ${s(12)}" else "")) +
            "; cờ khởi động: ${csr.ifEmpty { "không có" }}  [" + hx(v) + "]"
    }

    fun share(ctx: Context) {
        try {
            val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".update", path(ctx))
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(i, L.tr("Gửi file lịch sử xe")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { Notice.show(ctx, L.tr("Không gửi được file.")) }
    }
}

@Composable
fun GhiXePage() {
    val ctx = LocalContext.current
    X.ver.intValue
    BackRow(20, "Khu kiểm tra")
    Card {
        GroupTitle(Icons.Filled.Receipt, "Ghi lịch sử xe", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Bấm Bắt đầu ghi, mang điện thoại theo người và làm như bình thường: tắt máy, khóa xe, chờ, mở khóa, mở cửa. Xong thì Dừng ghi rồi gửi file.", 12)
        Spacer(Modifier.height(8.dp))
        if (GhiXe.on) FillBtn("Dừng ghi", Icons.Filled.Receipt, Color(0xFFF44336), Modifier.fillMaxWidth()) { GhiXe.stop() }
        else FillBtn("Bắt đầu ghi", Icons.Filled.Refresh, Pink, Modifier.fillMaxWidth()) {
            if (!S.connected.value) Notice.show(ctx, L.tr("Chưa kết nối hộp đèn.")) else GhiXe.start(ctx)
        }
        Spacer(Modifier.height(8.dp))
        if (!GhiXe.stayAwake) T(if (X.sup == null) "Chưa đọc được phần mềm hộp. Cần SK MG5 v6a để hộp luôn thức trong lúc ghi." else "Phần mềm hộp này chưa có chế độ đọc lỗi (cần SK MG5 v6a). Vẫn ghi được, nhưng mất đoạn hộp ngủ sau khi khóa xe.", 12, color = SubTxt)
        else T("Trong lúc ghi, hộp luôn thức và phát Bluetooth, đèn vẫn tắt. Tự dừng sau 60 phút để không hao ắc quy.", 12, color = SubTxt)
        Spacer(Modifier.height(6.dp))
        Kv("Trạng thái", if (GhiXe.on) "Đang ghi, ${GhiXe.count} dòng" else "Chưa ghi")
        if (GhiXe.on) {
            Spacer(Modifier.height(8.dp))
            T("Bấm khi nhìn thấy đèn:", 13, FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlineBtn("Đèn vừa sáng", Modifier.weight(1f)) { GhiXe.mark("NGƯỜI DÙNG THẤY ĐÈN SÁNG") }
                OutlineBtn("Đèn không sáng", Modifier.weight(1f)) { GhiXe.mark("NGƯỜI DÙNG THẤY ĐÈN KHÔNG SÁNG") }
            }
        }
        if (!GhiXe.on && GhiXe.hasFile(ctx)) {
            Spacer(Modifier.height(8.dp))
            FillBtn("Gửi file lịch sử xe", Icons.Filled.Share, Color(0xFF0068FF), Modifier.fillMaxWidth()) { GhiXe.share(ctx) }
        }
    }
    if (GhiXe.recent.isNotEmpty()) Card {
        T("Mới nhất", 15, FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        for (l in GhiXe.recent) T(l.substringBefore("  ["), 11, color = SubTxt)
    }
}
