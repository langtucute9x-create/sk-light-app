package vn.sklight.app

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import platform.CoreBluetooth.*
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.darwin.NSObject
import platform.posix.memcpy

/** Bluetooth trên iPhone. Mọi việc chạy trên luồng giao diện (queue = null). */
@OptIn(ExperimentalForeignApi::class)
class IosBleLink : BleLink {
    override val state = MutableStateFlow(BtState.UNKNOWN)
    override val found = MutableStateFlow<List<BoxDev>>(emptyList())
    override val connected = MutableStateFlow(false)
    override val textBox = MutableStateFlow(false)
    override val error = MutableStateFlow<String?>(null)
    override val saiLoai = MutableStateFlow(false)
    override val name = MutableStateFlow<String?>(null)
    override val mtu: Int get() = (cur?.maximumWriteValueLengthForType(wType)?.toInt() ?: 20) + 3      // iOS báo cỡ dữ liệu, MTU kể cả 3 byte đầu như Android
    override val thuocTinhGhi: Int get() = wch?.properties?.toInt() ?: 0
    private var nch: CBCharacteristic? = null
    private var baoLoi = 0                                  // số lần bật báo không được cho lần nối này
    override val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val events = Events()
    // mã khôi phục: iOS tắt app vì thiếu bộ nhớ thì tự bật lại app khi hộp có việc, xem willRestoreState
    private val central = CBCentralManager(events, null, mapOf<Any?, Any?>(CBCentralManagerOptionRestoreIdentifierKey to "vn.sklight.hop"))
    private var phucHoi: List<CBPeripheral> = emptyList()   // giữ các hộp iOS trả lại, nếu không iOS bỏ kết nối
    /** iOS vừa bật lại app và trả lại hộp đang nối. */
    var khiPhucHoi: () -> Unit = {}
    private val seen = HashMap<String, CBPeripheral>()
    private var cur: CBPeripheral? = null                   // hộp đang nối hoặc đang chờ nối
    private var wch: CBCharacteristic? = null
    private var wType = CBCharacteristicWriteWithoutResponse
    private val doKenh = DoKenh<CBUUID>()

    private var baoSong: ((Int) -> Unit)? = null
    override fun doSong(xong: (Int) -> Unit): Boolean {
        val p = cur ?: return false
        if (!connected.value) return false
        baoSong = xong; p.readRSSI(); return true
    }

    override fun scan() {
        found.value = emptyList(); error.value = null
        central.scanForPeripheralsWithServices(null, null)
    }

    override fun stopScan() { if (central.state == CBManagerStatePoweredOn) central.stopScan() }

    /** iPhone giữ yêu cầu nối cho tới khi hộp có điện lại, nên gọi lại nhiều lần cũng không sao. */
    override fun connect(id: String) {
        error.value = null; saiLoai.value = false
        val old = cur
        if (old != null && old.identifier.UUIDString != id) { clear(); central.cancelPeripheralConnection(old) }
        val p = seen[id] ?: (central.retrievePeripheralsWithIdentifiers(listOf(NSUUID(uUIDString = id))).firstOrNull() as? CBPeripheral)
            ?: run { error.value = "Không tìm thấy hộp này. Bấm Tìm hộp để tìm lại."; return }
        cur = p; p.delegate = events
        if (p.state == CBPeripheralStateConnected) { if (!connected.value) p.discoverServices(null) }
        else central.connectPeripheral(p, null)
    }

    override fun disconnect() { val p = cur; clear(); if (p != null) central.cancelPeripheralConnection(p) }

    override fun write(frame: ByteArray): Boolean {
        val p = cur ?: return false; val c = wch ?: return false
        if (wType == CBCharacteristicWriteWithoutResponse && !p.canSendWriteWithoutResponse) return false
        val max = p.maximumWriteValueLengthForType(wType).toInt().coerceAtLeast(20)
        var o = 0
        while (o < frame.size) { val e = minOf(o + max, frame.size); p.writeValue(frame.copyOfRange(o, e).nsData(), c, wType); o = e }
        return true
    }

