package vn.sklight.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.jieli.jl_bt_ota.constant.StateCode
import com.jieli.jl_bt_ota.impl.BluetoothOTAManager
import com.jieli.jl_bt_ota.interfaces.BtEventCallback
import com.jieli.jl_bt_ota.interfaces.IUpgradeCallback
import com.jieli.jl_bt_ota.model.BluetoothOTAConfigure
import com.jieli.jl_bt_ota.model.base.BaseError
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Nâng cấp phần mềm chip Bluetooth của hộp (tệp .ufw, chip JieLi AC632N), 22/12/2026.
 * Phần giao thức nạp (hỏi hộp, gửi bộ nạp, hộp khởi động lại, tìm lại hộp, gửi phần mềm, kiểm tra) do thư viện chính hãng
 * jl_bt_ota V1.11.0 của JieLi lo (app/libs, giấy phép Apache-2.0, assets/jieli-ota-LICENSE.txt). App cũ cũng nạp bằng thư viện này.
 * Tệp này chỉ làm phần "dây dẫn": mở một kết nối Bluetooth riêng tới hộp, đưa dữ liệu qua lại giữa hộp và thư viện.
 *
 * Trình tự: (1) trên kết nối đang có, hỏi thử kênh RCSP (BleLed.jlProbe): hộp không trả lời thì dừng, chưa ghi gì;
 * (2) BleLed nhả kết nối; (3) mở kết nối riêng, báo cho thư viện; (4) thư viện sẵn sàng thì bắt đầu nạp;
 * (5) xong hoặc lỗi: đóng kết nối riêng, trả hộp về cho BleLed nối lại như thường.
 * CHƯA thử trên hộp thật.
 */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
object Rf {
    private val h = Handler(Looper.getMainLooper())
    private var busy by NapRf::busy
    private var status by NapRf::status
    private val progress get() = NapRf.progress

    private var app: Context? = null
    private var mac = ""
    private var svcId: UUID? = null
    private var wrId: UUID? = null
    private var mgr: Mgr? = null
    private var link: Link? = null
    private var started = false
    private var stage = 0                           // 0 chưa gửi gì, 1 đang gửi bộ nạp, 2 đang gửi phần mềm
    private var lastPct = -1
    private var t0 = 0L

    private fun log(s: String) { nhip = System.currentTimeMillis(); Iap.note(s) }
    private val ble get() = S.ble as? BleLed
    /** Lần cuối có tin từ thư viện hoặc hộp. Im quá 2 phút (vd. Bluetooth bị tắt giữa chừng) thì tự dừng, không để app khóa mãi ở trạng thái đang nạp. */
    @Volatile private var nhip = 0L
    private val canh = object : Runnable {
        override fun run() {
            if (!busy) return
            if (System.currentTimeMillis() - nhip > 120_000L) end("Không có tin từ hộp trong 2 phút nên app dừng nạp." + duoi(), reconnect = true)
            else h.postDelayed(this, 5000)
        }
    }
    private fun duoi() = if (stage == 0) " Chưa ghi gì vào hộp." else " Hộp có thể đang ở chế độ nạp: bật tắt lại nguồn hộp, nối lại rồi nạp lại. Nếu app này không thấy hộp nữa thì dùng app cũ nạp lại tệp này."
    private fun u(s: String) = UUID.fromString("0000$s-0000-1000-8000-00805f9b34fb")
    private val jlSvc = u("ae00")
    private val cccd = u("2902")

    fun start(ctx: Context) {
        if (busy) return
        val data = Iap.fileData()
        if (!S.connected.value) { status = "Chưa kết nối hộp đèn"; return }
        if (data == null || !Iap.hasFile() || !Iap.fileName.lowercase().endsWith(".ufw")) { status = "Chưa chọn tệp .ufw"; return }
        val b = ble ?: return
        app = ctx.applicationContext
        busy = true; started = false; stage = 0; lastPct = -1; progress.intValue = 0; t0 = System.currentTimeMillis()
        nhip = t0; h.removeCallbacks(canh); h.postDelayed(canh, 5000)
        status = "Đang kiểm tra hộp có nhận nạp không…"
        log("Nâng cấp RF: ${Iap.fileName} (${data.size} byte). Hỏi thử kênh nạp của chip Bluetooth")
        b.jlProbe { r ->
            if (!busy) return@jlProbe
            if (r.channel == null || r.svc == null || r.wr == null) {
                for (l in r.log.takeLast(12)) log(l)
                end("Hộp không trả lời ở kênh nạp của chip Bluetooth. Chưa ghi gì vào hộp.", reconnect = false); return@jlProbe
            }
            log("Hộp trả lời ở kênh ${r.channel}" + (if (r.auth) ", có bước xác thực" else ", không cần xác thực"))
            svcId = r.svc; wrId = r.wr
            val path = try {
                val f = java.io.File(ctx.cacheDir, "rf_update.ufw"); f.writeBytes(data); f.absolutePath
            } catch (e: Exception) { end("Không ghi được tệp tạm trên máy: $e", reconnect = false); return@jlProbe }
            val m = b.releaseForOta()
            if (m == null) { end("Mất kết nối trước khi nạp. Chưa ghi gì vào hộp.", reconnect = false); return@jlProbe }
            mac = m
            status = "Đang mở kết nối để nạp…"
            h.postDelayed({ open(path, r.auth) }, 900)
        }
    }

