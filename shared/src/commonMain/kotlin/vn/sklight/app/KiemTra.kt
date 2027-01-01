package vn.sklight.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// ===================== KIỂM TRA LỖI =====================
// 4 bước: 1 app tự kiểm phần mềm, 2 thử đèn từng chỗ bằng 4 màu và chọn điều mình thấy, 3 chụp ảnh chỗ lỗi (lưu để đưa gara, chưa có AI đọc ảnh),
// 4 kết luận: lỗi phần mềm tự sửa được, lỗi phần cứng thì quay lại gara đã lắp. Bản này chỉ thử theo Cả xe / Khu vực 1 / Khu vực 2
// (app chưa điều khiển riêng từng cửa). Nguyên nhân thường gặp theo mô tả của anh Sơn, chưa có bảng lỗi + ảnh mẫu chính thức.

class Chk(val name: String, val note: String, val bad: Boolean, val fixLabel: String = "", val fix: (() -> Unit)? = null)
private class Ans(val id: String, val label: String, val title: String, val cause: String)

private val ANS = listOf(
    Ans("ok", "Sáng đủ, đúng màu", "", ""),
    Ans("dark", "Tối hẳn cả chỗ này", "Tối hẳn", "hộp phụ mất ghép với hộp tổng; nếu đã ghép lại mà vẫn tối thì do mất nguồn hoặc đứt dây."),
    Ans("half", "Sáng một nửa, tắt từ một điểm", "Sáng một nửa thanh", "cháy một mắt LED, các mắt phía sau không nhận tín hiệu."),
    Ans("flash", "Nháy loạn nhiều màu", "Nháy loạn màu", "cháy một mắt LED làm chập tín hiệu."),
    Ans("inter", "Lúc sáng lúc không", "Lúc sáng lúc không", "lỏng giắc cắm."),
    Ans("both", "Cả hai dây trong khu đều lỗi", "Cả hai dây cùng lỗi", "một dây LED hỏng làm ảnh hưởng sang dây còn lại trong cùng khu.")
)
private val PLACES = listOf("Cả xe" to 0, "Khu vực 1" to 1, "Khu vực 2" to 2)
private val COLS = listOf("Đỏ" to 0xFF0000, "Xanh lá" to 0x00FF00, "Xanh dương" to 0x0000FF, "Trắng" to 0xFFFFFF)

private fun softChecks(): List<Chk> {
    val bt = Cong.bluetoothBat()
    val nb = S.nBox(); val unpaired = S.boxPos.take(nb).count { it == -1 }      // 1.4.263: chỉ đếm số hộp phụ xe có, không đếm đủ 6 ô
    return listOf(
        Chk("Bluetooth", if (bt) "Đã bật" else "Đang tắt: bật Bluetooth của máy", !bt),
        Chk("Kết nối hộp tổng", if (S.connected.value) "Đã nối" else "Chưa nối hộp đèn", !S.connected.value, "Chọn hộp") { S.pickNow.value = true },
        Chk("Kích hoạt", if (Act.ok.value) "Đã kích hoạt" else "Chưa kích hoạt: nhập mã trên tem hộp", !Act.ok.value),
        Chk("Hộp trả lời lệnh", if (S.blk != null) "Đọc được cài đặt hộp" else "Chưa đọc được cài đặt hộp: nối lại rồi kiểm tra lại", S.blk == null),
        Chk("Hộp phụ đã gán cửa", if (unpaired == 0) "Cả $nb hộp phụ đã gán" else "$unpaired hộp phụ chưa gán cửa (bỏ qua nếu xe không dùng đủ $nb hộp)", unpaired > 0, "Ghép lại") { S.subPage.intValue = 5 }
    ) + Cong.kiemThem()
}