    private fun clear() { cur = null; lost() }
    private fun lost() { wch = null; nch = null; baoLoi = 0; doKenh.xoa(); connected.value = false }
    private fun mine(p: CBPeripheral) = p.identifier.UUIDString == cur?.identifier?.UUIDString

    private fun short(u: CBUUID) = u.UUIDString.uppercase()
    private fun CBCharacteristic.has(x: ULong) = (properties and x) != 0uL

    /** Chọn kênh như Android: AE30 (ghi AE01, báo AE02); không có thì hộp lệnh chữ: FFE0 trước, rồi dịch vụ riêng đầu tiên đủ kênh báo và kênh ghi. */
    private fun choose(p: CBPeripheral) {
        val all = p.services.orEmpty().filterIsInstance<CBService>()
        fun chs(s: CBService) = s.characteristics.orEmpty().filterIsInstance<CBCharacteristic>()
        val ae = all.firstOrNull { short(it.UUID) == "AE30" }?.let(::chs).orEmpty()
        var w = ae.firstOrNull { short(it.UUID) == "AE01" }
        var n = if (w != null) ae.firstOrNull { short(it.UUID) == "AE02" } else null
        var text = false; wType = CBCharacteristicWriteWithoutResponse
        if (w == null) for (s in all.filter { short(it.UUID) !in setOf("1800", "1801", "180A") }.sortedBy { if (short(it.UUID) == "FFE0") 0 else 1 }) {
            val nn = chs(s).firstOrNull { it.has(CBCharacteristicPropertyNotify) }
            val ww = chs(s).firstOrNull { it.has(CBCharacteristicPropertyWrite) || it.has(CBCharacteristicPropertyWriteWithoutResponse) }
            if (nn != null && ww != null) { n = nn; w = ww; text = true; if (ww.has(CBCharacteristicPropertyWrite)) wType = CBCharacteristicWriteWithResponse; break }
        }
        if (w == null) { clear(); central.cancelPeripheralConnection(p); error.value = "Không điều khiển được hộp này. Hộp không đúng loại hoặc đang bận."; saiLoai.value = true; return }
        wch = w; nch = n; textBox.value = text; name.value = p.name
        if (n != null) p.setNotifyValue(true, n) else ready()
    }

    private fun noi(p: CBPeripheral) = p.state == CBPeripheralStateConnected
    /** Rớt sóng lúc đang hỏi kênh: ngắt để BoxSession nối lại từ đầu, không báo sai loại hộp. */
    private fun hoiHong(p: CBPeripheral) { lost(); central.cancelPeripheralConnection(p) }

    private fun ready() { error.value = null; connected.value = true }

    // ---- hộp kèm của nhóm đồng bộ: nối thêm, chỉ ghi ----
    private val kem = HashMap<String, Kem>()
    fun noiKem(id: String, khiSan: (Boolean) -> Unit, khiRot: () -> Unit): NoiKem = Kem(id, khiSan, khiRot)

