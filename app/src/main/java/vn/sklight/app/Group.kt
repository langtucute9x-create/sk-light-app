package vn.sklight.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue

// ===================== HỘP CỦA TÔI + NHÓM ĐỒNG BỘ (1.4.140, chủ dự án duyệt demo 29/11/2026) =====================
// Hộp của tôi: app nhớ mọi hộp đã nối thành công (mac, tên gốc, tên đặt, loại, lần dùng gần nhất); chạm để chuyển sang hộp đó.
// Nhóm đồng bộ: hộp đầu tiên của nhóm nối bằng BleLed như thường (đọc trạng thái, kích hoạt, mọi tính năng);
// các hộp còn lại là "hộp kèm": nối riêng ở đây, chỉ ghi, nhận bản sao lệnh của hộp chính qua Group.mirror().
// Cùng loại thì chép nguyên lệnh; khác loại (Pocket Link <-> ATW / RCH) chỉ dịch bật tắt, màu, độ sáng.
// Pocket Link sang Pocket Link chỉ chép độ sáng, màu, hiệu ứng (khối 00, 01, 02), không chép cài đặt riêng của hộp (cửa, số LED, khối 05/07/0D).
// Hộp kèm phải đã kích hoạt trên máy này (hoặc máy dùng mã đại lý); chưa kích hoạt thì bỏ qua và báo.
object Group {
    class MyBox(val mac: String, var name: String, var nick: String, val type: String, var last: Long)
    class MyGroup(var name: String, val macs: List<String>)

    val boxes = mutableStateListOf<MyBox>()
    val groups = mutableStateListOf<MyGroup>()
    val active = mutableIntStateOf(-1)                    // nhóm đang điều khiển, -1 = không
    /** Trạng thái hộp kèm theo mac: 0 đang nối, 1 đã nối, 2 mất kết nối (đang nối lại), 3 chưa kích hoạt trên máy này */
    val state = mutableStateMapOf<String, Int>()
    val ver = mutableIntStateOf(0)                        // đổi để giao diện vẽ lại khi sửa danh sách
    /** Ẩn hàng ô chọn nhanh trên trang Đèn (chạm logo SK để thu / mở, chủ dự án yêu cầu 29/11/2026). */
    val stripHidden = mutableStateOf(false)
    fun toggleStrip() { stripHidden.value = !stripHidden.value; try { sp().edit().putBoolean("stripHidden", stripHidden.value).apply() } catch (_: Exception) {} }

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val extras = HashMap<String, Extra>()

    private fun sp() = app.getSharedPreferences("myboxes", Context.MODE_PRIVATE)

