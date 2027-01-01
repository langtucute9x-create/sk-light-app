package vn.sklight.app

import androidx.compose.runtime.mutableIntStateOf

/**
 * Ngôn ngữ hiển thị. Chữ trong mã nguồn viết bằng tiếng Việt; bảng dịch (composeResources/files/lang.tsv) tra theo câu tiếng Việt.
 * Mỗi dòng: tiếng Việt | English | 日本語 | 한국어 | ไทย | ខ្មែរ | ລາວ. Ô trống thì dùng tiếng Anh.
 * Trong khóa: "#" = một con số, "%s" = một đoạn chữ thay đổi (được dịch tiếp nếu có trong bảng).
 */
object L {
    val cur = mutableIntStateOf(0)                       // 0 = tiếng Việt
    val NAMES = listOf("Tiếng Việt", "English", "日本語", "한국어", "ไทย", "ខ្មែរ", "ລາວ")
    val FLAGS = listOf("\uD83C\uDDFB\uD83C\uDDF3", "\uD83C\uDDFA\uD83C\uDDF8", "\uD83C\uDDEF\uD83C\uDDF5", "\uD83C\uDDF0\uD83C\uDDF7", "\uD83C\uDDF9\uD83C\uDDED", "\uD83C\uDDF0\uD83C\uDDED", "\uD83C\uDDF1\uD83C\uDDE6")
    private var maps: List<HashMap<String, String>> = emptyList()
    private var tpl: List<Pair<Regex, String>> = emptyList()
    private val cache = HashMap<String, String>()
    private val NUM = Regex("\\d+")

    fun init() {
        if (maps.isNotEmpty()) return
        try { nap(may.docTep("files/lang.tsv").decodeToString()) } catch (e: Exception) { maps = emptyList() }
    }

    /** Nạp bảng dịch từ chữ [bang] (nội dung lang.tsv). */
    fun nap(bang: String) {
        val m = List(NAMES.size - 1) { HashMap<String, String>() }
        val keys = ArrayList<String>()
        for (line in bang.lineSequence()) {
            val c = line.split("\t")
            if (c.size < 2 || c[0].isEmpty()) continue
            for (i in m.indices) { val t = c.getOrNull(i + 1) ?: ""; if (t.isNotEmpty()) m[i][c[0]] = t }
            if (c[0].contains("%s")) keys.add(c[0])
        }
        // khóa dài xét trước để "Bối cảnh: %s" không bị "Bối cảnh %s" bắt nhầm
        tpl = keys.sortedByDescending { it.length }.map { k -> Regex(k.split("%s").joinToString("(.+?)") { Regex.escape(it) }) to k }
        maps = m; cache.clear()
    }

    fun set(i: Int) { cache.clear(); cur.intValue = i.coerceIn(0, NAMES.size - 1) }

    /** Dịch [text] sang ngôn ngữ đang chọn; không có trong bảng thì trả lại nguyên văn. */
    fun tr(text: String): String {
        val lang = cur.intValue                           // đọc ở đây để giao diện vẽ lại khi đổi ngôn ngữ
        if (lang == 0 || text.isEmpty() || maps.isEmpty()) return text
        cache[text]?.let { return it }
        val r = look(text, lang, 0)
        if (cache.size > 3000) cache.clear()
        cache[text] = r
        return r
    }

    /** Dịch [text] sang ngôn ngữ số [lang], không phụ thuộc ngôn ngữ đang chọn. */
    fun dich(text: String, lang: Int): String = if (lang == 0 || maps.isEmpty()) text else look(text, lang, 0)

    private fun get(key: String, lang: Int): String? = maps[lang - 1][key] ?: maps[0][key]

    private fun look(text: String, lang: Int, depth: Int): String {
        get(text, lang)?.let { return it }
        if (NUM.containsMatchIn(text)) {
            val t = get(NUM.replace(text, "#"), lang)
            if (t != null) {
                val nums = NUM.findAll(text).map { it.value }.toList()
                val parts = t.split("#")
                val sb = StringBuilder(parts[0])
                for (i in 1 until parts.size) sb.append(nums.getOrElse(i - 1) { "" }).append(parts[i])
                return sb.toString()
            }
        }
        if (depth < 2) for ((re, key) in tpl) {
            val mm = re.matchEntire(text) ?: continue
            val t = get(key, lang) ?: continue
            val parts = t.split("%s")
            val sb = StringBuilder(parts[0])
            for (i in 1 until parts.size) sb.append(look(mm.groupValues.getOrElse(i) { "" }, lang, depth + 1)).append(parts[i])
            return sb.toString()
        }
        return text
    }
}

