package vn.sklight.app

/** Khung lệnh BLE của hộp đèn: 2E | loại | độ dài | dữ liệu | ck, ck = ~(loại + dài + dữ liệu). */
object Protocol {
    const val T_WRITE = 0x8D
    const val T_READ = 0x90

    fun frame(type: Int, vararg payload: Int): ByteArray {
        val out = ByteArray(4 + payload.size)
        out[0] = 0x2E
        out[1] = type.toByte()
        out[2] = payload.size.toByte()
        var sum = type + payload.size
        for (i in payload.indices) { out[3 + i] = payload[i].toByte(); sum += payload[i] and 0xFF }
        out[3 + payload.size] = (sum.inv() and 0xFF).toByte()
        return out
    }

    fun query(sub: Int) = frame(T_READ, 0x7C, sub)

    fun bright(on: Boolean, unified: Boolean, b1: Int, b2: Int): ByteArray {
        val flag = (if (on) 0x40 else 0) or (if (unified) 0x08 else 0)
        return frame(T_WRITE, 0x00, flag, b1, b2)
    }

    /** Màu hai khu, gửi đúng RGB. [invert] = đảo 255-x, chỉ dùng cho loại hộp hiện màu bù (mặc định tắt). */
    fun color(unified: Boolean, c1: Int, c2: Int, invert: Boolean): ByteArray {
        val a = led(c1, invert); val b = led(c2, invert)
        val flag = if (unified) 0x48 else 0x40
        return frame(T_WRITE, 0x01, flag, a[0], a[1], a[2], b[0], b[1], b[2])
    }

    private fun led(rgb: Int, invert: Boolean): IntArray {
        var r = (rgb shr 16) and 0xFF; var g = (rgb shr 8) and 0xFF; var b = rgb and 0xFF
        if (invert) { r = 255 - r; g = 255 - g; b = 255 - b }
        if (r == 0 && g == 0 && b == 0) { r = 1; g = 1; b = 1 }   // 00 00 00 = tắt
        return intArrayOf(r, g, b)
    }

    /** Hiệu ứng: 02 | (độ nhạy << 4) | mode1 | id hiệu ứng | kiểu con | tốc độ. mode1: app gốc không bao giờ đổi, gửi lại đúng giá trị đọc từ hộp. */
    fun effect(sens: Int, mode1: Int, id: Int, param: Int, speed: Int) =
        frame(T_WRITE, 0x02, ((sens and 0x0F) shl 4) or (mode1 and 0x0F), id, param, speed)

    /** Khối 05: hàm gốc + chào mừng, luôn gửi đủ 6 byte. */
    /** Khối 05: app SK Ambient Light (giải mã 30/11/2026) ghi đủ 8 byte: b7 = hướng chạy xi-nhan (bit0 trái, bit1 phải; 1 = Thuận),
     *  b8 = hoán đổi (0x80 cửa trước, 0x40 cửa sau, 0x20 xi-nhan, 0x10 dây an toàn). Đọc được 8 byte thì ghi đủ 8, không thì 6 như trước. */
    fun block05(b: IntArray) = frame(T_WRITE, 0x05, *b.copyOf(if (b.size >= 8) 8 else 6))

    /** Khối 08: hướng chào mừng (bit theo đoạn) | (tốc độ << 3) | vị trí bắt đầu | hướng hộp 7..14. */
    fun block08(data1: Int, speed: Int, start: Int, data3: Int) =
        frame(T_WRITE, 0x08, data1, ((speed and 3) shl 3) or (start and 7), data3)

    /** Khối 07: hướng ánh sáng chạy (bit theo đoạn, cùng thứ tự khối 08) | bit0 loa của hộp, bit1 kiểu giọng | hướng hộp 7..14. */
    fun block07(data1: Int, mid: Int, data3: Int) = frame(T_WRITE, 0x07, data1, mid, data3)

    /** Số LED: 06 | táp-lô giữa | trước trái | trước phải | sau trái | sau phải | đồng hồ | hộp 5..14. */
    fun leds(raw: IntArray) = frame(T_WRITE, 0x06, *raw)

    /** Cấu hình cửa: 04 | (hộp phụ << 4) | mã vị trí. Mã 0 = chỉ cho hộp đó nháy. */
    fun door(box: Int, code: Int) = frame(T_WRITE, 0x04, ((box and 0x0F) shl 4) or (code and 0x0F))
    fun doorReset() = frame(T_WRITE, 0x04, 0xFF)

    /**
     * Khối 0D (cài đặt nhà máy), luôn gửi đủ 2 byte đọc từ hộp, chỉ đổi đúng bit cần đổi.
     * b1 bit 3-4 = chế độ màu vùng 2 (0 tĩnh, 1 tự động, 2 nhấp nháy); b2 4 bit thấp = số hộp phụ.
     */
    fun factory(b1: Int, b2: Int) = frame(T_WRITE, 0x0D, b1, b2)

    fun init() = listOf(
        frame(0x81, 0x01),
        query(0x90), query(0x8F), query(0x00), query(0x02), query(0x03),
        query(0x05), query(0x06), query(0x07), query(0x08), query(0x09), query(0x0A), query(0x0D),
        frame(T_READ, 0x9C, 0x01)
    )
}
