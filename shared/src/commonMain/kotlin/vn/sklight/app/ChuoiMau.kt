package vn.sklight.app

import androidx.compose.runtime.mutableStateListOf

/** Một chế độ do người dùng tự đặt: 2 đến 12 màu, chuyển mượt hoặc nhảy, hai khu cùng màu hoặc so le. App tự chạy bằng lệnh màu (xem Auto). */
class Seq(val name: String, val colors: List<Int>, val smooth: Boolean, val split: Boolean) {
    fun line() = listOf(name.replace("|", " ").replace("\n", " "), if (smooth) 1 else 0, if (split) 1 else 0, colors.joinToString(",")).joinToString("|")
}

object Seqs {
    val list = mutableStateListOf<Seq>()
    const val MAX = 12
    var preview: Seq? = null                          // chế độ đang soạn, đèn chạy thử theo nó

    fun load(text: String) {
        list.clear()
        for (l in text.split("\n")) {
            val p = l.split("|")
            if (p.size < 4) continue
            val cs = p[3].split(",").mapNotNull { it.toIntOrNull() }.map { it and 0xFFFFFF }
            if (cs.size >= 2) list.add(Seq(p[0], cs.take(12), p[1] == "1", p[2] == "1"))
        }
    }
    fun dump() = list.joinToString("\n") { it.line() }

    /** Lưu (i < 0 = thêm mới) rồi chạy luôn chế độ đó. */
    fun save(i: Int, q: Seq) {
        val at = if (i in list.indices) { list[i] = q; i } else { list.add(q); list.size - 1 }
        S.saveSettings()
        S.pickAuto(Auto.SEQ_BASE + at)
    }

    fun delete(i: Int) {
        if (i !in list.indices) return
        // số thứ tự các chế độ sau bị dồn lại, nên đang chạy chế độ tự đặt nào thì dừng cho chắc
        if (S.mode.intValue >= Auto.SEQ_BASE) { S.mode.intValue = 0; Auto.leave(); try { if (S.connected.value) S.ble.send(S.colorFrame(), 2, true) } catch (e: Exception) {} }
        list.removeAt(i)
        // 1.4.263: bối cảnh đã lưu trỏ tới chế độ tự đặt theo vị trí; xoá xong phải sửa lại, nếu không bối cảnh chạy nhầm chế độ khác
        for (k in Scenes.list.indices) { val sc = Scenes.list[k]; val m = seqModeAfterDelete(sc.mode, i); if (m != sc.mode) Scenes.list[k] = Scene(sc.name, sc.uni, sc.c1, sc.c2, m, if (m == 0) 0 else sc.sub, sc.speed, sc.bri, sc.z2) }
        S.saveSettings()
    }
}
