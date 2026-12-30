package vn.sklight.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Báo có firmware CAN mới cho hộp đang nối (21/12/2026). Danh sách firmware đặt ở tệp fw.json trên GitHub Releases (thẻ can-fw),
 * mẫu và cách phát hành xem docs/can-fw/README.md. App chỉ TẢI tệp .upg (bắt buộc đúng sha256) rồi mở trang Nâng cấp phần mềm
 * với tệp đã nạp sẵn; người dùng vẫn phải bấm Bắt đầu nâng cấp và qua đủ các bước xác nhận cũ (radar, cảnh báo). Không tự nạp.
 *
 * Chọn đúng hộp: hộp nhận cả tệp sai dòng, nên app tự lọc theo Mã CAN hộp báo (khớp đúng chuỗi hoặc khớp đầu chuỗi),
 * và mục có "sk": true chỉ hiện cho hộp đang chạy firmware SK (trả lời 9C có dấu 0x4D), để không đưa firmware MG5 vào hộp nguyên bản.
 * Firmware không đổi tên phiên bản giữa các bản dựng, nên app nhớ bản dựng đã nạp theo MAC hộp: nạp xong mà tệp trùng sha256 với một mục
 * trong fw.json thì ghi lại số bản dựng. Hộp chưa rõ bản (nạp bằng máy tính, nạp ở xưởng) thì vẫn báo; bấm "Hộp đã có bản này" để tắt.
 */
object FwUpdate {
    private const val INFO_URL = "https://github.com/langtucute9x-create/sk-light-app/releases/download/can-fw/fw.json"
    private const val MAX = 4 * 1024 * 1024
    private val main = Handler(Looper.getMainLooper())

    class Fw(val id: String, val name: String, val build: Int, val model: String, val prefix: Boolean, val sk: Boolean,
             val notes: String, val url: String, val sha: String, val size: Long, val minApp: Int, val gen: Int = 0)

    @Volatile private var list: List<Fw> = emptyList()
    val offer = mutableStateOf<Fw?>(null)
    val showDialog = mutableStateOf(false)
    val progress = mutableIntStateOf(-1)          // -1 chưa tải, 0..100 đang tải
    val msg = mutableStateOf("")
    val checking = mutableStateOf(false)
    /** Bản đang nằm trong Iap (tải từ máy chủ), để ghi nhận khi nạp xong. */
    var loaded: Fw? = null; private set

    private fun sp() = SA.app.getSharedPreferences("sklight_fw", Context.MODE_PRIVATE)

    /** Bản dựng đã biết của hộp (0 = chưa rõ). */
    fun known(mac: String) = if (mac.isEmpty()) 0 else sp().getInt("b_$mac", 0)

    private fun parse(txt: String): List<Fw> {
        val a = JSONObject(txt).getJSONArray("firmwares")
        return (0 until a.length()).mapNotNull { k ->
            val o = a.optJSONObject(k) ?: return@mapNotNull null
            val f = Fw(o.optString("id"), o.optString("name"), o.optInt("build"), o.optString("model").trim(), o.optString("match", "exact") == "prefix",
                o.optBoolean("sk", false), o.optString("notes"), o.optString("url"), o.optString("sha256").lowercase(), o.optLong("size"), o.optInt("minApp", 0),
                o.optInt("gen", 0).let { g -> if (g > 0 || !o.optBoolean("sk", false)) g else Upg.genOf(o.optString("name"), X.GEN_NAME) })
            // mục thiếu thông tin bắt buộc thì bỏ, không đoán
            if (f.id.isEmpty() || f.build <= 0 || f.model.isEmpty() || !f.url.startsWith("https://") || f.sha.length != 64) null else f
        }
    }

    init { try { sp().getString("json", null)?.let { list = parse(it) } } catch (_: Exception) {} }

