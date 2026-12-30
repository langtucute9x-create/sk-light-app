package vn.sklight.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.painterResource
import vn.sklight.app.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// ===================== CẨM NANG SỬ DỤNG =====================
// Bản gọn: 8 mục, mỗi mục một ảnh đánh số bước (dọc/ngang), tối đa 4 bước, phần "Xem thêm" gập sẵn.
// Số thứ tự mục được dùng ở Voice.kt (mục Giọng nói = 5). Đổi thứ tự thì sửa theo.

private class Quick(
    val title: String, val sub: String, val d: org.jetbrains.compose.resources.DrawableResource, val n: org.jetbrains.compose.resources.DrawableResource,
    val steps: List<String>, val note: String, val more: List<String>, val cmds: Boolean = false
)

private val QUICK = listOf(
    Quick("Kết nối và kích hoạt", "Nối hộp tổng, bảo hành", Res.drawable.cn_s3_d, Res.drawable.cn_s3_n, listOf(
        "Bật Bluetooth và mở SK Light; chọn hộp đèn trong danh sách.",
        "Trạng thái Đã kết nối là app đang điều khiển được hộp.",
        "Chọn lại để nối hộp khác; Ngắt kết nối để nhường cho máy khác.",
        "Bảo hành: xem ngày kích hoạt và ngày hết hạn (24 tháng)."),
        "Lần đầu nối hộp: bật mạng và nhập mã trên tem. Hộp chỉ nhận một kết nối một lúc.",
        listOf(
            "Từ lần sau app tự nối lại hộp đã chọn.",
            "Không thấy hộp: kiểm tra hộp có điện, bật Bluetooth và vị trí, đứng gần xe, tắt app đèn trên máy khác.",
            "Kích hoạt gắn với hộp, không gắn với máy: hộp đã kích hoạt thì máy nào nối vào cũng dùng được.",
            "Xóa app rồi cài lại hoặc đổi máy: chỉ cần nối lại hộp khi có mạng.")),
    Quick("Cấp quyền và dẫn đường", "Quyền lần đầu, báo rẽ", Res.drawable.cn_s2_d, Res.drawable.cn_s2_n, listOfNotNull(      // 1.4.263: bản CH Play không có bước Hỗ trợ tiếp cận của SK Light
        "Bấm Mở trang Truy cập thông báo, bật cho SK Light rồi quay lại.",
        if (BuildConfig.PLAY) null else "Bấm Mở trang Hỗ trợ tiếp cận, bật cho SK Light rồi quay lại.",
        if (BuildConfig.PLAY) null else "Nút bật bị mờ: Mở Thông tin ứng dụng › dấu ⋮ › Cho phép cài đặt bị hạn chế.",
        "Chưa cần đèn báo rẽ thì bấm Để sau."),
        "Trước bảng này app xin quyền Bluetooth và Vị trí để tìm hộp đèn: chọn Cho phép.",
        listOf(
            "Trang Dẫn đường: bật Báo đèn khi sắp rẽ, chọn khoảng cách báo trước và kiểu đèn; bấm Thử để xem.",
            "Rẽ trái mà đèn chạy sang phải: đổi hướng chạy ở mục Hướng chạy.",
            "Nháy đỏ khi quá tốc độ chỉ hoạt động khi app bản đồ hiện biển giới hạn tốc độ.",
            "Để báo được khi app không mở trên màn hình, app phải chạy nền: màn hình xe hoặc Android box nên bật Luôn chạy nền.")),
    Quick("Đèn và bối cảnh", "Khu, độ sáng, màu, chế độ", Res.drawable.cn_s5_d, Res.drawable.cn_s5_n, listOf(
        "Bấm Thêm để lưu cài đặt đang dùng thành Bối cảnh; chạm để gọi lại.",
        "Chọn khu: Đồng nhất, Khu vực 1 hoặc Khu vực 2.",
        "Kéo thanh để chỉnh độ sáng.",
        "Chọn màu trên vòng màu hoặc màu mẫu; dấu + để thêm màu riêng."),
        "Chạm một ô chế độ để chạy; chạm giữ để ghim lên đầu trang.",
        listOf(
            "Giữ lâu một bối cảnh để đổi tên, cập nhật hoặc xóa (tối đa 12).",
            "Chế độ của tôi: bấm ô dấu cộng, chọn 2 đến 12 màu, kiểu chuyển, đặt tên rồi Lưu và chạy.",
            "Thẻ Hiệu ứng chỉnh tốc độ và độ nhạy nhịp điệu.",
            "Các chế độ do app vẽ chỉ chạy khi app đang mở và nối hộp.")),
    Quick("Ghép cửa với hộp đèn", "Sơ đồ xe: gán cửa, số LED, hướng chạy", Res.drawable.cn_s4_d, Res.drawable.cn_s4_n, listOf(
        "Chạm hình xe đúng cửa đang nháy, rồi làm tiếp các hộp còn lại.",
        "Chỉnh số LED và hướng chạy.",
        "Thử hiệu ứng chào."),
        "Chạm một Hộp phụ ở Sơ đồ xe thì đèn ở cửa gắn hộp đó nháy. Giữ lâu một hộp phụ để bỏ gán.",
        listOf(
            "Hiệu ứng chào: chọn kiểu 1 đến 6 hoặc Tùy chỉnh. Tùy chỉnh có bảng màu tròn: tắt Chào xung quanh xe có 1 bảng, bật thì có 2 bảng (chiều thuận, chiều ngược).",
            "Khôi phục cài đặt gốc xóa hết cài đặt của hộp và không hoàn tác được.",
            "Nâng cấp phần mềm hộp (Cài đặt nhà máy): đỗ xe, giữ app mở và không tắt máy xe. Mất Bluetooth giữa chừng thì bật lại, app tự nạp tiếp. Nạp xong chờ khoảng 15 giây để app nối lại và đặt lại loại xe, công tắc chức năng xe.")),
    Quick("Khi lái xe", "Màn hình chờ, dịu đèn, mô phỏng", Res.drawable.cn_s6_d, Res.drawable.cn_s6_n, listOf(
        "Bật Tự kết nối khi khởi động máy để app tự nối hộp khi xe bật.",
        "Chọn một mức tốc độ ở trang Khoảng cách: xe phía trước tự lại gần rồi ra xa.",
        "Bấm Bắt đầu mô phỏng để xem An toàn, Gần, Quá gần."),
        "Cảnh báo chỉ hỗ trợ tham khảo, không phải hệ thống an toàn.",
        listOf(
            "Tự dịu đèn ban đêm: theo giờ mặt trời hoặc giờ tự đặt, kéo thanh Độ sáng ban đêm.",
            "Màn hình chờ tự mở khi xe chạy từ 10 km/h và 10 giây không chạm; chạm màn hình để quay lại.",
            "Nút nổi SK: bật tắt, chỉnh sáng, đổi bối cảnh trên app khác; kéo xuống dấu X để tắt.",
            "Điện thoại: app ngừng chạy nền khi mất hộp quá 1 phút; màn hình xe nên bật Luôn chạy nền.")),
    Quick("Giọng nói", "Ra lệnh bằng micro", Res.drawable.man_mic, Res.drawable.man_mic, listOf(
        "Bấm nút micro rồi nói câu lệnh.",
        "Ví dụ: \"bật đèn\", \"màu đỏ\", \"sáng hơn\", \"khu vực 2 màu xanh\".",
        "Nói tên bối cảnh để gọi lại, ví dụ \"thư giãn\".",
        "Nói \"chế độ\" kèm số ở góc ô để chạy chế độ đó."),
        "Cần để app tiếng Việt, có mạng và app Google. Trả lời bằng tiếng nói cần giọng đọc tiếng Việt.",
        listOf("Cài đặt › Trợ lý SK Light (AI): bật tắt trả lời bằng tiếng nói."), cmds = true),
    Quick("Giao diện và cập nhật", "Sáng tối, ngôn ngữ, bản mới", Res.drawable.man_ung_dung, Res.drawable.man_ung_dung, listOfNotNull(      // 1.4.263: bản CH Play cập nhật qua CH Play, không nhắc tệp cài ngoài
        "Cài đặt › Cài đặt giao diện: chọn Sáng, Tối hoặc Tự động, màu và cỡ chữ.",
        "Cài đặt ngôn ngữ: Việt, Anh, Nhật, Hàn, Thái, Khmer, Lào.",
        if (BuildConfig.PLAY) "Có bản mới: cập nhật SK Light trong CH Play." else "Có bản mới: chạm thanh màu ở đầu màn hình, bấm Cập nhật rồi Cài đặt.",
        if (BuildConfig.PLAY) null else "Màn hình xe: bấm Hiện mã QR, quét bằng điện thoại để tải file cài."),
        "Máy chạy giật: bật Giảm hiệu ứng trong Cài đặt giao diện.",
        if (BuildConfig.PLAY) emptyList() else listOf(
            "Lần đầu máy hỏi cho phép cài từ nguồn này: bật cho SK Light; Play Protect cảnh báo thì chọn Vẫn cài đặt.",
            "Kiểm tra bằng tay: Cài đặt › Kiểm tra cập nhật.")),
    Quick("Sự cố thường gặp", "Ghép lại hộp phụ, khi nào ra gara", Res.drawable.cn_s7_d, Res.drawable.cn_s7_n, listOf(
        "Cả một cửa không sáng: bật nguồn xe, bấm Bắt đầu ghép nối. Đèn hộp phụ nháy trắng đỏ là đang ghép.",
        "Đèn hộp phụ thôi nháy là đã ghép; Trạng thái báo Ghép xong và app tự thôi chờ.",
        "Số lượng hộp phụ chọn đúng số hộp xe đang có: xe 4 cửa đặt 4, xe MPV 6 cửa đặt 6.",
        "Đèn vẫn nháy mãi hoặc thay hộp mới: bấm Xóa hộp phụ (xóa xong đèn đứng màu đỏ) rồi ghép lại."),
        "Sáng nửa thanh, nháy loạn màu, lúc sáng lúc không là lỗi phần cứng: vui lòng quay lại gara đã lắp đặt để được kiểm tra cụ thể.",
        listOf(
            "Đèn không báo rẽ: kiểm tra đủ quyền ở trang Dẫn đường và app bản đồ đang dẫn đường.",
            "Giọng nói không nhận lệnh: kiểm tra mạng, quyền micro của SK Light và app Google.",
            "Màn hình chờ không tự mở: bật công tắc ở Khi lái xe và xe phải chạy từ 10 km/h."))
)