    private fun open(path: String, auth: Boolean) {
        if (!busy) return
        val ctx = app ?: return
        val dev = try { (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter.getRemoteDevice(mac) } catch (e: Exception) { null }
        if (dev == null) { end("Máy không mở được Bluetooth.", reconnect = true); return }
        val m = try { Mgr(ctx) } catch (t: Throwable) { end("Không khởi động được thư viện nạp: $t", reconnect = true); return }
        mgr = m
        m.configure(BluetoothOTAConfigure.createDefault()
            .setPriority(BluetoothOTAConfigure.PREFER_BLE)
            .setUseReconnect(false)                       // thư viện tự quét tìm lại hộp sau khi hộp khởi động sang chế độ nạp, rồi gọi connectBluetoothDevice
            .setUseAuthDevice(auth)
            .setNeedChangeMtu(false)                      // MTU do kết nối của app tự xin
            .setUseJLServer(false)
            .setBleScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setFirmwareFilePath(path))
        m.registerBluetoothCallback(object : BtEventCallback() {
            override fun onConnection(device: BluetoothDevice?, st: Int) {
                h.post {
                    if (!busy || mgr !== m) return@post
                    if (st == StateCode.CONNECTION_OK && !started) {
                        started = true
                        val info = try { m.deviceInfo } catch (_: Throwable) { null }
                        if (info != null) log("Hộp: phiên bản ${info.versionName}, " + (if (info.isSupportDoubleBackup) "có vùng dự phòng" else "một vùng nhớ (phải qua bộ nạp)") + (if (info.isMandatoryUpgrade) ", đang ở chế độ nạp" else ""))
                        status = "Bắt đầu nạp…"; log("Thư viện sẵn sàng, bắt đầu nạp")
                        try { m.startOTA(up) } catch (t: Throwable) { end("Thư viện không bắt đầu được: $t", reconnect = true) }
                    }
                }
            }
        })
        h.postDelayed({ if (busy && mgr === m && !started) end("Hộp không trả lời thư viện nạp trong 25 giây. Chưa ghi gì vào hộp.", reconnect = true) }, 25000)
        Link(ctx, m).also { link = it }.connect(dev)
    }

    private val up = object : IUpgradeCallback {
        override fun onStartOTA() { h.post { status = "Đang nạp…"; log("Bắt đầu gửi dữ liệu") } }
        override fun onNeedReconnect(addr: String?, newWay: Boolean) {
            h.post { status = "Hộp đang khởi động lại sang chế độ nạp, chờ tìm lại hộp…"; log("Hộp khởi động lại sang chế độ nạp (địa chỉ $addr), đang tìm lại") }
        }
        override fun onProgress(type: Int, p: Float) {
            val pct = p.toInt().coerceIn(0, 100)
            h.post {
                if (!busy) return@post
                nhip = System.currentTimeMillis()
                stage = if (type == 0) 1 else 2
                // Hai chặng: gửi bộ nạp (0–20% thanh tiến độ), gửi phần mềm (20–100%).
                progress.intValue = if (type == 0) pct / 5 else 20 + pct * 80 / 100
                status = if (type == 0) "Chặng 1/2, gửi bộ nạp: $pct%" else "Chặng 2/2, gửi phần mềm: $pct%"
                val k = type * 1000 + pct / 10
                if (k != lastPct) { lastPct = k; log(status) }
            }
        }
        override fun onStopOTA() {
            h.post {
                progress.intValue = 100
                log("Thư viện báo nạp xong sau ${(System.currentTimeMillis() - t0) / 1000} giây")
                end("Nâng cấp xong. Hộp đang khởi động lại, app sẽ tự nối lại sau vài giây.", reconnect = true, wait = 5000)
            }
        }
        override fun onCancelOTA() { h.post { end("Đã hủy nạp.", reconnect = true) } }
        override fun onError(e: BaseError?) {
            h.post {
                val why = when (e?.subCode) {
                    0x4002 -> "hộp báo điện yếu"
                    0x4003 -> "tệp không hợp với hộp này"
                    0x4005 -> "dữ liệu hộp nhận bị sai"
                    0x4006 -> "khóa của tệp không khớp với hộp"
                    0x4007 -> "loại nâng cấp không khớp"
                    0x400C, 0x400F -> "hộp đang chạy đúng bản này rồi"
                    0x4011, 0x4012 -> "không tìm lại được hộp sau khi hộp khởi động sang chế độ nạp"
                    0x5001 -> "xác thực với hộp không qua"
                    0x1012 -> "mất kết nối với hộp"
                    0x3007, 0x300B -> "hộp không trả lời"
                    else -> "lỗi thư viện"
                }
                log("Lỗi: mã ${e?.code}, mã phụ 0x%04X, ${e?.message}".format(e?.subCode ?: 0))
                end("Nâng cấp lỗi: $why." + duoi(), reconnect = true)
            }
        }
    }

    /** Kết thúc (xong hoặc lỗi): dọn thư viện + kết nối riêng, trả hộp về cho BleLed. */
    private fun end(msg: String, reconnect: Boolean, wait: Long = 2500) {
        status = msg; log(msg)
        val m = mgr; val l = link
        mgr = null; link = null
        try { l?.close(false) } catch (_: Throwable) {}
        try { m?.release() } catch (_: Throwable) {}
        busy = false
        h.removeCallbacks(canh)
        val wasHeld = ble?.otaHold == true
        ble?.otaHold = false
        if (reconnect && wasHeld && mac.isNotEmpty()) { S.conn.value = "Đang nối lại hộp…"; val a = mac; h.postDelayed({ if (!busy && !S.connected.value && !S.ble.busy) S.ble.connect(a) }, wait) }
    }

    /** Lớp nối thư viện JieLi với kết nối Bluetooth riêng của việc nạp. */
    private class Mgr(c: Context) : BluetoothOTAManager(c) {
        override fun getConnectedDevice(): BluetoothDevice? = link?.takeIf { it.ready }?.dev
        override fun getConnectedBluetoothGatt(): BluetoothGatt? = link?.takeIf { it.ready }?.gatt
        /** Thư viện gọi sau khi quét thấy lại hộp ở chế độ nạp (địa chỉ có thể khác lúc đầu). */
        override fun connectBluetoothDevice(d: BluetoothDevice?) {
            if (d == null) return
            h.post {
                if (!busy || mgr !== this) return@post
                log("Thấy lại hộp (${d.address}), đang nối")
                try { link?.close(false) } catch (_: Throwable) {}
                Link(app ?: return@post, this).also { link = it }.connect(d)
            }
        }
        override fun disconnectBluetoothDevice(d: BluetoothDevice?) { h.post { if (mgr === this) link?.close(true) } }
        override fun sendDataToDevice(d: BluetoothDevice?, data: ByteArray?): Boolean {
            val l = link ?: return false
            if (data == null || !l.ready) return false
            return l.write(data)
        }
    }

    private class Link(val ctx: Context, val m: Mgr) {
        var gatt: BluetoothGatt? = null
        var dev: BluetoothDevice? = null
        @Volatile var ready = false
        @Volatile private var dead = false
        @Volatile private var mtu = 23
        private var wch: BluetoothGattCharacteristic? = null
        private var disc = false
        private val pending = ArrayList<BluetoothGattCharacteristic>()
        private val wq = Executors.newSingleThreadExecutor()
        private val wrote = Semaphore(0)

        fun connect(d: BluetoothDevice) {
            dev = d
            try { m.onBtDeviceConnection(d, StateCode.CONNECTION_CONNECTING) } catch (_: Throwable) {}
            val g = try { if (Build.VERSION.SDK_INT >= 23) d.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE) else d.connectGatt(ctx, false, cb) } catch (_: Exception) { null }
            gatt = g
            if (g == null) { fail("máy không mở được kết nối"); return }
            h.postDelayed({ if (!ready && !dead && link === this) fail("hộp không trả lời khi nối (15 giây)") }, 15000)
        }

        private fun fail(why: String) {
            if (dead) return
            log("Kết nối nạp: $why")
            close(false)
            try { m.onBtDeviceConnection(dev, StateCode.CONNECTION_FAILED) } catch (_: Throwable) {}
        }

        /** Đóng kết nối. [tell] = báo cho thư viện là đã ngắt (khi chính thư viện yêu cầu ngắt). */
        fun close(tell: Boolean) {
            if (dead) return
            dead = true; ready = false
            try { wq.shutdownNow() } catch (_: Throwable) {}
            val g = gatt; gatt = null
            try { g?.disconnect() } catch (_: Exception) {}
            try { g?.close() } catch (_: Exception) {}
            if (tell) try { m.onBtDeviceConnection(dev, StateCode.CONNECTION_DISCONNECT) } catch (_: Throwable) {}
        }

        /** Xếp hàng ghi: cắt theo MTU, ghi lần lượt, chờ máy báo ghi xong từng gói. */
        fun write(data: ByteArray): Boolean = try {
            wq.execute {
                val size = (mtu - 3).coerceAtLeast(20)
                var off = 0
                while (off < data.size && !dead) {
                    val part = data.copyOfRange(off, minOf(off + size, data.size))
                    if (!writeOne(part)) { if (!dead) h.post { log("Máy không ghi được gói xuống hộp") }; return@execute }
                    off += part.size
                }
            }
            true
        } catch (_: Throwable) { false }

        private fun writeOne(part: ByteArray): Boolean {
            val c = wch ?: return false
            val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            repeat(60) {
                val g = gatt ?: return false
                if (dead) return false
                wrote.drainPermits()
                val ok = try {
                    if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, part, type) == 0
                    else { c.writeType = type; c.value = part; g.writeCharacteristic(c) }
                } catch (_: Exception) { false }
                if (ok) { try { wrote.tryAcquire(3, TimeUnit.SECONDS) } catch (_: InterruptedException) { return false }; return true }
                try { Thread.sleep(25) } catch (_: InterruptedException) { return false }
            }
            return false
        }

