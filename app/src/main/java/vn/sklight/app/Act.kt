package vn.sklight.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

// ===================== KÍCH HOẠT APP + BẢO HÀNH: THEO HỘP ĐÈN (Lệnh 433 SK Core, chốt 24/11/2026) =====================
// Mã nhận biết hộp = địa chỉ Bluetooth của hộp tổng (S.savedMac). Hộp đã kích hoạt thì MỌI máy nối vào đều dùng được, không nhập mã.
// Nối hộp: hỏi SK Core (check_box). Máy này đã từng thấy hộp được kích hoạt (lưu ở prefs "act", khóa "box:<MAC>") thì mở luôn kể cả không có mạng.
// Chưa từng thấy: BẮT BUỘC có mạng ở lần nối đầu tiên (chủ dự án chọn), chưa hỏi được thì khóa điều khiển và báo cần mạng.
// Lệnh 434 (chốt 24/11/2026): thợ nhập mã 4 chữ là GẮN MÃ vào hộp ngay (ngày bảo hành tính từ lúc gắn), chưa cần thông tin khách.
// Thông tin khách (số điện thoại, biển số, dòng xe, đời xe, đơn vị lắp đặt) khai sau bằng set_customer — bắt buộc để có hồ sơ bảo hành,
// nhưng không khóa điều khiển. Hộp còn thiếu hồ sơ thì thẻ Bảo hành nhắc ở mọi máy nối vào hộp.
// Lệnh 724 (chốt 30/12/2026): tem 6 ký tự (tem cũ 4 ký tự gõ thêm 00 ở đầu). Nhập mã xong được bỏ qua bảng thông tin khách 5 lần,
// tính chung mọi máy dùng mã đó; hết 5 lần thì phải điền mới điều khiển được. Luật nằm ở ActRule.kt, ở đây chỉ nối mạng và lưu.
// Mã đại lý kiểu mới: 30 phút mỗi lần nhập, đếm bằng đồng hồ chạy liên tục của máy. Mọi lần gọi gửi flow = 2.
// App không biết và không hiện giới hạn: chỉ hỏi SK Core. Cổng: POST /api/public/sk-light-activation.
object Act {
    private const val URL_ACT = "https://core.sklight.vn/api/public/sk-light-activation"
    const val HOTLINE = "0868055555"
    private val main = Handler(Looper.getMainLooper())

    val code = mutableStateOf("")             // mã kích hoạt đang dùng cho hộp đang nối (lưu trên máy từ 1.4.115; hộp kích hoạt trước đó thì trống)
    private fun codeKey(mac: String) = "code_" + mac.uppercase()
    val ok = mutableStateOf(false)            // hộp đang nối đã kích hoạt (được điều khiển)
    val at = mutableStateOf("")               // ngày kích hoạt của hộp đang nối, yyyy-MM-dd
    val until = mutableStateOf("")            // ngày hết bảo hành, yyyy-MM-dd
    val needCust = mutableStateOf(false)      // hộp đã gắn mã nhưng chưa có thông tin khách (hồ sơ bảo hành)
    val busy = mutableStateOf(false)
    /** Lệnh 435: tên người dùng mã đại lý / VIP đã nhập trên máy này; rỗng nếu không dùng mã đại lý. Có mã thì dùng app ngay, không cần kích hoạt theo hộp, không hồ sơ bảo hành. */
    val master = mutableStateOf("")
    val masterUntil = mutableStateOf("")      // ngày hết hạn của mã đại lý (yyyy-MM-dd), rỗng = không hết hạn
    private var masterCode = ""
    /** Hộp đang nối đang ở bước nào (xem ActRule). ok = true khi OPEN, OPEN_REMIND hoặc ASK_INFO. */
    val gate = mutableStateOf(Gate.OPEN)
    val skipsLeft = mutableIntStateOf(0)
    val needPlate = mutableStateOf(false)
    val noWarranty = mutableStateOf(false)    // mã chuyển app: không kèm bảo hành
    val trial = mutableStateOf(false)         // đang trong 5 lần bỏ qua, bảo hành chưa tính
    /** Mã đại lý còn bao nhiêu mili giây; -1 = không giới hạn giờ. */
    val masterLeft = mutableLongStateOf(-1L)
    /** Câu báo ở trang nhập mã sau khi hết giờ mã đại lý. */
    val timeUp = mutableStateOf(false)
    private val ver = BoxVer()                // tăng mỗi lần đổi trạng thái của hộp trên máy: câu trả lời hỏi từ trước đó thì bỏ
    private var asked = false                 // đã hỏi SK Core từ lúc nối hộp chưa
    private var warned = false
    /** 0 chưa hỏi, 1 đang hỏi SK Core, 2 không có mạng (lần đầu nối hộp này), 3 đã có câu trả lời */
    val checking = mutableIntStateOf(0)
    private var devId = ""
    private var box = ""
    private lateinit var app: Context

