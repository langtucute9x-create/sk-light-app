package vn.sklight.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// ===================== CHỨC NĂNG GỐC XE =====================
@Composable
fun CarFuncPage() {
    S.blkVer.intValue
    BackRow(0, "Cài đặt")
    X.ver.intValue
    LaunchedEffect(Unit) {
        if (!S.connected.value) return@LaunchedEffect
        S.ble.send(Protocol.frame(Protocol.T_READ, 0x9C, 0x01))
        // khí hậu: hỏi khối 0A tách khỏi lệnh trên, hộp chưa trả lời thì hỏi lại (1.4.166: CZH2-12 không trả lời khi hỏi dồn)
        repeat(4) { delay(700L + it * 500L); if (S.clim == null && S.connected.value) S.ble.send(Protocol.query(0x0A)) }
    }
    val sup = X.sup
    /** Bảng hỗ trợ hộp gửi về (khung 9C). Chưa đọc được thì coi như có hết. */
    fun hasSup(i: Int, mask: Int): Boolean = when {
        sup == null -> true
        i == 0 -> sup[0] and mask != 0
        mask == 0x20 -> sup[0] and 0x10 != 0            // ẩn đèn gốc: đi kèm "đèn theo đèn xe"
        else -> sup[1] and mask != 0
    }
    val rows = listOf(
        Triple(0, 0x80, "Cảnh báo xi nhan") to "Nháy đèn theo xi nhan",
        Triple(1, 0x10, "Nhắc nhở đèn hazard") to "Nháy theo đèn khẩn cấp",
        Triple(0, 0x40, "Nhắc nhở phanh tay") to "Báo khi chưa nhả phanh tay",
        Triple(0, 0x20, "Nhắc nhở thắt dây an toàn") to "Báo khi chưa cài dây",
        Triple(0, 0x08, "Cảnh báo cửa") to "Báo khi cửa chưa đóng",
        Triple(0, 0x04, "Cảnh báo radar") to "Báo khi gần vật cản",
        Triple(1, 0x02, "Cảnh báo điểm mù") to "Báo khi có xe trong điểm mù. Dùng màu, vùng và nhịp của xi nhan (xa nháy chậm, gần nháy nhanh) nên luôn bật kèm Cảnh báo xi nhan",
        Triple(0, 0x01, "Cảnh báo quá tốc độ") to "Báo khi vượt ngưỡng tốc độ",
        Triple(1, 0x01, "Cảnh báo áp suất lốp") to "Báo khi lốp thiếu hơi",
        Triple(0, 0x02, "Hiệu ứng chế độ lái") to "Đèn chạy theo chế độ lái",
        Triple(1, 0x08, "Chế độ khí hậu") to "Đèn chạy theo điều hòa: giảm nhiệt độ màu xanh, tăng nhiệt độ màu đỏ",
        Triple(0, 0x10, "Đèn theo đèn xe") to "Đèn hộp sáng theo đèn pha/đèn vị trí",
        Triple(1, 0x20, "Ẩn đèn gốc của xe") to "Ẩn đèn gốc khi hộp đang chạy. Bật mục này thì các chức năng theo tín hiệu xe ở trên không chạy, nên để tắt"
    // 14/12/2026 (chủ dự án): mục xe không hỗ trợ thì ẩn hẳn, không ghi "Xe này không hỗ trợ". Mục đang bật vẫn hiện để còn tắt được.
    // (1.4.175 từng ẩn theo 9C làm mất Dây an toàn / Phanh tay trên CZH2-12: nếu hộp nào báo thiếu mục có thật thì sửa bảng hỗ trợ, không bỏ ẩn)
    ).filter { hasSup(it.first.first, it.first.second) || S.blkBit(it.first.first, it.first.second) }
    val bb = S.blk
    val known = bb != null
    // Kiểu 1..n ghi vào nửa byte / 2 bit của khối 05
    @Composable fun modes(title: String, idx: Int, shift: Int, mask: Int, n: Int, word: String = "Chế độ") {
        T(title, 13, FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        val cur = if (known) ((bb!![idx] and mask) shr shift) else -1
        Grid((0 until n).toList(), 4) { v, m -> Chip("$word ${v + 1}", cur == v, m, 42.dp, 12) { if (!S.setBlk(idx, mask, v shl shift)) need() } }
    }
    @Composable fun swap(mask: Int, name: String) {
        if (bb != null && bb.size >= 8) SwitchRow(name, "", bb[7] and mask != 0) { if (!S.setBlk(7, mask, if (it) mask else 0)) need() }
    }
    // Cài đặt của từng chức năng hiện ngay dưới công tắc khi bật (chủ dự án yêu cầu 30/11/2026)
    @Composable fun panel(i: Int, mask: Int) {
        val has = (i == 0 && mask in intArrayOf(0x80, 0x08, 0x04, 0x01, 0x20, 0x10)) || (i == 1 && mask in intArrayOf(0x08, 0x02, 0x20))
        if (!has) return
        if (i == 1 && mask == 0x20) {
            // Ẩn đèn gốc (S[0x2F] bit5): bật thì hộp không chạy chức năng theo CAN (thử trên hộp thật 14/12). Firmware CAN U-13 không đọc bit này
            // (giả lập v5r bật / tắt ra y hệt) nên chặn nằm ở phần đèn của hộp.
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Hint("Đang bật Ẩn đèn gốc: cảnh báo xi nhan, cửa, radar, dây an toàn, phanh tay, chào mừng… sẽ không sáng. Tắt mục này để dùng lại.", 12)
                Spacer(Modifier.height(6.dp))
                OutlineBtn("Tắt Ẩn đèn gốc", Modifier.fillMaxWidth()) { if (!S.setBlk(1, 0x20, 0)) need() }
            }
            return
        }
        if (i == 1 && mask == 0x02) {
            // Điểm mù (firmware MG5 v5p) vẽ đèn qua đường của xi nhan: chip đèn chỉ vẽ khi Cảnh báo xi nhan đang bật (đo trên bàn 14/12)
            if (!S.blkBit(0, 0x80)) Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Hint("Cảnh báo xi nhan đang tắt nên đèn điểm mù sẽ không sáng. Bật lại Cảnh báo xi nhan.", 12)
                Spacer(Modifier.height(6.dp))
                OutlineBtn("Bật Cảnh báo xi nhan", Modifier.fillMaxWidth()) { if (!S.setBlk(0, 0x80, 0x80)) need() }
            }
            return
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(Theme.r(10))).background(tint(0.08f)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                i == 0 && mask == 0x80 -> {
                    modes("Chế độ đèn xi-nhan", 5, 4, 0xF0, 2)
                    if (bb != null && bb.size >= 8) {
                        Spacer(Modifier.height(4.dp)); T("Hướng ánh sáng chạy", 13, FontWeight.SemiBold)
                        for ((k, name) in listOf(0 to "Cửa trước trái", 1 to "Cửa trước phải")) {
                            val fwd = (bb[6] shr k) and 1 == 1
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                T(name, 14, modifier = Modifier.weight(1f))
                                Chip("Thuận", fwd, Modifier.width(88.dp), 40.dp, 12) { if (!S.setBlk(6, 1 shl k, 1 shl k)) need() }
                                Spacer(Modifier.width(8.dp))
                                Chip("Ngược", !fwd, Modifier.width(88.dp), 40.dp, 12) { if (!S.setBlk(6, 1 shl k, 0)) need() }
                            }
                        }
                    }
                    swap(0x20, "Hoán đổi trái phải đèn xi-nhan")
                }
                i == 0 && mask == 0x08 -> { modes("Kiểu cảnh báo cửa", 2, 4, 0xF0, 2); swap(0x80, "Hoán đổi trái phải cửa trước"); swap(0x40, "Hoán đổi trái phải cửa sau") }
                i == 0 && mask == 0x04 -> modes("Kiểu cảnh báo radar", 2, 0, 0x0F, 2)
                i == 0 && mask == 0x01 -> {
                    modes("Kiểu cảnh báo quá tốc độ", 5, 0, 0x0F, 2)
                    val v = (bb?.get(4) ?: 0).coerceIn(30, 180)
                    Kv("Ngưỡng tốc độ", if (bb == null) "—" else "${bb[4]} km/h")
                    SkSlider((v - 30) / 150f, { f -> if (!S.setBlk(4, 0xFF, 30 + (f * 15).roundToInt() * 10)) need() }, Pink, SoftTrack, Color.White, Modifier.fillMaxWidth(), 8.dp, 21.dp, 15)
                }
                i == 0 && mask == 0x20 -> { swap(0x10, "Hoán đổi trái phải dây an toàn"); if (bb == null || bb.size < 8) Hint("Hộp chưa gửi đủ cài đặt, chưa chỉnh thêm được.", 12) }
                i == 0 && mask == 0x10 -> modes("Mức sáng theo đèn xe", 1, 6, 0xC0, 4, "Mức")      // app gốc chỉ ghi Chế độ 1–4, chưa rõ phần trăm từng mức
                i == 1 && mask == 0x08 -> ClimateBody()
            }
        }
    }
    // 15/12/2026 (chủ dự án): trang quá dài ở màn ngang -> tách thành 3 thẻ, WideSub (Masonry) tự xếp hai cột; điện thoại vẫn xếp dọc
    @Composable fun rowOf(k: Triple<Int, Int, String>, sub: String, first: Boolean) {
        val (i, mask, title) = k
        if (!first) Divider()
        val on = S.blkBit(i, mask)
        SwitchRow(title, sub, on) {
            val ok = if (i == 1 && mask == 0x02 && it) S.setBlkNhieu(listOf(Triple(1, 0x02, 0x02), Triple(0, 0x80, 0x80)))   // điểm mù bật kèm xi nhan
                     else S.setBlk(i, mask, if (it) mask else 0)
            if (!ok) need()
        }
        if (on) panel(i, mask)
    }
    val half = (rows.size + 1) / 2
    Card {
        GroupTitle(Icons.Filled.DirectionsCar, "Đèn thích ứng môi trường", 16)
        Hint("Bật chức năng nào thì cài đặt của chức năng đó hiện ngay bên dưới.", 12)
        rows.take(half).forEach { (k, sub) -> rowOf(k, sub, false) }
    }
    if (rows.size > half) Card {
        rows.drop(half).forEachIndexed { n, (k, sub) -> rowOf(k, sub, n == 0) }
    }
    Card {
        T("Chào mừng", 15, FontWeight.Bold)
        SwitchRow("Chào mừng khi mở cửa lái chính", "Xe chưa nổ máy mà mở cửa lái: đèn chạy hiệu ứng chào mừng. Tắt máy: đèn chạy hiệu ứng tạm biệt (ngược với chào). Màu, độ sáng, kiểu chạy theo cài đặt Chào mừng.", S.blkBit(3, 0x08)) { val m = if (X.unlockWelcome) 0x28 else 0x08; if (!S.setBlk(3, m, if (it) 0x08 else 0)) need() } // firmware MG5: ghi kèm bit 5 = 0 để tắt hẳn "chào khi mở khóa" đã bỏ
        // 23/12/2026: chủ dự án bỏ "Chào mừng khi mở khóa xe" (khối 05 b4 bit 5). Hộp đang bật cái cũ thì S.boChaoMoKhoa tự chuyển về mở cửa lái.
    }
}

