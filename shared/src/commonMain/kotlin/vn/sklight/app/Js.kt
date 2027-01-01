package vn.sklight.app

/** JSON tối thiểu dùng chung, tên hàm và cách xử lý ô thiếu giống org.json để phần chuyển từ Android giữ nguyên nghĩa. */
class Js(val o: LinkedHashMap<String, Any?> = LinkedHashMap()) {
    fun put(k: String, v: Any?): Js { o[k] = v; return this }
    fun has(k: String) = o.containsKey(k)
    fun isNull(k: String) = o[k] == null
    fun optString(k: String, d: String = ""): String = when (val v = o[k]) { null -> if (o.containsKey(k)) "null" else d; is Double -> soChu(v); is Js, is List<*> -> viet(v); else -> v.toString() }
    fun optBoolean(k: String, d: Boolean = false): Boolean = when (val v = o[k]) { is Boolean -> v; is String -> v.lowercase().let { if (it == "true") true else if (it == "false") false else d }; else -> d }
    fun optDouble(k: String, d: Double = Double.NaN): Double = when (val v = o[k]) { is Number -> v.toDouble(); is String -> v.toDoubleOrNull() ?: d; else -> d }
    fun optLong(k: String, d: Long = 0L): Long = when (val v = o[k]) { is Number -> v.toLong(); is String -> v.toDoubleOrNull()?.toLong() ?: d; else -> d }
    fun optInt(k: String, d: Int = 0): Int = when (val v = o[k]) { is Number -> v.toInt(); is String -> v.toDoubleOrNull()?.toInt() ?: d; else -> d }
    fun optJs(k: String): Js? = o[k] as? Js
    fun optList(k: String): List<Any?> = o[k] as? List<Any?> ?: emptyList()
    override fun toString() = viet(this)

    companion object {
        /** Ném lỗi khi không phải một đối tượng JSON. */
        fun doc(s: String): Js = docGi(s) as? Js ?: throw IllegalArgumentException("khong phai doi tuong JSON")
        fun docGi(s: String): Any? = Doc(s).het()

        private fun soChu(d: Double) = if (d == kotlin.math.floor(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString()
        private fun viet(v: Any?): String = StringBuilder().also { viet(v, it) }.toString()
        private fun viet(v: Any?, b: StringBuilder) {
            when (v) {
                null -> b.append("null")
                is Js -> { b.append('{'); var i = 0; for ((k, x) in v.o) { if (i++ > 0) b.append(','); chuoi(k, b); b.append(':'); viet(x, b) }; b.append('}') }
                is List<*> -> { b.append('['); v.forEachIndexed { i, x -> if (i > 0) b.append(','); viet(x, b) }; b.append(']') }
                is Double -> b.append(soChu(v))
                is Number, is Boolean -> b.append(v.toString())
                else -> chuoi(v.toString(), b)
            }
        }
        private fun chuoi(s: String, b: StringBuilder) {
            b.append('"')
            for (c in s) when (c) {
                '"' -> b.append("\\\""); '\\' -> b.append("\\\\"); '\n' -> b.append("\\n"); '\r' -> b.append("\\r"); '\t' -> b.append("\\t")
                else -> if (c < ' ') b.append("\\u").append(c.code.toString(16).padStart(4, '0')) else b.append(c)
            }
            b.append('"')
        }
    }

    private class Doc(private val s: String) {
        private var i = 0
        private fun loi(): Nothing = throw IllegalArgumentException("JSON sai o vi tri $i")
        private fun trang() { while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++ }
        fun het(): Any? { val v = gi(0); trang(); if (i != s.length) loi(); return v }
        private fun an(c: Char) { trang(); if (i >= s.length || s[i] != c) loi(); i++ }
        private fun coi(): Char { trang(); return if (i < s.length) s[i] else loi() }
        private fun tu(t: String, v: Any?): Any? { if (!s.startsWith(t, i)) loi(); i += t.length; return v }
        private fun gi(sau: Int): Any? {
            if (sau > 200) loi()
            return when (coi()) {
                '{' -> { i++; val r = Js(); if (coi() == '}') i++ else while (true) { trang(); val k = chuoi(); an(':'); r.put(k, gi(sau + 1)); if (coi() == ',') i++ else { an('}'); break } }; r }
                '[' -> { i++; val r = ArrayList<Any?>(); if (coi() == ']') i++ else while (true) { r.add(gi(sau + 1)); if (coi() == ',') i++ else { an(']'); break } }; r }
                '"' -> chuoi()
                't' -> tu("true", true); 'f' -> tu("false", false); 'n' -> tu("null", null)
                else -> so()
            }
        }
        private fun so(): Any {
            val a = i; while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(a, i); return t.toLongOrNull() ?: t.toDoubleOrNull() ?: loi()
        }
        private fun chuoi(): String {
            an('"'); val b = StringBuilder()
            while (true) {
                if (i >= s.length) loi()
                val c = s[i++]
                if (c == '"') return b.toString()
                if (c != '\\') { b.append(c); continue }
                if (i >= s.length) loi()
                when (val e = s[i++]) {
                    'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); 'b' -> b.append('\b'); 'f' -> b.append('\u000C')
                    'u' -> { if (i + 4 > s.length) loi(); b.append((s.substring(i, i + 4).toIntOrNull(16) ?: loi()).toChar()); i += 4 }
                    '"', '\\', '/' -> b.append(e)
                    else -> loi()
                }
            }
        }
    }
}
