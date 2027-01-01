package vn.sklight.app

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight

/** Những thứ mỗi máy làm một kiểu. Phần chung chỉ gọi qua đây, không gọi thẳng Android hay iOS. */
interface May {
    val laIphone: Boolean
    /** Số phiên bản app, ví dụ "1.4.273". */
    val phienBan: String
    fun kho(ten: String): Kho
    /** Đọc một tệp trong composeResources, ví dụ "files/lang.tsv". */
    fun docTep(duong: String): ByteArray
    /** Dòng thông báo của hệ thống khi app không ở trước mặt. */
    fun bao(chu: String, lau: Boolean = false)
    fun moTrang(url: String)
    fun giuManSang(giu: Boolean)
    fun saoChep(nhan: String, chu: String)
    /** Mở bảng chia sẻ của máy với đoạn chữ này. */
    fun chiaSe(chu: String)
    /** Đọc to một câu tiếng Việt ngắn. */
    fun noi(cau: String)
    /** Đọc câu báo lỗi: không đọc lại cùng một câu trong vài giây, máy đang dùng tiếng khác thì im. */
    fun noiLoi(cau: String) = noi(cau)
    /** Mở màn hình gọi điện với số này. */
    fun goiDien(so: String) = moTrang("tel:$so")
    /** Hãng và đời máy, ví dụ "OPPO CPH2581". */
    val tenMay: String get() = ""
    /** Mã máy giữ nguyên khi xóa app cài lại. Rỗng = máy không cho, app tự tạo và lưu. */
    val maMay: String get() = ""
    /** Số đổi mỗi lần máy khởi động lại; 0 = không biết. */
    val lanBat: Int get() = 0
    /** Máy đang có mạng thật, để phân biệt mất mạng với máy chủ hỏng. */
    val coMang: Boolean get() = true
    /** Gọi máy chủ. [than] null = GET, có chữ = POST JSON. Quá giờ thì ném [HetGio], lỗi mạng khác ném lỗi bất kỳ. */
    suspend fun goi(url: String, than: String? = null, dau: Map<String, String> = emptyMap(), choMs: Int = 20_000): TraLoi = throw IllegalStateException("khong co mang")
    /** Số bản dựng của app (versionCode). */
    val soBan: Int get() = 0
    /** Tải một tệp, quá [toiDa] byte thì ném lỗi. [co] = cỡ tệp đã biết, để tính phần trăm báo qua [tien]. */
    suspend fun tai(url: String, toiDa: Int, co: Long = 0L, tien: (Int) -> Unit = {}): ByteArray = throw IllegalStateException("khong co mang")
}
class TraLoi(val ma: Int, val chu: String)
class HetGio : Exception()
lateinit var may: May
val laIphone: Boolean get() = may.laIphone

/** Kho cài đặt. Trên Android là SharedPreferences cùng tên tệp và cùng khóa như các bản trước. */
interface Kho {
    fun chuoi(k: String, d: String = ""): String
    fun so(k: String, d: Int = 0): Int
    fun soLon(k: String, d: Long = 0L): Long
    fun co(k: String, d: Boolean = false): Boolean
    fun coKhoa(k: String): Boolean
    fun ghi(f: GhiKho.() -> Unit)
}
interface GhiKho { fun dat(k: String, v: String); fun dat(k: String, v: Int); fun dat(k: String, v: Long); fun dat(k: String, v: Boolean); fun xoa(k: String) }

/** Hẹn việc trên luồng giao diện. Bài kiểm thử thay [henGio] bằng bản tự cho giờ trôi. */
interface HenGio { fun sau(ms: Long, viec: () -> Unit): Hen }
interface Hen { fun huy() }
var henGio: HenGio = henGioMay()
expect fun henGioMay(): HenGio

/** Một việc hẹn lại được: hẹn lần sau thì lần hẹn trước tự bỏ (thay cho removeCallbacks + postDelayed). */
class Viec(private val chay: () -> Unit) {
    private var hen: Hen? = null
    fun sau(ms: Long) { huy(); hen = henGio.sau(ms) { hen = null; chay() } }
    fun huy() { hen?.huy(); hen = null }
}

/** Giờ hiện tại, ms từ 1970. Người dùng chỉnh đồng hồ thì số này nhảy theo. */
fun gio(): Long = gioThu?.invoke() ?: gioMay()
/** Chỉ bài kiểm thử gán, để đồng hồ chạy cùng nhịp với [henGio] giả. */
var gioThu: (() -> Long)? = null
expect fun gioMay(): Long
/** Số ms từ lúc máy bật, tính cả lúc ngủ; không nhảy khi chỉnh đồng hồ. */
expect fun daBat(): Long
/** Như [daBat], bài kiểm thử thay được. */
var daBatThu: (() -> Long)? = null
fun dongHo(): Long = daBatThu?.invoke() ?: daBat()

/** Ngày giờ theo múi giờ của máy. [thu] 1 = Chủ nhật .. 7 = Thứ bảy, [thang] 1..12. */
class Lich(val nam: Int, val thang: Int, val ngay: Int, val gio: Int, val phut: Int, val giay: Int, val thu: Int, val ngayTrongNam: Int, val lechPhut: Int)
expect fun lich(ms: Long = gio()): Lich

expect fun dauThapPhan(): Char
/** Chữ thường, bỏ dấu tiếng Việt. */
expect fun boDau(s: String): String
expect fun sha256Hex(b: ByteArray): String
/** Phông đóng sẵn trong app, [ten] là tên tệp trong composeResources/font. */
expect fun phong(ten: String, dam: FontWeight): Font