@Composable
private fun QuickCard(i: Int, q: Quick, open: Boolean, toggle: () -> Unit) {
    val land = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    var more by remember { mutableStateOf(false) }
    Card {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(if (open) Pink else Pink.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                T("${i + 1}", 14, FontWeight.Bold, if (open) androidx.compose.ui.graphics.Color.White else Pink)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { T(q.title, 15, FontWeight.Bold); T(q.sub, 12, color = Grey) }
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = SubTxt, modifier = Modifier.size(22.dp))
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Image(
                painterResource(if (land) q.n else q.d), q.title,
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(BorderStroke(1.dp, Grey.copy(alpha = 0.35f)), RoundedCornerShape(10.dp)),
                contentScale = ContentScale.FillWidth
            )
            Spacer(Modifier.height(8.dp))
            q.steps.forEachIndexed { k, s ->
                Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(Pink), contentAlignment = Alignment.Center) {
                        T("${k + 1}", 12, FontWeight.Bold, androidx.compose.ui.graphics.Color.White)
                    }
                    Spacer(Modifier.width(8.dp))
                    T(s, 14, modifier = Modifier.weight(1f))
                }
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Pink.copy(alpha = 0.08f)).padding(10.dp)) { T(q.note, 13, color = SubTxt) }
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { more = !more }, verticalAlignment = Alignment.CenterVertically) {
                T(if (more) "Thu gọn" else "Xem thêm", 13, FontWeight.Bold, Pink, Modifier.weight(1f))
                Icon(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Pink, modifier = Modifier.size(20.dp))
            }
            if (more) {
                for (l in q.more) Row(Modifier.padding(bottom = 7.dp)) {
                    T("•", 13, FontWeight.Bold, Pink, Modifier.width(14.dp))
                    T(l, 13, color = SubTxt, modifier = Modifier.weight(1f))
                }
                if (q.cmds) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Divider(4.dp, 6.dp); CmdList() }
            }
        }
    }
}

@Composable
fun ManualPage() {
    var open by S.manualOpen
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BackRow(0, "Cài đặt")
        Card {
            GroupTitle(Icons.Filled.MenuBook, "Cẩm nang sử dụng", 16)
            Spacer(Modifier.height(6.dp))
            T("Chạm một mục để mở. Viết theo bản SK Light ${S.VER}.", 12, color = Grey)
        }
        QUICK.forEachIndexed { i, q -> QuickCard(i, q, open == i) { open = if (open == i) -1 else i } }
    }
}