        private fun discover(g: BluetoothGatt) {
            if (disc || dead || gatt !== g) return
            disc = true
            try { g.discoverServices() } catch (_: Exception) {}
        }

        private fun nextNotify(g: BluetoothGatt) {
            while (pending.isNotEmpty()) {
                val c = pending.removeAt(0)
                val d = c.getDescriptor(cccd) ?: continue
                try { g.setCharacteristicNotification(c, true) } catch (_: Exception) {}
                val v = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                val ok = try { if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, v) == 0 else { d.value = v; g.writeDescriptor(d) } } catch (_: Exception) { false }
                if (ok) return                             // chờ onDescriptorWrite rồi bật kênh kế
            }
            up(g)
        }

        private fun up(g: BluetoothGatt) {
            if (ready || dead || gatt !== g) return
            ready = true
            try { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) } catch (_: Exception) {}
            h.post { log("Đã nối kênh nạp, MTU $mtu") }
            try { m.onBtDeviceConnection(g.device, StateCode.CONNECTION_OK); m.onMtuChanged(g, mtu, BluetoothGatt.GATT_SUCCESS) } catch (t: Throwable) { h.post { log("Thư viện lỗi khi nhận kết nối: $t") } }
        }

        private val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    h.post {
                        if (dead || gatt !== g) return@post
                        val asked = try { g.requestMtu(247) } catch (_: Exception) { false }
                        if (asked) h.postDelayed({ discover(g) }, 1500) else discover(g)
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    h.post {
                        if (dead || gatt !== g) { try { g.close() } catch (_: Exception) {}; return@post }
                        val was = ready
                        log(if (was) "Hộp ngắt kết nối (mã $status)" else "Không nối được hộp (mã $status)")
                        dead = true; ready = false; gatt = null
                        try { wq.shutdownNow() } catch (_: Throwable) {}
                        try { g.close() } catch (_: Exception) {}
                        // Giữa lúc nạp hộp tự khởi động lại là chuyện thường: báo cho thư viện, nó tự tìm lại hộp.
                        try { m.onBtDeviceConnection(g.device, if (was) StateCode.CONNECTION_DISCONNECT else StateCode.CONNECTION_FAILED) } catch (_: Throwable) {}
                    }
                }
            }
            override fun onMtuChanged(g: BluetoothGatt, v: Int, status: Int) { if (status == BluetoothGatt.GATT_SUCCESS) mtu = v; h.post { discover(g) } }
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                h.post {
                    if (dead || gatt !== g) return@post
                    // Kênh đã hỏi thử được lúc đầu; hộp ở chế độ nạp có thể chỉ còn kênh chuẩn AE00 của JieLi.
                    var svc = svcId?.let { g.getService(it) }
                    var w = svc?.getCharacteristic(wrId)
                    if (w == null) { svc = g.getService(jlSvc); w = svc?.getCharacteristic(u("ae01")) }
                    if (svc == null || w == null) { fail("hộp không có kênh nạp (${g.services.joinToString(",") { it.uuid.toString().substring(4, 8) }})"); return@post }
                    wch = w
                    pending.clear()
                    for (c in svc.characteristics) if (c.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) pending.add(c)
                    nextNotify(g)
                }
            }
            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { h.post { if (!dead && gatt === g) nextNotify(g) } }
            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { wrote.release() }
            @Deprecated("API < 33")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { val v = c.value ?: return; rx(g, v.copyOf()) }
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { rx(g, value) }
        }

        private fun rx(g: BluetoothGatt, v: ByteArray) {
            if (dead) return
            try { m.onReceiveDeviceData(g.device, v) } catch (t: Throwable) { h.post { log("Thư viện lỗi khi nhận dữ liệu: $t") } }
        }
    }
}