    fun init(c: Context) {
        app = c.applicationContext
        stripHidden.value = sp().getBoolean("stripHidden", false)
        try {
            val a = JSONArray(sp().getString("boxes", "[]"))
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); boxes.add(MyBox(o.getString("mac"), o.optString("name"), o.optString("nick"), o.optString("type"), o.optLong("last"))) }
            val g = JSONArray(sp().getString("groups", "[]"))
            for (i in 0 until g.length()) { val o = g.getJSONObject(i); val m = o.getJSONArray("macs"); groups.add(MyGroup(o.optString("name"), (0 until m.length()).map { m.getString(it) })) }
        } catch (_: Exception) {}
    }

    private fun save() {
        val a = JSONArray(); boxes.forEach { a.put(JSONObject().put("mac", it.mac).put("name", it.name).put("nick", it.nick).put("type", it.type).put("last", it.last)) }
        val g = JSONArray(); groups.forEach { gg -> g.put(JSONObject().put("name", gg.name).put("macs", JSONArray(gg.macs))) }
        sp().edit().putString("boxes", a.toString()).putString("groups", g.toString()).apply()
        ver.intValue++
    }

    fun typeOf(name: String, txt: Boolean) = if (!txt) "Pocket Link" else if (name.contains("ATW", true)) "ATW" else "RCH"

    /** Gọi khi hộp chính vừa nối xong. */
    fun remember(mac: String, name: String, txt: Boolean) {
        val b = boxes.firstOrNull { it.mac.equals(mac, true) }
        if (b == null) boxes.add(0, MyBox(mac, name, "", typeOf(name, txt), System.currentTimeMillis()))
        else { b.last = System.currentTimeMillis(); boxes.remove(b); boxes.add(0, if (b.name != name && !name.equals("noName", true)) MyBox(b.mac, name, b.nick, typeOf(name, txt), b.last) else b) }
        save()
    }

    fun title(b: MyBox) = b.nick.ifBlank { real(b) }
    /** Tên ngắn cho ô chọn nhanh: tên riêng nếu có, không thì loại hộp + 4 ký tự cuối (RCH-SPK3-6617 → RCH 6617). */
    fun short(b: MyBox): String {
        if (b.nick.isNotBlank()) return b.nick.take(18)
        val r = real(b)
        val tail = r.filter { it.isLetterOrDigit() }.takeLast(4)
        return if (r.startsWith(b.type + " ·")) r else b.type + " " + tail
    }
    /** Tên Bluetooth; máy chỉ trả "noName" thì ghi loại hộp + đuôi địa chỉ để vẫn phân biệt được các hộp. */
    fun real(b: MyBox) = if (b.name.isBlank() || b.name.equals("noName", true) || b.name.equals("null", true) || b.name.equals(b.mac, true))
        b.type + " · " + b.mac.takeLast(5).replace(":", "") else b.name
    /** Tên thật thấy lúc quét: sửa tên đã lưu nếu trước đó máy chỉ trả "noName". */
    fun fixName(mac: String, name: String) {
        val b = byMac(mac) ?: return
        if (b.name == name) return
        b.name = name
        if (b.type != "Pocket Link") boxes[boxes.indexOf(b)] = MyBox(b.mac, name, b.nick, typeOf(name, true), b.last)
        if (S.savedMac.equals(mac, true) && S.connected.value) S.devName.value = name
        save()
    }
    /** Họ hộp: Pocket Link một họ, ATW + RCH một họ (cùng bộ lệnh). Một nhóm chỉ ghép hộp cùng họ (chủ dự án chốt 29/11/2026). */
    fun family(mac: String) = if (byMac(mac)?.type == "Pocket Link") 0 else 1
    fun mixed(g: MyGroup) = g.macs.map { family(it) }.toSet().size > 1
    fun byMac(mac: String) = boxes.firstOrNull { it.mac.equals(mac, true) }
    fun rename(b: MyBox, nick: String) { b.nick = nick.trim().take(40); save() }
    fun forget(b: MyBox) { boxes.remove(b); groups.removeAll { it.macs.any { m -> m.equals(b.mac, true) } }; if (active.intValue >= groups.size) stop(); save() }
    fun addGroup(name: String, macs: List<String>) { groups.add(MyGroup(name.trim().ifBlank { "Nhóm ${groups.size + 1}" }.take(40), macs)); save(); useGroup(groups.size - 1) }      // lưu xong là điều khiển nhóm luôn
    fun renameGroup(g: MyGroup, name: String) { g.name = name.trim().take(40).ifBlank { g.name }; save() }
    fun removeGroup(g: MyGroup) { val i = groups.indexOf(g); if (i == active.intValue) stop(); groups.remove(g); if (active.intValue > i) active.intValue--; save() }

    /** Chuyển sang điều khiển một hộp. */
    fun useBox(mac: String) {
        stop()
        S.userOff = false
        S.switching()
        S.savedMac = mac                                   // trước khi ngắt: dịch vụ chạy nền tự nối lại hộp cũ (savedMac) trong lúc chờ (lỗi 1.4.140)
        if (S.connected.value || S.ble.busy) S.ble.disconnect()
        S.ble.connect(mac)
    }

    /** Điều khiển cả nhóm: hộp đầu tiên là hộp chính, các hộp còn lại nối kèm. */
    fun useGroup(i: Int) {
        val g = groups.getOrNull(i) ?: return
        if (g.macs.isEmpty() || mixed(g)) return
        stop()
        S.userOff = false
        S.switching()
        S.savedMac = g.macs[0]                             // hộp chính của nhóm; tự kết nối nền sẽ nối đúng hộp này chứ không nối lại hộp cũ
        if (S.connected.value || S.ble.busy) S.ble.disconnect()
        active.intValue = i; sp().edit().putInt("active", i).apply()
        S.ble.connect(g.macs[0])
        g.macs.drop(1).forEachIndexed { k, m -> main.postDelayed({ if (active.intValue == i) openExtra(m) }, (if (Build.VERSION.SDK_INT <= 29) 3000L else 1500L) + 1200L * k) }
    }

    /** Nhóm đang dùng lần trước (mở lại app thì tự nối lại cả nhóm), -1 = không. */
    fun lastGroup(): Int = sp().getInt("active", -1).takeIf { it in groups.indices && !mixed(groups[it]) } ?: -1

    /** Thôi điều khiển nhóm, đóng các hộp kèm (hộp chính giữ nguyên). */
    fun stop() {
        if (::app.isInitialized) sp().edit().remove("active").apply()
        active.intValue = -1
        extras.values.forEach { it.close() }
        extras.clear(); state.clear()
    }

    val count: Int get() = if (active.intValue < 0) 1 else 1 + state.values.count { it == 1 }

    private fun openExtra(mac: String) {
        if (!Act.boxOk(mac)) { state[mac] = 3; return }
        extras[mac]?.close()
        val e = Extra(mac); extras[mac] = e; state[mac] = 0; e.open()
    }

    /** Khớp lại hiệu ứng: gửi lại chế độ đang chọn cho cả nhóm cùng lúc. */
    fun resync() {
        if (S.txt.value) { val m = Tx.mode.value; if (m.isNotEmpty()) S.ble.sendText(m) } else S.sendEffect()
    }

    // ---------------- chép lệnh của hộp chính sang hộp kèm ----------------
    /** Gọi từ BleLed.put() với mọi khung sắp gửi cho hộp chính. */
    fun mirror(data: ByteArray) {
        if (active.intValue < 0 || extras.isEmpty() || data.isEmpty()) return
        val isText = data[0] == '<'.code.toByte()
        if (isText) {
            val s = String(data, Charsets.US_ASCII)
            if (s == "<0A01>") return                      // lệnh hỏi trạng thái chỉ cho hộp chính
            val pl = textToPl(s)
            extras.values.forEach { if (it.txt) it.send(data) else pl.forEach { f -> it.send(f) } }
        } else {
            if (data.size < 5 || (data[0].toInt() and 0xFF) != 0x2E || (data[1].toInt() and 0xFF) != Protocol.T_WRITE) return
            val sub = data[3].toInt() and 0xFF
            if (sub !in 0..2) return
            val tx = plToText(data)
            extras.values.forEach { if (!it.txt) it.send(data) else tx.forEach { s -> it.send(s.toByteArray(Charsets.US_ASCII)) } }
        }
    }

    private fun lv9(p: Int) = Math.round(p.coerceIn(0, 100) * 9f / 100f)
    private fun pct(l: Int) = Math.round(l.coerceIn(0, 9) * 100f / 9f)
    private fun hx(v: Int) = "%02X".format(v and 0xFF)

    /** Khung Pocket Link (độ sáng / màu) sang lệnh chữ ATW / RCH. Hiệu ứng (khối 02) không dịch được vì hai loại có bộ chế độ khác nhau. */
    private fun plToText(d: ByteArray): List<String> {
        val u = { i: Int -> d[i].toInt() and 0xFF }
        return when (u(3)) {
            0x00 -> if (d.size < 8) emptyList() else {
                val on = u(4) and 0x40 != 0; val uni = u(4) and 0x08 != 0
                if (!on) listOf("<0700>") else if (uni) listOf("<0701>", "<02000${lv9(u(5))}>") else listOf("<0701>", "<01010${lv9(u(5))}>", "<01020${lv9(u(6))}>")
            }
            0x01 -> if (d.size < 11) emptyList() else {
                val uni = u(4) and 0x08 != 0
                val c1 = hx(u(5)) + hx(u(6)) + hx(u(7)); val c2 = hx(u(8)) + hx(u(9)) + hx(u(10))
                if (uni) listOf("<06$c1>") else listOf("<10$c1>", "<09$c2>")
            }
            else -> emptyList()
        }
    }

    /** Lệnh chữ ATW / RCH sang khung Pocket Link (bật tắt, màu, độ sáng). */
    private fun textToPl(s: String): List<ByteArray> {
        val b = s.trim('<', '>')
        fun bri() = if (Tx.split.value) Protocol.bright(true, false, pct(Tx.bri[1]), pct(Tx.bri[2])) else Protocol.bright(true, true, pct(Tx.bri[0]), pct(Tx.bri[0]))
        fun col() = if (Tx.split.value) Protocol.color(false, Tx.col[1], Tx.col[2], false) else Protocol.color(true, Tx.col[0], Tx.col[0], false)
        return when {
            b == "0700" -> listOf(Protocol.bright(false, true, 100, 100))
            b == "0701" -> listOf(bri())
            b.startsWith("02000") || b.startsWith("01010") || b.startsWith("01020") -> listOf(bri())
            (b.startsWith("06") || b.startsWith("10") || b.startsWith("09")) && b.length == 8 -> listOf(col())
            else -> emptyList()
        }
    }

    // ---------------- một hộp kèm: chỉ ghi ----------------
    @SuppressLint("MissingPermission")
    /** Bluetooth vừa bật lại: mở lại kết nối các hộp kèm của nhóm đang chạy. */
    fun resumeExtras() {
        if (active.intValue < 0) return
        extras.values.filter { !it.closed && it.wch == null }.forEach { e ->
            try { e.gatt?.close() } catch (_: Exception) {}
            e.gatt = null; state[e.mac] = 0; e.open()
        }
    }

    private class Extra(val mac: String) {
        var gatt: BluetoothGatt? = null
        var wch: BluetoothGattCharacteristic? = null
        var wType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        var txt = false
        var closed = false
        val q = ConcurrentLinkedQueue<ByteArray>()
        var pumping = false

        fun open() {
            val ad = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return
            val dev = try { ad.getRemoteDevice(mac) } catch (_: Exception) { null } ?: return
            gatt = try { if (Build.VERSION.SDK_INT >= 23) dev.connectGatt(app, false, cb, BluetoothDevice.TRANSPORT_LE) else dev.connectGatt(app, false, cb) } catch (_: Exception) { null }
        }

        fun close() {
            closed = true; q.clear()
            try { gatt?.disconnect() } catch (_: Exception) {}
            try { gatt?.close() } catch (_: Exception) {}
            gatt = null; wch = null
        }

        fun send(d: ByteArray) {
            if (closed || wch == null) return
            if (txt != (d.isNotEmpty() && d[0] == '<'.code.toByte())) return
            if (q.size > 40) q.poll()
            q.add(d)
            if (!pumping) { pumping = true; main.post(pump) }
        }

        val pump: Runnable = object : Runnable {
            override fun run() {
                val g = gatt; val c = wch; val d = q.poll()
                if (d == null || g == null || c == null || closed) { pumping = false; return }
                try {
                    if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, d, wType)
                    else { c.writeType = wType; c.value = d; g.writeCharacteristic(c) }
                } catch (_: Exception) {}
                main.postDelayed(this, if (txt) 80 else 40)
            }
        }

        val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (closed) return
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    main.post { try { if (!g.requestMtu(247)) g.discoverServices() } catch (_: Exception) {} }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    wch = null
                    main.post {
                        if (closed) return@post
                        state[mac] = 2
                        try { g.close() } catch (_: Exception) {}
                        main.postDelayed({ if (!closed) open() }, 3000)          // mất kết nối: tự nối lại, các hộp khác vẫn chạy
                    }
                }
            }
            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { main.post { try { g.discoverServices() } catch (_: Exception) {} } }
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val ae = g.getService(UUID.fromString("0000ae30-0000-1000-8000-00805f9b34fb"))?.getCharacteristic(UUID.fromString("0000ae01-0000-1000-8000-00805f9b34fb"))
                var w = ae
                var t = false
                if (w == null) {
                    val W = BluetoothGattCharacteristic.PROPERTY_WRITE; val WN = BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    val cand = g.services.filter { sv -> val id = sv.uuid.toString().substring(4, 8).lowercase(); id != "1800" && id != "1801" && id != "180a" }
                        .sortedBy { sv -> if (sv.uuid.toString().substring(4, 8).equals("ffe0", true)) 0 else 1 }
                    for (sv in cand) { val ww = sv.characteristics.firstOrNull { it.properties and (W or WN) != 0 }; if (ww != null) { w = ww; t = true; break } }
                }
                val c = w ?: return
                wType = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                main.post {
                    if (closed) return@post
                    txt = t; wch = c; state[mac] = 1
                    // vừa nối: đưa hộp kèm về cùng trạng thái với hộp chính
                    if (t == S.txt.value) {
                        // 1.4.199: vừa nối thì không bao giờ gửi lệnh tắt đèn (lỗi 03/12/2026: nối ATW / RCH xong đèn đang sáng bị tắt)
                        if (t) { Tx.snapshot().filter { it != "<0700>" }.forEach { send(it.toByteArray(Charsets.US_ASCII)) } } else { send(S.colorFrame()) }
                    }
                }
            }
        }
    }
}

