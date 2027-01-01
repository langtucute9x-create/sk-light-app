package vn.sklight.app

/**
 * Chỗ cắm cho những phần chỉ Android có (kích hoạt, nhóm hộp, nạp phần mềm hộp, ghi lịch sử xe, mô phỏng).
 * iPhone để nguyên giá trị sẵn; Android gán trong SA.init.
 */
object Cong {
    /** Lệnh ghi này có được gửi xuống hộp không (kích hoạt, mô phỏng trên hình). */
    var duocGui: (ByteArray) -> Boolean = { true }
    /** false khi đang nạp phần mềm hộp và khung này không phải khung nâng cấp. */
    var choXuong: (ByteArray) -> Boolean = { true }
    /** iPhone: vừa nối xong hộp có mã này (Android gọi thẳng từ BleLed). */
    var khiNoi: (String) -> Unit = {}
    /** Chép lệnh vừa gửi sang các hộp kèm của nhóm. */
    var nhanBan: (ByteArray) -> Unit = {}
    /** Mở đường nối tới một hộp kèm: mã hộp, báo đã nối (true = hộp lệnh chữ), báo rớt. */
    var noiKem: (String, (Boolean) -> Unit, () -> Unit) -> NoiKem? = { _, _, _ -> null }
    /** Khung chỉ Android hiểu (nâng cấp D9 / 69, đọc lỗi, góc lái). true = đã xử lý. */
    var khungRieng: (ByteArray) -> Boolean = { false }
    var dangNap: () -> Boolean = { false }
    /** Đang chờ nối lại để nạp phần mềm hộp. */
    var choNap: () -> Boolean = { false }
    /** Đang giữ đường truyền trống cho việc nạp. */
    var giuDuong: () -> Boolean = { false }
    var dangGhiXe: () -> Boolean = { false }
    var thamSo9C: () -> Int = { 0x01 }
    var khiTrangThaiXe: (IntArray) -> Unit = {}
    var dangMoPhong: () -> Boolean = { false }
    /** Nối lại nhóm hộp dùng lần trước. true = đã lo, không nối hộp lẻ nữa. */
    var noiNhom: () -> Boolean = { false }
    /** Ghi thêm cài đặt riêng của máy, chung một lần ghi với S.saveSettings. */
    var luuThem: (GhiKho) -> Unit = {}
    var doiDemo: (Boolean) -> Unit = {}
    /** Phần thêm vào báo cáo chẩn đoán. */
    var baoCaoThem: () -> String = { "" }
    /** Bluetooth của máy đang bật. */
    var bluetoothBat: () -> Boolean = { S.ble.btState == 0 }
    /** Mục kiểm tra chỉ máy này có (Android: quyền đọc dẫn đường). */
    var kiemThem: () -> List<Chk> = { emptyList() }
    /** Cài đặt cảnh báo vừa đổi: Android bật / tắt dịch vụ nền cho khớp. */
    var dongBoNen: () -> Unit = {}
    /** Đang phát lời chào hay tiếng khác, câu đọc mới phải chờ. */
    var dangPhatTieng: () -> Boolean = { false }
    var nhatKy: (String) -> Unit = {}
    /** Đèn có được điều khiển không (kích hoạt). */
    var duocDieuKhien: () -> Boolean = { true }
    /** Hộp này đã nằm trong "Hộp của tôi". */
    var hopDaCo: (String) -> Boolean = { false }
    /** Chạm logo: thu / mở hàng chọn nhanh hộp và nhóm. */
    var chamLogo: () -> Unit = {}
    /** Khu vực 1 hoặc 2 có đang sáng vì cảnh báo do app chạy, và màu của cảnh báo đó. */
    var denBao: (Int) -> Boolean = { false }
    var mauBao: (Int) -> Int = { 0xFF9600 }
    /** Dòng phiên bản đọc được từ bộ nạp phần mềm của hộp: tên, số bản. */
    var banHop: () -> List<Pair<String, String>> = { emptyList() }
    /** Trang con chỉ một máy có (17 = nâng cấp phần mềm hộp). false thì ẩn mục dẫn tới trang đó. */
    var coTrang: (Int) -> Boolean = { false }
    /** Nguồn của giới hạn tốc độ đang hiện, xem Upg.quaGioiHan. */
    var nguonGioiHan: () -> Int = { 0 }
    /** Hộp đang nối đã kích hoạt trên máy này. */
    var daKichHoat: () -> Boolean = { true }
    /** So mật khẩu chế độ nghiên cứu. null = bản này không có chế độ nghiên cứu. */
    var dungMatKhau: ((String) -> Boolean)? = null
    /** Bản đang chạy, xem [TinhNang]. */
    var ban = Ban.IPHONE
}
