package vn.sklight.app

/** Ba bản của app: điện thoại Android (cửa hàng CH Play), iPhone (App Store), màn hình xe và Android box (cài bằng APK). */
enum class Ban { CH_PLAY, IPHONE, APK }

/**
 * Tính năng không phải bản nào cũng có. [ten] chép nguyên tên dòng trong trang "Tính năng" của file Excel (docs/tinh-nang.tsv);
 * TinhNangTest báo lỗi khi hai bên lệch nhau. Dòng không có ở đây là cả ba bản đều có.
 * Mã app hỏi [co], không hỏi BuildConfig.PLAY hay laIphone.
 */
enum class TinhNang(val ten: String, vararg ban: Ban) {
    CHAY_NEN_BAT_MAY("Chạy nền, tự kết nối khi bật máy", Ban.APK),
    TU_MO_APP("Tự mở app khi khởi động xe", Ban.APK),
    LOI_CHAO("Lời chào khi lên xe", Ban.APK),
    BAO_THOI_TIET("Tự báo thời tiết khi lên xe", Ban.APK),
    DU_LIEU_THO("Mô-đun đang chạy, dữ liệu thô từ hộp", Ban.APK),
    GHI_LICH_SU_XE("Ghi lịch sử xe", Ban.APK),
    XE_3D("Xe 3D, sơ đồ xe, màn hình chờ xe", Ban.APK),
    BAO_RE_THONG_BAO("Báo rẽ theo Google Maps, Vietmap (thông báo)", Ban.CH_PLAY, Ban.APK),
    CANH_BAO_RE("Cảnh báo báo rẽ", Ban.CH_PLAY, Ban.APK),
    DOC_MAN_HINH("Đọc màn hình Gofa, Vietmap, Waze", Ban.APK),
    QUA_TOC_DO_BIEN("Cảnh báo quá tốc độ (theo biển)", Ban.APK),
    CAMERA_PHAT_NGUOI("Cảnh báo camera phạt nguội / AI / đo tốc độ", Ban.APK),
    CAMERA_DEN_DO("Cảnh báo camera vượt đèn đỏ", Ban.APK),
    BIEN_CAM("Cảnh báo biển cấm (cấm vượt...)", Ban.APK),
    GIOI_HAN_GIAM("Cảnh báo giới hạn tốc độ giảm", Ban.APK),
    CHUP_MAU("Chụp mẫu màn hình bản đồ (gửi người sửa)", Ban.APK),
    GIOI_HAN_OSM("Cảnh báo quá tốc độ theo GPS + OpenStreetMap", Ban.CH_PLAY, Ban.IPHONE, Ban.APK),
    SK_DRIVER("Liên kết SK Driver", Ban.APK),
    KHOANG_CACH("Cảnh báo khoảng cách từ SK Driver (Gần / Quá gần)", Ban.APK),
    NUT_NOI("Nút nổi và màn hình nổi", Ban.APK),
    CHIA_DOI("Chia đôi màn hình với app đang mở", Ban.APK),
    MAN_HINH_CHO("Màn hình chờ khi xe chạy", Ban.APK),
    BIEU_TUONG_MIC("Biểu tượng SK Light Mic (phím NAV / trợ lý)", Ban.APK),
    ANDROID_AUTO("Android Auto", Ban.CH_PLAY, Ban.APK),
    CARPLAY("CarPlay"),
    KHU_KIEM_TRA("Khu kiểm tra, chế độ nghiên cứu", Ban.APK);

    val co: Set<Ban> = ban.toSet()
}

/** Bảng ghi "Có" nhưng bản đó chưa làm xong: app vẫn ẩn. Làm xong thì bỏ dòng ở đây và ở cột "Còn phải làm" của Excel. */
val CHUA_LAM: Map<Ban, Set<String>> = mapOf(Ban.IPHONE to setOf(
    "Điều khiển nhiều hộp cùng lúc (nhóm hộp)",
    "Nâng cấp phần mềm hộp (nạp CAN)",
    "Báo có firmware CAN mới",
    "Nâng cấp phần mềm RF của hộp (tệp .ufw)",
    "Nói \"Đã kết nối\", \"Đã ngắt kết nối\"",
    "Mô phỏng cảnh báo",
    "Cảnh báo quá tốc độ theo GPS + OpenStreetMap",
    "Trợ lý giọng nói (lệnh đèn, hỏi tính năng)",
    "Trợ lý AI \"Chuyên sâu\"",
    "Trả lời bằng tiếng nói",
    "Gọi \"SK ơi\"",
    "Kiểm tra lỗi (gửi ảnh, video, thử đèn)",
    "Nhập mã tem 6 ký tự",
    "Bỏ qua thông tin khách 5 lần",
    "Mã đại lý 30 phút",
    "Xóa kích hoạt hộp",
))

/** Bản đang chạy có tính năng này không. Không có thì ẩn hẳn mục, không để nút bấm mà không chạy. */
fun co(t: TinhNang, ban: Ban = Cong.ban): Boolean = ban in t.co && t.ten !in CHUA_LAM[ban].orEmpty()