// ===================== giao diện =====================

private fun ago(t: Long): String {
    if (t <= 0) return ""
    val m = (System.currentTimeMillis() - t) / 60000
    return when { m < 1 -> L.tr("Vừa dùng"); m < 60 -> L.tr("Dùng # phút trước").replace("#", "$m"); m < 1440 -> L.tr("Dùng # giờ trước").replace("#", "${m / 60}"); else -> L.tr("Dùng # ngày trước").replace("#", "${m / 1440}") }
}

/** Thanh chọn nhanh trên trang Đèn (khi có từ 2 hộp đã lưu): hiện hộp / nhóm đang điều khiển, chạm để đổi.
 *  Bảng chọn: các nhóm đồng bộ + các hộp chưa nằm trong nhóm nào (chỉ hộp đã kích hoạt trên máy này); "Chọn nhiều" để
 *  điều khiển nhiều hộp cùng lúc (tự tạo nhóm, chỉ ghép hộp cùng loại). Đang điều khiển nhóm thì có nút Khớp lại hiệu ứng. */
@Composable
fun GroupStrip(modifier: Modifier = Modifier) {
    Group.ver.intValue
    val gi = Group.active.intValue
    val g = Group.groups.getOrNull(gi)
    val grouped = Group.groups.flatMap { it.macs }.map { it.uppercase() }.toSet()
    val loose = Group.boxes.filter { !grouped.contains(it.mac.uppercase()) && Act.boxOk(it.mac) }
    if (Group.groups.isEmpty() && loose.size < 2) return
    androidx.compose.animation.AnimatedVisibility(visible = !Group.stripHidden.value) { GroupStripBody(modifier, gi, g, loose) }
}