/** Camera và bảng gửi của máy, dùng ở bước 3 và 4. Giữ tối đa 3 ảnh và 1 video. */
interface MayAnh {
    /** Ảnh nhỏ để xem trước; ô nào máy không dựng được ảnh nhỏ thì null. */
    val anh: List<androidx.compose.ui.graphics.ImageBitmap?>
    val soAnh: Int
    val coVideo: Boolean
    val mbVideo: Long
    /** Có nút gửi thẳng Zalo. iPhone chỉ mở bảng chia sẻ của máy, chọn Zalo ở đó. */
    val coZalo: Boolean
    /** Hãng, đời máy và phiên bản hệ điều hành để ghi vào báo cáo. */
    val tenMay: String
    fun chup()
    fun quay()
    fun xoaAnh()
    fun xoaVideo()
    fun gui(noiDung: String, zalo: Boolean)
}
lateinit var mayAnh: @Composable () -> MayAnh

@Composable
private fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) Pink else ChipBg).border(1.dp, if (on) Pink else Bd, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center
    ) { T(text, 13, FontWeight.SemiBold, if (on) Color.White else Txt) }
}

@Composable
fun FaultCheckPage() {
    var step by remember { mutableIntStateOf(1) }
    var place by remember { mutableIntStateOf(0) }
    var col by remember { mutableIntStateOf(0) }
    val ans = remember { mutableStateMapOf<Int, String>() }
    val cam = mayAnh()
    // lưu màu đang dùng để trả lại khi rời trang
    val tested = remember { booleanArrayOf(false) }
    val keep = remember { intArrayOf(S.col[0], S.col[1], S.col[2], S.czone.intValue, S.mode.intValue) }
    DisposableEffect(Unit) {
        onDispose {
            if (tested[0] && S.connected.value) {        // đã thử đèn thì luôn trả màu cũ khi rời trang (trước chỉ trả nếu còn ở bước 2)
                for (i in 0..2) S.col[i] = keep[i]
                S.czone.intValue = keep[3]
                if (keep[4] != S.mode.intValue) { S.mode.intValue = keep[4]; S.sendEffect() }
                S.setColorZone(keep[3])
            }
        }
    }
    fun light() { if (S.connected.value) { tested[0] = true; S.setColorZone(place); S.setColor(COLS[col].second) } }
    val checks = softChecks()
    val bad = checks.count { it.bad }

    BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.BugReport, "Kiểm tra lỗi", 16)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("1 Phần mềm", "2 Thử đèn", "3 Ảnh, video", "4 Kết quả").forEachIndexed { i, n -> Pill(n, step == i + 1, Modifier.weight(1f)) { step = i + 1; if (step == 2) light() } }
        }
    }
    when (step) {
        1 -> Card {
            T("App tự kiểm tra phần mềm. Lỗi nào có nút thì bấm để sửa ngay.", 13, color = SubTxt)
            Spacer(Modifier.height(10.dp))
            checks.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(if (c.bad) Color(0xFFD93025) else Color(0xFF2E9E4F)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) { T(c.name, 14, FontWeight.Bold); T(c.note, 12, color = SubTxt) }
                    if (c.bad && c.fix != null) OutlineBtn(c.fixLabel, Modifier.width(96.dp)) { c.fix.invoke() }
                }
            }
            Spacer(Modifier.height(6.dp))
            T(if (bad > 0) "Còn $bad mục cần xem. Sửa xong rồi bấm Thử đèn." else "Phần mềm ổn. Sang bước Thử đèn.", 13, FontWeight.SemiBold)
        }
        2 -> Card {
            T("App cho từng chỗ sáng lần lượt 4 màu. Nhìn đèn trong xe và chọn điều mình thấy.", 13, color = SubTxt)
            if (!S.connected.value) { Spacer(Modifier.height(8.dp)); T("Chưa nối hộp đèn nên chưa thử được.", 13, FontWeight.Bold, Color(0xFFD93025)) }
            Spacer(Modifier.height(10.dp))
            T("CHỖ ĐANG THỬ", 11, FontWeight.Bold, Grey)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { PLACES.forEach { (n, v) -> Pill(n, place == v, Modifier.weight(1f)) { place = v; col = 0; light() } } }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp)).background(rgbColor(COLS[col].second)).border(1.dp, Bd, RoundedCornerShape(8.dp)))
            Spacer(Modifier.height(4.dp))
            T("Đèn đang sáng: ${PLACES.first { it.second == place }.first} · ${COLS[col].first}", 13, FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            OutlineBtn("Màu tiếp theo", Modifier.fillMaxWidth()) { col = (col + 1) % 4; light() }
            Spacer(Modifier.height(12.dp))
            T("BẠN THẤY GÌ?", 11, FontWeight.Bold, Grey)
            Spacer(Modifier.height(4.dp))
            ANS.forEach { a ->
                val on = ans[place] == a.id
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (on) Pink.copy(alpha = 0.12f) else ChipBg).border(1.dp, if (on) Pink else Bd, RoundedCornerShape(10.dp))
                        .clickable { ans[place] = a.id }.padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart
                ) { T(a.label, 14) }
            }
        }
        3 -> Card {
            T("Chụp 1 đến 3 ảnh và quay 1 video (tối đa 30 giây) chỗ đèn lỗi. Ảnh và video được gửi kèm báo cáo cho gara ở bước Kết quả.", 13, color = SubTxt)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0..2) Box(Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Bd, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    val th = cam.anh.getOrNull(i)
                    if (th != null) Image(th, "Ảnh ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else if (i < cam.soAnh) T("Ảnh ${i + 1}", 12, color = Grey) else T("+", 22, color = Grey)
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlineBtn(if (cam.soAnh >= 3) "Đã đủ 3 ảnh" else "Chụp ảnh", Modifier.fillMaxWidth()) { if (cam.soAnh < 3) cam.chup() }
            // Xoá khỏi báo cáo thôi, ảnh vẫn còn trong thư viện ảnh của khách
            if (cam.soAnh > 0) { Spacer(Modifier.height(6.dp)); OutlineBtn("Xóa ảnh", Modifier.fillMaxWidth()) { cam.xoaAnh() } }
            Spacer(Modifier.height(14.dp))
            T("VIDEO", 11, FontWeight.Bold, Grey)
            Spacer(Modifier.height(4.dp))
            T(if (cam.coVideo) "Đã quay 1 video (${cam.mbVideo} MB)." else "Chưa quay video. Quay khi đèn nháy loạn hoặc lúc sáng lúc không.", 13, color = if (cam.coVideo) Txt else SubTxt)
            Spacer(Modifier.height(6.dp))
            OutlineBtn(if (cam.coVideo) "Quay lại video" else "Quay video", Modifier.fillMaxWidth()) { cam.quay() }
            if (cam.coVideo) { Spacer(Modifier.height(6.dp)); OutlineBtn("Xóa video", Modifier.fillMaxWidth()) { cam.xoaVideo() } }
        }
        else -> {
            val unpaired = S.boxPos.any { it == -1 }
            val faults = ans.filter { it.value != "ok" }.mapNotNull { (z, id) -> ANS.firstOrNull { it.id == id }?.let { Triple(PLACES.first { p -> p.second == z }.first, it, id == "dark" && unpaired) } }
            val hasHw = faults.any { !it.third }
            val softBad = checks.filter { it.bad }
            Card {
                if (faults.isEmpty() && softBad.isEmpty()) T("Không thấy lỗi nào. Đèn đang hoạt động bình thường.", 14)
                softBad.forEach { T("Phần mềm: ${it.name}. ${it.note}", 13, color = SubTxt); Spacer(Modifier.height(4.dp)) }
            }
            faults.forEach { (where, a, sw) ->
                Card {
                    T(if (sw) "PHẦN MỀM · TỰ SỬA ĐƯỢC" else "PHẦN CỨNG", 11, FontWeight.Bold, if (sw) Color(0xFF1E5E2C) else Color(0xFF9B1C1C))
                    Spacer(Modifier.height(4.dp))
                    T("$where: ${a.title}", 15, FontWeight.Bold)
                    T("Nguyên nhân thường gặp: ${a.cause}", 13, color = SubTxt)
                    Spacer(Modifier.height(4.dp))
                    T(if (sw) "Vào Cài đặt › Cài đặt nhà máy › Ghép nối hộp phụ để ghép lại, rồi kiểm tra lại." else "Cần thợ kiểm tra dây và mắt LED tại gara.", 13)
                }
            }
            if (hasHw) Card {
                T("Lỗi này nằm ở phần cứng. Vui lòng quay lại gara đã lắp đặt để được kiểm tra cụ thể. Gửi báo cáo bên dưới để gara sửa nhanh hơn.", 14)
            }
            // 14/12/2026 (chủ dự án): nút chia sẻ luôn có ở bước Kết quả, gửi trạng thái lỗi + ảnh vào Zalo cho gara lắp đặt
            Card {
                T("Gửi kết quả cho gara", 15, FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                T(if (cam.soAnh == 0 && !cam.coVideo) "Gửi nội dung kiểm tra. Muốn gửi kèm ảnh, video thì quay lại bước Ảnh, video." else "Gửi nội dung kiểm tra kèm" + (if (cam.soAnh > 0) " ${cam.soAnh} ảnh" else "") + (if (cam.soAnh > 0 && cam.coVideo) " và" else "") + (if (cam.coVideo) " 1 video" else "") + ".", 12, color = SubTxt)
                Spacer(Modifier.height(8.dp))
                fun report(): String {
                    val sb = StringBuilder("Báo cáo kiểm tra lỗi đèn SK Light ${S.VER}\n")
                    val l = lich(gio()); fun h(v: Int) = v.toString().padStart(2, '0')
                    sb.append("Lúc: ${h(l.gio)}:${h(l.phut)} ${h(l.ngay)}/${h(l.thang)}/${l.nam}\n")
                    sb.append("Máy: ${cam.tenMay}\n")
                    if (S.devName.value.isNotEmpty()) sb.append("Hộp: ${S.devName.value}\n")
                    checks.forEach { sb.append("- ${it.name}: ${it.note}${if (it.bad) " (CẦN XEM)" else ""}\n") }
                    if (faults.isEmpty()) sb.append("- Thử đèn: không thấy lỗi\n")
                    faults.forEach { (w, a, sw) -> sb.append("- $w: ${a.title} (${if (sw) "phần mềm" else "phần cứng"}). Nguyên nhân thường gặp: ${a.cause}\n") }
                    if (cam.soAnh > 0) sb.append("Kèm ${cam.soAnh} ảnh chỗ lỗi\n")
                    if (cam.coVideo) sb.append("Kèm 1 video chỗ lỗi\n")
                    return sb.toString()
                }
                if (cam.coZalo) {
                    FillBtn("Gửi qua Zalo", Icons.Filled.Share, Color(0xFF0068FF), Modifier.fillMaxWidth()) { cam.gui(report(), true) }
                    Spacer(Modifier.height(8.dp))
                    OutlineBtn("Chia sẻ ứng dụng khác", Modifier.fillMaxWidth()) { cam.gui(report(), false) }
                } else FillBtn("Gửi báo cáo", Icons.Filled.Share, Color(0xFF0068FF), Modifier.fillMaxWidth()) { cam.gui(report(), false) }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlineBtn("Quay lại", Modifier.weight(1f)) { if (step > 1) step-- }
        OutlineBtn(if (step == 4) "Kiểm tra lại" else "Tiếp tục", Modifier.weight(2f)) { step = if (step == 4) 1 else step + 1; if (step == 2) light() }
    }
}

