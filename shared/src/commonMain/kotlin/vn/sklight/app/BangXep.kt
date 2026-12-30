package vn.sklight.app

/** Bảng luôn xếp theo khóa tăng dần (thay TreeMap của Java). */
class BangXep<K : Comparable<K>, V> : AbstractMutableMap<K, V>() {
    private class Muc<K, V>(override val key: K, override var value: V) : MutableMap.MutableEntry<K, V> {
        override fun setValue(newValue: V): V { val c = value; value = newValue; return c }
        override fun hashCode() = key.hashCode() xor value.hashCode()
        override fun equals(other: Any?) = other is Map.Entry<*, *> && other.key == key && other.value == value
        override fun toString() = "$key=$value"
    }
    private val ds = ArrayList<Muc<K, V>>()
    private fun tim(k: K) = ds.binarySearch { it.key.compareTo(k) }
    override fun get(key: K): V? { val i = tim(key); return if (i >= 0) ds[i].value else null }
    override fun containsKey(key: K) = tim(key) >= 0
    override fun put(key: K, value: V): V? { val i = tim(key); if (i >= 0) return ds[i].setValue(value); ds.add(-i - 1, Muc(key, value)); return null }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size get() = ds.size
        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean { val c = tim(element.key) >= 0; put(element.key, element.value); return !c }
        @Suppress("UNCHECKED_CAST")
        override fun iterator() = ds.iterator() as MutableIterator<MutableMap.MutableEntry<K, V>>
    }
}

/** Chữ UTF-16 như bảng mã "Unicode" của Java: có dấu đầu FE FF / FF FE thì theo dấu, không thì byte cao trước; chỗ hỏng thành U+FFFD. */
fun utf16(b: ByteArray): String {
    fun u(i: Int) = b[i].toInt() and 0xFF
    var i = 0; var nguoc = false
    if (b.size >= 2) { if (u(0) == 0xFE && u(1) == 0xFF) i = 2 else if (u(0) == 0xFF && u(1) == 0xFE) { i = 2; nguoc = true } }
    val sb = StringBuilder()
    fun doc(j: Int) = (if (nguoc) u(j) or (u(j + 1) shl 8) else (u(j) shl 8) or u(j + 1)).toChar()
    while (i + 1 < b.size) {
        val c = doc(i); i += 2
        if (c.isHighSurrogate()) {
            if (i + 1 >= b.size) { i = b.size; sb.append('\uFFFD'); return sb.toString() }
            val c2 = doc(i)
            if (c2.isLowSurrogate()) { sb.append(c).append(c2); i += 2 } else { sb.append('\uFFFD'); i += 2 }
        } else sb.append(if (c.isLowSurrogate()) '\uFFFD' else c)
    }
    if (i < b.size) sb.append('\uFFFD')
    return sb.toString()
}