    /** Tải lại fw.json. Tự động: tối đa 6 giờ một lần. */
    fun fetch(manual: Boolean = false) {
        if (checking.value) return
        if (!manual && System.currentTimeMillis() - sp().getLong("last", 0L) < 6L * 3600 * 1000) { evaluate(); return }
        checking.value = true
        Thread {
            var err = ""
            try {
                val u = URL(INFO_URL).openConnection() as HttpURLConnection
                u.connectTimeout = 8000; u.readTimeout = 8000
                val code = u.responseCode
                // 22/12/2026: chưa tạo release can-fw thì GitHub trả 404 -> coi là danh sách rỗng, không phải mất mạng
                val txt = when (code) {
                    200 -> u.inputStream.bufferedReader().use { it.readText() }
                    404 -> "{\"firmwares\":[]}"
                    else -> { err = "Máy chủ firmware đang lỗi (HTTP $code). Thử lại sau."; null }
                }
                if (txt != null) {
                    val l = try { parse(txt) } catch (_: Exception) { err = "Danh sách firmware trên máy chủ bị lỗi."; null }
                    if (l != null) { list = l; sp().edit().putString("json", txt).putLong("last", System.currentTimeMillis()).apply() }
                }
            } catch (e: java.io.IOException) { err = "Không kiểm tra được firmware (cần có mạng)." }
            catch (e: Exception) { err = "Không kiểm tra được firmware (${e.message ?: "lỗi"})." }
            main.post {
                checking.value = false
                evaluate()
                if (manual) Notice.show(SA.app, L.tr(when {
                    err.isNotEmpty() -> err
                    offer.value != null -> "Có firmware CAN mới cho hộp này."
                    X.canModel.isEmpty() -> "Chưa đọc được Mã CAN của hộp. Nối hộp rồi thử lại."
                    else -> "Chưa có firmware CAN mới cho hộp này."
                }))
            }
        }.start()
    }

    private fun fits(f: Fw): Boolean {
        val m = X.canModel.trim()
        if (m.isEmpty()) return false
        if (if (f.prefix) !m.startsWith(f.model, true) else !m.equals(f.model, true)) return false
        if (f.sk && !X.skSig) return false
        return f.minApp <= appCode
    }

    @Suppress("DEPRECATION")
    private val appCode: Int by lazy {
        try { val pi = SA.app.packageManager.getPackageInfo(SA.app.packageName, 0); if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode } catch (_: Exception) { 0 }
    }

    /** Chọn bản mới nhất hợp hộp đang nối. Gọi khi nối hộp, khi biết Mã CAN / trả lời 9C, khi tải xong fw.json. */
    fun evaluate() {
        val mac = X.mac
        if (!S.connected.value || mac.isEmpty() || S.commonBox() || Iap.busy) { if (!Iap.busy) offer.value = null; return }
        val have = known(mac); val skip = sp().getInt("s_$mac", 0)
        val best = list.filter { fits(it) && !Upg.boxHas(have, it.build, X.fwGen, it.gen) }.maxByOrNull { it.build }
        offer.value = if (best != null && best.build != skip) best else null
        if (offer.value == null) showDialog.value = false
    }

    /** Hộp đã chạy bản này (nạp ở nơi khác): nhớ lại, không báo nữa. */
    fun markHave() { val f = offer.value ?: return; val mac = X.mac; if (mac.isNotEmpty()) sp().edit().putInt("b_$mac", f.build).apply(); offer.value = null; showDialog.value = false }
    fun skip() { val f = offer.value ?: return; val mac = X.mac; if (mac.isNotEmpty()) sp().edit().putInt("s_$mac", f.build).apply(); offer.value = null; showDialog.value = false }

    /** Tải .upg, kiểm sha256, nạp sẵn vào trang Nâng cấp. Không bắt đầu nạp. */
    fun download() {
        val f = offer.value ?: return
        if (progress.intValue in 0..100 || Iap.busy) return
        // thử máy thật 23/12/2026: chưa kích hoạt thì tải xong bị đẩy về màn Kích hoạt mà không báo gì -> báo lý do ngay, không tải
        if (!Upg.canOpenFlash(S.connected.value, Act.ok.value, S.dev.value)) { msg.value = L.tr("Hộp chưa kích hoạt nên chưa mở được trang nạp. Nhập mã kích hoạt trước rồi bấm lại."); return }
        progress.intValue = 0; msg.value = ""
        Thread {
            var data: ByteArray? = null; var err = ""
            try {
                val u = URL(f.url).openConnection() as HttpURLConnection
                u.connectTimeout = 10000; u.readTimeout = 20000
                if (u.responseCode != 200) throw Exception("HTTP ${u.responseCode}")
                val total = if (u.contentLengthLong > 0) u.contentLengthLong else f.size
                val out = java.io.ByteArrayOutputStream(); val md = MessageDigest.getInstance("SHA-256")
                var lastP = -1
                u.inputStream.use { ins ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = ins.read(buf); if (n < 0) break
                        out.write(buf, 0, n); md.update(buf, 0, n)
                        if (out.size() > MAX) throw Exception("tệp quá lớn")
                        if (total > 0) { val p = (out.size() * 100L / total).toInt().coerceIn(0, 100); if (p != lastP) { lastP = p; main.post { progress.intValue = p } } }
                    }
                }
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                if (hex != f.sha) throw Exception("tệp tải về không khớp mã kiểm tra")
                if (out.size() <= 1024) throw Exception("tệp quá nhỏ")
                data = out.toByteArray()
            } catch (e: Exception) { err = e.message ?: "lỗi" }
            main.post {
                progress.intValue = -1
                val d = data
                if (d == null) { msg.value = "Tải không được ($err). Kiểm tra mạng rồi thử lại."; return@post }
                if (Iap.busy) { msg.value = "Hộp đang nạp, chờ xong rồi thử lại."; return@post }
                Iap.setFile(f.id + ".upg", d); loaded = f
                showDialog.value = false
                S.subPage.intValue = 17      // trang Nâng cấp phần mềm: người dùng tự bấm Bắt đầu
                Notice.show(SA.app, L.tr("Đã tải firmware. Đỗ xe, giữ máy, rồi bấm Bắt đầu nâng cấp."))
            }
        }.start()
    }

    /** Iap báo nạp xong: tệp vừa nạp trùng sha với một mục fw.json đúng hộp thì nhớ số bản dựng. Gọi trên luồng chính. */
    fun onFlashed(sha: String) {
        val mac = X.mac; if (mac.isEmpty() || sha.isEmpty()) return
        val f = list.firstOrNull { it.sha == sha } ?: loaded?.takeIf { it.sha == sha } ?: return
        sp().edit().putInt("b_$mac", maxOf(f.build, known(mac))).remove("s_$mac").apply()
        loaded = null; offer.value = null
    }
}

