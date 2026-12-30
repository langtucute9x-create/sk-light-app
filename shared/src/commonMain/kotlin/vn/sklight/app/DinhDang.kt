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

/** Giờ phút giây bây giờ, thêm mili giây khi [le]. */
fun gioChu(le: Boolean = false): String {
    val ms = gio(); val l = lich(ms)
    return hai(l.gio) + ":" + hai(l.phut) + ":" + hai(l.giay) + if (le) "." + (ms % 1000).toString().padStart(3, '0') else ""
}

/** Màu 0xRRGGBB từ sắc độ [h] (0..360), độ đậm [s], độ sáng [v] (0..1); cùng phép làm tròn với Color.HSVToColor của Android. */
fun hsvRgb(h: Float, s: Float, v: Float): Int {
    val ss = s.coerceIn(0f, 1f); val vv = v.coerceIn(0f, 1f)
    fun tron(x: Float) = kotlin.math.floor(x + 0.5f).toInt()
    val b = tron(vv * 255)
    if (kotlin.math.abs(ss) <= 1f / 4096) return (b shl 16) or (b shl 8) or b
    val hx = if (h < 0 || h >= 360f) 0f else h / 60
    val w = kotlin.math.floor(hx); val f = hx - w
    val p = tron((1 - ss) * vv * 255); val q = tron((1 - ss * f) * vv * 255); val t = tron((1 - ss * (1 - f)) * vv * 255)
    val (r, g, l) = when (w.toInt()) { 0 -> Triple(b, t, p); 1 -> Triple(q, b, p); 2 -> Triple(p, b, t); 3 -> Triple(p, q, b); 4 -> Triple(t, p, b); else -> Triple(b, p, q) }
    return (r shl 16) or (g shl 8) or l
}

/** Đổi 0xRRGGBB sang [góc màu 0..360, độ đậm 0..1, độ sáng 0..1], ra đúng số như Color.colorToHSV của Android. */
fun rgbHsv(c: Int): FloatArray {
    val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
    val mx = maxOf(r, g, b); val d = (mx - minOf(r, g, b)).toFloat(); val v = mx / 255f
    if (d == 0f) return floatArrayOf(0f, 0f, v)
    var h = when (mx) { r -> (g - b) / d; g -> 2f + (b - r) / d; else -> 4f + (r - g) / d } * 60f
    if (h < 0f) h += 360f
    return floatArrayOf(h, d / mx, v)
}
