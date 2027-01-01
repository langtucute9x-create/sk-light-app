package vn.sklight.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID

/** Đường nối thô tới một hộp kèm của nhóm (chỉ ghi). Luật chép lệnh và nối lại nằm ở [Group]. */
@SuppressLint("MissingPermission")
class NoiKemAndroid(private val app: Context, private val mac: String, private val khiSan: (Boolean) -> Unit, private val khiRot: () -> Unit) : NoiKem {
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    @Volatile private var wch: BluetoothGattCharacteristic? = null
    private var wType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
    @Volatile private var dong = false

    override fun mo() {
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null; wch = null
        val ad = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return
        val dev = try { ad.getRemoteDevice(mac) } catch (_: Exception) { null } ?: return
        gatt = try { dev.connectGatt(app, false, cb, BluetoothDevice.TRANSPORT_LE) } catch (_: Exception) { null }
    }

    override fun dong() {
        dong = true
        try { gatt?.disconnect() } catch (_: Exception) {}
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null; wch = null
    }

    override fun ghi(d: ByteArray): Boolean {
        val g = gatt; val c = wch
        if (g == null || c == null) return true
        try {
            if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, d, wType)
            else @Suppress("DEPRECATION") { c.writeType = wType; c.value = d; g.writeCharacteristic(c) }
        } catch (_: Exception) {}
        return true
    }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (dong) return
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                main.post { try { if (!g.requestMtu(247)) g.discoverServices() } catch (_: Exception) {} }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                main.post {
                    try { g.close() } catch (_: Exception) {}
                    if (dong || (gatt != null && g !== gatt)) return@post          // của lần nối cũ
                    wch = null; gatt = null; khiRot()
                }
            }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { main.post { try { g.discoverServices() } catch (_: Exception) {} } }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            var w = g.getService(UUID.fromString("0000ae30-0000-1000-8000-00805f9b34fb"))?.getCharacteristic(UUID.fromString("0000ae01-0000-1000-8000-00805f9b34fb"))
            var t = false
            val ghi = BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
            if (w == null) {
                val cand = g.services.filter { sv -> sv.uuid.toString().substring(4, 8).lowercase() !in setOf("1800", "1801", "180a") }
                    .sortedBy { sv -> if (sv.uuid.toString().substring(4, 8).equals("ffe0", true)) 0 else 1 }
                for (sv in cand) { val ww = sv.characteristics.firstOrNull { it.properties and ghi != 0 }; if (ww != null) { w = ww; t = true; break } }
            }
            val c = w ?: return
            main.post {
                if (dong || g !== gatt) return@post
                wType = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                wch = c; khiSan(t)
            }
        }
    }
}
