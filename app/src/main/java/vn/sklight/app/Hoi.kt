package vn.sklight.app

/**
 * 15/12/2026 (anh Sơn yêu cầu): trợ lý SK nói chuyện được vài lượt KHÔNG cần bật "Chuyên sâu" (chạy hết trên máy, không cần mạng).
 * - Bật / tắt / chỉnh cảnh báo thích ứng theo xe (khối 05 của hộp), cảnh báo dẫn đường, cảnh báo khoảng cách (SK Driver).
 * - Cảnh báo có nhiều kiểu: bật xong hỏi lại "để kiểu mấy" (quá tốc độ theo xe hỏi thêm ngưỡng km/h).
 * - "Quá tốc độ" không nói rõ theo xe hay theo dẫn đường thì hỏi lại.
 * - Hỏi bao quát ("có tính năng đèn gì hay", "tính năng an toàn") thì liệt kê, hỏi muốn bật cái nào; "X là gì" thì giới thiệu.
 * Câu trả lời đang chờ ([pending]) giữ 40 giây; nói câu khác hẳn thì bỏ và chạy như lệnh thường.
 */
object Hoi {
    private fun fold(x: String): String =
        java.text.Normalizer.normalize(x.lowercase().replace('đ', 'd'), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .replace(Regex("[.,!?]"), " ").replace(Regex("\\s+"), " ").trim()
    private fun has(f: String, vararg w: String) = w.any { (" $f ").contains(" $it ") }

    /** Một lựa chọn kiểu / mức của tính năng. [cur] null = chưa đọc được. */
    class Opt(val ask: String, val names: List<String>, val cur: () -> Int?, val set: (Int) -> Boolean)

    class Feat(
        val name: String, val keys: List<String>, val group: Int /* 0 theo xe, 1 dẫn đường, 2 khoảng cách, 3 cho vui */, val safe: Boolean,
        val about: String, val avail: () -> Boolean, val on: () -> Boolean?, val set: (Boolean) -> String?, val opt: Opt? = null,
        val can: TinhNang? = null /* tính năng bản này phải có thì mục mới hiện */,
        val kinds: IntArray = IntArray(0) /* loại cảnh báo app (AlertBridge) để chỉnh màu / khu nháy: 3..7 dẫn đường, 8 quá gần, 9 gần */,
    )

    // ----- trợ giúp khối 05 (Chức năng xe) -----
    private fun sup(i: Int, mask: Int): Boolean {
        val s = X.sup ?: return true
        return when { i == 0 -> s[0] and mask != 0; mask == 0x20 -> s[0] and 0x10 != 0; else -> s.getOrElse(1) { 0 } and mask != 0 }
    }
    private fun box(): String? = if (!S.connected.value) "Em chưa kết nối với hộp đèn" else if (S.blk == null) { S.refreshBlocks(); "Em chưa đọc được cài đặt từ hộp đèn, anh thử lại sau vài giây" } else null
    private fun carFeat(name: String, keys: List<String>, i: Int, mask: Int, safe: Boolean, about: String, opt: Opt? = null, extra: List<Triple<Int, Int, Int>> = emptyList()) =
        Feat(name, keys, if (safe) 0 else 3, safe, about, { S.connected.value && sup(i, mask) }, { if (S.blk == null) null else S.blkBit(i, mask) }, { v ->
            box() ?: if (S.setBlkNhieu(listOf(Triple(i, mask, if (v) mask else 0)) + if (v) extra else emptyList())) null else "Em chưa ghi được vào hộp đèn"
        }, opt)
    private fun blkOpt(ask: String, names: List<String>, idx: Int, shift: Int, mask: Int) =
        Opt(ask, names, { S.blk?.getOrNull(idx)?.let { (it and mask) shr shift } }, { v -> S.setBlk(idx, mask, v shl shift) })
    private fun two(word: String) = listOf("$word 1", "$word 2")

    private fun nav(name: String, keys: List<String>, about: String, st: androidx.compose.runtime.MutableState<Boolean>, can: TinhNang, opt: Opt? = null, kind: Int = -1) =
        Feat(name, keys, 1, true, about, { true }, { st.value }, { v -> st.value = v; S.saveSettings(); SA.syncService(); null }, opt, can, if (kind >= 0) intArrayOf(kind) else IntArray(0))

    val FEATS: List<Feat> by lazy {
        listOf(
            carFeat("cảnh báo xi nhan", listOf("canh bao xi nhan", "bao xi nhan", "den xi nhan", "xi nhan", "xinhan"), 0, 0x80, true,
                "đèn trong xe nháy theo xi nhan, chạy về phía xe rẽ", blkOpt("Anh muốn để chế độ xi nhan mấy, có chế độ 1 và chế độ 2", two("chế độ"), 5, 4, 0xF0)),
            carFeat("nhắc đèn khẩn cấp", listOf("den khan cap", "den hazard", "hazard", "khan cap"), 1, 0x10, true, "đèn trong xe nháy theo đèn khẩn cấp"),
            carFeat("nhắc phanh tay", listOf("nhac phanh tay", "bao phanh tay", "canh bao phanh tay", "phanh tay"), 0, 0x40, true, "báo khi xe chạy mà chưa nhả phanh tay"),
            carFeat("nhắc thắt dây an toàn", listOf("day an toan", "that day"), 0, 0x20, true, "báo khi chưa cài dây an toàn"),
            carFeat("cảnh báo mở cửa", listOf("canh bao mo cua", "bao mo cua", "canh bao cua", "bao cua", "cua chua dong"), 0, 0x08, true,
                "đèn báo khi có cửa chưa đóng", blkOpt("Anh muốn để cảnh báo mở cửa kiểu mấy, có kiểu 1 và kiểu 2", two("kiểu"), 2, 4, 0xF0)),
            carFeat("cảnh báo radar", listOf("canh bao radar", "radar", "ra da", "cam bien lui", "vat can"), 0, 0x04, true,
                "đèn báo khi xe lùi gần vật cản", blkOpt("Anh muốn để cảnh báo radar kiểu mấy, có kiểu 1 và kiểu 2", two("kiểu"), 2, 0, 0x0F)),
            carFeat("cảnh báo điểm mù", listOf("diem mu"), 1, 0x02, true, "đèn báo khi có xe trong điểm mù, đi kèm cảnh báo xi nhan", extra = listOf(Triple(0, 0x80, 0x80))),
            carFeat("cảnh báo quá tốc độ theo xe", listOf("qua toc do theo xe"), 0, 0x01, true, "hộp đọc tốc độ từ xe, vượt ngưỡng thì đèn báo",
                blkOpt("Anh muốn để cảnh báo quá tốc độ theo xe kiểu mấy, có kiểu 1 và kiểu 2", two("kiểu"), 5, 0, 0x0F)),
            carFeat("cảnh báo áp suất lốp", listOf("ap suat lop", "lop non", "thieu hoi"), 1, 0x01, true, "đèn báo khi lốp thiếu hơi"),
            carFeat("hiệu ứng chế độ lái", listOf("che do lai", "vong tua"), 0, 0x02, false, "đèn chạy theo chế độ lái"),
            carFeat("chế độ khí hậu", listOf("che do khi hau", "khi hau", "den theo dieu hoa"), 1, 0x08, false, "đèn đổi màu theo điều hòa, giảm nhiệt màu xanh, tăng nhiệt màu đỏ"),
            carFeat("đèn theo đèn xe", listOf("theo den xe", "theo den pha"), 0, 0x10, false, "đèn trong xe sáng theo đèn pha, đèn vị trí",
                blkOpt("Anh muốn để mức sáng theo đèn xe mức mấy, từ 1 đến 4", (1..4).map { "mức $it" }, 1, 6, 0xC0)),
            Feat("hiệu ứng chào mừng", listOf("hieu ung chao mung", "chao mung"), 3, false, "mở cửa thì đèn chạy hiệu ứng chào, tắt máy chạy hiệu ứng tạm biệt",
                { S.connected.value }, { if (S.blk == null) null else S.blkBit(1, 0x04) }, { v -> box() ?: if (S.setBlk(1, 0x04, if (v) 0x04 else 0)) null else "Em chưa ghi được vào hộp đèn" },
                Opt("Anh muốn để chào mừng chế độ mấy, từ 1 đến 6", (1..6).map { "chế độ $it" }, { S.blk?.getOrNull(3)?.let { (it and 0x07).takeIf { v -> v < 6 } } }, { v -> S.setBlk(3, 0x07, v) })),
            Feat("nháy theo nhạc", listOf("nhay theo nhac", "nhay theo nhac", "theo nhac"), 3, false, "đèn nhảy theo nhạc trong xe",
                { S.connected.value }, { S.on.value && S.mode.intValue == 19 }, { v ->
                    if (!S.connected.value) "Em chưa kết nối với hộp đèn" else { if (v) Effects.byId(19)?.let { S.pickEffect(it) } else { S.mode.intValue = 0; S.sendEffect() }; null }
                }),
            Feat("tự dịu đèn ban đêm", listOf("diu den ban dem", "diu ban dem", "ban dem"), 3, false, "tối thì đèn tự dịu xuống cho đỡ chói", { true }, { S.nightOn.value },
                { v -> S.nightOn.value = v; S.saveSettings(); Night.tick(); null }),
            nav("cảnh báo rẽ dẫn đường", listOf("bao re", "bao queo", "canh bao re"), "sắp tới chỗ rẽ trên bản đồ thì đèn chạy về phía rẽ", S.warnOn, TinhNang.CANH_BAO_RE,
                Opt("Anh muốn để báo rẽ kiểu mấy, có kiểu 1, kiểu 2 và kiểu 3", listOf("kiểu 1", "kiểu 2", "kiểu 3"),
                    { when (S.turnFx.intValue) { 1 -> 0; 2 -> 1; else -> 2 } }, { v -> S.turnFx.intValue = listOf(1, 2, 0)[v]; S.saveSettings(); true })),
            nav("cảnh báo quá tốc độ dẫn đường", listOf("qua toc do dan duong", "qua toc do theo dan duong", "qua toc do theo ban do"), "vượt tốc độ giới hạn của đường thì đèn báo, tốc độ lấy theo GPS", S.speedWarn, TinhNang.QUA_TOC_DO_BIEN, kind = 3),
            nav("báo camera vượt đèn đỏ", listOf("camera vuot den do", "camera den do", "vuot den do"), "sắp tới camera vượt đèn đỏ thì đèn báo", S.redCamWarn, TinhNang.CAMERA_DEN_DO, kind = 5),
            nav("báo camera phạt nguội", listOf("camera phat nguoi", "phat nguoi", "camera", "ca me ra"), "sắp tới camera phạt nguội, camera đo tốc độ thì đèn báo", S.camWarn, TinhNang.CAMERA_PHAT_NGUOI, kind = 4),
            nav("báo biển cấm", listOf("bien cam", "cam vuot"), "sắp tới biển cấm vượt thì đèn báo", S.banWarn, TinhNang.BIEN_CAM, kind = 6),
            nav("báo giới hạn tốc độ giảm", listOf("gioi han giam", "gioi han toc do giam"), "đường phía trước giảm tốc độ giới hạn thì đèn báo", S.limitChgWarn, TinhNang.GIOI_HAN_GIAM, kind = 7),
            Feat("cảnh báo khoảng cách", listOf("canh bao khoang cach", "bao khoang cach", "khoang cach", "sk driver"), 2, true,
                "SK Driver đo khoảng cách xe phía trước bằng camera, gần quá thì đèn nháy", { true }, { S.drvOn.value },
                { v -> S.drvOn.value = v; S.saveSettings(); DriverLink.changed(); null },
                Opt("Anh muốn đèn cảnh báo khoảng cách nháy kiểu chớp hay kiểu thở", listOf("chớp", "thở"),
                    { S.drvStyle[0] }, { v -> S.drvStyle[0] = v; S.drvStyle[1] = v; S.saveSettings(); true }), TinhNang.KHOANG_CACH, intArrayOf(8, 9)),
        ).filter { it.can == null || co(it.can) }
    }

    private var pending: ((String, String) -> String?)? = null      // (câu gốc thường, câu bỏ dấu) -> trả lời, null = không phải câu trả lời
    private var pendingAt = 0L

    private fun ask(reply: String, next: (String, String) -> String?): String { pending = next; pendingAt = System.currentTimeMillis(); Voice.after = 1; return reply }
    private fun done(reply: String): String { pending = null; Voice.after = 0; return reply }

    private val NUM = mapOf("mot" to 1, "mot" to 1, "hai" to 2, "ba" to 3, "bon" to 4, "tu" to 4, "nam" to 5, "sau" to 6, "bay" to 7, "bay" to 7, "tam" to 8, "chin" to 9, "muoi" to 10)
    /** Số đầu tiên trong câu: "120", "kiểu hai", "một trăm hai mươi". */
    fun num(f: String): Int? {
        Regex("\\d+").find(f)?.let { return it.value.toIntOrNull() }
        val w = f.split(" ")
        var i = w.indexOfFirst { it in NUM || it == "tram" }
        if (i < 0) return null
        var total = 0; var cur = 0; var any = false
        while (i < w.size) {
            val x = w[i]
            when {
                x == "tram" -> { total += (if (cur == 0) 1 else cur) * 100; cur = 0 }
                x == "muoi" || x == "muoi" -> cur = (if (cur == 0) 1 else cur) * 10
                x == "linh" || x == "le" -> {}
                x == "mot" && cur >= 20 -> cur += 1
                x == "lam" -> cur += 5
                x in NUM -> cur += NUM[x]!!
                else -> break
            }
            any = true; i++
        }
        return if (any) total + cur else null
    }

    private fun stop(f: String) = has(f, "thoi", "khong", "khong can", "giu nguyen", "de vay", "bo qua", "khong sao", "de nguyen", "huy")

    private fun optReply(ft: Feat, o: Opt, f: String): String? {
        val idx = o.names.indexOfFirst { n -> f.contains(fold(n)) || has(f, fold(n).substringAfterLast(' ')) && !fold(n).contains(' ') }
            .takeIf { it >= 0 } ?: num(f)?.let { it - 1 }?.takeIf { it in o.names.indices } ?: return null
        if (ft.group == 0 || ft.group == 3) box()?.let { return it }
        return if (o.set(idx)) "Em đã để ${ft.name} ${o.names[idx]} rồi" else "Em chưa ghi được vào hộp đèn"
    }

    /** Sau khi bật một tính năng: hỏi kiểu (nếu có), rồi riêng quá tốc độ theo xe hỏi thêm ngưỡng. */
    private fun afterOn(ft: Feat, said: String): String {
        val o = ft.opt
        if (o == null) return done(said)
        val curTxt = o.cur()?.let { o.names.getOrNull(it) }?.let { ", đang là $it" } ?: ""
        return ask("$said. ${o.ask}$curTxt?") { _, f ->
            val r = optReply(ft, o, f) ?: return@ask if (stop(f)) done("Dạ, em giữ nguyên") else null
            if (ft.name == "cảnh báo quá tốc độ theo xe") askLimit(r) else done(r)
        }
    }
    private fun askLimit(said: String): String {
        val cur = S.blk?.getOrNull(4)?.let { ", đang là $it" } ?: ""
        return ask("$said. Anh muốn báo khi vượt bao nhiêu ki lô mét giờ$cur?") { _, f ->
            val n = num(f) ?: return@ask if (stop(f)) done("Dạ, em giữ nguyên") else null
            val v = ((n.coerceIn(30, 180) + 5) / 10) * 10
            done(box() ?: if (S.setBlk(4, 0xFF, v)) "Em đã đặt ngưỡng quá tốc độ $v ki lô mét giờ rồi" else "Em chưa ghi được vào hộp đèn")
        }
    }

    private fun findFeats(f: String): List<Feat> {
        val out = ArrayList<Feat>()
        var rest = " $f "
        // khóa dài trước để "camera vượt đèn đỏ" không bị "camera" nuốt, "cảnh báo mở cửa" không lẫn với "chào mừng khi mở cửa"
        val keys = FEATS.flatMap { ft -> ft.keys.map { it to ft } }.sortedByDescending { it.first.length }
        for ((k, ft) in keys) if (rest.contains(" $k ")) { if (ft !in out) out.add(ft); rest = rest.replace(" $k ", " # ") }
        return out
    }

    private fun setFeat(ft: Feat, v: Boolean): String? = ft.set(v)
    private fun st(v: Boolean) = if (v) "bật" else "tắt"

    private fun listOfGroup(g: List<Feat>, title: String): String {
        val l = g.filter { it.avail() }
        if (l.isEmpty()) return done("Hiện chưa có $title nào dùng được, anh kết nối hộp đèn rồi hỏi lại em nhé")
        val txt = l.joinToString(", ") { ft -> ft.name + when (ft.on()) { true -> " (đang bật)"; false -> ""; null -> "" } }
        return ask("Có $title: $txt. Anh muốn em bật tính năng nào?") { _, f -> pick(f, l) }
    }

    /** Trả lời "bật cái nào": một hoặc nhiều tên, hoặc "tất cả". */
    private fun pick(f: String, l: List<Feat>): String? {
        val all = has(f, "tat ca", "het", "ca", "toan bo", "ca nhom")
        val off = hoiSaysOff(f, "tat", "huy", "bo", "ngung")
        val chosen = if (all) l else findFeats(f).filter { it in l || it.avail() }
        if (chosen.isEmpty()) return if (stop(f)) done("Dạ vâng, khi cần anh cứ gọi em") else null
        val errs = LinkedHashSet<String>(); val okNames = ArrayList<String>()
        for (ft in chosen) { val e = setFeat(ft, !off); if (e != null) errs.add(e) else okNames.add(ft.name) }
        if (okNames.isEmpty()) return done(errs.first())
        val said = "Em đã ${st(!off)} ${okNames.joinToString(", ")}" + (if (errs.isNotEmpty()) ". ${errs.first()}" else "")
        return if (!off && chosen.size == 1 && chosen[0].opt != null) afterOn(chosen[0], said) else done("$said rồi")
    }

    /** Hỏi lại khi "quá tốc độ" không rõ theo xe hay theo dẫn đường. */
    private fun whichSpeed(v: Boolean): String {
        val car = FEATS.first { it.name == "cảnh báo quá tốc độ theo xe" }; val nv = FEATS.firstOrNull { it.name == "cảnh báo quá tốc độ dẫn đường" } ?: return pickOne(car, v, "")          // bản điện thoại chỉ có cảnh báo theo xe
        if (!car.avail()) { setFeat(nv, v); return done("Em đã ${st(v)} cảnh báo quá tốc độ dẫn đường rồi") }
        return ask("Anh muốn ${st(v)} cảnh báo quá tốc độ theo xe, theo dẫn đường, hay cả hai?") { _, f ->
            val both = has(f, "ca hai", "hai", "ca")
            val c = both || has(f, "xe", "hop", "theo xe"); val n = both || has(f, "dan duong", "ban do", "gps", "dien thoai")
            if (!c && !n) return@ask if (stop(f)) done("Dạ vâng") else null
            val errs = ArrayList<String>(); val ok = ArrayList<String>()
            if (n) { setFeat(nv, v); ok.add("theo dẫn đường") }
            if (c) { val e = setFeat(car, v); if (e != null) errs.add(e) else ok.add("theo xe") }
            val said = if (ok.isEmpty()) errs.first() else "Em đã ${st(v)} cảnh báo quá tốc độ ${ok.joinToString(" và ")}" + (if (errs.isNotEmpty()) ". ${errs.first()}" else "")
            if (v && c && errs.isEmpty()) afterOn(car, said) else done(if (ok.isEmpty()) said else "$said rồi")
        }
    }

    /**
     * Gọi trước mọi xử lý khác của trợ lý. Trả về câu trả lời, hoặc null nếu câu này không phải việc của phần hội thoại.
     * Câu trả lời có hỏi lại thì đặt Voice.after = 1 để nghe tiếp.
     */

    // ======================= CHỈNH SÂU (15/12/2026, anh Sơn chọn "Chỉnh sâu cảnh báo") =======================
    // Màu / khu nháy của cảnh báo dẫn đường và khoảng cách; ngưỡng quá tốc độ theo xe; báo rẽ: tốc độ chạy, báo trước bao nhiêu mét, báo trong bao lâu;
    // camera: báo khi còn bao nhiêu mét. Màu của cảnh báo theo xe do firmware hộp quyết định, app chưa đổi được.
    private fun hasRaw(t: String, vararg w: String) = w.any { Regex("(^|\\s)" + Regex.escape(it) + "(\\s|$)").containsMatchIn(t) }
    private fun rawOf(x: String) = x.lowercase().replace(Regex("[.,!?]"), " ").replace(Regex("\\s+"), " ").trim()
    private val COLS = listOf(
        listOf("xanh lá", "xanh lục", "lá cây") to 3, listOf("xanh dương", "xanh lam", "xanh biển", "xanh nước biển", "xanh da trời") to 4,
        listOf("vàng") to 0, listOf("cam") to 1, listOf("đỏ") to 2, listOf("tím") to 5, listOf("trắng") to 6,
    )
    /** -1 không nói màu, -2 nói "xanh" chưa rõ, còn lại chỉ số trong AlertBridge.PAL. */
    private fun colorIn(raw: String): Int {
        // bỏ "đèn đỏ" (camera vượt đèn đỏ) cho khỏi hiểu thành màu đỏ; câu có chữ "màu" thì chỉ xét phần sau chữ đó
        var t = rawOf(raw).replace(Regex("(vượt )?đèn đỏ"), " ")
        if (hasRaw(t, "màu")) t = t.substringAfter("màu")
        for ((ws, i) in COLS) if (hasRaw(t, *ws.toTypedArray())) return i
        return if (hasRaw(t, "xanh")) -2 else -1
    }
    private fun zoneIn(f: String): Int = when {
        Regex("(khu vuc|khu|vung) (so )?(1|mot)( |$)").containsMatchIn(f) || has(f, "tap lo") -> 1
        Regex("(khu vuc|khu|vung) (so )?(2|hai)( |$)").containsMatchIn(f) || has(f, "gam chan", "duoi chan", "san xe") -> 2
        has(f, "ca xe", "toan xe", "toan bo xe", "het xe") -> 0
        else -> -1
    }
    private fun zoneName(z: Int) = when (z) { 1 -> "khu vực 1"; 2 -> "khu vực 2"; else -> "cả xe" }
    private fun numBefore(f: String, unit: String): Int? = Regex("(\\d+) ?($unit)( |$)").find(f)?.groupValues?.get(1)?.toIntOrNull()
    private fun levels(ft: Feat, f: String): IntArray =
        if (ft.kinds.size < 2) ft.kinds else if (has(f, "qua gan", "rat gan", "muc qua gan")) intArrayOf(8) else if (has(f, "muc gan", "gan")) intArrayOf(9) else ft.kinds
    private fun lvName(ks: IntArray) = if (ks.size == 1 && ks[0] == 8) " mức quá gần" else if (ks.size == 1 && ks[0] == 9) " mức gần" else ""

    /** Áp mọi thông số nói trong câu cho [ft]. null = câu không có thông số nào. */
    private fun tune(ft: Feat, raw: String, f: String): String? {
        val out = ArrayList<String>()
        val ks = levels(ft, f)
        val col = colorIn(raw)
        if (col != -1) {
            if (ks.isEmpty()) out.add("Màu của ${ft.name} do hộp đèn tự chọn, app chưa đổi được ạ")
            else if (col == -2) return ask("Anh muốn xanh lá hay xanh dương ạ?") { r2, g -> colorIn(r2).takeIf { it >= 0 }?.let { c -> for (k in ks) S.alertCol[k] = c; S.saveSettings(); done("Em đã đổi màu ${ft.name}${lvName(ks)} sang ${AlertBridge.PAL_NAMES[c].lowercase()} rồi") } }
            else { for (k in ks) S.alertCol[k] = col; out.add("màu ${AlertBridge.PAL_NAMES[col].lowercase()}") }
        }
        val z = zoneIn(f)
        if (z >= 0 && (has(f, "khu", "vung", "ca xe", "toan xe", "tap lo", "gam chan", "duoi chan", "nhay", "sang") )) {
            if (ks.isEmpty()) out.add("Vùng nháy của ${ft.name} do hộp đèn tự chọn ạ") else { for (k in ks) S.alertZone[k] = z; out.add("nháy ${zoneName(z)}") }
        }
        when (ft.name) {
            "cảnh báo quá tốc độ theo xe" -> (numBefore(f, "km|ki lo met|kilomet|km h|cay") ?: if (has(f, "nguong", "vuot", "tren", "qua")) Regex("\\d+").find(f)?.value?.toIntOrNull() else null)?.let { n ->
                val v = ((n.coerceIn(30, 180) + 5) / 10) * 10
                box()?.let { return done(it) }
                out.add(if (S.setBlk(4, 0xFF, v)) "ngưỡng $v ki lô mét giờ" else "chưa ghi được ngưỡng vào hộp")
            }
            "cảnh báo rẽ dẫn đường" -> {
                numBefore(f, "m|met")?.let { n -> S.alertDist.intValue = ((n.coerceIn(50, 300) + 25) / 50) * 50; out.add("báo trước ${S.alertDist.intValue} mét") }
                if (has(f, "den khi re xong", "toi khi re xong", "cho den khi re", "re xong")) { S.alertMaxSec.intValue = 0; out.add("báo tới khi rẽ xong") }
                else numBefore(f, "giay|s")?.let { n -> S.alertMaxSec.intValue = n.coerceIn(1, 20); out.add("báo trong ${S.alertMaxSec.intValue} giây") }
                Regex("toc do[^0-9]{0,24}?(\\d+)").find(f)?.groupValues?.get(1)?.toIntOrNull()?.let { n ->
                    val i = S.turnFx.intValue.coerceIn(0, 2); S.turnSpd[i] = n.coerceIn(1, 10); out.add("tốc độ đèn chạy ${S.turnSpd[i]}")
                } ?: run {
                    val i = S.turnFx.intValue.coerceIn(0, 2)
                    if (has(f, "chay nhanh hon", "nhanh hon", "nhanh len")) { S.turnSpd[i] = (S.turnSpd[i] + 2).coerceAtMost(10); out.add("tốc độ đèn chạy ${S.turnSpd[i]}") }
                    else if (has(f, "chay cham hon", "cham hon", "cham lai")) { S.turnSpd[i] = (S.turnSpd[i] - 2).coerceAtLeast(1); out.add("tốc độ đèn chạy ${S.turnSpd[i]}") }
                }
            }
            "báo camera phạt nguội" -> numBefore(f, "m|met")?.let { n -> S.camDist.intValue = ((n.coerceIn(100, 300) + 25) / 50) * 50; out.add("báo khi còn ${S.camDist.intValue} mét") }
            "cảnh báo khoảng cách" -> {
                val st = if (has(f, "chop", "nhay chop")) 0 else if (has(f, "tho", "nhay tho")) 1 else -1
                if (st >= 0) { for (k in ks) S.drvStyle[k - 8] = st; out.add("nháy kiểu ${if (st == 0) "chớp" else "thở"}") }
            }
        }
        if (out.isEmpty()) return null
        S.saveSettings()
        val notes = out.filter { it.first().isUpperCase() }
        val sets = out.filter { !it.first().isUpperCase() }
        if (sets.isNotEmpty() && ft.on() == false && !has(f, "tat")) ft.set(true)
        val said = (if (sets.isNotEmpty()) "Em đã để ${ft.name}${lvName(ks)} ${sets.joinToString(", ")}" else "") +
            (if (notes.isNotEmpty()) (if (sets.isNotEmpty()) ". " else "") + notes.joinToString(". ") else "")
        return said
    }

    /** Cài đặt hiện tại của [ft], đọc lên khi hỏi "đang để thế nào". */
    private fun summary(ft: Feat): String {
        val l = ArrayList<String>()
        l.add(when (ft.on()) { true -> "đang bật"; false -> "đang tắt"; null -> "chưa đọc được từ hộp" })
        ft.opt?.let { o -> o.cur()?.let { o.names.getOrNull(it) }?.let { l.add(it) } }
        for (k in ft.kinds) {
            val lv = if (ft.kinds.size > 1) (if (k == 8) "mức quá gần " else "mức gần ") else ""
            l.add("${lv}màu ${AlertBridge.PAL_NAMES[S.alertCol[k].coerceIn(0, 6)].lowercase()}, nháy ${zoneName(S.alertZone[k])}" + (if (k >= 8) ", kiểu ${if (S.drvStyle[k - 8] == 1) "thở" else "chớp"}" else ""))
        }
        when (ft.name) {
            "cảnh báo quá tốc độ theo xe" -> S.blk?.getOrNull(4)?.let { l.add("ngưỡng $it ki lô mét giờ") }
            "cảnh báo rẽ dẫn đường" -> { l.add("báo trước ${S.alertDist.intValue} mét"); l.add(if (S.alertMaxSec.intValue == 0) "báo tới khi rẽ xong" else "báo trong ${S.alertMaxSec.intValue} giây"); l.add("tốc độ đèn chạy ${S.turnSpd[S.turnFx.intValue.coerceIn(0, 2)]}") }
            "báo camera phạt nguội" -> l.add("báo khi còn ${S.camDist.intValue} mét")
        }
        return "${ft.name.replaceFirstChar { it.uppercase() }} ${l.joinToString(", ")}"
    }

    /** Những gì chỉnh được của [ft], để hỏi lại "anh muốn chỉnh gì". */
    private fun menu(ft: Feat): List<String> {
        val m = ArrayList<String>()
        ft.opt?.let { m.add("kiểu") }
        if (ft.kinds.isNotEmpty()) { m.add("màu"); m.add("khu nháy") }
        when (ft.name) {
            "cảnh báo quá tốc độ theo xe" -> m.add("ngưỡng tốc độ")
            "cảnh báo rẽ dẫn đường" -> { m.add("báo trước bao nhiêu mét"); m.add("báo trong bao lâu"); m.add("tốc độ đèn chạy") }
            "báo camera phạt nguội" -> m.add("báo khi còn bao nhiêu mét")
        }
        return m
    }
    private fun askTune(ft: Feat, lead: String): String {
        val m = menu(ft)
        if (m.isEmpty()) return done("$lead${ft.name.replaceFirstChar { it.uppercase() }} chỉ bật tắt được, không có gì để chỉnh thêm ạ")
        return ask("$lead${summary(ft)}. Anh muốn chỉnh ${m.joinToString(", ")}?", tuneLoop(ft))
    }
    /** Lượt trả lời trong lúc đang chỉnh một cảnh báo: chỉnh xong hỏi "chỉnh gì nữa không", tới khi anh nói thôi / xong. */
    private fun tuneLoop(ft: Feat): (String, String) -> String? = { r2, g ->
        val o = ft.opt
        fun sub(q: String, pre: String) = ask(q) { r3, g3 -> (tune(ft, r3, "$pre $g3"))?.let { ask("$it. Anh muốn chỉnh gì nữa không?", tuneLoop(ft)) } ?: if (stop(g3)) done("Dạ vâng") else null }
        val r = if (stop(g) || has(g, "xong", "du roi", "het roi")) null else tune(ft, r2, g) ?: (if (o != null && has(g, "kieu", "che do", "muc", "chop", "tho", "1", "2", "3", "4", "mot", "hai", "ba", "bon")) optReply(ft, o, g) else null)
        when {
            r != null -> if (Voice.after == 1 && pending != null && r.endsWith("?")) r else ask("$r. Anh muốn chỉnh gì nữa không?", tuneLoop(ft))
            stop(g) || has(g, "xong", "du roi", "het roi") -> done("Dạ vâng")
            has(g, "mau") -> sub("Anh muốn màu gì: vàng, cam, đỏ, xanh lá, xanh dương, tím hay trắng?", "")
            has(g, "khu", "vung", "cho nhay", "nhay o dau") -> sub("Anh muốn nháy khu vực 1, khu vực 2 hay cả xe?", "khu")
            has(g, "nguong", "toc do bao") && ft.name == "cảnh báo quá tốc độ theo xe" -> sub("Anh muốn báo khi vượt bao nhiêu ki lô mét giờ?", "nguong")
            has(g, "bao truoc", "bao nhieu met", "met") -> sub("Anh muốn báo trước bao nhiêu mét?", "")
            has(g, "bao lau", "giay", "thoi gian") -> sub("Anh muốn báo trong bao nhiêu giây, hay tới khi rẽ xong?", "")
            has(g, "toc do") && ft.name == "cảnh báo rẽ dẫn đường" -> sub("Anh muốn tốc độ đèn chạy mấy, từ 1 đến 10?", "toc do")
            has(g, "kieu") && o != null -> ask(o.ask + "?") { _, g3 -> optReply(ft, o, g3)?.let { ask("$it. Anh muốn chỉnh gì nữa không?", tuneLoop(ft)) } ?: if (stop(g3)) done("Dạ vâng") else null }
            else -> null
        }
    }

    fun handle(list: List<String>): Pair<String, String>? {
        val p = pending
        if (p != null) {
            if (System.currentTimeMillis() - pendingAt < 40000L) for (s in list) { val f = fold(s); if (f.isNotEmpty()) p(s, f)?.let { return s to it } }
            if (pending === p) pending = null
        }
        for (s in list) handleOne(s)?.let { return s to it }
        return null
    }

    private fun handleOne(raw: String): String? {
        val f = fold(raw)
        if (f.isEmpty()) return null
        // chào mừng khi mở cửa / mở khóa / xung quanh: để phần lệnh chào mừng cũ lo, không lẫn với "cảnh báo mở cửa"
        if (has(f, "chao mung", "chao") && has(f, "mo cua", "mo khoa", "cua lai", "xung quanh", "toc do")) return null
        if (has(f, "trang")) return null          // "mở trang …" là mở trang, không phải bật tính năng
        val fs = findFeats(f)
        // động từ xét trên phần câu đã bỏ tên tính năng ("cảnh báo mở cửa" có chữ "mở" nhưng không phải lệnh bật)
        var rest = " $f "
        for (ft in fs) for (k in ft.keys.sortedByDescending { it.length }) rest = rest.replace(" $k ", " # ")
        rest = rest.trim()
        val offW = hoiSaysOff(rest, "tat", "huy", "ngung", "dung lai", "bo")
        val onW = !offW && has(rest, "bat", "kich hoat", "cho phep", "mo", "dung")
        val askW = Regex("(^| )(gi|nao|nhung|liet ke|gioi thieu|co the|la gi|lam gi|the nao|ra sao)( |$)").containsMatchIn(f)
        val feature = has(f, "tinh nang", "chuc nang", "canh bao")

        // ----- đang bật những gì -----
        if (askW && feature && has(f, "dang bat", "dang chay", "dang mo")) {
            val on = FEATS.filter { it.on() == true }
            return done(if (on.isEmpty()) "Hiện chưa bật tính năng nào ạ" else "Đang bật: " + on.joinToString(", ") { it.name })
        }
        // ----- "X là gì" -----
        if (fs.size == 1 && has(f, "la gi", "lam gi", "the nao", "gioi thieu", "co tac dung", "nghia la", "dung de")) {
            val ft = fs[0]
            val now = when (ft.on()) { true -> " Đang bật."; false -> " Đang tắt."; null -> "" }
            return ask("${ft.name.replaceFirstChar { it.uppercase() }}: ${ft.about}.$now Anh có muốn em ${if (ft.on() == true) "tắt" else "bật"} không?") { _, g ->
                when {
                    has(g, "co", "bat", "tat", "dong y", "ok", "duoc", "u", "vang") && !has(g, "khong") -> {
                        val v = if (has(g, "tat")) false else if (has(g, "bat")) true else ft.on() != true
                        val e = setFeat(ft, v)
                        if (e != null) done(e) else if (v) afterOn(ft, "Em đã bật ${ft.name}") else done("Em đã tắt ${ft.name} rồi")
                    }
                    stop(g) -> done("Dạ vâng")
                    else -> null
                }
            }
        }
        // ----- hỏi bao quát về tính năng -----
        if (askW && feature && !onW && !offW) {
            if (has(f, "hay", "hay ho", "thu vi", "doc dao", "dep", "vui", "giai tri", "noi bat")) return listOfGroup(FEATS.filter { !it.safe }, "các tính năng đèn cho vui")
            if (has(f, "dan duong", "ban do")) return listOfGroup(FEATS.filter { it.group == 1 }, "các cảnh báo dẫn đường")
            if (has(f, "khoang cach")) return listOfGroup(FEATS.filter { it.group == 2 }, "cảnh báo khoảng cách")
            if (has(f, "theo xe", "thich ung")) return listOfGroup(FEATS.filter { it.group == 0 }, "các cảnh báo thích ứng theo xe")
            if (has(f, "an toan", "canh bao")) return listOfGroup(FEATS.filter { it.safe }, "các tính năng an toàn")
            return ask("Đèn SK có ${if (co(TinhNang.KHOANG_CACH)) "bốn nhóm: cảnh báo thích ứng theo xe, cảnh báo dẫn đường, cảnh báo khoảng cách" else "ba nhóm: cảnh báo thích ứng theo xe, cảnh báo dẫn đường"}, và các tính năng cho vui như nháy theo nhạc, chào mừng, khí hậu. Anh muốn nghe nhóm nào?") { _, g ->
                when {
                    has(g, "vui", "hay", "giai tri", "nhac") -> listOfGroup(FEATS.filter { !it.safe }, "các tính năng đèn cho vui")
                    has(g, "dan duong", "ban do") -> listOfGroup(FEATS.filter { it.group == 1 }, "các cảnh báo dẫn đường")
                    has(g, "khoang cach") -> listOfGroup(FEATS.filter { it.group == 2 }, "cảnh báo khoảng cách")
                    has(g, "theo xe", "thich ung", "xe") -> listOfGroup(FEATS.filter { it.group == 0 }, "các cảnh báo thích ứng theo xe")
                    has(g, "an toan", "tat ca", "het") -> listOfGroup(FEATS.filter { it.safe }, "các tính năng an toàn")
                    stop(g) -> done("Dạ vâng")
                    else -> null
                }
            }
        }

        // ----- chỉnh sâu: màu, khu nháy, ngưỡng, mét, giây… -----
        val speedAmb = has(f, "qua toc do", "vuot toc do") && fs.none { it.name.startsWith("cảnh báo quá tốc độ") }
        val target: Feat? = if (fs.size == 1) fs[0] else if (fs.isEmpty() && speedAmb) {
            // ngưỡng chỉ có ở quá tốc độ theo xe; màu / khu nháy chỉ có ở quá tốc độ dẫn đường
            if (Regex("\\d").containsMatchIn(f) && has(f, "nguong", "vuot", "tren", "km")) FEATS.first { it.name == "cảnh báo quá tốc độ theo xe" }
            else if (colorIn(raw) != -1 || zoneIn(f) >= 0) FEATS.firstOrNull { it.name == "cảnh báo quá tốc độ dẫn đường" } else null
        } else null
        if (target != null) {
            if (askW && has(f, "dang", "the nao", "ra sao", "mau gi", "cai dat")) return done(summary(target) + "ạ")
            if (!offW) tune(target, raw, f)?.let { return if (pending != null && Voice.after == 1) it else done(it) }
            if (!onW && !offW && has(f, "chinh", "cai dat", "tuy chinh", "thay doi", "sua")) return askTune(target, "")
        }

        if (fs.isEmpty() && !speedAmb && has(f, "canh bao") && has(f, "chinh", "cai dat", "tuy chinh") && !onW && !offW)
            return ask("Anh muốn chỉnh cảnh báo nào ạ?") { _, g -> findFeats(g).singleOrNull()?.let { askTune(it, "") } ?: if (stop(g)) done("Dạ vâng") else null }

        // ----- bật / tắt / chỉnh kiểu -----
        if (!onW && !offW && !has(f, "kieu", "che do", "muc", "chinh", "doi", "de")) return null
        if (speedAmb && (onW || offW)) {
            val v = !offW
            if (has(f, "theo xe", "cua xe", "hop", "thich ung")) return pickOne(FEATS.first { it.name == "cảnh báo quá tốc độ theo xe" }, v, f)
            if (has(f, "dan duong", "ban do", "gps")) return pickOne(FEATS.firstOrNull { it.name == "cảnh báo quá tốc độ dẫn đường" } ?: return done(KHONG_CO), v, f)
            return whichSpeed(v)
        }
        if (fs.isEmpty()) return null
        if (fs.size == 1) {
            val ft = fs[0]
            // "cảnh báo cửa kiểu 2", "chuyển báo rẽ sang kiểu 1": chỉnh thẳng, không hỏi
            val o = ft.opt
            if (o != null && (has(f, "kieu", "che do", "muc", "chop", "tho"))) {
                optReply(ft, o, f)?.let { r ->
                    if (!offW && ft.on() == false) setFeat(ft, true)
                    return done(r)
                }
            }
            if (!onW && !offW) return null
            return pickOne(ft, !offW, f)
        }
        if (!onW && !offW) return null
        val v = !offW
        val errs = LinkedHashSet<String>(); val ok = ArrayList<String>()
        for (ft in fs) { val e = setFeat(ft, v); if (e != null) errs.add(e) else ok.add(ft.name) }
        if (ok.isEmpty()) return done(errs.first())
        return done("Em đã ${st(v)} ${ok.joinToString(", ")}" + (if (errs.isNotEmpty()) ". ${errs.first()}" else " rồi"))
    }

    private fun pickOne(ft: Feat, v: Boolean, f: String): String {
        val e = setFeat(ft, v)
        if (e != null) return done(e)
        if (!v) return done("Em đã tắt ${ft.name} rồi")
        val o = ft.opt
        if (o != null && has(f, "kieu", "che do", "muc", "chop", "tho")) optReply(ft, o, f)?.let { return done("Em đã bật ${ft.name}. $it") }
        return afterOn(ft, "Em đã bật ${ft.name}")
    }

    fun reset() { pending = null }
}

/** Câu (đã bỏ dấu) có từ tắt trong [w] không. Tách riêng để kiểm thử được (HoiTest). */
internal fun hoiSaysOff(folded: String, vararg w: String): Boolean { val f = " " + folded.replace("tat ca", " ").replace("toan bo", " ").replace("tat nhien", " ") + " "; return w.any { f.contains(" $it ") } }
