package vn.sklight.car.core

import java.io.ByteArrayOutputStream

/**
 * Khung Android Auto trên đường truyền:
 * [kênh:1][cờ:1][độ dài:2 big-endian][(chỉ khung FIRST không LAST) tổng cỡ:4 big-endian][payload].
 * Độ dài chỉ tính phần payload của mảnh này.
 */
data class Frame(val channel: Int, val flags: Int, val payload: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is Frame && channel == other.channel && flags == other.flags &&
            payload.contentEquals(other.payload)

    override fun hashCode(): Int = (channel * 31 + flags) * 31 + payload.contentHashCode()

    override fun toString(): String = "Frame(ch=$channel, flags=0x${flags.toString(16)}, ${payload.size}B)"

    companion object {
        const val FLAG_FIRST = 0x01
        const val FLAG_LAST = 0x02
        const val FLAG_CONTROL = 0x04
        const val FLAG_ENCRYPTED = 0x08
        const val FLAG_SINGLE = FLAG_FIRST or FLAG_LAST
    }
}

/** Mã hoá một khung (một mảnh). [totalSize] chỉ dùng cho mảnh FIRST không LAST. */
fun encodeFrame(f: Frame, totalSize: Int = f.payload.size): ByteArray {
    require(f.payload.size <= 0xFFFF) { "payload quá 65535 byte, phải chia mảnh" }
    val head = f.flags and Frame.FLAG_SINGLE == Frame.FLAG_FIRST
    val out = ByteArray(4 + (if (head) 4 else 0) + f.payload.size)
    out[0] = f.channel.toByte()
    out[1] = f.flags.toByte()
    out[2] = (f.payload.size shr 8).toByte()
    out[3] = f.payload.size.toByte()
    var p = 4
    if (head) {
        for (s in intArrayOf(24, 16, 8, 0)) out[p++] = (totalSize shr s).toByte()
    }
    f.payload.copyInto(out, p)
    return out
}

/** Gom byte tới, trả các khung đủ; mảnh FIRST..LAST của cùng kênh được ghép thành một khung. */
class FrameParser {
    private var buf = ByteArray(0)
    private val pending = HashMap<Int, ByteArrayOutputStream>()
    private val pendingFlags = HashMap<Int, Int>()

    fun feed(bytes: ByteArray): List<Frame> {
        buf += bytes
        val out = ArrayList<Frame>()
        var pos = 0
        while (true) {
            if (buf.size - pos < 4) break
            val ch = buf[pos].toInt() and 0xFF
            val flags = buf[pos + 1].toInt() and 0xFF
            val len = ((buf[pos + 2].toInt() and 0xFF) shl 8) or (buf[pos + 3].toInt() and 0xFF)
            val extra = if (flags and Frame.FLAG_SINGLE == Frame.FLAG_FIRST) 4 else 0
            if (buf.size - pos < 4 + extra + len) break
            val payload = buf.copyOfRange(pos + 4 + extra, pos + 4 + extra + len)
            pos += 4 + extra + len
            val first = flags and Frame.FLAG_FIRST != 0
            val last = flags and Frame.FLAG_LAST != 0
            when {
                first && last -> out += Frame(ch, flags, payload)
                first -> {
                    pending[ch] = ByteArrayOutputStream().also { it.write(payload) }
                    pendingFlags[ch] = flags
                }
                else -> {
                    val acc = pending[ch] ?: continue // mảnh lạc, bỏ
                    acc.write(payload)
                    if (last) {
                        out += Frame(ch, pendingFlags.remove(ch)!! or flags, acc.toByteArray())
                        pending.remove(ch)
                    }
                }
            }
        }
        buf = if (pos == 0) buf else buf.copyOfRange(pos, buf.size)
        return out
    }
}
