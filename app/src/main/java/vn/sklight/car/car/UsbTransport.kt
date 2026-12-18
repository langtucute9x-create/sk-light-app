package vn.sklight.car.car

import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import vn.sklight.car.core.Transport

/**
 * Transport qua phu kien USB (AOA). Chi Android; kiem o Task 9.
 * [read] chan; tra mang rong khi xe dong (EOF), ne loi IOException khi rut cap / [close].
 * [write] chi goi tu luong vong lap (khong dong bo hoa them).
 */
class UsbTransport private constructor(
    private val pfd: ParcelFileDescriptor,
) : Transport {
    private val input = FileInputStream(pfd.fileDescriptor)
    private val output = FileOutputStream(pfd.fileDescriptor)
    private val buf = ByteArray(16 * 1024)
    @Volatile private var closed = false

    override fun read(): ByteArray {
        val n = try { input.read(buf) } catch (e: IOException) {
            if (closed) return ByteArray(0)
            throw e
        }
        return if (n <= 0) ByteArray(0) else buf.copyOf(n)
    }

    override fun write(b: ByteArray) {
        if (closed) throw IOException("da dong")
        output.write(b)
        output.flush()
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        runCatching { input.close() }
        runCatching { output.close() }
        runCatching { pfd.close() }
    }

    companion object {
        /** Mo phu kien; null neu he thong khong mo duoc (da rut / chua cap quyen). */
        fun open(manager: UsbManager, accessory: UsbAccessory): UsbTransport? {
            val pfd = try { manager.openAccessory(accessory) } catch (_: Exception) { null } ?: return null
            return UsbTransport(pfd)
        }
    }
}