    private fun sp(c: Context) = c.getSharedPreferences("act", Context.MODE_PRIVATE)
    /** Mã máy và địa chỉ hộp đang nối, cho cổng trợ lý AI. */
    fun ids(): Triple<String, String, String> = Triple(devId, box, masterCode)

    fun init(c: Context) {
        app = c.applicationContext
        val p = sp(app)
        // Mã máy Android: giữ nguyên khi xóa app rồi cài lại (cùng khóa ký). SK Core dùng nó để gắn mã của máy đã kích hoạt theo cách cũ vào hộp.
        val aid = try { Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID) ?: "" } catch (_: Exception) { "" }
        val mv = p.getString("master", null)
        if (mv != null && mv.contains('|')) { masterCode = mv.substringBefore('|'); master.value = mv.substringAfter('|').ifEmpty { "Đại lý" }; loadGrant(p.getString("mgrant", null)); ok.value = masterOpen() }
        devId = if (aid.length >= 8) "a-$aid" else (p.getString("dev", null) ?: ("r-" + UUID.randomUUID().toString()).also { p.edit().putString("dev", it).apply() })
        if (masterCode.isNotEmpty()) { if (grantOver()) expireMaster() else recheckMaster() }
        batNghienCuu()
        main.post(tick)
    }

    // ----- Mã đại lý 30 phút -----
    private var gAt = 0L; private var gBoot = 0; private var gLeft = -1L         // gLeft -1: mã không giới hạn giờ
    private fun bootCount() = try { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT) } catch (_: Exception) { 0 }
    private fun loadGrant(s: String?) {
        val p = s?.split('|')
        gAt = p?.getOrNull(0)?.toLongOrNull() ?: 0L; gBoot = p?.getOrNull(1)?.toIntOrNull() ?: 0; gLeft = p?.getOrNull(2)?.toLongOrNull() ?: -1L
        masterLeft.longValue = leftNow()
    }
    private fun saveGrant(r: JSONObject) {
        gLeft = if (r.isNull("seconds_left")) -1L else r.optLong("seconds_left") * 1000L
        gAt = SystemClock.elapsedRealtime(); gBoot = bootCount()
        sp(app).edit().putString("mgrant", "$gAt|$gBoot|$gLeft").apply()
        masterLeft.longValue = leftNow(); if (masterLeft.longValue > WARN_MS) warned = false
    }
    private fun leftNow() = if (gLeft < 0) -1L else ActRule.masterLeftMs(gAt, gBoot, gLeft, SystemClock.elapsedRealtime(), bootCount())
    private fun rebooted() = gLeft >= 0 && gBoot != bootCount()
    /** Hết giờ thật; máy vừa khởi động lại thì chưa biết, phải hỏi SK Core. */
    private fun grantOver() = gLeft >= 0 && !rebooted() && leftNow() == 0L
    private fun masterOpen() = masterCode.isNotEmpty() && (gLeft < 0 || leftNow() > 0L)
    private const val WARN_MS = 5 * 60_000L
    private val tick = object : Runnable {
        override fun run() {
            if (masterCode.isNotEmpty() && gLeft >= 0) {
                masterLeft.longValue = leftNow()
                if (grantOver()) expireMaster()
                else if (masterLeft.longValue in 1..WARN_MS && !warned) { warned = true; Notice.show(app, L.tr("Mã đại lý còn 5 phút."), true) }
            }
            main.postDelayed(this, 10_000L)
        }
    }
    private fun expireMaster() { clearMaster(); timeUp.value = true; Notice.show(app, L.tr(TIME_UP), true) }
    const val TIME_UP = "Đã hết 30 phút dùng thử. Hãy nhập mã trên tem hoặc xin mã đại lý mới."

    /** Hỏi lại SK Core mã đại lý còn hiệu lực không. Bị khoá, xoá hoặc hết giờ thì máy về chưa kích hoạt; mất mạng thì giữ nguyên. */
    fun recheckMaster() {
        val mc = masterCode
        if (mc.isEmpty() || devId.isEmpty()) return
        if (!masterOpen()) checking.intValue = 1
        Thread {
            var r: JSONObject? = null
            try { r = post(req("check_master").put("code", mc)) } catch (_: Exception) {}
            main.post {
                if (mc != masterCode) return@post
                val st = r?.optString("status") ?: ""
                if (r != null && st == "ok") {
                    master.value = str(r, "label").ifEmpty { master.value }; masterUntil.value = str(r, "expires_at"); saveGrant(r)
                    sp(app).edit().putString("master", mc + "|" + master.value).apply()
                    batNghienCuu()
                    checking.intValue = 3; ok.value = true; gate.value = Gate.OPEN
                }
                else if (st == "master_time_up") expireMaster()
                else if (st == "locked" || st == "invalid_code" || st == "expired") clearMaster()
                else if (!masterOpen()) { checking.intValue = 2; gate.value = Gate.NEED_NET }
            }
        }.start()
    }

    fun clearMaster() {
        if (owner()) S.dev.value = false
        masterCode = ""; master.value = ""; masterUntil.value = ""; gLeft = -1L; masterLeft.longValue = -1L; warned = false
        sp(app).edit().remove("master").remove("mgrant").apply()
        show(null, Gate.ASK_CODE)
        if (box.isNotEmpty()) onConnected(box)
    }

    /** Mã riêng của chủ dự án: mở mọi hộp như mã đại lý và tự bật chế độ nghiên cứu.
     *  1.4.186: KHÔNG còn ghi mã trong app. Máy chủ SK Core quyết định: mã đại lý nào có nhãn bắt đầu bằng "Chủ dự án" là mã chủ
     *  (nhãn chỉ quản trị SK Core đặt được, app hỏi lại mỗi lần mở). Khoá / đổi nhãn mã trên SK Core thì máy mất chế độ nghiên cứu. */
    fun owner() = masterCode.isNotEmpty() && master.value.trim().lowercase().startsWith("chủ dự án")
    /** Máy dùng mã chủ thì tự bật chế độ nghiên cứu, nếu bản này có. */
    fun batNghienCuu() { if (owner() && co(TinhNang.KHU_KIEM_TRA)) S.dev.value = true }
    /** Hộp [mac] dùng được trên máy này: máy có mã đại lý, hoặc đã từng thấy hộp được kích hoạt (dùng cho hộp kèm của nhóm đồng bộ). */
    fun boxOk(mac: String) = masterOpen() || isOpen(gateOf(saved(mac), netNow()))
    private fun gateOf(b: BoxSaved?, net: Net) = ActRule.gate(b, System.currentTimeMillis(), net, SystemClock.elapsedRealtime(), bootCount())
    /** Hộp đang nối chờ điền thông tin khách hoặc bấm Bỏ qua. */
    fun asking() = S.connected.value && gate.value == Gate.ASK_INFO && !S.dev.value && !Demo.on.value
    /** Người dùng được điều khiển đèn chưa (nút nổi, Android Auto, nút nguồn). Việc chạy nền thì theo [ok]. */
    fun canControl() = Demo.on.value || ActRule.canControl(ok.value, gate.value, S.dev.value)
    private fun isOpen(g: Gate) = g == Gate.OPEN || g == Gate.OPEN_REMIND || g == Gate.ASK_INFO

    private fun devName() = (Build.MANUFACTURER + " " + Build.MODEL).trim().take(100)
    private fun key(mac: String) = "box:" + mac.uppercase()

    private fun post(body: JSONObject): JSONObject {
        val u = URL(URL_ACT).openConnection() as HttpURLConnection
        u.connectTimeout = 10000; u.readTimeout = 20000; u.requestMethod = "POST"; u.doOutput = true
        u.setRequestProperty("Content-Type", "application/json")
        u.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val st = if (u.responseCode in 200..299) u.inputStream else u.errorStream
        val http = u.responseCode
        val txt = st?.bufferedReader()?.use { it.readText() } ?: ""
        return (try { JSONObject(txt) } catch (_: Exception) { JSONObject().put("status", "server") }).put("_http", http)
    }

    private fun req(action: String) = JSONObject().put("action", action).put("flow", 2).put("device_id", devId).put("device_name", devName())
    private fun str(r: JSONObject, k: String) = if (r.isNull(k)) "" else r.optString(k)
    private fun saved(mac: String) = ActRule.parse(sp(app).getString(key(mac), null))
    private fun save(mac: String, b: BoxSaved) { ver.bump(mac); sp(app).edit().putString(key(mac), ActRule.format(b)).apply() }

    /** Máy có mạng thật không (đã xác thực), để phân biệt mất mạng với SK Core hỏng. */
    private fun netNow(): Net = try {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val c = cm.getNetworkCapabilities(cm.activeNetwork)
        if (c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) Net.OK else Net.OFFLINE
    } catch (_: Exception) { Net.OK }
    /** Lỗi khi gọi: quá giờ hoặc máy chủ trả 5xx trong lúc máy có mạng thì là SK Core hỏng. */
    private fun netOf(e: Exception?, r: JSONObject?): Net =
        if (netNow() == Net.OFFLINE) Net.OFFLINE else if (e is SocketTimeoutException || (r?.optInt("_http") ?: 0) >= 500) Net.SERVER_DOWN else if (e != null) Net.OFFLINE else Net.OK

    /** Trả lời của SK Core (state trial / must_fill / done) thành dòng lưu trên máy. */
    private fun fromServer(r: JSONObject): BoxSaved {
        val done = r.optString("state") == "done"
        val w = r.optLong("window_s") * 1000L
        return BoxSaved(if (done) "done" else "trial", str(r, "activated_at"), str(r, "warranty_until"), r.optBoolean("need_customer"), r.optBoolean("need_plate"),
            r.optInt("skips_left"), if (w > 0) System.currentTimeMillis() + w else 0L, 0L, emptyList(),
            if (w > 0) SystemClock.elapsedRealtime() + w else 0L, if (w > 0) bootCount() else 0, r.optBoolean("no_warranty"))
    }

    private fun keep(n: BoxSaved, old: BoxSaved?) = ActRule.keepWindow(n, old, System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootCount())

    private fun show(b: BoxSaved?, g: Gate) {
        gate.value = g; ok.value = isOpen(g)
        at.value = b?.at ?: ""; until.value = b?.until ?: ""; trial.value = b != null && b.state != "done"
        needCust.value = b != null && (b.needCust || b.needPlate); needPlate.value = b != null && !b.needCust && b.needPlate
        skipsLeft.intValue = b?.skipsLeft ?: 0; noWarranty.value = b?.noWarranty == true
    }

    /** Tính lại bước của hộp đang nối. [first] = vừa nối; còn lại thì đang dùng được sẽ không bị khóa giữa chừng. */
    private fun refresh(first: Boolean, net: Net) {
        var b = saved(box)
        val now = System.currentTimeMillis()
        if (b != null && net == Net.SERVER_DOWN && b.state != "done" && b.skipsLeft == 0 && b.graceStartMs == 0L && !ActRule.inWindow(b, now, SystemClock.elapsedRealtime(), bootCount())) { b = b.copy(graceStartMs = now); save(box, b) }
        val g = gateOf(b, net)
        val keep = !first && (gate.value == Gate.OPEN || gate.value == Gate.OPEN_REMIND) && (g == Gate.ASK_INFO || g == Gate.FORCE_INFO || g == Gate.NEED_NET)
        show(b, if (keep) gate.value else g)
    }

    private fun forget(mac: String) {
        ver.bump(mac)
        sp(app).edit().remove(key(mac)).remove(codeKey(mac)).apply()
        if (mac.equals(box, true) && masterCode.isEmpty()) { code.value = ""; show(null, Gate.ASK_CODE) }
    }

    /** Gọi khi vừa nối được hộp [mac]. */
    fun onConnected(mac: String) {
        box = mac; asked = false
        if (masterCode.isNotEmpty()) {
            if (grantOver()) { expireMaster(); return }
            show(null, if (masterOpen()) Gate.OPEN else Gate.NEED_NET); code.value = masterCode
            checking.intValue = if (masterOpen()) 3 else 1
            if (gLeft < 0 || !masterOpen()) recheckMaster()           // mã 30 phút còn giờ thì khỏi hỏi lại
            return
        }
        code.value = sp(app).getString(codeKey(mac), "") ?: ""
        refresh(true, netNow())
        if (ActRule.needAsk(saved(mac))) ask(true) else checking.intValue = 3
    }

    /** Nút Thử lại ở trang nhập mã. */
    fun recheck() { if (masterCode.isNotEmpty()) recheckMaster() else ask(true) }
    /** Mở thẻ Bảo hành: hỏi lại một lần cho mỗi lần nối để có ngày mới nhất. */
    fun refreshOnce() { if (!asked && masterCode.isEmpty()) ask(false) }

    /** Báo lại các lần bấm Bỏ qua chưa gửi được, rồi hỏi SK Core. Mất mạng thì giữ trạng thái đã lưu. */
    private fun ask(first: Boolean) {
        val mac = box
        if (mac.isEmpty() || devId.isEmpty()) return
        asked = true; checking.intValue = 1
        val v0 = ver.of(mac)
        val wait = saved(mac)?.pending ?: emptyList()
        Thread {
            var r: JSONObject? = null; var err: Exception? = null
            try {
                for (id in wait) { val x = post(req("skip").put("box_id", mac).put("skip_id", id).put("offline", true)); if (x.optString("status") != "ok") { r = x; break } }
                if (r == null) r = post(req("check_box").put("box_id", mac))
            } catch (e: Exception) { err = e; r = null }
            main.post {
                val good = r != null && r.optString("status") == "ok"
                if (good && ver.of(mac) == v0) {
                    if (r!!.optString("state") == "none") forget(mac)
                    else {
                        save(mac, keep(fromServer(r), saved(mac)))
                    }
                }
                if (mac == box && masterCode.isEmpty()) {
                    val net = if (good) Net.OK else netOf(err, r)
                    // chưa hỏi được mà cũng không rõ do đâu (cổng trả lỗi lạ): coi như SK Core chưa trả lời
                    checking.intValue = if (good) 3 else 2
                    if (good && ver.of(mac) == v0 + 1 || !good) refresh(first, if (!good && net == Net.OK) Net.SERVER_DOWN else net)
                }
            }
        }.start()
    }

    /** Bấm Bỏ qua ở bảng thông tin: lưu trên máy trước, dùng được ngay, rồi báo SK Core. Gửi lại vẫn cùng một mã nên không bị trừ hai lần. */
    fun skip() {
        val mac = box
        val b = saved(mac) ?: return
        if (b.state == "done" || b.skipsLeft <= 0) return
        val id = UUID.randomUUID().toString()
        save(mac, ActRule.skipLocal(b, System.currentTimeMillis(), id, SystemClock.elapsedRealtime(), bootCount())); refresh(true, Net.OK)
        val v0 = ver.of(mac)
        Thread {
            try {
                val r = post(req("skip").put("box_id", mac).put("skip_id", id))
                if (r.optString("status") == "ok") main.post {
                    if (ver.of(mac) != v0) return@post
                    val st = r.optString("state")
                    if (st == "none") return@post                      // hộp vừa được xóa kích hoạt: để lần nối sau hỏi mã
                    val n = fromServer(r); val old = saved(mac)
                    save(mac, if (st == "done") n else keep(n, old).copy(pending = old?.pending?.minus(id) ?: emptyList()))
                    if (mac == box) refresh(false, Net.OK)
                }
            } catch (_: Exception) {}
        }.start()
    }

    /** Nhập mã tem hoặc mã đại lý. Kết quả qua [done]: ok, invalid_code, old_code_unused, limit_reached, master_limit, locked, expired, too_many, invalid_input:<trường>, network, server. */
    fun activate(c: Context, code: String, done: (String) -> Unit) {
        if (busy.value) return
        val ac = c.applicationContext
        val mac = box
        val cc = ActRule.clean(code)
        busy.value = true
        Thread {
            var res = "network"; var r: JSONObject? = null
            try {
                val b = req("activate").put("code", cc)
                if (mac.isNotEmpty()) b.put("box_id", mac)
                r = post(b); res = result(r)
                if (res == "limit_reached" && r.optBoolean("master")) res = "master_limit"
            } catch (_: Exception) {}
            main.post {
                busy.value = false
                if (res == "ok" && r != null) {
                    timeUp.value = false; checking.intValue = 3
                    if (r.optBoolean("master")) {
                        masterCode = cc; master.value = str(r, "label").ifEmpty { "Đại lý" }; masterUntil.value = str(r, "expires_at"); saveGrant(r)
                        sp(app).edit().putString("master", masterCode + "|" + master.value).apply()
                        show(null, Gate.OPEN); this.code.value = masterCode
                        batNghienCuu()
                    } else {
                        save(mac, fromServer(r)); sp(app).edit().putString(codeKey(mac), cc).apply()
                        if (mac == box) { this.code.value = cc; refresh(true, Net.OK) }
                    }
                    if (mac == box && ok.value) { S.sendBright(); S.sendEffect() }
                    if (L.cur.intValue == 0) Speaker.say(ac, if (master.value.isNotEmpty()) "Đã mở bằng mã đại lý" else "Mã đúng", force = true)
                }
                done(res)
            }
        }.start()
    }

    private fun result(r: JSONObject): String {
        val s = r.optString("status", "server")
        return if (s == "invalid_input") "invalid_input:" + r.optString("field") else s
    }

    /** Khai thông tin khách cho hộp đang nối. Kết quả qua [done]: ok, not_activated, invalid_input:<trường>, network, server. */
    fun setCustomer(cust: JSONObject, noPlate: Boolean, done: (String) -> Unit) {
        if (busy.value) return
        val mac = box
        if (mac.isEmpty()) { done("not_activated"); return }
        busy.value = true
        Thread {
            var res = "network"; var r: JSONObject? = null
            try {
                val q = req("set_customer").put("box_id", mac).put("customer", cust)
                if (noPlate) q.put("no_plate", true)
                r = post(q); res = result(r)
            } catch (_: Exception) {}
            main.post {
                busy.value = false
                if (res == "ok" && r != null) { save(mac, fromServer(r)); if (mac == box) refresh(true, Net.OK) }
                done(res)
            }
        }.start()
    }

    /** Xóa kích hoạt của hộp đang nối, chỉ mã chủ. [confirm] = false: chỉ hỏi mã tem, biển số, ngày để đối chiếu. */
    fun resetBox(referral: String, confirm: Boolean, done: (String, JSONObject?) -> Unit) {
        val mac = box
        if (busy.value || mac.isEmpty() || !owner()) return
        busy.value = true
        Thread {
            var res = "network"; var r: JSONObject? = null
            try {
                val q = req("reset_box").put("box_id", mac).put("code", masterCode)
                if (referral.isNotEmpty()) q.put("referral", ActRule.clean(referral))
                if (confirm) q.put("confirm", true)
                r = post(q); res = result(r)
            } catch (_: Exception) {}
            main.post {
                busy.value = false
                if (res == "ok" && confirm) forget(mac)
                done(res, r)
            }
        }.start()
    }

    fun vn(d: String): String = try { SimpleDateFormat("dd/MM/yyyy", Locale.US).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d)!!) } catch (_: Exception) { d }

    /** Số ngày còn bảo hành (tính cả hôm nay); âm là đã hết hạn; null khi chưa có ngày. */
    fun daysLeft(): Int? = try {
        val end = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(until.value)!!.time
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).let { f -> f.parse(f.format(java.util.Date()))!!.time }
        ((end - today) / 86400000L).toInt()
    } catch (_: Exception) { null }

    fun call(c: Context) {
        try { c.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$HOTLINE")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: Exception) { Notice.show(c, L.tr("Hotline: 0868 055 555"), true) }
    }
}
