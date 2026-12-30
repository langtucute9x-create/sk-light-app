package vn.sklight.app

/** Các hàm viết số thay cho String.format của Java, để Android và iPhone ra cùng một chữ. */
private const val HEX = "0123456789ABCDEF"

fun hai(n: Int): String = n.toString().padStart(2, '0')
/** Hai chữ số hệ 16 của một byte. */
fun hex2(b: Int): String = "${HEX[(b shr 4) and 15]}${HEX[b and 15]}"
/** Hệ 16 chữ hoa, đủ [rong] chữ số. */
fun hex(v: Int, rong: Int): String = v.toUInt().toString(16).uppercase().padStart(rong, '0')

/** Số thập phân có [le] chữ số lẻ, làm tròn nửa lên trên dạng viết thập phân ngắn nhất, như "%.1f" của Android. */
fun soThapPhan(v: Double, le: Int, dau: Char = dauThapPhan()): String {
    if (v.isNaN() || v.isInfinite()) return v.toString()
    val am = v < 0 || (v == 0.0 && 1.0 / v < 0)
    // tách chữ số và vị trí dấu chấm từ dạng "123.45" hoặc "1.2345E-5"
    val s = v.toString().removePrefix("-").uppercase()
    val mu = s.substringAfter('E', "0").toInt()
    val than = s.substringBefore('E')
    val nguyen = than.substringBefore('.'); val leGoc = than.substringAfter('.', "")
    var so = (nguyen + leGoc).ifEmpty { "0" }; var cham = nguyen.length + mu
    if (cham < 0) { so = "0".repeat(-cham) + so; cham = 0 }
    val giu = cham + le
    val day = so.padEnd(giu + 1, '0')
    val cat = day.substring(0, giu)
    val chu = if (day[giu] >= '5') tangMot(cat) else cat
    val thieu = chu.padStart(le + 1, '0')
    val phanNguyen = thieu.substring(0, thieu.length - le).trimStart('0').ifEmpty { "0" }
    return (if (am) "-" else "") + phanNguyen + if (le > 0) dau + thieu.substring(thieu.length - le) else ""
}
fun soThapPhan(v: Float, le: Int): String = soThapPhan(v.toDouble(), le)

private fun tangMot(s: String): String {
    val c = s.toCharArray(); var i = c.size - 1
    while (i >= 0) { if (c[i] == '9') { c[i] = '0'; i-- } else { c[i] = c[i] + 1; return c.concatToString() } }
    return "1" + c.concatToString()
}

/** Độ sang radian và ngược lại, cùng công thức với Math của Java. */
fun rad(d: Double): Double = d * 0.017453292519943295
fun doGoc(r: Double): Double = r * 57.29577951308232