/** Thanh mỏng báo có firmware CAN mới. Ẩn khi xe chạy, đang nạp, hay đang ở trang Nâng cấp. */
@Composable
fun FwBanner(modifier: Modifier = Modifier) {
    val conn = S.connected.value; val model = X.canModel; val v = X.ver.intValue
    LaunchedEffect(conn, model, v) { if (conn && model.isNotEmpty()) FwUpdate.fetch() else FwUpdate.evaluate() }
    val f = FwUpdate.offer.value ?: return
    if (S.speedKmh.floatValue >= 3f || S.alertKind.intValue != 0 || Iap.busy || S.subPage.intValue == 17) return
    Row(
        modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(Theme.r(8))).background(Pink).clickable { FwUpdate.showDialog.value = true }.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Memory, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        val p = FwUpdate.progress.intValue
        T(if (p in 0..100) "Đang tải firmware ${f.name}… $p%" else "Có firmware CAN mới ${f.name}. Chạm để cập nhật", 12, FontWeight.Bold, Color.White, Modifier.weight(1f))
    }
}

@Composable
fun FwDialog() {
    val f = FwUpdate.offer.value ?: return
    if (!FwUpdate.showDialog.value) return
    val p = FwUpdate.progress.intValue
    val have = FwUpdate.known(X.mac)
    val moving = S.speedKmh.floatValue >= 3f
    AlertDialog(
        onDismissRequest = { FwUpdate.showDialog.value = false },
        title = { T("Firmware CAN mới: ${f.name}", 16, FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T("Mã CAN hộp: ${X.canModel}", 12, color = Grey)
                T(if (have > 0) "Hộp đang chạy bản dựng $have, bản mới là ${f.build}." else if (X.fwGen > 0) "Hộp đang chạy ${X.fwText()}." else "App chưa biết hộp đang chạy bản nào. Nếu hộp đã nạp bản này rồi thì bấm \"Hộp đã có bản này\".", 12, color = Grey)
                if (f.notes.isNotBlank()) T(f.notes, 13)
                T("Nạp mất khoảng 3 phút. Đỗ xe, giữ máy xe, giữ app mở và không ngắt Bluetooth đến khi xong.", 12, FontWeight.SemiBold, Pink)
                if (moving) T("Xe đang chạy: dừng xe rồi mới cập nhật.", 13, FontWeight.Bold, Pink)
                if (p in 0..100) { T("Đang tải… $p%", 13, FontWeight.Bold, Pink); SkProgress(p / 100f) }
                if (FwUpdate.msg.value.isNotEmpty()) T(FwUpdate.msg.value, 12, color = Pink)
                Row {
                    TextButton(onClick = { FwUpdate.markHave() }) { T("Hộp đã có bản này", 12, color = Grey) }
                    TextButton(onClick = { FwUpdate.skip() }) { T("Bỏ qua bản này", 12, color = Grey) }
                }
            }
        },
        confirmButton = {
            if (p in 0..100) TextButton(onClick = {}) { T("Đang tải…", 14, FontWeight.Bold, Grey) }
            else TextButton(onClick = { if (!moving) FwUpdate.download() }) { T("Tải và mở trang nạp", 14, FontWeight.Bold, if (moving) Grey else Pink) }
        },
        dismissButton = { TextButton(onClick = { FwUpdate.showDialog.value = false }) { T("Để sau", 14, FontWeight.Bold) } }
    )
}