// Chế độ khí hậu đầy đủ (giải mã app SK Ambient Light 30/11/2026): khối 0A = phong cách | hướng 1 | hướng 2.
// Ghi: 2E 8D 04 0A kiểu h1 h2 ck. Phong cách 1 = Thay đổi chính (chỉ 2 đoạn bảng đồng hồ), 2 = Chính + phụ đồng bộ, 3 = Chính + phụ liền mạch (đủ 6 đoạn).
// Đoạn 0..7 nằm ở hướng 1 (bit bật = Thuận, hộp mới đọc ra 3F = cả 6 đoạn Thuận). Thứ tự và tên đoạn theo app gốc: 0..3 bốn cửa, 5 bảng đồng hồ trái, 4 bảng đồng hồ phải.
private val CLIM_SEGS = listOf(0 to "Cửa trước trái", 1 to "Cửa trước phải", 2 to "Cửa sau trái", 3 to "Cửa sau phải", 5 to "Bảng đồng hồ trái", 4 to "Bảng đồng hồ phải")

@Composable
private fun ClimateBody() {
    S.blkVer.intValue          // vẽ lại khi chọn (lỗi 1.4.171: bấm không đổi trên màn hình)
    // Hộp CZH2-12 không trả lời câu hỏi khối 0A (thử 30/11/2026: trả 06,07,08,09,0D,03,9C nhưng không có 0A) mà vẫn nhận lệnh ghi.
    // Chờ 3 giây không có trả lời thì hiện cài đặt đã ghi lần trước trên máy này (chưa ghi thì mặc định: chưa chọn kiểu, 6 đoạn Thuận).
    val kho = remember { may.kho("clim") }
    val key = S.savedMac.uppercase()
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(key) { delay(3000); waited = true }
    val c = S.clim ?: if (waited) (kho.chuoi(key).split(",").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 3 }?.toIntArray() ?: intArrayOf(0, 0x3F, 0)) else null
    val guess = S.clim == null && c != null
    fun put(st: Int, d1: Int, d2: Int) {
        if (!S.connected.value) { need(); return }
        S.clim = intArrayOf(st, d1 and 0xFF, d2 and 0xFF); S.blkVer.intValue++
        kho.ghi { dat(key, "$st,${d1 and 0xFF},${d2 and 0xFF}") }
        S.ble.send(Protocol.frame(Protocol.T_WRITE, 0x0A, st and 7, d1 and 0xFF, d2 and 0xFF), 70, true)
        Notice.show(L.tr("Đã gửi cài đặt khí hậu xuống hộp"))
    }
    Column {
        T("Phong cách khí hậu", 13, FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        if (c == null) {
            Hint("Đang đọc cài đặt khí hậu từ hộp… Hộp không trả lời thì hộp này không có phần khí hậu.", 12); Spacer(Modifier.height(8.dp))
            OutlineBtn(L.tr("Đọc lại"), Modifier.fillMaxWidth()) { S.ble.send(Protocol.query(0x0A)) }
            // 1.4.170: hiện các khung hộp vừa gửi về để biết hộp trả lời gì (chụp màn hình gửi kỹ thuật)
            Spacer(Modifier.height(8.dp)); T("Hộp vừa gửi về:", 12, FontWeight.Bold, color = SubTxt)
            for (l in X.rxLog.take(8)) T(l, 11, color = SubTxt)
            return@Column
        }
        if (guess) Hint("Hộp này không gửi lại cài đặt khí hậu đang dùng, app hiện cài đặt đã chọn lần trước trên máy này. Chọn lại là app ghi xuống hộp.", 12)
        Spacer(Modifier.height(8.dp))
        // tên theo chủ dự án giải thích 30/11/2026: 1 = chỉ chạy vùng táp lô (hộp chính), 2 = chạy từ táp lô ra cánh cửa, 3 = liền mạch cả xe (chưa xác nhận)
        Hint("Bật chế độ này, khi chỉnh điều hòa: giảm nhiệt độ đèn chạy màu xanh, tăng nhiệt độ đèn chạy màu đỏ.", 12)
        Spacer(Modifier.height(6.dp))
        // 11/12/2026: đặt tên đúng như app SK Ambient Light cũ (anh Sơn gửi ảnh): 1 chỉ hộp chính, 2 hộp chính + hộp phụ ở cửa cùng chạy, 3 chạy nối tiếp như một dải
        val styles = listOf(1 to "Thay đổi chính", 2 to "Chính + phụ đồng bộ", 3 to "Chính + phụ liền mạch")
        for ((v, n) in styles) { Chip(n, c[0] == v, Modifier.fillMaxWidth(), 44.dp, 13) { put(v, c[1], c[2]) }; Spacer(Modifier.height(6.dp)) }
        Hint(when (c[0]) { 1 -> "Chỉ đèn hộp chính (táp lô) chạy, đèn cửa không chạy."; 2 -> "Đèn hộp chính và đèn các cửa cùng chạy."; 3 -> "Đèn chạy nối tiếp từ đoạn này sang đoạn kia như một dải dài; cần đúng số LED từng đoạn ở dưới."; else -> "Muốn đèn cửa chạy theo, chọn Chính + phụ đồng bộ hoặc liền mạch." }, 12)
        Kv("Hộp đang lưu", if (guess) "chưa đọc được" else "${hex2(c[0])} ${hex2(c[1])} ${hex2(c[2])}")
        Spacer(Modifier.height(14.dp))
        T("Cài đặt hướng khí hậu", 15, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        val segs = if (c[0] == 1) CLIM_SEGS.filter { it.first >= 4 } else CLIM_SEGS
        for ((i, name) in segs) {
            val fwd = (c[1] shr i) and 1 == 1
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                T(name, 14, modifier = Modifier.weight(1f))
                Chip("Thuận", fwd, Modifier.width(92.dp), 40.dp, 12) { put(c[0], c[1] or (1 shl i), c[2]) }
                Spacer(Modifier.width(8.dp))
                Chip("Ngược", !fwd, Modifier.width(92.dp), 40.dp, 12) { put(c[0], c[1] and (1 shl i).inv(), c[2]) }
            }
        }
        if (c[0] == 3) {
            Spacer(Modifier.height(14.dp))
            T("Số lượng LED", 15, FontWeight.Bold)
            // Số LED từng đoạn là khối 06 của hộp, dùng chung với Chào mừng liền mạch (chưa kiểm app cũ có dùng khối khác cho khí hậu không)
            Hint("Dùng chung với số LED của Chào mừng liền mạch. Đổi ở đây là đổi cả ở đó.", 12)
            for ((i, name) in CLIM_SEGS.sortedBy { if (it.first >= 4) 5 - it.first else it.first + 2 }) {
                val seg = if (i >= 4) 5 - i else i + 2      // đoạn khí hậu -> chỉ số S.leds (0 đồng hồ trái, 1 đồng hồ phải, 2..5 bốn cửa)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(name, 14, modifier = Modifier.weight(1f))
                    RepeatBtn(Icons.Filled.Remove, "Giảm số LED $name") { if (S.connected.value) S.setLed(seg, S.leds[seg] - 1) else need() }
                    T("${S.leds[seg]}", 16, FontWeight.ExtraBold, Pink, modifier = Modifier.width(52.dp), align = TextAlign.Center)
                    RepeatBtn(Icons.Filled.Add, "Tăng số LED $name") { if (S.connected.value) S.setLed(seg, S.leds[seg] + 1) else need() }
                }
            }
        }
        if (c[0] == 0) Hint("Hộp chưa đặt phong cách nào. Chọn một phong cách ở trên.", 12)
    }
}
