package vn.sklight.app

actual fun gioMay(): Long = System.currentTimeMillis()
actual fun lich(ms: Long): Lich {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    fun g(f: Int) = c.get(f)
    return Lich(g(java.util.Calendar.YEAR), g(java.util.Calendar.MONTH) + 1, g(java.util.Calendar.DAY_OF_MONTH), g(java.util.Calendar.HOUR_OF_DAY), g(java.util.Calendar.MINUTE),
        g(java.util.Calendar.SECOND), g(java.util.Calendar.DAY_OF_WEEK), g(java.util.Calendar.DAY_OF_YEAR), c.timeZone.getOffset(ms) / 60000)
}
actual fun dauThapPhan(): Char = java.text.DecimalFormatSymbols.getInstance(java.util.Locale.getDefault(java.util.Locale.Category.FORMAT)).decimalSeparator
actual fun boDau(s: String): String =
    java.text.Normalizer.normalize(s.lowercase().replace('đ', 'd'), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
actual fun sha256Hex(b: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