@Composable
private fun GroupStripBody(modifier: Modifier, gi: Int, g: Group.MyGroup?, loose: List<Group.MyBox>) {
    var pick by remember { mutableStateOf(false) }
    var del by remember { mutableStateOf<Group.MyGroup?>(null) }
    var info by remember { mutableStateOf<Group.MyGroup?>(null) }
    val near = S.devices.map { it.mac.uppercase() }.toSet()
    val curMac = S.savedMac.uppercase()
    // Ô chọn nhanh ngay trên trang Đèn: chạm là chuyển. Mỗi ô một dòng, tên ngắn (chủ dự án yêu cầu 29/11/2026).
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Group.groups.forEachIndexed { i, gg ->
            val act = gi == i
            val bad = Group.mixed(gg)
            GChip(gg.name.take(18) + (if (act) " · ${if (S.connected.value) Group.count else Group.count - 1}/${gg.macs.size}" else ""), "≡", act, group = true,
                dot = if (act && S.connected.value) OkGreen else null, alpha = if (bad) 0.4f else 1f, onLong = { del = gg }) { if (act) info = gg else if (!bad) Group.useGroup(i) }
        }
        loose.forEach { b ->
            val m = b.mac.uppercase()
            val act = gi < 0 && m == curMac
            val on = (act && S.connected.value) || near.contains(m)
            GChip(Group.short(b), b.type.take(1), act, group = false, dot = if (on) OkGreen else Color(0xFFB8BCC6)) { if (!act || !S.connected.value) Group.useBox(b.mac) }
        }
        if (loose.size >= 2) Box(Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, Pink, RoundedCornerShape(12.dp)).clickable { pick = true }.padding(horizontal = 12.dp, vertical = 9.dp)) {
            T("+ " + L.tr("Chọn nhiều"), 12, FontWeight.Bold, color = Pink, maxLines = 1)
        }
    }
    if (pick) QuickPick(startMulti = true) { pick = false }
    // 1.4.182: chạm ô nhóm đang điều khiển ("3/4") → xem hộp nào đang nối, hộp nào mất kết nối
    info?.let { ig ->
        AlertDialog(onDismissRequest = { info = null },
            title = { T(ig.name, 16, FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ig.macs.forEachIndexed { k, mac ->
                        val b = Group.boxes.firstOrNull { it.mac.equals(mac, true) }
                        val name = b?.let { Group.short(it) } ?: mac.takeLast(5)
                        val st = if (k == 0) (if (S.connected.value) 1 else if (S.ble.busy) 0 else 2) else (Group.state[mac] ?: Group.state[mac.uppercase()] ?: 0)
                        val (txt, c) = when (st) {
                            1 -> L.tr("Đã kết nối") to OkGreen
                            0 -> L.tr("Đang nối…") to Color(0xFFF2A33A)
                            3 -> L.tr("Chưa kích hoạt trên máy này") to Color(0xFFF2A33A)
                            else -> L.tr("Mất kết nối, đang thử nối lại") to Color(0xFFD9453A)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                T(name + if (k == 0) " · " + L.tr("hộp chính") else "", 14, FontWeight.Bold, maxLines = 1)
                                T(txt, 12, color = c)
                            }
                        }
                    }
                    T(L.tr("Hộp mất kết nối: kiểm tra hộp có điện không, hoặc đặt màn hình / điện thoại gần hơn. App tự nối lại khi hộp có sóng."), 12, color = Grey)
                    // 1.4.263: nút đã có trong chú thích và bản dịch nhưng chưa từng được vẽ; gửi lại chế độ đang chọn cho cả nhóm
                    OutlineBtn(L.tr("Khớp lại hiệu ứng"), Modifier.fillMaxWidth()) { Group.resync(); Notice.show(SA.app, L.tr("Đã gửi lại hiệu ứng cho cả nhóm.")) }
                }
            },
            confirmButton = { TextButton(onClick = { Group.resumeExtras(); info = null }) { T(L.tr("Nối lại ngay"), 14, FontWeight.Bold, Pink) } },
            dismissButton = { TextButton(onClick = { info = null }) { T(L.tr("Đóng"), 14, color = Grey) } })
    }
    del?.let { dg ->
        AlertDialog(onDismissRequest = { del = null },
            title = { T(L.tr("Xóa nhóm") + " \"" + dg.name + "\"?", 16, FontWeight.ExtraBold) },
            text = { T(L.tr("Chỉ xóa nhóm, các hộp vẫn còn trong Hộp của tôi."), 13, color = Grey) },
            confirmButton = { TextButton(onClick = { Group.removeGroup(dg); del = null }) { T(L.tr("Xóa nhóm"), 14, FontWeight.Bold, color = Color(0xFFD9453A)) } },
            dismissButton = { TextButton(onClick = { del = null }) { T(L.tr("Hủy"), 14, color = Grey) } })
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun GChip(title: String, mark: String, act: Boolean, group: Boolean, dot: Color?, alpha: Float = 1f, onLong: (() -> Unit)? = null, onTap: () -> Unit) {
    Row(Modifier.alpha(alpha).widthIn(max = 220.dp).clip(RoundedCornerShape(12.dp)).background(if (act) Pink else CardBg)
        .border(if (act) 2.dp else 1.dp, if (act) Pink else if (group) Pink.copy(alpha = 0.5f) else Bd, RoundedCornerShape(12.dp))
        .combinedClickable(onClick = onTap, onLongClick = onLong).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (act) Color.White.copy(alpha = 0.25f) else Pink.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            T(mark, 11, FontWeight.ExtraBold, color = if (act) Color.White else Pink)
        }
        Spacer(Modifier.width(8.dp))
        T(title, 13, FontWeight.Bold, color = if (act) Color.White else Txt, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
        if (dot != null) { Spacer(Modifier.width(8.dp)); Box(Modifier.size(7.dp).clip(CircleShape).background(if (act && dot == OkGreen) Color.White else dot)) }
    }
}

@Composable
private fun QuickPick(startMulti: Boolean = false, onClose: () -> Unit) {
    var multi by remember { mutableStateOf(startMulti) }
    val picked = remember { mutableStateListOf<String>() }
    val grouped = Group.groups.flatMap { it.macs }.map { it.uppercase() }.toSet()
    val loose = Group.boxes.filter { !grouped.contains(it.mac.uppercase()) && Act.boxOk(it.mac) }
    val near = S.devices.map { it.mac.uppercase() }.toSet()
    AlertDialog(
        onDismissRequest = onClose,
        title = { T(L.tr("Chọn hộp điều khiển"), 16, FontWeight.ExtraBold) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Group.groups.isNotEmpty() && !multi) {
                    T(L.tr("Nhóm đồng bộ"), 13, FontWeight.Bold, color = Grey)
                    Group.groups.forEachIndexed { i, g ->
                        val act = Group.active.intValue == i
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (act) Pink.copy(alpha = 0.1f) else CardBg).border(if (act) 2.dp else 1.dp, if (act) Pink else Bd, RoundedCornerShape(12.dp))
                            .alpha(if (Group.mixed(g)) 0.4f else 1f).clickable { if (!Group.mixed(g)) { if (!act) Group.useGroup(i); onClose() } }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                T(g.name, 14, FontWeight.Bold)
                                T(g.macs.joinToString(", ") { m -> Group.byMac(m)?.let { Group.title(it) } ?: m }, 11, color = Grey, maxLines = 2)
                            }
                            if (act) T(L.tr("ĐANG ĐIỀU KHIỂN"), 10, FontWeight.ExtraBold, color = Pink)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(L.tr(if (Group.groups.isEmpty()) "Hộp của tôi" else "Hộp chưa vào nhóm"), 13, FontWeight.Bold, color = Grey, modifier = Modifier.weight(1f))
                    if (loose.size >= 2) T(L.tr(if (multi) "Thôi chọn nhiều" else "Chọn nhiều"), 12, FontWeight.Bold, color = Pink, modifier = Modifier.clickable { multi = !multi; picked.clear() }.padding(6.dp))
                }
                if (loose.isEmpty()) Hint(L.tr("Không còn hộp nào ngoài nhóm. Hộp chưa kích hoạt trên máy này không hiện ở đây."), 12)
                if (multi) Hint(L.tr("Chỉ chọn hộp cùng loại: ATW với RCH, hoặc Pocket Link riêng."), 11)
                loose.forEach { b ->
                    val m = b.mac.uppercase()
                    val sel = if (multi) picked.contains(b.mac) else (Group.active.intValue < 0 && S.connected.value && m == S.savedMac.uppercase())
                    val blocked = multi && picked.isNotEmpty() && Group.family(picked[0]) != Group.family(b.mac)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (sel) Pink.copy(alpha = 0.1f) else CardBg).border(if (sel) 2.dp else 1.dp, if (sel) Pink else Bd, RoundedCornerShape(12.dp))
                        .alpha(if (blocked) 0.35f else 1f).clickable {
                            if (multi) { if (picked.contains(b.mac)) picked.remove(b.mac) else if (!blocked && picked.size < 4) picked.add(b.mac) }
                            else { if (!sel) Group.useBox(b.mac); onClose() }
                        }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (multi) { Box(Modifier.size(22.dp).clip(CircleShape).background(if (sel) Pink else Bd), contentAlignment = Alignment.Center) { if (sel) T("${picked.indexOf(b.mac) + 1}", 11, FontWeight.Bold, color = Color.White) }; Spacer(Modifier.width(10.dp)) }
                        Column(Modifier.weight(1f)) {
                            T(Group.title(b), 14, FontWeight.Bold, maxLines = 1)
                            T(b.type, 11, color = Grey)
                        }
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (near.contains(m) || (S.connected.value && m == S.savedMac.uppercase())) OkGreen else Color(0xFFB8BCC6)))
                    }
                }
            }
        },
        confirmButton = {
            if (multi) TextButton(onClick = { if (picked.size >= 2) { Group.addGroup("", picked.toList()); onClose() } }) { T(L.tr("Điều khiển cùng lúc") + " (${picked.size})", 14, FontWeight.Bold, color = if (picked.size >= 2) Pink else Grey) }
            else TextButton(onClick = { S.ble.scan() }) { T(L.tr(if (S.scanning.value) "Đang tìm…" else "Tìm hộp ở gần"), 14, FontWeight.Bold, color = Pink) }
        },
        dismissButton = { TextButton(onClick = onClose) { T(L.tr("Đóng"), 14, color = Grey) } }
    )
}

