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
    var nhanBan: (ByteArray) -> Unit = {}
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
    var nhatKy: (String) -> Unit = {}
}
