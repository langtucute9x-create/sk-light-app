package vn.sklight.app

import org.jetbrains.compose.resources.DrawableResource
import vn.sklight.app.res.*

class Quick(
    val title: String, val sub: String, val d: DrawableResource?, val n: DrawableResource?,
    val steps: List<String>, val note: String, val more: List<String>, val cmds: Boolean = false
)

/** Các mục cẩm nang của máy này. Hai bản Android giữ nguyên số thứ tự (mục Giọng nói = 5). */
fun mucCamNang(ban: Ban): List<Quick> = if (ban == Ban.IPHONE) mucIphone() else mucAndroid(ban == Ban.CH_PLAY)

/** [play] = bản CH Play cho điện thoại: chỉ nói về thứ bản này có; ảnh nào chụp phần của màn hình xe thì bỏ. */
private fun mucAndroid(play: Boolean) = listOf(
    Quick("Kết nối và kích hoạt", "Nối hộp tổng, bảo hành", if (play) null else Res.drawable.cn_s3_d, if (play) null else Res.drawable.cn_s3_n, listOf(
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
    Quick("Cấp quyền và dẫn đường", "Quyền lần đầu, báo rẽ", if (play) null else Res.drawable.cn_s2_d, if (play) null else Res.drawable.cn_s2_n, listOfNotNull(      // 1.4.263: bản CH Play không có bước Hỗ trợ tiếp cận của SK Light
        "Bấm Mở trang Truy cập thông báo, bật cho SK Light rồi quay lại.",
        if (play) null else "Bấm Mở trang Hỗ trợ tiếp cận, bật cho SK Light rồi quay lại.",
        if (play) null else "Nút bật bị mờ: Mở Thông tin ứng dụng › dấu ⋮ › Cho phép cài đặt bị hạn chế.",
        "Chưa cần đèn báo rẽ thì bấm Để sau."),
        "Trước bảng này app xin quyền Bluetooth và Vị trí để tìm hộp đèn: chọn Cho phép.",
        listOfNotNull(
            "Trang Dẫn đường: bật Báo đèn khi sắp rẽ, chọn khoảng cách báo trước và kiểu đèn; bấm Thử để xem.",
            "Rẽ trái mà đèn chạy sang phải: đổi hướng chạy ở mục Hướng chạy.",
            if (play) null else "Nháy đỏ khi quá tốc độ chỉ hoạt động khi app bản đồ hiện biển giới hạn tốc độ.",
            if (play) null else "Để báo được khi app không mở trên màn hình, app phải chạy nền: màn hình xe hoặc Android box nên bật Luôn chạy nền.")),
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
    if (play) Quick("Khi lái xe", "Dịu đèn, mô phỏng", null, null, listOf(
        "Nối hộp đèn trước khi đi; mở app bản đồ thì SK Light vẫn giữ kết nối.",
        "Thẻ Khi lái xe: bật Tự dịu đèn ban đêm và kéo thanh Độ sáng ban đêm.",
        "Trang Dẫn đường: bấm Rẽ trái, Rẽ phải ở mục mô phỏng để xem trước đèn báo."),
        "Cảnh báo chỉ hỗ trợ tham khảo, không phải hệ thống an toàn.",
        listOf("App ngừng chạy nền khi mất hộp quá 1 phút; mở lại app là tự nối."))
    else Quick("Khi lái xe", "Màn hình chờ, dịu đèn, mô phỏng", Res.drawable.cn_s6_d, Res.drawable.cn_s6_n, listOf(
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
        if (play) "Có bản mới: cập nhật SK Light trong CH Play." else "Có bản mới: chạm thanh màu ở đầu màn hình, bấm Cập nhật rồi Cài đặt.",
        if (play) null else "Màn hình xe: bấm Hiện mã QR, quét bằng điện thoại để tải file cài."),
        "Máy chạy giật: bật Giảm hiệu ứng trong Cài đặt giao diện.",
        if (play) emptyList() else listOf(
            "Lần đầu máy hỏi cho phép cài từ nguồn này: bật cho SK Light; Play Protect cảnh báo thì chọn Vẫn cài đặt.",
            "Kiểm tra bằng tay: Cài đặt › Kiểm tra cập nhật.")),
    Quick("Sự cố thường gặp", "Ghép lại hộp phụ, khi nào ra gara", Res.drawable.cn_s7_d, Res.drawable.cn_s7_n, listOf(
        "Cả một cửa không sáng: bật nguồn xe, bấm Bắt đầu ghép nối. Đèn hộp phụ nháy trắng đỏ là đang ghép.",
        "Đèn hộp phụ thôi nháy là đã ghép; Trạng thái báo Ghép xong và app tự thôi chờ.",
        "Số lượng hộp phụ chọn đúng số hộp xe đang có: xe 4 cửa đặt 4, xe MPV 6 cửa đặt 6.",
        "Đèn vẫn nháy mãi hoặc thay hộp mới: bấm Xóa hộp phụ (xóa xong đèn đứng màu đỏ) rồi ghép lại."),
        "Sáng nửa thanh, nháy loạn màu, lúc sáng lúc không là lỗi phần cứng: vui lòng quay lại gara đã lắp đặt để được kiểm tra cụ thể.",
        listOfNotNull(
            "Đèn không báo rẽ: kiểm tra đủ quyền ở trang Dẫn đường và app bản đồ đang dẫn đường.",
            "Giọng nói không nhận lệnh: kiểm tra mạng, quyền micro của SK Light và app Google.",
            if (play) null else "Màn hình chờ không tự mở: bật công tắc ở Khi lái xe và xe phải chạy từ 10 km/h."))
)

/** iPhone chỉ nói về những gì bản iPhone đang có. Ảnh nào chụp có phần riêng của Android thì bỏ. */
private fun mucIphone() = listOf(
    Quick("Kết nối", "Nối hộp tổng", null, null, listOf(
        "Bật Bluetooth và mở SK Light; chọn hộp đèn trong danh sách.",
        "Trạng thái Đã kết nối là app đang điều khiển được hộp.",
        "Chọn lại để nối hộp khác; Ngắt kết nối để nhường cho máy khác."),
        "Hộp chỉ nhận một kết nối một lúc.",
        listOf(
            "Từ lần sau app tự nối lại hộp đã chọn.",
            "Không thấy hộp: kiểm tra hộp có điện, bật Bluetooth, đứng gần xe, tắt app đèn trên máy khác.",
            "Lỡ bấm không cho dùng Bluetooth: Mở Cài đặt của iPhone, chọn SK Light rồi bật Bluetooth.")),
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
            "Các chế độ do app vẽ chỉ chạy khi app đang mở và nối hộp.",
            "Tự dịu đèn ban đêm: Cài đặt › Khi lái xe, đặt giờ và kéo thanh Độ sáng ban đêm.")),
    Quick("Ghép cửa với hộp đèn", "Sơ đồ xe: gán cửa, số LED, hướng chạy", Res.drawable.cn_s4_d, Res.drawable.cn_s4_n, listOf(
        "Chạm hình xe đúng cửa đang nháy, rồi làm tiếp các hộp còn lại.",
        "Chỉnh số LED và hướng chạy.",
        "Thử hiệu ứng chào."),
        "Chạm một Hộp phụ ở Sơ đồ xe thì đèn ở cửa gắn hộp đó nháy. Giữ lâu một hộp phụ để bỏ gán.",
        listOf(
            "Hiệu ứng chào: chọn kiểu 1 đến 6 hoặc Tùy chỉnh. Tùy chỉnh có bảng màu tròn: tắt Chào xung quanh xe có 1 bảng, bật thì có 2 bảng (chiều thuận, chiều ngược).",
            "Khôi phục cài đặt gốc xóa hết cài đặt của hộp và không hoàn tác được.")),
    Quick("Giao diện", "Sáng tối, ngôn ngữ", null, null, listOf(
        "Cài đặt › Cài đặt giao diện: chọn Sáng, Tối hoặc Tự động, màu và cỡ chữ.",
        "Cài đặt ngôn ngữ: Việt, Anh, Nhật, Hàn, Thái, Khmer, Lào."),
        "Máy chạy giật: bật Giảm hiệu ứng trong Cài đặt giao diện.", emptyList()),
    Quick("Sự cố thường gặp", "Ghép lại hộp phụ, khi nào ra gara", Res.drawable.cn_s7_d, Res.drawable.cn_s7_n, listOf(
        "Cả một cửa không sáng: bật nguồn xe, bấm Bắt đầu ghép nối. Đèn hộp phụ nháy trắng đỏ là đang ghép.",
        "Đèn hộp phụ thôi nháy là đã ghép; Trạng thái báo Ghép xong và app tự thôi chờ.",
        "Số lượng hộp phụ chọn đúng số hộp xe đang có: xe 4 cửa đặt 4, xe MPV 6 cửa đặt 6.",
        "Đèn vẫn nháy mãi hoặc thay hộp mới: bấm Xóa hộp phụ (xóa xong đèn đứng màu đỏ) rồi ghép lại."),
        "Sáng nửa thanh, nháy loạn màu, lúc sáng lúc không là lỗi phần cứng: vui lòng quay lại gara đã lắp đặt để được kiểm tra cụ thể.", emptyList())
)