/** Cài đặt: Nhóm đồng bộ + Hộp của tôi. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyBoxesCard() {
    Group.ver.intValue
    var picking by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<String>() }
    var editBox by remember { mutableStateOf<Group.MyBox?>(null) }
    var editGroup by remember { mutableStateOf<Group.MyGroup?>(null) }
    var naming by remember { mutableStateOf(false) }
    val near = S.devices.map { it.mac.uppercase() }.toSet()
    val curMac = S.savedMac.uppercase()

    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(L.tr("Nhóm đồng bộ"), 15, FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(99.dp)).background(Txt).clickable { picking = !picking; picked.clear() }.padding(horizontal = 14.dp, vertical = 9.dp)) {
                T(L.tr(if (picking) "Thôi ghép" else "+ Ghép nhóm"), 12, FontWeight.Bold, color = CardBg)
            }
        }
        if (Group.groups.isEmpty() && !picking) Hint(L.tr("Chưa có nhóm. Ghép 2–4 hộp để điều khiển cùng lúc."), 12)
        Group.groups.forEachIndexed { gi, g ->
            val act = Group.active.intValue == gi
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (act) Pink.copy(alpha = 0.08f) else CardBg)
                .border(if (act) 2.dp else 1.dp, if (act) Pink else Bd, RoundedCornerShape(16.dp))
                .combinedClickable(onClick = { if (act) Group.stop() else if (!Group.mixed(g)) Group.useGroup(gi) }, onLongClick = { editGroup = g }).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(g.name, 15, FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (act) T(L.tr("ĐANG ĐIỀU KHIỂN"), 11, FontWeight.ExtraBold, color = Pink)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    g.macs.forEachIndexed { k, m ->
                        val b = Group.byMac(m)
                        val st = if (!act) -1 else if (k == 0) (if (S.connected.value) 1 else 0) else (Group.state[m] ?: 0)
                        val dot = when (st) { 1 -> OkGreen; 3 -> Color(0xFFE0A100); 2 -> Color(0xFFD9453A); 0 -> Color(0xFFB8BCC6); else -> if (near.contains(m.uppercase())) OkGreen else Color(0xFFB8BCC6) }
                        Row(Modifier.clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.7f)).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(5.dp))
                            T(b?.let { Group.title(it) } ?: m, 11, FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
                val hasPl = g.macs.any { Group.byMac(it)?.type == "Pocket Link" }
                if (Group.mixed(g)) Hint(L.tr("Nhóm có cả Pocket Link và ATW / RCH nên không dùng được. Giữ lâu để xóa rồi ghép lại."), 11)
                else Hint(L.tr(if (hasPl) "Nhóm Pocket Link: đồng bộ độ sáng, màu, hiệu ứng." else "Nhóm ATW / RCH: đồng bộ mọi thao tác."), 11)
                if (act && Group.state.values.any { it == 3 }) Hint(L.tr("Hộp màu vàng chưa kích hoạt trên máy này: nối riêng hộp đó một lần để nhập mã."), 11)
            }
        }
        if (picking) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.5.dp, Pink, RoundedCornerShape(16.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(L.tr("Chọn 2–4 hộp ở Hộp của tôi (đã chọn #). Hộp chọn đầu tiên là hộp chính.").replace("#", "${picked.size}"), 13, FontWeight.Bold)
                Hint(L.tr("Chỉ ghép hộp cùng loại: ATW với RCH được ghép chung, Pocket Link ghép riêng."), 11)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineBtn(L.tr("Hủy"), Modifier.weight(1f)) { picking = false; picked.clear() }
                    OutlineBtn(L.tr("Lưu nhóm"), Modifier.weight(1f).alpha(if (picked.size >= 2) 1f else 0.45f)) { if (picked.size >= 2) naming = true }
                }
            }
        }
    }

    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(L.tr("Hộp của tôi"), 15, FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(99.dp)).border(1.dp, Bd, RoundedCornerShape(99.dp)).clickable { S.ble.scan() }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                T(L.tr(if (S.scanning.value) "Đang tìm…" else "Tìm hộp ở gần"), 12, FontWeight.Bold)
            }
        }
        if (Group.boxes.isEmpty()) Hint(L.tr("Hộp nào đã nối thành công sẽ hiện ở đây để chọn nhanh."), 12)
        else Hint(L.tr("Chạm để chuyển sang hộp đó. Giữ lâu để đổi tên hoặc xóa."), 12)
        Group.boxes.forEach { b ->
            val m = b.mac.uppercase()
            val sel = if (picking) picked.contains(b.mac) else (Group.active.intValue < 0 && S.connected.value && m == curMac)
            val inGroup = !picking && Group.active.intValue >= 0 && Group.groups.getOrNull(Group.active.intValue)?.macs?.any { it.equals(b.mac, true) } == true
            val isNear = near.contains(m) || (S.connected.value && m == curMac)
            val blocked = picking && picked.isNotEmpty() && Group.family(picked[0]) != Group.family(b.mac)
            Row(Modifier.fillMaxWidth().alpha(if (blocked) 0.35f else 1f).clip(RoundedCornerShape(16.dp)).background(if (sel || inGroup) Pink.copy(alpha = 0.08f) else CardBg)
                .border(if (sel || inGroup) 2.dp else 1.dp, if (sel || inGroup) Pink else Bd, RoundedCornerShape(16.dp))
                .combinedClickable(onClick = {
                    if (picking) { if (picked.contains(b.mac)) picked.remove(b.mac) else if (picked.size < 4 && !blocked) picked.add(b.mac) }
                    else if (!sel) Group.useBox(b.mac)
                }, onLongClick = { if (!picking) editBox = b }).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(if (sel || inGroup) Pink else Pink.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    T(if (picking) (if (picked.contains(b.mac)) "${picked.indexOf(b.mac) + 1}" else "+") else b.type.take(1), 17, FontWeight.ExtraBold, color = if (sel || inGroup) Color.White else Pink)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T(Group.title(b), 15, FontWeight.Bold, maxLines = 1)
                    T(b.type + (if (b.nick.isNotBlank()) " · " + Group.real(b) else ""), 12, color = Grey, maxLines = 1)
                    T(ago(b.last), 11, color = Grey)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (isNear) OkGreen else Color(0xFFB8BCC6))); Spacer(Modifier.width(4.dp))
                        T(L.tr(if (isNear) "Ở gần" else "Chưa thấy"), 11, FontWeight.SemiBold, color = Grey)
                    }
                    if (sel && !picking) T(L.tr("ĐANG NỐI"), 11, FontWeight.ExtraBold, color = Pink)
                    else if (inGroup) T(L.tr("TRONG NHÓM"), 11, FontWeight.ExtraBold, color = Pink)
                }
            }
        }
    }

    if (naming) {
        var name by remember { mutableStateOf("Nhóm ${Group.groups.size + 1}") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { T(L.tr("Tên nhóm"), 16, FontWeight.ExtraBold) },
            text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { Group.addGroup(name, picked.toList()); naming = false; picking = false; picked.clear() }) { T(L.tr("Lưu"), 14, FontWeight.Bold, color = Pink) } },
            dismissButton = { TextButton(onClick = { naming = false }) { T(L.tr("Hủy"), 14, color = Grey) } }
        )
    }
    editBox?.let { b ->
        var nick by remember(b) { mutableStateOf(b.nick) }
        AlertDialog(
            onDismissRequest = { editBox = null },
            title = { T(Group.real(b), 16, FontWeight.ExtraBold) },
            text = { Column { T(L.tr("Tên dễ nhớ (ví dụ: Camry nhà)"), 13, color = Grey); OutlinedTextField(nick, { nick = it.take(40) }, singleLine = true) } },
            confirmButton = { TextButton(onClick = { Group.rename(b, nick); editBox = null }) { T(L.tr("Lưu"), 14, FontWeight.Bold, color = Pink) } },
            dismissButton = { TextButton(onClick = { Group.forget(b); editBox = null }) { T(L.tr("Xóa khỏi danh sách"), 14, color = Color(0xFFD9453A)) } }
        )
    }
    editGroup?.let { g ->
        var name by remember(g) { mutableStateOf(g.name) }
        AlertDialog(
            onDismissRequest = { editGroup = null },
            title = { T(L.tr("Sửa nhóm"), 16, FontWeight.ExtraBold) },
            text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { Group.renameGroup(g, name); editGroup = null }) { T(L.tr("Lưu"), 14, FontWeight.Bold, color = Pink) } },
            dismissButton = { TextButton(onClick = { Group.removeGroup(g); editGroup = null }) { T(L.tr("Xóa nhóm"), 14, color = Color(0xFFD9453A)) } }
        )
    }
}
