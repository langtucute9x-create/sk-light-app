package vn.sklight.car.core

/** Mot thong diep AAP da giai ma: 2 byte dau la id, con lai la than. */
class AapMessage(val id: Int, val body: ByteArray)

fun splitMessage(plain: ByteArray): AapMessage? {
    if (plain.size < 2) return null
    val id = ((plain[0].toInt() and 0xFF) shl 8) or (plain[1].toInt() and 0xFF)
    return AapMessage(id, plain.copyOfRange(2, plain.size))
}

const val MSG_PING_REQUEST = 0x0B
const val MSG_PING_RESPONSE = 0x0C

/** Xe hoi ping tren kenh 0 thi dien thoai phai tra loi. */
fun isPingRequest(channel: Int, msgId: Int) = channel == 0 && msgId == MSG_PING_REQUEST

/** Than thong diep du lieu hinh: 8 byte moc gio (us, big-endian) + byte H.264 Annex-B. */
fun mediaDataBody(ptsUs: Long, data: ByteArray): ByteArray {
    val out = ByteArray(8 + data.size)
    for (i in 0 until 8) out[i] = (ptsUs shr (56 - 8 * i)).toByte()
    data.copyInto(out, 8)
    return out
}

/** Co toi da cua mot manh (truoc khi ma hoa); chua du cho overhead TLS trong tran 65535. */
const val MAX_FRAGMENT = 16_000

/**
 * Chia [plain] (id + than, chua ma hoa) thanh cac khung tren day: mot khung SINGLE neu vua,
 * khong thi FIRST(+tong co 4 byte) / MIDDLE... / LAST. [transform] (vd: ma hoa TLS) ap cho tung manh;
 * moi khung mang them [baseFlags] (vd ENCRYPTED). Tra cac mang byte san sang ghi len transport.
 * Tong co trong FIRST la cua ban ro (chua ma hoa).
 */
fun buildFragments(
    channel: Int,
    baseFlags: Int,
    plain: ByteArray,
    maxChunk: Int,
    transform: (ByteArray) -> ByteArray,
): List<ByteArray> {
    require(maxChunk in 1..0xFFFF)
    if (plain.size <= maxChunk) {
        return listOf(encodeFrame(Frame(channel, baseFlags or Frame.FLAG_SINGLE, transform(plain))))
    }
    val n = (plain.size + maxChunk - 1) / maxChunk
    return List(n) { i ->
        val part = transform(plain.copyOfRange(i * maxChunk, minOf(plain.size, (i + 1) * maxChunk)))
        val flags = baseFlags or when (i) {
            0 -> Frame.FLAG_FIRST
            n - 1 -> Frame.FLAG_LAST
            else -> 0
        }
        encodeFrame(Frame(channel, flags, part), plain.size)
    }
}