    private inner class Kem(val id: String, val khiSan: (Boolean) -> Unit, val khiRot: () -> Unit) : NoiKem {
        var p: CBPeripheral? = null
        private var w: CBCharacteristic? = null
        private var kieu = CBCharacteristicWriteWithoutResponse
        private val do_ = DoKenh<CBUUID>()

        /** iOS giữ yêu cầu nối cho tới khi hộp có điện, nên gọi lại khi đang chờ cũng không sao. */
        override fun mo() {
            kem[id] = this
            if (central.state != CBManagerStatePoweredOn) return
            val q = seen[id] ?: (central.retrievePeripheralsWithIdentifiers(listOf(NSUUID(uUIDString = id))).firstOrNull() as? CBPeripheral) ?: return
            p = q; q.delegate = events
            if (noi(q)) q.discoverServices(null) else central.connectPeripheral(q, null)
        }
        override fun dong() {
            if (kem[id] === this) kem.remove(id)
            w = null; do_.xoa(); p?.let { if (!mine(it)) central.cancelPeripheralConnection(it) }; p = null
        }
        override fun ghi(d: ByteArray): Boolean {
            val q = p ?: return true; val c = w ?: return true
            if (kieu == CBCharacteristicWriteWithoutResponse && !q.canSendWriteWithoutResponse) return false
            val max = q.maximumWriteValueLengthForType(kieu).toInt().coerceAtLeast(20)
            var o = 0
            while (o < d.size) { val e = minOf(o + max, d.size); q.writeValue(d.copyOfRange(o, e).nsData(), c, kieu); o = e }
            return true
        }
        fun rot() { w = null; do_.xoa(); khiRot() }
        fun dichVu(loi: Boolean) { val q = p ?: return; val l = q.services.orEmpty().filterIsInstance<CBService>(); xet(do_.dichVu(l.map { it.UUID }, loi, noi(q))) { l.forEach { q.discoverCharacteristics(null, it) } } }
        fun kenh(u: CBUUID, loi: Boolean) { val q = p ?: return; xet(do_.kenh(u, loi, noi(q))) {} }
        private fun xet(k: KetQuaDo, cho: () -> Unit) { when (k) { KetQuaDo.DU -> chon(); KetQuaDo.HONG -> p?.let { central.cancelPeripheralConnection(it) }; KetQuaDo.CHO -> cho() } }
        private fun chon() {
            val all = p?.services.orEmpty().filterIsInstance<CBService>()
            fun chs(s: CBService) = s.characteristics.orEmpty().filterIsInstance<CBCharacteristic>()
            var c = all.firstOrNull { short(it.UUID) == "AE30" }?.let(::chs).orEmpty().firstOrNull { short(it.UUID) == "AE01" }; var chu = false
            if (c == null) for (s in all.filter { short(it.UUID) !in setOf("1800", "1801", "180A") }.sortedBy { if (short(it.UUID) == "FFE0") 0 else 1 }) {
                c = chs(s).firstOrNull { it.has(CBCharacteristicPropertyWrite) || it.has(CBCharacteristicPropertyWriteWithoutResponse) }; if (c != null) { chu = true; break }
            }
            val k = c ?: return
            kieu = if (k.has(CBCharacteristicPropertyWriteWithoutResponse)) CBCharacteristicWriteWithoutResponse else CBCharacteristicWriteWithResponse
            w = k; khiSan(chu)
        }
    }
    private fun kemCua(p: CBPeripheral): Kem? = if (mine(p)) null else kem[p.identifier.UUIDString]

    private inner class Events : NSObject(), CBCentralManagerDelegateProtocol, CBPeripheralDelegateProtocol {
        override fun centralManager(central: CBCentralManager, willRestoreState: Map<Any?, *>) {
            phucHoi = (willRestoreState[CBCentralManagerRestoredStatePeripheralsKey] as? List<*>).orEmpty().filterIsInstance<CBPeripheral>()
            for (p in phucHoi) { p.delegate = events; seen[p.identifier.UUIDString] = p }
            if (phucHoi.isNotEmpty()) khiPhucHoi()
        }

        override fun centralManagerDidUpdateState(central: CBCentralManager) {
            val s = when (central.state) {
                CBManagerStatePoweredOn -> BtState.ON
                CBManagerStatePoweredOff -> BtState.OFF
                CBManagerStateUnauthorized -> BtState.NO_PERMISSION
                CBManagerStateUnsupported -> BtState.UNSUPPORTED
                else -> BtState.UNKNOWN
            }
            if (s != BtState.ON) { seen.clear(); found.value = emptyList(); clear(); kem.values.toList().forEach { it.rot() } }          // tắt Bluetooth thì các hộp đã thấy không dùng lại được
            state.value = s
        }

        override fun centralManager(central: CBCentralManager, didDiscoverPeripheral: CBPeripheral, advertisementData: Map<Any?, *>, RSSI: NSNumber) {
            val name = (advertisementData[CBAdvertisementDataLocalNameKey] as? String)?.takeIf { it.isNotBlank() } ?: didDiscoverPeripheral.name ?: return
            if (!isBoxName(name)) return
            val id = didDiscoverPeripheral.identifier.UUIDString
            seen[id] = didDiscoverPeripheral
            found.value = (found.value.filter { it.id != id } + BoxDev(id, name, RSSI.intValue)).sortedByDescending { it.rssi }
        }

        override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
            if (kemCua(didConnectPeripheral) != null) { didConnectPeripheral.discoverServices(null); return }
            if (!mine(didConnectPeripheral)) { central.cancelPeripheralConnection(didConnectPeripheral); return }
            didConnectPeripheral.discoverServices(null)
        }

