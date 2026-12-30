package vn.sklight.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID
import androidx.compose.runtime.mutableStateOf
import java.util.concurrent.ConcurrentLinkedQueue

class Dev(val name: String, val mac: String, val rssi: Int)

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class BleLed(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val iapH by lazy { android.os.HandlerThread("iap").also { it.start() }.let { Handler(it.looper) } }
    private val adapter: BluetoothAdapter? =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private var gatt: BluetoothGatt? = null
    private var wch: BluetoothGattCharacteristic? = null
    private class Item(val key: Int, val data: ByteArray) { var tries = 0 }
    private val q = ConcurrentLinkedQueue<Item>()
    private var pumping = false
    private var wantMac: String? = null
    private var retry = 0                  // số lần nối lại liền nhau chưa được: nối lại thưa dần để đỡ tốn pin
    private var lostSpoken = false         // đã đọc "mất kết nối" cho lần mất này
    private var scanning = false
    private var disc = false                      // đã gọi dò dịch vụ cho kết nối hiện tại chưa
    @Volatile var lastSetMs = 0L
    @Volatile var ownFxMs = 0L                      // lần gần nhất app tự ghi lệnh màu (01), hiệu ứng (02) hoặc hướng chạy (07) xuống hộp

    /**
     * Đồng bộ chiều hộp -> app cho chế độ đèn: 4 giây hỏi lại hộp một lần bằng lệnh đọc 7C 02 (lệnh app vẫn dùng lúc kết nối).
     * Không hỏi khi app vừa tự gửi lệnh, đang cảnh báo, đang chạy chế độ do app điều khiển hoặc hàng đợi còn lệnh.
     */
    private val modePoll = object : Runnable {
        override fun run() {
            try {
                val now = System.currentTimeMillis()
                if (S.connected.value && !paused && !X.snapOn && Auto.main.intValue == 0 && S.alertKind.intValue == 0 && !Sim.running.value &&
                    now >= S.syncUntil && now - ownFxMs > 2500 && q.isEmpty()) put(Protocol.query(0x02), 41)
            } catch (_: Exception) {}
            main.postDelayed(this, 4000)
        }
    }
    /** Gói quảng bá Bluetooth gần nhất của từng hộp (để tìm số seri). */
    val adv = HashMap<String, ByteArray>()
    @Volatile var mtu = 23                           // MTU đã thỏa thuận với hộp (mặc định 23)
    @Volatile private var paused = false            // đang đọc thông tin hộp: tạm dừng hàng đợi ghi
    private var readDone: ((ByteArray?) -> Unit)? = null

    private fun u(s: String) = UUID.fromString("0000$s-0000-1000-8000-00805f9b34fb")
    private val svcId = u("ae30"); private val wId = u("ae01"); private val nId = u("ae02")
    private val cccd = u("2902")
    /** Đang nối hộp giao thức chữ (ATW / RCH): chỉ cho lệnh chữ <...> đi xuống hộp. */
    @Volatile var txt = false
        private set
    private var wType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
    private var tnch: BluetoothGattCharacteristic? = null

    val ready get() = adapter?.isEnabled == true

    // Màn xe Android 10 đôi khi tự tắt rồi bật lại Bluetooth (lỗi 1.4.151 báo "Bluetooth đang tắt"): theo dõi trạng thái Bluetooth,
    // tắt thì dọn kết nối cũ, bật lại thì tự nối lại hộp / nhóm đang dùng, không bắt người dùng bấm Quét lại.
    private val btWatch = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: android.content.Intent) {
            when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> main.post {
                    if (Demo.on.value) return@post
                    val lostMac = gatt?.device?.address ?: wantMac
                    try { gatt?.close() } catch (_: Exception) {}
                    gatt = null; wch = null; disc = false
                    if (S.connected.value) S.lostAt = System.currentTimeMillis()
                    // 23/12/2026 thử trên máy thật: tắt Bluetooth giữa lúc nạp CAN đi qua nhánh này (không qua onConnectionStateChange), nên cũng phải hẹn nạp tiếp ở đây
                    if (S.connected.value && lostMac != null) flashLost(lostMac)
                    S.connected.value = false; S.scanning.value = false
                    S.conn.value = "Bluetooth đang tắt"
                }
                BluetoothAdapter.STATE_ON -> main.postDelayed({
                    if (Demo.on.value) return@postDelayed
                    S.conn.value = "Chưa kết nối"; retry = 0
                    val m = wantMac
                    if (m != null && gatt == null) connect(m) else S.autoConnect()
                    Group.resumeExtras()
                }, 2500)
            }
        }
    }
    init {
        try {
            val f = android.content.IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(btWatch, f, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(btWatch, f)
        } catch (_: Exception) {}
    }
    /** 0 = dùng được, 1 = máy không có Bluetooth (hoặc không có Bluetooth năng lượng thấp), 2 = Bluetooth đang tắt. */
    val btState: Int get() = when {
        adapter == null || !ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_BLUETOOTH_LE) -> 1
        !adapter.isEnabled -> 2
        else -> 0
    }
    /** Đang có kết nối hoặc đang kết nối dở: không mở thêm kết nối thứ hai. */
    val busy get() = gatt != null

    // ---------------- tên hộp ----------------
    // Một số màn hình xe Android 10 trả tên Bluetooth là "noName" sau khi nối (lỗi 1.4.145): lấy tên từ gói quảng bá lúc quét,
    // không có thì lấy tên đã lưu ở Hộp của tôi.
    private val advName = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun goodName(n: String?, mac: String) = !n.isNullOrBlank() && !n.equals("noName", true) && !n.equals(mac, true) && !n.equals("null", true)
    @SuppressLint("MissingPermission")
    fun nameOf(d: BluetoothDevice): String {
        val mac = d.address
        val sys = try { d.name } catch (_: Exception) { null }
        return advName[mac.uppercase()] ?: sys?.takeIf { goodName(it, mac) } ?: Group.byMac(mac)?.name?.takeIf { goodName(it, mac) } ?: sys ?: mac
    }

    // ---------------- quét ----------------
    /** Chẩn đoán lần quét gần nhất (màn hình xe Android không thấy hộp, 14/12): số địa chỉ Bluetooth LE bất kỳ thấy được, mã lỗi quét. */
    val seenAll = mutableStateOf(-1)
    val scanErr = mutableStateOf("")
    private val seenMacs = java.util.Collections.synchronizedSet(HashSet<String>())
    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            val name = listOf(r.scanRecord?.deviceName, r.device.name).firstOrNull { goodName(it, r.device.address) } ?: return
            advName[r.device.address.uppercase()] = name
            main.post { Group.fixName(r.device.address, name) }
            val ok = name.contains("CTH2") || name.contains("CZH2") || name.contains("Pocket") || name.contains("BT2") || name.contains("ATW", true) || name.startsWith("RCH", true)
            if (!ok) return
            val mac = r.device.address
            r.scanRecord?.bytes?.let { b -> adv[mac] = b; try { ctx.getSharedPreferences("advlog", Context.MODE_PRIVATE).edit().putString(mac, b.joinToString("") { "%02X".format(it) }).apply() } catch (_: Exception) {} }
            main.post { S.addDev(Dev(name, mac, r.rssi)) }
        }
    }

    fun scan() {
        val sc = adapter?.bluetoothLeScanner ?: run { val no = btState == 1; S.conn.value = if (no) "Máy này không có Bluetooth" else "Bluetooth đang tắt"; Speaker.err(ctx, if (no) "Máy này không có Bluetooth, không nối được hộp đèn." else "Bluetooth đang tắt. Hãy bật Bluetooth rồi thử lại."); return }
        if (scanning) return
        // 1.4.263: thiếu quyền thì báo rõ trong hộp chọn hộp đèn, trước đây chỉ hiện "Chưa thấy hộp nào"
        val need = if (Build.VERSION.SDK_INT >= 31) android.Manifest.permission.BLUETOOTH_SCAN else android.Manifest.permission.ACCESS_FINE_LOCATION
        val noPerm = ctx.checkSelfPermission(need) != android.content.pm.PackageManager.PERMISSION_GRANTED
        val permMsg = if (Build.VERSION.SDK_INT >= 31) "SK Light chưa có quyền Thiết bị ở gần (Bluetooth). Vào Cài đặt máy › Ứng dụng › SK Light › Quyền để bật." else "SK Light chưa có quyền Vị trí nên máy không cho tìm hộp đèn. Vào Cài đặt máy › Ứng dụng › SK Light › Quyền để bật."
        scanErr.value = if (noPerm) permMsg else ""
        scanning = true; S.devices.clear(); S.scanning.value = true
        try { sc.startScan(scanCb) } catch (e: Exception) { scanning = false; S.scanning.value = false; if (scanErr.value.isEmpty()) scanErr.value = permMsg; return }      // 15/12: trả về đúng như 1.4.216 (bỏ phần chẩn đoán quét)
        main.postDelayed({ stopScan() }, 7000)
    }

    fun stopScan() {
        if (!scanning) return
        scanning = false; S.scanning.value = false
        try { adapter?.bluetoothLeScanner?.stopScan(scanCb) } catch (_: Exception) {}
    }

    // ---------------- kết nối ----------------
    fun connect(mac: String) {
        if (Demo.on.value) Demo.stop(ctx, false)          // chọn hộp thật thì thoát chế độ demo
        // nối một hộp khác hộp chính của nhóm đang điều khiển: thôi điều khiển nhóm
        if (Group.active.intValue >= 0 && Group.groups.getOrNull(Group.active.intValue)?.macs?.firstOrNull()?.equals(mac, true) != true) Group.stop()
        stopScan()
        S.userOff = false
        wantMac = mac
        S.savedMac = mac
        S.loadBoxPos(mac)
        if (rawNext && !mac.equals(rawMac, true)) { rawNext = false; rawHold = false }      // người dùng chọn hộp khác trong lúc chờ nối lại để nạp: không nạp vào hộp đó
        S.blk = null; S.moKhoaLan = 0; S.clim = null; S.blkVer.intValue++; S.fac = null; S.p07 = null; S.got06 = false; S.got08 = false; S.m1 = 0; main.post { X.clear() }          // cài đặt đọc từ hộp trước không dùng cho lần kết nối mới (có thể là hộp khác)
        val dev = try { adapter?.getRemoteDevice(mac) } catch (e: Exception) { null } ?: return
        val had = gatt != null
        closeGatt()
        S.conn.value = "Đang kết nối…"
        advName[mac.uppercase()]?.let { S.devName.value = it }       // tên của hộp đang nối (trước còn hiện tên hộp cũ)
        // Màn xe Android 10 trở xuống: vừa đóng kết nối cũ mà mở ngay kết nối mới thì hay lỗi 133 hoặc treo không trả lời (lỗi chuyển hộp 29/11/2026).
        // Chờ một chút sau khi đóng, và có hẹn giờ: 12 giây chưa nối được thì đóng rồi thử lại.
        val wait = if (Build.VERSION.SDK_INT <= 29 && (had || System.currentTimeMillis() - closedAt < 1000)) 900L else 0L
        val token = ++connTok
        main.postDelayed({
            if (token != connTok || wantMac != mac || gatt != null) return@postDelayed
            val g = try { if (Build.VERSION.SDK_INT >= 23) dev.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE) else dev.connectGatt(ctx, false, cb) } catch (_: Exception) { null }
            gatt = g
            if (g == null) { main.postDelayed({ if (token == connTok && wantMac == mac && gatt == null) connect(mac) }, 1500); return@postDelayed }
            main.postDelayed({
                if (token == connTok && gatt === g && !S.connected.value && wantMac == mac) { tries12++; closeGatt(); S.conn.value = "Nối lại… (hộp không trả lời 12 giây, lần $tries12)"; connect(mac) }
            }, 12000)
        }, wait)
    }
    private var connTok = 0
    private var tries12 = 0
    private var closedAt = 0L

    /** Đang nối hoặc đang thử nối lại một hộp. */
    val wants: Boolean get() = wantMac != null

    /** Nối lại để nạp phần mềm CAN (app gốc LAMP&FRGN IapUpgradeViewModel.connectByMcu: ngắt, chờ 0,5 giây, nối lại, không bắt tay). */
    @Volatile var rawNext = false
    /** Từ lúc ngắt để nạp CAN tới khi Iap.begin: không cho lệnh nào khác (hỏi trạng thái xe ngầm, hỏi chế độ…) đi xuống hộp,
     *  để hộp nối lại "trần" như app gốc (hộp xóa hộp phụ, dồn sức cho việc nạp). */
    @Volatile var rawHold = false
    /** Thuộc tính kênh ghi AE01 (bit 0x04 ghi không xác nhận, 0x08 ghi có xác nhận). */
    val wProps: Int get() = wch?.properties ?: 0
    /** Kiểu ghi khi nạp: như app gốc (RxAndroidBle dùng kiểu mặc định Android của kênh): kênh có "ghi không xác nhận" thì dùng, không thì ghi có xác nhận. */
    private fun iapType(c: BluetoothGattCharacteristic) =
        if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
    private var rawMac = ""
    /** Vừa mất kết nối với hộp [mac] (gọi trên luồng chính, trước khi tự nối lại). Đang nạp dở thì hẹn lần nối tới là kết nối trần rồi nạp tiếp. */
    private fun flashLost(mac: String) {
        if (wantMac == null || !Iap.onLost()) return
        rawSeq++; rawMac = mac; rawNext = true; rawHold = true; q.clear(); retryItem = null
    }
    /** Số thứ tự lượt nối trần. Thử máy thật 23/12/2026: hẹn giờ 20 / 25 giây của lần bấm Bắt đầu xoá nhầm lượt "nối lại để nạp tiếp" tới sau nó,
     *  nên mỗi hẹn giờ chỉ được đụng vào đúng lượt đã đặt ra nó. */
    @Volatile var rawSeq = 0
    /** Nạp xong: nối lại kiểu thường (có bắt tay) để app đọc lại cài đặt và đặt lại loại xe, người dùng không phải tự ngắt nối. [at] = connAt lúc hộp báo xong. */
    fun reconnectAfterFlash(at: Long) {
        val m = gatt?.device?.address ?: return
        if (at != connAt || !S.connected.value || Iap.busy || rawNext || wantMac == null) return      // kết nối đã tự rớt và nối lại, hoặc người dùng đã ngắt
        S.quietUntil = System.currentTimeMillis() + 30000L
        closeGatt(); S.connected.value = false; S.conn.value = "Nối lại sau khi nạp…"
        main.postDelayed({ if (wantMac == m && gatt == null) connect(m) }, Upg.RECONNECT_GAP_MS)
    }
    fun reconnectRaw(): Boolean {
        val m = gatt?.device?.address ?: wantMac ?: return false
        rawMac = m
        val seq = ++rawSeq
        rawNext = true; rawHold = true; q.clear(); retryItem = null
        main.postDelayed({ if (rawSeq == seq) rawHold = false }, 25000)
        Group.stop(); closeGatt(); S.connected.value = false; S.conn.value = "Nối lại để nạp…"
        main.postDelayed({ connect(m) }, 500)
        return true
    }

    fun disconnect() { if (Demo.on.value) { Demo.stop(ctx, false); return }; rawNext = false; rawHold = false; Group.stop(); val was = S.connected.value; wantMac = null; closeGatt(); S.connected.value = false; if (was && !S.quiet()) Greet.onLost(ctx); S.conn.value = "Chưa kết nối" }

    private fun closeGatt() {
        q.clear(); wch = null
        try { gatt?.disconnect() } catch (_: Exception) {}
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null; mtu = 23; closedAt = System.currentTimeMillis()
    }

    /** Lúc nối xong (trang chẩn đoán tính thời gian kết nối). */
    @Volatile var connAt = 0L
    /** Đo sóng Bluetooth tới hộp (chỉ khi người dùng bấm ở trang chẩn đoán). */
    @android.annotation.SuppressLint("MissingPermission")
    fun readRssi(): Boolean = try { gatt?.readRemoteRssi() == true } catch (_: Exception) { false }

    private val cb = object : BluetoothGattCallback() {
        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) main.post { S.rssi.intValue = rssi; S.rssiAt = System.currentTimeMillis() }
        }
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                retry = 0; lostSpoken = false
                // Xin tăng cỡ gói như app gốc của hộp (mặc định chỉ 20 byte mỗi lần ghi, lệnh số LED dài 21 byte sẽ bị cắt).
                main.post {
                    S.conn.value = "Đang dò dịch vụ…"
                    disc = false
                    val asked = try { g.requestMtu(247) } catch (_: Exception) { false }
                    if (asked) main.postDelayed({ discover(g) }, 1500) else discover(g)      // hộp không trả lời thì vẫn đi tiếp
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                main.post {
                    if (gatt != null && gatt !== g) { try { g.close() } catch (_: Exception) {}; return@post }      // báo trễ của kết nối cũ (đã chuyển sang hộp khác): bỏ qua
                    if (Demo.on.value) { try { g.close() } catch (_: Exception) {}; return@post }      // 1.4.266: báo trễ của hộp thật sau khi vào demo
                    val wasConn = S.connected.value
                    if (wasConn) S.lostAt = System.currentTimeMillis()
                    S.connected.value = false; android.util.Log.i("SKBT", "MAT")
                    // 1.4.263: mất kết nối giữa lúc nạp CAN: lần nối lại tới là kết nối trần rồi nạp tiếp, không gửi chuỗi lệnh hỏi vào hộp đang ở bộ nạp
                    if (wasConn) flashLost(g.device.address)
                    // 15/12/2026: màn hình xe không nối được Pocket Link (ATW / RCH vẫn được): hiện mã lỗi Android và số lần thử để chẩn đoán
                    S.conn.value = if (wasConn) "Mất kết nối" else "Không nối được (mã $status, lần ${retry + 1})"
                    val bye = S.quiet() || (wasConn && wantMac != null && Greet.onLost(ctx))
                    if (!bye && wantMac != null && !lostSpoken && S.appVisible && !S.userOff) { lostSpoken = true; Speaker.err(ctx, "Mất kết nối với hộp đèn.", 60000L) }
                    wch = null
                    try { g.close() } catch (_: Exception) {}
                    if (gatt === g) gatt = null
                    val m = wantMac
                    if (m != null) { val wait = if (!wasConn && retry < 2) 1200L else minOf(3000L shl minOf(retry, 4), 60000L); retry++; main.postDelayed({ if (wantMac == m && gatt == null) connect(m) }, wait) }
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { if (status == BluetoothGatt.GATT_SUCCESS) this@BleLed.mtu = mtu; main.post { discover(g) } }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            var svc = g.getService(svcId)
            var w = svc?.getCharacteristic(wId)
            var tn: BluetoothGattCharacteristic? = null
            txt = false; wType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            if (w == null) {
                // hộp ATW / RCH (giao thức chữ): không có AE30. Ưu tiên dịch vụ FFE0, không có thì lấy dịch vụ riêng đầu tiên có đủ kênh báo + kênh ghi (như app gốc).
                val P = BluetoothGattCharacteristic.PROPERTY_NOTIFY; val W = BluetoothGattCharacteristic.PROPERTY_WRITE; val WN = BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                val cand = g.services.filter { sv -> val id = sh(sv.uuid).lowercase(); id != "1800" && id != "1801" && id != "180a" }
                    .sortedBy { sv -> if (sh(sv.uuid).equals("ffe0", true)) 0 else 1 }
                for (sv in cand) {
                    val nn = sv.characteristics.firstOrNull { it.properties and P != 0 }
                    val ww = sv.characteristics.firstOrNull { it.properties and (W or WN) != 0 }
                    if (nn != null && ww != null) { svc = sv; w = ww; tn = nn; txt = true; if (ww.properties and W != 0) wType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; break }
                }
            }
            if (w == null) { main.post { S.conn.value = "Không thấy dịch vụ AE30"; if (S.appVisible) Speaker.err(ctx, "Không điều khiển được hộp này. Hộp không đúng loại hoặc đang bận.", 30000L) }; return }
            wch = w; tnch = tn
            val n = if (txt) tn else svc?.getCharacteristic(nId)
            if (n != null) {
                g.setCharacteristicNotification(n, true)
                val d = n.getDescriptor(cccd)
                if (d != null) {
                    if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    else { d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(d) }
                    return
                }
            }
            ready(g)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            val h = descDone
            if (h != null) h() else if (tap == null) ready(g)          // đang thử kênh JieLi: bật báo thêm không được chạy lại phần "đã kết nối"
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val v = c.value
            if (v != null) onNotify(c, v)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { onNotify(c, value) }

        @Deprecated("API < 33")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            val v = if (status == BluetoothGatt.GATT_SUCCESS) c.value else null
            main.post { readDone?.invoke(v) }
        }
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            main.post { readDone?.invoke(if (status == BluetoothGatt.GATT_SUCCESS) value else null) }
        }
    }

    // ---------------- tìm số seri: đọc mọi đặc tính đọc được của hộp ----------------
    class Probe(val svc: String, val ch: String, val props: String, val value: ByteArray?)

    /** Đọc lần lượt mọi đặc tính có quyền đọc (kể cả dịch vụ Device Information 180A nếu hộp có). Trả về danh sách qua [done]. */
    fun probe(done: (List<Probe>) -> Unit) {
        val g = gatt ?: run { done(emptyList()); return }
        val all = ArrayList<Pair<BluetoothGattService, BluetoothGattCharacteristic>>()
        for (s in g.services ?: emptyList()) for (c in s.characteristics ?: emptyList()) all.add(s to c)
        val out = ArrayList<Probe>()
        fun pr(c: BluetoothGattCharacteristic): String {
            val p = c.properties; val l = ArrayList<String>()
            if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) l.add("đọc")
            if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) l.add("ghi")
            if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) l.add("ghi nhanh")
            if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) l.add("báo")
            if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) l.add("báo xác nhận")
            return l.joinToString(", ")
        }
        paused = true
        var i = 0
        lateinit var next: () -> Unit
        val timeout = Runnable { readDone?.invoke(null) }
        next = next@{
            while (i < all.size && all[i].second.properties and BluetoothGattCharacteristic.PROPERTY_READ == 0) {
                out.add(Probe(all[i].first.uuid.toString(), all[i].second.uuid.toString(), pr(all[i].second), null)); i++
            }
            if (i >= all.size || gatt !== g) { readDone = null; paused = false; done(out); return@next }
            val (s, c) = all[i]
            readDone = { v ->
                main.removeCallbacks(timeout)
                readDone = null
                out.add(Probe(s.uuid.toString(), c.uuid.toString(), pr(c), v)); i++
                main.postDelayed({ next() }, 60)
            }
            val ok = try { g.readCharacteristic(c) } catch (_: Exception) { false }
            if (!ok) readDone?.invoke(null) else main.postDelayed(timeout, 1500)
        }
        main.postDelayed({ next() }, 300)          // chờ hàng đợi ghi đang chạy dừng hẳn
    }

    // ---------------- thử kênh riêng của chip JieLi (RCSP): hỏi địa chỉ Bluetooth của chính hộp ----------------
    // Mục đích: iPhone không đọc được địa chỉ Bluetooth, nên cần một cách khác để nhận ra từng hộp (kích hoạt theo hộp).
    // Khung RCSP (theo thư viện jl_bt_ota của JieLi): FE DC BA | cờ | mã lệnh | dài (2 byte) | số thứ tự | dữ liệu | EF.
    // Lệnh 03 (GetTargetInfo) chỉ HỎI thông tin; thuộc tính 17 trong câu trả lời là địa chỉ BLE, thuộc tính 2 là địa chỉ EDR.
    @Volatile private var tap: ((String, ByteArray) -> Unit)? = null
    @Volatile private var descDone: (() -> Unit)? = null

    private fun sh(u: UUID) = u.toString().let { if (it.endsWith("-0000-1000-8000-00805f9b34fb")) it.substring(4, 8) else it }

    private fun onNotify(c: BluetoothGattCharacteristic, v: ByteArray) {
        val h = tap
        if (txt) { if (h != null) h(sh(c.service?.uuid ?: svcId) + "/" + sh(c.uuid), v.copyOf()); if (c === tnch || c.uuid == tnch?.uuid) { val cp = v.copyOf(); main.post { Tx.rx(cp) } }; return }
        val own = c.uuid == nId && c.service?.uuid == svcId
        if (h != null) h(sh(c.service?.uuid ?: svcId) + "/" + sh(c.uuid), v.copyOf())
        if (h == null || own) rx(v)               // báo từ kênh khác (chỉ bật lúc thử) không đưa vào bộ đọc lệnh đèn
    }

    class JlResult(val log: List<String>, val bleAddr: String?, val edrAddr: String?, val channel: String?)

    fun jlProbe(done: (JlResult) -> Unit) {
        val g = gatt ?: run { done(JlResult(listOf("Chưa kết nối hộp đèn."), null, null, null)); return }
        paused = true
        Thread {
            val log = ArrayList<String>()
            var ble: String? = null; var edr: String? = null; var chan: String? = null
            try {
                val inbox = java.util.concurrent.LinkedBlockingQueue<Pair<String, ByteArray>>()
                tap = { ch, v -> inbox.offer(ch to v) }
                fun hx(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }
                fun mac(b: ByteArray) = b.joinToString(":") { "%02X".format(it) }
                fun wr(c: BluetoothGattCharacteristic, data: ByteArray): Boolean {
                    val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    repeat(6) {
                        val ok = try {
                            if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, data, type) == 0
                            else { c.writeType = type; c.value = data; g.writeCharacteristic(c) }
                        } catch (_: Exception) { false }
                        if (ok) { log.add("   → " + hx(data)); return true }
                        Thread.sleep(70)
                    }
                    log.add("   → (máy không gửi được) " + hx(data)); return false
                }
                /** Chờ báo về tối đa [ms]; ghi lại mọi gói; [stop] trả true thì dừng sớm. */
                fun collect(ms: Long, stop: (ByteArray) -> Boolean): Boolean {
                    val end = System.currentTimeMillis() + ms
                    while (true) {
                        val left = end - System.currentTimeMillis()
                        if (left <= 0) return false
                        val it = inbox.poll(left, java.util.concurrent.TimeUnit.MILLISECONDS) ?: return false
                        log.add("   ← " + it.first + ": " + hx(it.second))
                        if (stop(it.second)) return true
                    }
                }
                /** Tìm khung trả lời của lệnh 03 trong dữ liệu đã nhận; trả về (trạng thái, phần thuộc tính). */
                fun reply03(b: ByteArray): Pair<Int, ByteArray>? {
                    var i = 0
                    while (i + 8 <= b.size) {
                        if ((b[i].toInt() and 0xFF) == 0xFE && (b[i + 1].toInt() and 0xFF) == 0xDC && (b[i + 2].toInt() and 0xFF) == 0xBA) {
                            val flag = b[i + 3].toInt() and 0xFF; val op = b[i + 4].toInt() and 0xFF
                            val len = ((b[i + 5].toInt() and 0xFF) shl 8) or (b[i + 6].toInt() and 0xFF)
                            val end = i + 7 + len
                            if (end >= b.size) return null                 // chưa đủ khung, chờ gói tiếp
                            if ((b[end].toInt() and 0xFF) == 0xEF) {
                                if (op == 0x03 && flag and 0x80 == 0 && len >= 2) return (b[i + 7].toInt() and 0xFF) to b.copyOfRange(i + 9, end)
                                i = end + 1; continue
                            }
                        }
                        i++
                    }
                    return null
                }
                fun attrs(d: ByteArray) {
                    var i = 0
                    while (i + 2 <= d.size) {
                        val n = d[i].toInt() and 0xFF
                        if (n == 0 || i + 1 + n > d.size) break
                        val t = d[i + 1].toInt() and 0xFF
                        val v = d.copyOfRange(i + 2, i + 1 + n)
                        log.add("   • thuộc tính $t: " + hx(v))
                        if (t == 17 && v.size >= 7) ble = mac(v.copyOfRange(1, 7))
                        if (t == 2 && v.size >= 6) edr = mac(v.copyOfRange(0, 6))
                        i += n + 1
                    }
                }
                Thread.sleep(350)                                          // chờ hàng đợi lệnh đèn dừng hẳn
                val std = setOf("1800", "1801", "180a")
                val svcs = (g.services ?: emptyList()).filter { sh(it.uuid) !in std }
                log.add("--- Bật báo ở các kênh ---")
                for (s in svcs) for (c in s.characteristics ?: emptyList()) {
                    val p = c.properties
                    val nt = p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0
                    val ind = p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
                    if (!nt && !ind) continue
                    if (s.uuid == svcId && c.uuid == nId) continue          // kênh lệnh đèn đã bật sẵn
                    val d = c.getDescriptor(cccd) ?: continue
                    try { g.setCharacteristicNotification(c, true) } catch (_: Exception) {}
                    val sem = java.util.concurrent.Semaphore(0)
                    descDone = { sem.release() }
                    val v = if (nt) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                    val ok = try {
                        if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, v) == 0 else { d.value = v; g.writeDescriptor(d) }
                    } catch (_: Exception) { false }
                    val got = ok && sem.tryAcquire(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
                    descDone = null
                    log.add(sh(s.uuid) + "/" + sh(c.uuid) + ": " + if (got) "đã bật" else "không bật được")
                    Thread.sleep(80)
                }
                collect(400) { false }                                      // gói hộp tự gửi ngay sau khi bật báo (nếu có)
                // Kênh để ghi: ưu tiên dịch vụ AE00 (kênh RCSP chuẩn của JieLi), kênh lệnh đèn AE30/AE01 thử sau cùng.
                val ws = ArrayList<Pair<BluetoothGattService, BluetoothGattCharacteristic>>()
                for (s in svcs) for (c in s.characteristics ?: emptyList()) {
                    val p = c.properties
                    if (p and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) == 0) continue
                    if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) { log.add("Bỏ qua " + sh(s.uuid) + "/" + sh(c.uuid) + " (ô cấu hình, không phải kênh lệnh)"); continue }
                    ws.add(s to c)
                }
                fun rank(x: Pair<BluetoothGattService, BluetoothGattCharacteristic>) = when {
                    sh(x.first.uuid) == "ae00" -> 0
                    x.first.uuid != svcId -> 1
                    x.second.uuid != wId -> 2
                    else -> 3
                }
                ws.sortBy { rank(it) }
                val auth = try { com.jieli.jl_bt_ota.impl.RcspAuth.open() } catch (t: Throwable) { null }
                if (auth == null) log.add("Máy này không nạp được thư viện xác thực JieLi (" + com.jieli.jl_bt_ota.impl.RcspAuth.error + "): chỉ thử hỏi thẳng.")
                var sn = 0
                for ((s, c) in ws) {
                    if (chan != null || gatt !== g) break
                    val name = sh(s.uuid) + "/" + sh(c.uuid)
                    log.add("--- Thử kênh $name ---")
                    inbox.clear()
                    fun ask(): Boolean {
                        val acc = java.io.ByteArrayOutputStream()
                        val f = byteArrayOf(0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0xC0.toByte(), 0x03, 0x00, 0x06, (sn++ and 0xFF).toByte(), -1, -1, -1, -1, 0x00, 0xEF.toByte())
                        if (!wr(c, f)) return false
                        return collect(1300) { v ->
                            acc.write(v)
                            val r = reply03(acc.toByteArray())
                            if (r != null) { chan = name; log.add("   Hộp TRẢ LỜI lệnh hỏi thông tin, trạng thái " + r.first + ":"); attrs(r.second); true } else false
                        }
                    }
                    if (ask()) break
                    if (auth == null) { log.add("   Không trả lời."); continue }
                    // Bước xác thực của JieLi: app gửi số ngẫu nhiên → hộp trả bản mã hóa → app báo "pass" → hộp gửi số của nó → app trả bản mã hóa → hộp báo "pass".
                    log.add("   Không trả lời khi hỏi thẳng, thử xác thực JieLi:")
                    var rnd = auth.getRandomAuthData()
                    var k = 0
                    while (rnd != null && rnd.any { (it.toInt() and 0xFF) == 0x2E } && k++ < 30) rnd = auth.getRandomAuthData()      // tránh byte mở đầu lệnh đèn
                    if (rnd == null || rnd.size != 17) { log.add("   Thư viện không tạo được số ngẫu nhiên."); continue }
                    if (!wr(c, rnd)) continue
                    var devEnc: ByteArray? = null
                    collect(1500) { v -> if (v.size == 17 && v[0].toInt() == 1) { devEnc = v; true } else false }
                    val de = devEnc
                    if (de == null) { log.add("   Hộp không trả lời xác thực ở kênh này."); continue }
                    val exp = auth.getEncryptedAuthData(rnd)
                    log.add("   Hộp trả lời xác thực: " + if (exp != null && exp.contentEquals(de)) "KHỚP khóa chuẩn của JieLi" else "KHÔNG khớp khóa chuẩn (hộp dùng khóa riêng)")
                    wr(c, byteArrayOf(2, 0x70, 0x61, 0x73, 0x73))
                    var devRnd: ByteArray? = null
                    collect(2500) { v -> if (v.size == 17 && v[0].toInt() == 0) { devRnd = v; true } else false }
                    val dr = devRnd
                    if (dr == null) log.add("   Hộp không gửi số của nó.")
                    else {
                        val e = auth.getEncryptedAuthData(dr)
                        if (e != null) wr(c, e)
                        val pass = collect(2500) { v -> v.size == 5 && v[0].toInt() == 2 }
                        log.add(if (pass) "   Xác thực XONG." else "   Hộp không báo xác thực xong.")
                    }
                    if (ask()) break
                    log.add("   Sau xác thực vẫn không trả lời lệnh hỏi thông tin.")
                }
                if (ws.isEmpty()) log.add("Hộp không có kênh ghi nào để thử.")
            } catch (t: Throwable) { log.add("Lỗi khi thử: $t") }
            tap = null; descDone = null; paused = false
            val r = JlResult(log, ble, edr, chan)
            main.post { done(r) }
        }.start()
    }

    private fun discover(g: BluetoothGatt) {
        if (disc || gatt !== g) return
        disc = true
        try { g.discoverServices() } catch (_: Exception) {}
    }

    // 1.4.151 từng đọc tên trong dịch vụ 1800/2A00 lúc nối: màn xe Android 10 bị sập Bluetooth ngay sau đó, nên bỏ (1.4.153).
    private fun ready(g: BluetoothGatt) = ready2(g)

    private fun ready2(g: BluetoothGatt) {
        main.post {
            S.connected.value = true; android.util.Log.i("SKBT", "NOI"); tries12 = 0
            connAt = System.currentTimeMillis(); S.rssi.intValue = 0
            val nm = nameOf(g.device)
            S.devName.value = nm
            S.conn.value = "Đã kết nối"
            Act.onConnected(g.device.address)
            // màn xe chỉ ngủ chứ không tắt hẳn thì không có tín hiệu khởi động: nối lại được hộp sau khi mất từ 1 phút trở lên (xe vừa nổ máy) cũng tự mở app
            if (S.lostAt != 0L && System.currentTimeMillis() - S.lostAt > 60000L) S.openUi(ctx)
            S.lostAt = 0L
            val q = S.quiet(); S.quietUntil = 0L
            if (!q) Greet.onConnected(ctx)
            if (!q) Weather.onConnected(ctx)
            if (!q && !S.isCar.value && L.cur.intValue == 0) Speaker.say(ctx, "Đã kết nối với hộp đèn", force = true)      // điện thoại: có giọng báo đã kết nối; màn hình ô tô đã có lời chào nên không đọc
            Notice.show(ctx, L.tr("Đã kết nối với " + S.devName.value))
            S.isCzh.value = nm.contains("CZH2")
            S.txt.value = txt
            Group.remember(g.device.address, nm, txt)
            if (txt) { main.postDelayed({ Tx.onConnected() }, 800); return@post }
            // Nối lại để nạp phần mềm CAN: như app gốc, không gửi gói mở app / lệnh hỏi nào, để Iap bắt đầu trên kết nối "trần".
            if (rawNext) { rawNext = false; main.postDelayed({ Iap.begin() }, 800); return@post }
            X.onConnect(g.device.address)
            // Gói mở app + độ sáng trước; các lệnh hỏi gửi sau 700 ms để câu trả lời không rơi vào khoảng "vừa gửi lệnh" bị bỏ qua.
            main.postDelayed({
                val init = Protocol.init()
                put(init[0])
                if (S.on.value) S.sendBright()          // kết nối lại không bao giờ tự tắt đèn của hộp
                main.postDelayed({ S.restoreP07(); S.syncUntil = System.currentTimeMillis() + 4000; send(Protocol.query(0x01)); for (f in init.drop(1)) put(f) }, 700)
                main.removeCallbacks(modePoll); main.postDelayed(modePoll, 7000)
                if (!S.commonBox()) { val tok = connTok; main.postDelayed({ ensureBlocks(tok, 0) }, 2500) }
            }, 800)
        }
    }

    /**
     * 1.4.251: lúc mới kết nối hộp có thể chưa sẵn sàng (CAN đang khởi động) hoặc một lệnh hỏi bị rớt, khi đó khối cài đặt (05 / 0D / 07) không bao giờ đọc được
     * và màn hình báo "Chưa đọc được cài đặt từ hộp", chào mừng không chạy. Nay hỏi lại những khối còn thiếu mỗi 2 giây, tối đa 8 lần, cho tới khi đủ.
     */
    private fun ensureBlocks(tok: Int, n: Int) {
        if (tok != connTok || gatt == null || !S.connected.value || txt || Iap.busy || rawHold) return
        val miss = ArrayList<Int>()
        if (S.blk == null) miss.add(0x05)
        if (S.fac == null) miss.add(0x0D)
        if (S.p07 == null) miss.add(0x07)
        if (miss.isEmpty()) return
        for (b in miss) put(Protocol.query(b))
        if (n < 8) main.postDelayed({ ensureBlocks(tok, n + 1) }, 2000)
    }

    // ---------------- quét lệnh hỏi 7C xx: tìm mã riêng của hộp (chỉ hỏi, không ghi) ----------------
    /** Gửi lần lượt `2E 90 02 7C xx ck` với xx = 00..FF (lệnh HỎI), ghi lại những xx hộp trả lời kèm dữ liệu. */
    fun qryScan(onStep: (Int) -> Unit, done: (List<String>) -> Unit) {
        val g = gatt; val c = wch
        if (g == null || c == null) { done(listOf("Chưa kết nối hộp đèn.")); return }
        paused = true
        Thread {
            val out = ArrayList<String>()
            try {
                val inbox = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
                tap = { _, v -> inbox.offer(v) }
                var replied = 0
                for (xx in 0..255) {
                    inbox.clear()
                    val fr = Protocol.frame(0x90, 0x7C, xx)
                    var sent = false
                    repeat(5) {
                        if (!sent) {
                            sent = try {
                                if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, fr, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == 0
                                else { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE; c.value = fr; g.writeCharacteristic(c) }
                            } catch (_: Exception) { false }
                            if (!sent) Thread.sleep(60)
                        }
                    }
                    var got: ByteArray? = null
                    val end = System.currentTimeMillis() + 260
                    while (System.currentTimeMillis() < end) {
                        val v = inbox.poll(40, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                        val i = v.indexOfFirst { (it.toInt() and 0xFF) == 0x2E }
                        if (i >= 0 && v.size - i >= 5 && (v[i + 1].toInt() and 0xFF) == 0x7C) { got = v.copyOfRange(i, v.size); break }
                    }
                    if (got != null) {
                        replied++
                        val n = got[2].toInt() and 0xFF
                        val data = got.copyOfRange(4, minOf(got.size - 1, 3 + n))   // bỏ 2E 7C len xx và ck
                        val hx = data.joinToString(" ") { "%02X".format(it) }
                        val asc = data.map { b -> val ch = b.toInt() and 0xFF; if (ch in 32..126) ch.toChar() else '.' }.joinToString("")
                        out.add("7C %02X (%d byte): %s  [%s]".format(xx, data.size, hx.ifEmpty { "(trống)" }, asc))
                    }
                    main.post { onStep(xx) }
                }
                out.add(0, "Hộp trả lời $replied / 256 lệnh hỏi.")
            } catch (e: Exception) {
                out.add("Lỗi: ${e.message}")
            } finally {
                tap = null; paused = false
            }
            main.post { done(out) }
        }.start()
    }

    // ---------------- thử khối A9 (6 byte, chỉ có ở CZH2): đọc / ghi thử / trả về 00 ----------------
    /** mode 0: đọc A9; 1: ghi 6 byte thử rồi đọc lại; 2: ghi lại 6 byte 00 rồi đọc lại. Chỉ đụng khối A9. */
    fun blockA9(mode: Int, done: (List<String>) -> Unit) {
        val g = gatt; val c = wch
        if (g == null || c == null) { done(listOf("Chưa kết nối hộp đèn.")); return }
        paused = true
        Thread {
            val out = ArrayList<String>()
            try {
                val inbox = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
                tap = { _, v -> inbox.offer(v) }
                fun hx(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }
                fun put(fr: ByteArray): Boolean {
                    repeat(5) {
                        val ok = try {
                            if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, fr, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == 0
                            else { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE; c.value = fr; g.writeCharacteristic(c) }
                        } catch (_: Exception) { false }
                        if (ok) return true
                        Thread.sleep(60)
                    }
                    return false
                }
                fun readA9(): ByteArray? {
                    inbox.clear()
                    put(Protocol.frame(0x90, 0x7C, 0xA9))
                    val end = System.currentTimeMillis() + 700
                    while (System.currentTimeMillis() < end) {
                        val v = inbox.poll(50, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                        val i = v.indexOfFirst { (it.toInt() and 0xFF) == 0x2E }
                        if (i >= 0 && v.size - i >= 5 && (v[i + 1].toInt() and 0xFF) == 0x7C && (v[i + 3].toInt() and 0xFF) == 0xA9) {
                            val n = v[i + 2].toInt() and 0xFF
                            return v.copyOfRange(i + 4, minOf(v.size - 1, i + 3 + n))
                        }
                    }
                    return null
                }
                val before = readA9()
                out.add("A9 trước: " + (before?.let { hx(it) } ?: "hộp không trả lời"))
                if (mode != 0 && before != null) {
                    val data = if (mode == 1) intArrayOf(0x53, 0x4B, 0x01, 0x02, 0x03, 0x04) else IntArray(6)
                    val fr = Protocol.frame(0x8D, 0xA9, *data)
                    out.add("→ ghi: " + hx(fr))
                    if (!put(fr)) out.add("Máy không gửi được lệnh ghi.")
                    Thread.sleep(500)
                    val after = readA9()
                    out.add("A9 sau: " + (after?.let { hx(it) } ?: "hộp không trả lời"))
                    if (after != null) out.add(if (after.size == 6 && after.indices.all { (after[it].toInt() and 0xFF) == data[it] }) "GHI ĐƯỢC: hộp giữ đúng 6 byte vừa ghi." else "KHÔNG GHI ĐƯỢC: hộp không đổi theo lệnh ghi.")
                } else if (mode != 0) out.add("Hộp không có khối A9, không ghi.")
            } catch (e: Exception) {
                out.add("Lỗi: ${e.message}")
            } finally {
                tap = null; paused = false
            }
            main.post { done(out) }
        }.start()
    }

    // ---------------- thử ô ae30/ae10 (4 byte, đọc + ghi): có giữ được mã mình ghi không ----------------
    /** mode 0: đọc; 1: ghi 4 byte thử; 2: ghi 8 byte thử (kiểm giới hạn độ dài); 3: ghi 16 byte thử; 4: trả về toàn số 0 (đúng độ dài đang đọc). Chỉ đụng ô ae10. */
    fun cfg10(mode: Int, done: (List<String>) -> Unit) {
        val g = gatt ?: run { done(listOf("Chưa kết nối hộp đèn.")); return }
        val ch = g.getService(svcId)?.getCharacteristic(u("ae10")) ?: run { done(listOf("Hộp không có ô ae10.")); return }
        paused = true
        Thread {
            val out = ArrayList<String>()
            try {
                fun hx(b: ByteArray?) = b?.joinToString(" ") { "%02X".format(it) } ?: "không đọc được"
                fun rd(): ByteArray? {
                    val q = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
                    readDone = { v -> q.offer(v ?: ByteArray(0)) }
                    val ok = try { g.readCharacteristic(ch) } catch (_: Exception) { false }
                    val v = if (ok) q.poll(2, java.util.concurrent.TimeUnit.SECONDS) else null
                    readDone = null
                    return if (v == null || v.isEmpty()) null else v
                }
                Thread.sleep(300)
                val before = rd()
                out.add("ae10 trước: ${hx(before)} (${before?.size ?: 0} byte)")
                if (mode != 0) {
                    val data = when (mode) {
                        1 -> byteArrayOf(0x53, 0x4B, 0x01, 0x02)
                        2 -> byteArrayOf(0x53, 0x4B, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06)
                        3 -> ByteArray(16) { (0x53 + it).toByte() }
                        else -> ByteArray(before?.size ?: 4)
                    }
                    val type = if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    out.add("→ ghi ${data.size} byte: ${hx(data)}")
                    val ok = try {
                        if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(ch, data, type) == 0
                        else { ch.writeType = type; ch.value = data; g.writeCharacteristic(ch) }
                    } catch (_: Exception) { false }
                    if (!ok) out.add("Máy không gửi được lệnh ghi.")
                    Thread.sleep(700)
                    val after = rd()
                    out.add("ae10 sau: ${hx(after)} (${after?.size ?: 0} byte)")
                    if (after != null) out.add(if (after.contentEquals(data)) "GHI ĐƯỢC ${data.size} byte: hộp giữ đúng giá trị vừa ghi." else if (before != null && after.contentEquals(before)) "KHÔNG ĐỔI: hộp không nhận giá trị vừa ghi." else "Hộp nhận nhưng giá trị khác với giá trị đã ghi (có thể chỉ nhận một phần).")
                }
            } catch (e: Exception) {
                out.add("Lỗi: ${e.message}")
            } finally {
                readDone = null; paused = false
            }
            main.post { done(out) }
        }.start()
    }

    /** Kết nối ưu tiên cao (khoảng nối ngắn) khi nạp phần mềm CAN, như app gốc; xong thì về cân bằng. */
    fun priority(high: Boolean): Boolean = try {
        gatt?.requestConnectionPriority(if (high) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_BALANCED) ?: false
    } catch (_: Exception) { false }

    /** Ghi ngay một khung (dùng khi nạp phần mềm CAN). Máy báo bận thì đưa vào hàng đợi như thường. */
    private fun writeNow(f: ByteArray) {
        val g = gatt; val c = wch
        val ok = g != null && c != null && try {
            synchronized(this) {
                val t = iapType(c)
                if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, f, t) == 0
                else { c.writeType = t; c.value = f; g.writeCharacteristic(c) }
            }
        } catch (_: Exception) { false }
        if (!ok) main.post { put(f) }
    }

    // ---------------- thử đổi tên Bluetooth của hộp (ô chuẩn 1800/2a00): hộp có giữ tên mới sau khi tắt nguồn không ----------------
    /** Đọc tên hộp; [newName] khác null thì ghi tên đó rồi đọc lại. Chỉ đụng ô tên 2a00, không gửi lệnh đèn. Trả về (dòng kết quả, tên đọc được sau cùng). */
    fun gapName(newName: String?, done: (List<String>, String?) -> Unit) {
        val g = gatt ?: run { done(listOf("Chưa kết nối hộp đèn."), null); return }
        val ch = g.getService(u("1800"))?.getCharacteristic(u("2a00")) ?: run { done(listOf("Hộp không có ô tên (2a00)."), null); return }
        val canWrite = ch.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        if (newName != null && !canWrite) { done(listOf("Ô tên của hộp này chỉ đọc, không đổi tên được."), null); return }
        paused = true
        Thread {
            val out = ArrayList<String>(); var last: String? = null
            try {
                fun rd(): String? {
                    val q = java.util.concurrent.LinkedBlockingQueue<ByteArray>()
                    readDone = { v -> q.offer(v ?: ByteArray(0)) }
                    val ok = try { g.readCharacteristic(ch) } catch (_: Exception) { false }
                    val v = if (ok) q.poll(2, java.util.concurrent.TimeUnit.SECONDS) else null
                    readDone = null
                    return if (v == null || v.isEmpty()) null else String(v, Charsets.UTF_8)
                }
                Thread.sleep(300)
                val before = rd(); last = before
                out.add("Tên trong hộp: ${before ?: "không đọc được"}")
                if (newName != null) {
                    val data = newName.toByteArray(Charsets.UTF_8)
                    val type = if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    out.add("→ ghi tên: $newName (${data.size} byte)")
                    val ok = try {
                        if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(ch, data, type) == 0
                        else { ch.writeType = type; ch.value = data; g.writeCharacteristic(ch) }
                    } catch (_: Exception) { false }
                    if (!ok) out.add("Máy không gửi được lệnh ghi.")
                    Thread.sleep(700)
                    val after = rd(); last = after
                    out.add("Tên đọc lại: ${after ?: "không đọc được"}")
                    out.add(when {
                        after == newName -> "HỘP NHẬN TÊN MỚI. Bây giờ tắt nguồn hộp, bật lại, bấm Chọn lại để quét, rồi bấm Đọc tên để xem hộp còn giữ không."
                        after != null && after == before -> "KHÔNG ĐỔI: hộp không nhận tên mới."
                        else -> "Hộp trả tên khác với tên vừa ghi (có thể chỉ nhận một phần)."
                    })
                }
            } catch (e: Exception) {
                out.add("Lỗi: ${e.message}")
            } finally {
                readDone = null; paused = false
            }
            main.post { done(out, last) }
        }.start()
    }

    // ---------------- gửi ----------------
    /** key >= 0: lệnh cùng key chưa gửi sẽ bị thay bằng lệnh mới (kéo thanh trượt không dồn hàng đợi). */
    fun send(data: ByteArray, key: Int = -1, isSet: Boolean = false) {
        // Máy chưa kích hoạt: không gửi lệnh ghi xuống hộp (khóa điều khiển); lệnh hỏi trạng thái vẫn đi.
        if (!Act.ok.value && !S.dev.value && data.size > 1 && (data[1].toInt() and 0xFF) == Protocol.T_WRITE) return
        // mô phỏng khoảng cách ở chế độ chỉ xem trên hình: không gửi lệnh nào xuống hộp đèn
        if (DriverSim.on.value && !DriverSim.real.value && data.size > 1 && (data[1].toInt() and 0xFF) == Protocol.T_WRITE) return
        put(data, key, isSet)
    }

    /** Lệnh chữ cho hộp ATW / RCH. Chưa kích hoạt thì chỉ cho lệnh hỏi trạng thái đi. */
    fun sendText(s: String, key: Int = -1) {
        if (!txt) return
        if (!Act.ok.value && !S.dev.value && s != "<0A01>") return
        Tx.sent(s)
        put(s.toByteArray(Charsets.US_ASCII), key)
    }

    /** Bài kiểm thử MocLenhTest nghe các lệnh app định gửi. Bản phát hành luôn là null. */
    @Volatile internal var ngheLenh: ((ByteArray) -> Unit)? = null

    private fun put(data: ByteArray, key: Int = -1, isSet: Boolean = false) {
        if (Demo.on.value) return                // chế độ demo: không có hộp thật, bỏ mọi lệnh
        // hộp giao thức chữ: khung 2E của Pocket Link không được đi xuống hộp
        if (txt && (data.isEmpty() || data[0] != 0x3C.toByte())) return
        // đang nạp phần mềm CAN: chỉ cho khung nâng cấp (D9) đi, mọi lệnh khác bỏ để không chen vào
        if ((Iap.busy || rawHold) && !(data.size > 1 && (data[1].toInt() and 0xFF) == 0xD9)) return
        Group.mirror(data)                       // nhóm đồng bộ: chép lệnh sang các hộp kèm
        if (isSet) lastSetMs = System.currentTimeMillis()
        if (data.size > 3 && (data[1].toInt() and 0xFF) == Protocol.T_WRITE) { val sb = data[3].toInt() and 0xFF; if (sb == 0x01 || sb == 0x02 || sb == 0x07) ownFxMs = System.currentTimeMillis() }
        ngheLenh?.let { it(data); return }        // chỉ bài kiểm thử gán: chép lệnh thay vì gửi xuống hộp
        if (key >= 0) q.removeIf { it.key == key }
        q.add(Item(key, data))
        if (!pumping) { pumping = true; main.post(pump) }
    }

    private var retryItem: Item? = null             // gói ghi chưa đi được (máy báo bận), thử lại trước gói khác
    private val pump = object : Runnable {
        override fun run() {
            if (paused) { main.postDelayed(this, 120); return }
            val it = retryItem ?: q.poll(); retryItem = null
            val g = gatt; val c = wch
            if (it == null || g == null || c == null) { pumping = false; return }
            var sent = true
            try {
                synchronized(this@BleLed) {
                    val t = if (Iap.busy && !txt) iapType(c) else wType
                    sent = if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, it.data, t) == 0
                    else { c.writeType = t; c.value = it.data; g.writeCharacteristic(c) }
                }
            } catch (_: Exception) {}
            if (S.dev.value && !Iap.busy && it.data.size in 4..24 && (it.data[3].toInt() and 0xFF) != 0x9C) android.util.Log.i("SKBT", "TX " + it.data.joinToString(" ") { b -> "%02X".format(b) } + (if (sent) "" else " BAN"))
            // 1.4.251: máy báo bận (đang bận ghi / bật thông báo) thì trước đây gói bị mất luôn, nên lệnh hỏi cài đặt lúc mới kết nối có thể không bao giờ tới hộp. Giữ lại thử lại sau 120 ms, tối đa 8 lần cho mỗi gói.
            if (!sent && it.tries < 8) { it.tries++; retryItem = it; main.postDelayed(this, 120); return }
            main.postDelayed(this, if (txt) 80 else 40)
        }
    }

    // ---------------- nhận ----------------
    /** Một lần báo có thể chứa nhiều khung dính nhau (danh sách loại xe, chẩn đoán): tách theo byte độ dài. */
    private fun rx(raw: ByteArray) {
        if (!Iap.busy && Iap.sniffing()) { val c = raw.copyOf(); main.post { Iap.rawRx(c) } }      // nhật ký nâng cấp (không ghi khi đang nạp): mọi byte hộp gửi về, không lọc
        if (X.recOn) { val c = raw.copyOf(); main.post { X.rec(c) } }
        if (S.dev.value && !Iap.busy && raw.size <= 24 && !(raw.size > 1 && (raw[1].toInt() and 0xFF) == 0x9C)) android.util.Log.i("SKBT", "RX " + raw.joinToString(" ") { b -> "%02X".format(b) })
        // 1 byte: FF = hộp đã nhận, F0 sai tổng kiểm, F3 không hỗ trợ, FC đang bận. FF có thể dính ngay trước khung dữ liệu.
        if (raw.size == 1) { val b = raw[0].toInt() and 0xFF; main.post { X.onNack(b) }; return }
        val all = if (raw.size > 4 && (raw[0].toInt() and 0xFF) == 0xFF && (raw[1].toInt() and 0xFF) == 0x2E) raw.copyOfRange(1, raw.size) else raw
        var o = 0
        while (o + 4 <= all.size && (all[o].toInt() and 0xFF) == 0x2E) {
            val n = (all[o + 2].toInt() and 0xFF) + 4
            if (o == 0 && n >= all.size) break
            if (o + n > all.size) { rxOne(all.copyOfRange(o, all.size)); return }
            rxOne(all.copyOfRange(o, o + n)); o += n
        }
        if (o == 0) rxOne(all)
    }

    private fun rxOne(d: ByteArray) {
        run { val c0 = d.copyOf(); main.post { X.logRx(c0) } }
        if (X.snapOn) { val c = d.copyOf(); main.post { X.onSnapFrame(c) } }
        if (d.size >= 5 && (d[0].toInt() and 0xFF) == 0x2E) {
            val t = d[1].toInt() and 0xFF
            // nâng cấp CAN: hộp trả lời bằng mã 69 (theo mã firmware hộp) hoặc D9, cùng bố cục
            if (t == 0xD9 || t == 0x69) {
                // đang nạp: trả đoạn dữ liệu ngay trên luồng này, không qua luồng chính.
                // 13/12/2026 (nhật ký Bluetooth app cũ): sau mỗi khung hộp hỏi dữ liệu, app cũ ghi ngay 1 byte (báo đã nhận, FF như hộp báo app)
                // rồi mới ghi 72 byte dữ liệu -> 0,06 s/đoạn. Không báo nhận thì hộp hỏi lại mỗi 150 ms, 3 lần mới nhận (0,45 s/đoạn).
                // 13/12 tối (đọc mã app gốc BleConnector\$listenerData: "回复ACK"): app gốc nhận khung nâng cấp nào của hộp
                // (không phải ACK/NACK 1 byte) cũng ghi lại 1 byte FF qua kênh thường, ghi xong (~15 ms) mới ghi đoạn dữ liệu.
                // 1.4.219 ghi FF và đoạn dữ liệu dính liền -> hộp báo lỗi 84. Nạp nhanh: FF trước, đoạn dữ liệu sau 20 ms.
                if (Iap.busy && Iap.fast) {
                    writeNow(byteArrayOf(0xFF.toByte()))
                    Iap.chunk(d)?.let { c -> iapH.postDelayed({ writeNow(c) }, 20) }
                } else if (Iap.busy) Iap.chunk(d)?.let { writeNow(it) }
                val c = d.copyOf(); main.post { Iap.onFrame(c) }; return
            }
            if (t == 0x8C) { main.post { X.onCarFrame(d) }; return }
            if (t == 0xAC) { main.post { X.onDiagFrame(d) }; return }
            // v6a: trả lời 9C D1 (chế độ đọc lỗi) kèm khung chẩn đoán dấu 'D'
            if (t == 0x9C && d.size >= 24 && (d[2].toInt() and 0xFF) == 0x15 && (d[6].toInt() and 0xFF) == 0x44) { val c = d.copyOf(); main.post { GhiXe.onDiag(c) }; return }
            // v6c: trả lời 9C D3 kèm khung góc lái
            if (t == 0x9C) GocLai.giai(d)?.let { g -> main.post { GocLai.on(g) }; return }
            // v5r: sau trả lời 9C chính hộp gửi thêm khung 9C phụ 20 byte (độ dài 0x10; v5s 0x15 = thêm 5 byte dữ liệu xe, byte tính năng bit3) = khung vẽ đèn; không ghi đè X.sup / fwFeat
            if (t == 0x9C && d.size >= 19 && ((d[2].toInt() and 0xFF) == 0x10 || (d[2].toInt() and 0xFF) == 0x15) && (d[6].toInt() and 0xFF) == 0x4D && (d[7].toInt() and 0x08) != 0) {
                val c = d.copyOf(); main.post { CarLive.onFx(c) }; android.util.Log.i("SKBT", "9C " + d.joinToString(" ") { "%02X".format(it) }); return }
            if (t == 0x9C && d.size >= 7) { val b1 = d[4].toInt() and 0xFF; val b2 = d[5].toInt() and 0xFF; val sig = (d[2].toInt() and 0xFF) >= 5 && d.size >= 9 && (d[6].toInt() and 0xFF) == 0x4D; val f = if (sig) d[7].toInt() and 0xFF else 0; main.post { X.onSup(b1, b2, f, sig) }
                // firmware MG5 v5j: byte tính năng bit 2 = sau 4D và byte tính năng có 12 ô trạng thái xe + 6 ô cài đặt (cùng thứ tự trả lời D9 B0)
                if (f and 4 != 0 && d.size >= 8 + 18) { val p = IntArray(20) { when (it) { 0 -> 0xB0; 1 -> 1; else -> d[6 + it].toInt() and 0xFF } }; main.post { CarLive.on(p) } }
                android.util.Log.i("SKBT", "9C " + d.joinToString(" ") { "%02X".format(it) })   // bàn thử: máy tính đọc qua adb logcat -s SKBT
                return }
            if (t == 0x7C && (d[3].toInt() and 0xFF) == 0x04) { main.post { X.onDoorRaw(d) }; return }
            val sb = d[3].toInt() and 0xFF
            if (t == 0x7C && (sb == 0x8F || sb == 0x90) && d.size >= 6) {
                val n = minOf((d[2].toInt() and 0xFF) - 1, d.size - 5)
                if (n > 0) { val txt = try { String(d, 4, n, Charsets.UTF_8) } catch (e: Exception) { "" }; main.post { X.onModel(sb, txt) } }
                return
            }
            // đang ghép hộp phụ: app gốc lấy byte đầu sau byte độ dài (d[3]) làm trạng thái: C8 đang ghép, 49..4F ghép được, 08 xong, 88 lỗi
            if (X.pairing && d.size >= 5) { val v0 = d[3].toInt() and 0xFF; if (v0 == 0xC8 || v0 == 0x08 || v0 == 0x88 || v0 in 0x49..0x4F) { main.post { X.onPair(v0) }; return } }
            // trạng thái ghép nối hộp phụ: hộp tự gửi khung khối 03 (nhận cả khi loại khung không phải 7C)
            if (t != 0x90 && sb == 0x03 && d.size >= 6 && (d[2].toInt() and 0xFF) >= 2) { val b = d[4].toInt() and 0xFF; main.post { X.onPair(b) }; return }
            if (t != 0x8D && (d[3].toInt() and 0xFF) == 0x0E && d.size >= 6 && (d[4].toInt() and 0xFF) == 0xF1) { main.post { X.onReset() }; return }
        }
        if (d.size < 6 || (d[0].toInt() and 0xFF) != 0x2E || (d[1].toInt() and 0xFF) != 0x7C) return
        if (System.currentTimeMillis() - lastSetMs < 500) return
        val len = d[2].toInt() and 0xFF
        val sub = d[3].toInt() and 0xFF
        val v = IntArray(d.size) { d[it].toInt() and 0xFF }
        main.post {
            when {
                sub == 0x05 && len >= 7 && v.size >= 10 -> { S.blk = IntArray(if (len >= 9 && v.size >= 12) 8 else 6) { v[4 + it] }; S.blkVer.intValue++; S.boChaoMoKhoa(); X.keepBlk() }
                sub == 0x08 && len >= 4 && v.size >= 7 -> S.on08(v[4], v[5], v[6])
                sub == 0x0A && len >= 2 && v.size >= 5 -> { S.clim = intArrayOf(v[4] and 7, if (len >= 3 && v.size >= 6) v[5] else 0x3F, if (len >= 4 && v.size >= 7) v[6] else 0); S.blkVer.intValue++ }      // app gốc nhận cả khi hộp chỉ trả 1–2 byte
                sub == 0x06 && len >= 7 && v.size >= 10 -> S.onLeds(IntArray(minOf(16, len - 1, v.size - 4)) { v[4 + it] })
                sub == 0x0D && len >= 3 && v.size >= 6 -> S.onFactory(v[4], v[5])
                sub == 0x07 && len >= 4 && v.size >= 7 -> { S.p07 = intArrayOf(v[4], v[5], v[6]); X.on07() }
                sub == 0x03 && len >= 2 && v.size >= 5 -> X.onPair(v[4])
                sub == 0x09 && len >= 9 && v.size >= 13 -> X.on09(IntArray(8) { v[4 + it] })
                sub == 0x0F && len >= 3 && v.size >= 6 -> { android.util.Log.i("SKBT", "XE %02X %02X".format(v[4], v[5])); X.onCarCur(v[4], v[5]) }
                sub == 0x02 && len >= 5 && v.size >= 8 -> S.onEffect(v[4], v[5], v[6], v[7])
                sub == 0x01 && len >= 8 && v.size >= 11 -> S.onColor(v[4], (v[5] shl 16) or (v[6] shl 8) or v[7], (v[8] shl 16) or (v[9] shl 8) or v[10])
                sub == 0x00 && len >= 4 && v.size >= 7 -> S.onBright(v[4], v[5], v[6])
            }
        }
    }
}