        @ObjCSignatureOverride
        override fun centralManager(central: CBCentralManager, didFailToConnectPeripheral: CBPeripheral, error: NSError?) { if (mine(didFailToConnectPeripheral)) lost() else kemCua(didFailToConnectPeripheral)?.rot() }

        @ObjCSignatureOverride
        override fun centralManager(central: CBCentralManager, didDisconnectPeripheral: CBPeripheral, error: NSError?) { if (mine(didDisconnectPeripheral)) lost() else kemCua(didDisconnectPeripheral)?.rot() }

        override fun peripheral(peripheral: CBPeripheral, didReadRSSI: NSNumber, error: NSError?) {
            if (error == null && mine(peripheral)) baoSong?.invoke(didReadRSSI.intValue)
            baoSong = null
        }

        override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
            kemCua(peripheral)?.let { it.dichVu(didDiscoverServices != null); return }
            if (!mine(peripheral)) return
            val l = peripheral.services.orEmpty().filterIsInstance<CBService>()
            when (doKenh.dichVu(l.map { it.UUID }, didDiscoverServices != null, noi(peripheral))) {
                KetQuaDo.DU -> choose(peripheral); KetQuaDo.HONG -> hoiHong(peripheral)
                KetQuaDo.CHO -> l.forEach { peripheral.discoverCharacteristics(null, it) }
            }
        }

        override fun peripheral(peripheral: CBPeripheral, didDiscoverCharacteristicsForService: CBService, error: NSError?) {
            kemCua(peripheral)?.let { it.kenh(didDiscoverCharacteristicsForService.UUID, error != null); return }
            if (!mine(peripheral)) return
            when (doKenh.kenh(didDiscoverCharacteristicsForService.UUID, error != null, noi(peripheral))) { KetQuaDo.DU -> choose(peripheral); KetQuaDo.HONG -> hoiHong(peripheral); KetQuaDo.CHO -> {} }
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didUpdateNotificationStateForCharacteristic: CBCharacteristic, error: NSError?) {
            if (!mine(peripheral) || wch == null) return
            val n = nch
            if (error == null || n == null) { ready(); return }
            // không bật được báo thì app không đọc được gì từ hộp: thử lại một lần, vẫn hỏng thì ngắt để lần nối sau làm lại từ đầu
            if (baoLoi++ == 0) { peripheral.setNotifyValue(true, n); return }
            lost(); this@IosBleLink.error.value = "Hộp không trả lời app. Đang thử nối lại."; central.cancelPeripheralConnection(peripheral)
        }

        @ObjCSignatureOverride
        override fun peripheral(peripheral: CBPeripheral, didUpdateValueForCharacteristic: CBCharacteristic, error: NSError?) {
            if (mine(peripheral)) didUpdateValueForCharacteristic.value?.let { incoming.tryEmit(it.toBytes()) }
        }
    }
}

@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
private fun ByteArray.nsData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toBytes(): ByteArray { val n = length.toInt(); val src = bytes; val out = ByteArray(n); if (n > 0 && src != null) out.usePinned { memcpy(it.addressOf(0), src, length) }; return out }
