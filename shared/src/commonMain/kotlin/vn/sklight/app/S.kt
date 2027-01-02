package vn.sklight.app

import androidx.compose.runtime.*
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.roundToInt

/** Trạng thái chung của app + các hành động gửi lệnh tới hộp đèn. */
object S {
    /** Phiên bản app. Android lấy từ versionName, iPhone từ Info.plist. */
    val VER get() = may.phienBan
    lateinit var ble: HopDen
    private val kho: Kho by lazy { may.kho("sklight") }
    fun scenesV2() = kho.co("scenesV2")
    fun markScenesV2() = kho.ghi { dat("scenesV2", true) }

    // kết nối
    val conn = mutableStateOf("Chưa kết nối")
    val connected = mutableStateOf(false)
    val rssi = mutableIntStateOf(0)                      // sóng Bluetooth tới hộp (dBm), 0 = chưa đo
    @Volatile var rssiAt = 0L
    val devName = mutableStateOf("")
    val isCzh = mutableStateOf(false)
    /** Hộp đang nối là loại ATW / RCH (giao thức chữ, trang điều khiển riêng ở Tx.kt). */
    val txt = mutableStateOf(false)
    val scanning = mutableStateOf(false)
    val scanErr = mutableStateOf("")                      // lý do không tìm hoặc không điều khiển được hộp
    val devices = mutableStateListOf<Dev>()
    var savedMac: String
        get() = kho.chuoi("mac")
        set(v) = kho.ghi { dat("mac", v) }

    // đèn
    val on = mutableStateOf(true)
    val zone = mutableIntStateOf(0)                       // khu vực của độ sáng: 0 đồng nhất, 1, 2
    val czone = mutableIntStateOf(0)                      // khu vực của màu
    val bri = mutableStateListOf(100, 100, 100)
    val col = mutableStateListOf(0xFFFFFF, 0xFFFFFF, 0xFFFFFF)
    val customs = mutableStateListOf<Int>()
    const val MAX_PINS = 9
    val pins = mutableStateListOf<Int>()                  // id các chế độ đã ghim lên đầu trang Đèn
    /** Ghim / bỏ ghim một chế độ. Trả 1 = vừa ghim, 0 = vừa bỏ ghim, -1 = đã đủ số lượng. */
    fun togglePin(id: Int): Int {
        if (pins.remove(id)) { saveSettings(); return 0 }
        if (pins.size >= MAX_PINS) return -1
        pins.add(id); saveSettings(); return 1
    }
    val mode = mutableIntStateOf(0)                       // id hiệu ứng
    val sub = mutableStateListOf<Int>().also { l -> repeat(128) { l.add(0) } }   // kiểu con đang chọn theo id (đếm từ 0)
    val speed = mutableIntStateOf(5)
    val sens = mutableIntStateOf(6)
    val z2 = mutableIntStateOf(0)                         // chế độ màu vùng 2: 0 tĩnh, 1 tự động, 2 nhấp nháy (bit 3-4 của khối 0D)
    var fac: IntArray? = null                             // khối 0D (cài đặt nhà máy) đọc từ hộp: b1, b2; null = chưa đọc được
    var m1 = 0                                            // ô mode1 của lệnh hiệu ứng: giữ nguyên giá trị hộp trả về
    /** Khối 0A đọc từ hộp Pocket Link: phong cách khí hậu (1..3) | hướng đoạn 0..7 | hướng đoạn 8..15 (bit bật = Thuận). Giải mã từ app SK Ambient Light 30/11/2026. */
    var clim: IntArray? = null
    var p07: IntArray? = null                             // khối 07 đọc từ hộp: bit hướng ánh sáng chạy | giọng nói của hộp | hướng hộp 7..14

    // chào mừng. Thứ tự đoạn trên sơ đồ: 0 bảng đồng hồ trái, 1 bảng đồng hồ phải, 2 trước trái, 3 trước phải, 4 sau trái, 5 sau phải
    var blk: IntArray? = null
    val blkVer = mutableIntStateOf(0)
    val leds = mutableStateListOf(50, 50, 50, 50, 50, 50)
    private var ledRaw = IntArray(16) { 50 }
    private val ledIdx = intArrayOf(5, 0, 1, 2, 3, 4)     // đoạn -> vị trí trong lệnh 06
    val wDir = mutableStateListOf(false, false, false, false, false, false)
    private val dirBit = intArrayOf(5, 4, 0, 1, 2, 3)     // đoạn -> bit trong khối 08
    private var w08d3 = 0
    val wSpeed = mutableIntStateOf(1)                     // 0..3
    val wStart = mutableIntStateOf(0)                     // mã vị trí bắt đầu 0..5
    val boxPos = mutableStateListOf(-1, -1, -1, -1, -1, -1)       // -1 chưa gán, 0 khác, 2..7 = đoạn trên sơ đồ (6, 7 = cửa đuôi xe 6 cửa)
    /** Số hộp phụ của xe (khối 0D b2, 4 bit thấp; app gốc gọi là extensionSum), tối đa 6 trên sơ đồ. Chưa đọc được thì coi 4. */
    fun nBox(): Int = fac?.let { (it[1] and 0x0F).coerceIn(0, 6) } ?: 4
    /** Xe 6 cửa (MPV): đặt 5 hoặc 6 hộp phụ thì sơ đồ có thêm hai cửa đuôi. */
    fun six(): Boolean = nBox() >= 5
    /** Tên vị trí cửa: 2..7 = trước trái, trước phải, sau trái, sau phải, đuôi trái, đuôi phải (mã gửi hộp = p - 1, theo getDoorLocationLabel 1..6 của app gốc). */
    fun posName(p: Int, none: String = "Chưa gán"): String = when { p == 0 -> "Khác"; p in 2..7 -> listOf("Trước trái", "Trước phải", "Sau trái", "Sau phải", "Đuôi trái", "Đuôi phải")[p - 2]; else -> none }
    val pickBox = mutableIntStateOf(0)                    // hộp phụ đang nháy (1..4), 0 = không

    // cài đặt
    /** Đảo màu 255-x trước khi gửi. Mặc định KHÔNG đảo: hộp của chủ dự án hiện đúng màu gửi đi (các bản tới 0.5.27 đảo sẵn nên ra màu bù). */
    val invert = mutableStateOf(false)

    // dẫn đường + cảnh báo (bản thử)
    val warnOn = mutableStateOf(false)                    // nháy đèn khi sắp rẽ
    val alertMaxSec = mutableIntStateOf(0)                // đèn báo rẽ chạy tối đa bao nhiêu giây (0 = tới khi qua chỗ rẽ)
    val alertDist = mutableIntStateOf(150)                // báo trước bao nhiêu mét
    val navOn = mutableStateOf(false)
    val navDir = mutableStateOf("?")
    val navDist = mutableIntStateOf(-1)
    val navStreet = mutableStateOf("")
    val navApp = mutableStateOf("")
    val limitNote = mutableStateOf("")                    // lần tra OpenStreetMap gần nhất: kết quả hoặc lỗi (để kiểm tra)
    val speedZone = mutableIntStateOf(0)                  // quá tốc độ: khu nào nháy đỏ (0 = cả xe, 1, 2). Mặc định cả xe.
    val camWarn = mutableStateOf(false)                   // báo camera phạt nguội / AI / đo tốc độ
    val redCamWarn = mutableStateOf(false)                // báo camera vượt đèn đỏ
    val banWarn = mutableStateOf(false)                   // báo biển cấm (cấm vượt...)
    val limitChgWarn = mutableStateOf(false)              // báo giới hạn tốc độ giảm mạnh
    val alertCol = mutableStateListOf(0, 0, 0, 2, 1, 2, 0, 0, 2, 0, 1)   // màu đèn cảnh báo theo loại (chỉ số trong AlertBridge.PAL): 3 quá tốc độ, 4 camera, 5 camera đèn đỏ, 6 biển cấm, 7 giới hạn giảm
    val drvOn = mutableStateOf(false)                     // SK Driver (app cảnh báo khoảng cách): nháy đèn khi nhận mức Gần / Quá gần. Loại cảnh báo 8 = quá gần, 9 = gần
    val drvYield = mutableStateOf(true)                   // đang báo rẽ thì mức Gần chờ (Quá gần vẫn chen vào)
    val drvAuto = mutableStateOf(false)                   // mở SK Light thì tự mở SK Driver (máy đã cài SK Driver); mỗi lần mở app chỉ gọi một lần
    val drvLostOff = mutableStateOf(true)                 // mất tín hiệu SK Driver 3 giây thì trả đèn về (tắt: giữ cảnh báo cuối tối đa 30 giây)
    val drvStyle = mutableStateListOf(0, 0, 0)            // kiểu nháy của loại 8, 9, 10: 0 chớp, 1 thở
    val drvLech = mutableStateOf(true)                    // nháy đèn khi SK Driver báo lệch làn (loại 10)
    val alertZone = mutableStateListOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)  // khu nháy riêng từng loại cảnh báo (3..7): 0 = cả xe, 1 = khu vực 1, 2 = khu vực 2
    val camDist = mutableIntStateOf(300)                  // báo camera khi còn tới (m)
    val speedWarn = mutableStateOf(false)                 // nháy đỏ khi quá tốc độ
    val idleDelay = mutableIntStateOf(60)                 // số giây không chạm trước khi vào màn hình chờ
    val limitOsm = mutableStateOf(true)                   // tra giới hạn tốc độ theo vị trí (dữ liệu OpenStreetMap, cần mạng)
    val speedLimit = mutableIntStateOf(0)                 // giới hạn tốc độ đọc được (km/h), 0 = chưa biết
    val limitNoData = mutableStateOf(false)               // đã tra bản đồ mở nhưng đoạn đang đi chưa có giới hạn (hiện chữ thay vì để trống)
    val appSpeed = mutableIntStateOf(-1)                  // tốc độ xe đọc từ app dẫn đường, -1 = chưa biết
    /** Có gì để xem ở trang Trạng thái xe không: hộp đang nối đọc được CAN và chọn được loại xe (cùng điều kiện với mục Chọn loại xe). */
    fun hopCoXe() = (connected.value || dev.value) && !txt.value && !commonBox()
    /** Hộp dùng chung (tên có CTH): không có chọn mẫu xe, chức năng gốc, dữ liệu CAN. Chế độ nghiên cứu bật thì hiện hết. */
    fun commonBox() = !dev.value && devName.value.contains("CTH", ignoreCase = true)
    val dev = mutableStateOf(false)                       // chế độ kỹ thuật: hiện mục đang thử (Chức năng gốc xe) và công cụ kiểm tra
    val turnStyle = mutableIntStateOf(0)                  // cảnh báo rẽ: 0 nháy vàng cả xe, 1 đèn chạy theo hướng rẽ
    val manualOpen = mutableIntStateOf(-1)                // mục đang mở trong Cẩm nang sử dụng (-1 = đóng hết)
    val turnFx = mutableIntStateOf(0)                     // hiệu ứng báo rẽ: chỉ số trong AlertBridge.TURN_FX
    val turnSpd = mutableStateListOf(10, 10, 10)          // tốc độ (1..10) của từng hiệu ứng báo rẽ
    val turnFlip = mutableStateOf(false)                  // (cũ, tới 1.4.113) đảo chiều chạy; từ 1.4.114 thay bằng turnDir
    val txTurnRev = mutableStateOf(false)                 // hộp ATW / RCH: rẽ trái chạy hướng Ngược (rẽ phải tự ngược lại)
    val turnDir = mutableIntStateOf(0x3F)                 // hướng chạy riêng khi báo RẼ TRÁI: bit của từng đoạn (X.dirMask), bật = Ngược. Rẽ phải dùng hướng ngược lại.
    val alertKind = mutableIntStateOf(0)                  // xem AlertBridge
    val alertPhase = mutableStateOf(false)                // pha sáng / tối của nhịp nháy

    // bối cảnh + các tính năng khi lái xe
    val sceneSel = mutableIntStateOf(-1)                  // bối cảnh đang dùng (vị trí trong Scenes.all()), -1 = không
    /** Máy là màn hình xe / Android box (không có pin, hoặc Android khai là thiết bị ô tô): app tự luôn chạy nền, không cần công tắc. */
    val isCar = mutableStateOf(false)
    val z2Speed = mutableIntStateOf(5)                      // tốc độ riêng của kiểu khu vực 2 do app chạy (Màu thở, Màu chớp, Màu cầu vồng), 1..10
    /** Thu gọn phần cài đặt cảnh báo ở trang Dẫn đường / Khoảng cách (nhớ lựa chọn). */
    val alertsFold = mutableStateOf(false)
    val drvFold = mutableStateOf(false)
    fun setFold(drv: Boolean, v: Boolean) { (if (drv) drvFold else alertsFold).value = v; kho.ghi { dat(if (drv) "drvFold" else "alertsFold", v) } }
    /** Đang chuyển sang hộp / nhóm khác: không đọc lời tạm biệt, lời chào, "đã kết nối", "mất kết nối" (chủ dự án yêu cầu 29/11/2026). */
    @Volatile var quietUntil = 0L
    fun quiet() = gio() < quietUntil
    fun switching() { if (connected.value || ble.busy) quietUntil = gio() + 20000L }
    var lostAt = 0L                                       // lúc mất kết nối hộp gần nhất (0 = chưa mất lần nào từ khi app chạy)
    val nightOn = mutableStateOf(true)                    // tự dịu đèn ban đêm
    val nightMode = mutableIntStateOf(0)                  // 0 theo giờ mặt trời, 1 theo giờ tự đặt
    val nightFrom = mutableIntStateOf(18 * 60)            // phút tính từ 0 giờ
    val nightTo = mutableIntStateOf(6 * 60)
    val nightBri = mutableIntStateOf(30)
    var dayBri: IntArray? = null                          // độ sáng ban ngày đang được giữ lại trong lúc dịu đèn
    val idleOn = mutableStateOf(true)                     // tự mở màn hình chờ khi xe chạy
    val idleStyle = mutableIntStateOf(0)                  // 0 đồng hồ + tốc độ, 1 chỉ đồng hồ, 2 tốc độ lớn, 3 ảnh của tôi
    val idlePhotoVer = mutableIntStateOf(0)
    val idleShow = mutableStateOf(false)
    val idleClock = mutableIntStateOf(0)                  // kiểu đồng hồ số trên màn hình chờ (IDLE_CLOCKS)
    val idleBg = mutableIntStateOf(0)                     // hình nền màn hình chờ (IDLE_BGS)
    val goTab = mutableIntStateOf(-1)                     // yêu cầu chuyển trang từ lệnh giọng nói: 0 Đèn, 1 Chào mừng, 2 Dẫn đường, 3 Cài đặt; -1 = không
    val pickNow = mutableStateOf(false)                  // yêu cầu mở hộp chọn hộp đèn (từ thẻ mất kết nối)
    val menuTop = mutableStateOf(true)                    // màn ngang: menu nằm trên (true) hay cột bên trái (false)
    val voiceState = mutableIntStateOf(0)                 // xem Voice.kt
    val voiceHeard = mutableStateOf("")
    val voiceMsg = mutableStateOf("")
    val voiceTick = mutableIntStateOf(0)
    val voiceReply = mutableStateOf(true)                 // trả lời bằng tiếng nói sau mỗi câu lệnh
    val voiceQuiet = mutableStateOf(true)                 // tắt tiếng báo của bộ nhận giọng nói khi bấm mic
    val speedKmh = mutableFloatStateOf(0f)
    @Volatile var gpsAt = 0L                                // lúc GPS của máy báo tốc độ gần nhất
    /**
     * Tốc độ xe (km/h) dùng cho cảnh báo và hiển thị: CHỈ lấy từ GPS của máy. Chủ dự án thử trên xe 26/11: số GPS của app khớp đồng hồ xe,
     * số trên Vietmap thì sai và trễ, nên không dùng tốc độ của app bản đồ nữa (app bản đồ chỉ còn cho biển báo và báo rẽ).
     * GPS im quá 5 giây (mất sóng, bị tắt) thì coi như chưa biết tốc độ = 0, không giữ số cũ kẻo cảnh báo quá tốc độ kẹt lại.
     */
    fun carSpeed(): Int = CarLive.speedNow() ?: gpsSpeed()
    /** 1.4.224: hộp CAN báo tốc độ (firmware MG5 v5j trở lên, đang nối, ACC bật) thì dùng tốc độ xe; không thì GPS như trên. */
    /** 1.4.263: tốc độ cho đồng hồ khi hộp không báo: -1 nếu GPS đã mất quá 5 giây (đồng hồ hiện gạch thay vì 0). */
    fun dialSpeed(): Int = CarLive.speedNow() ?: if (gio() - gpsAt < 5000) speedKmh.floatValue.roundToInt() else -1
    fun gpsSpeed(): Int = if (gio() - gpsAt < 5000) speedKmh.floatValue.roundToInt() else 0
    /** Nguồn tốc độ đang dùng, để hiện cho người dùng. */
    fun speedSrc(): String = if (CarLive.speedNow() != null) "xe" else "GPS"
    val song = mutableStateOf("")
    val placeVer = mutableIntStateOf(0)
    var lat = Double.NaN
    var lon = Double.NaN
    @Volatile var lastTouch = 0L
    var appVisible = false
    /** GPS có cần chạy khi app ở nền không: để cảnh báo quá tốc độ, hoặc để tra giới hạn tốc độ theo vị trí. */
    fun bgGps() = speedWarn.value || limitOsm.value
    @Volatile var uiStarted = false                         // màn hình app đang mở (kể cả khi chia đôi màn hình mà không được chọn)
    var userOff = false                                   // người dùng vừa bấm Ngắt kết nối: không tự nối lại
    val subPage = mutableIntStateOf(0)                    // trang con trong Cài đặt: 0 không, 1 Cài đặt giao diện, 2 Cài đặt ngôn ngữ, 3 Thử chế độ tự tạo, 4 Giọng nói AI
    private val nightLoop: Viec = Viec { vongDem() }
    private fun vongDem() {
        try { Theme.nightNow.value = Night.isNightNow(); Night.tick() } catch (_: Exception) {}
        nightLoop.sau(30000)
    }

    private var daNap = false
    /** Nạp cài đặt đã lưu. Gọi một lần, trước khi vẽ giao diện. */
    fun nap() {
        if (daNap) return
        daNap = true
        docCaiDat()
    }
    internal fun docCaiDat() {
        invert.value = kho.co("invert2", false)        // khóa mới từ 0.5.28, bỏ giá trị "invert" cũ (mặc định sai)
        warnOn.value = kho.co("warnOn", false)
        turnStyle.intValue = kho.so("turnStyle", 0).coerceIn(0, 1)
        turnFlip.value = kho.co("turnFlip", false)
        txTurnRev.value = kho.co("txTurnRev", false)
        alertsFold.value = kho.co("alertsFold", false)
        drvFold.value = kho.co("drvFold", false)
        turnDir.intValue = kho.so("turnDir", if (turnFlip.value) 0 else 0x3F) and 0x3F      // lần đầu lên 1.4.114: giữ đúng chiều người dùng đang đặt bằng công tắc Đảo chiều
        turnFx.intValue = kho.so("turnFx", 0).coerceIn(0, 2)
        kho.chuoi("turnSpd").split(",").mapNotNull { it.toIntOrNull() }.take(3).forEachIndexed { i, v -> turnSpd[i] = v.coerceIn(1, 10) }
        alertDist.intValue = kho.so("alertDist", 150).coerceIn(50, 300)
        alertMaxSec.intValue = kho.so("alertMaxSec", 0)
        speedWarn.value = kho.co("speedWarn", false)
        camWarn.value = kho.co("camWarn", false); redCamWarn.value = kho.co("redCamWarn", false); banWarn.value = kho.co("banWarn", false); limitChgWarn.value = kho.co("limitChgWarn", false)
        camDist.intValue = kho.so("camDist", 300).coerceIn(100, 300)
        // khu nháy: trước 1.4.64 dùng chung một giá trị (speedZone) cho mọi cảnh báo; lần đầu lên bản mới thì chép giá trị đó cho từng loại
        val az = kho.chuoi("alertZone").split(",").mapNotNull { it.toIntOrNull() }
        for (i in 0 until 11) alertZone[i] = (if (az.size >= 8 && i < az.size) az[i] else if (i < 8) kho.so("speedZoneB", 0) else 0).coerceIn(0, 2)
        drvOn.value = kho.co("drvOn", false); drvLech.value = kho.co("drvLech", true); drvYield.value = kho.co("drvYield", true); drvLostOff.value = kho.co("drvLostOff", true); drvAuto.value = kho.co("drvAuto", false)
        kho.chuoi("drvStyle").split(",").mapNotNull { it.toIntOrNull() }.take(3).forEachIndexed { i, v -> drvStyle[i] = v.coerceIn(0, 1) }
        kho.chuoi("alertCol").split(",").mapNotNull { it.toIntOrNull() }.let { l -> if (l.size >= 8) for (i in 0 until minOf(l.size, 11)) alertCol[i] = l[i].coerceIn(0, 6) }
        speedZone.intValue = kho.so("speedZoneB", 0)       // khóa mới từ 0.5.23: mặc định đổi sang cả xe
        kho.chuoi("bri").split(",").mapNotNull { it.toIntOrNull() }.forEachIndexed { i, v -> if (i < 3) bri[i] = v.coerceIn(0, 100) }
        on.value = kho.co("on", true)
        dayBri = kho.chuoi("dayBri").split(",").mapNotNull { it.toIntOrNull() }.let { if (it.size == 3) it.toIntArray() else null }
        // 02/01/2027 (chủ dự án): cài mới thì tự dịu đèn theo giờ mặt trời và màn hình chờ sau 60 giây bật sẵn; máy đang dùng giữ nguyên cài đặt đã lưu
        nightOn.value = kho.co("nightOn", true)
        nightMode.intValue = kho.so("nightMode", 0)
        nightFrom.intValue = kho.so("nightFrom", 18 * 60)
        nightTo.intValue = kho.so("nightTo", 6 * 60)
        nightBri.intValue = kho.so("nightBri", 30)
        idleOn.value = kho.co("idleOn", true)
        idleDelay.intValue = kho.so("idleDelay", 60).coerceIn(3, 120); limitOsm.value = kho.co("limitOsm", true)
        idleStyle.intValue = kho.so("idleStyle", 0)
        menuTop.value = kho.co("menuTop2", true)
        voiceReply.value = kho.co("voiceReply", true)
        z2Speed.intValue = kho.so("z2Speed", 5).coerceIn(1, 10)
        voiceQuiet.value = true
        lat = kho.chuoi("lat").toDoubleOrNull() ?: Double.NaN
        lon = kho.chuoi("lon").toDoubleOrNull() ?: Double.NaN
        Scenes.load(if (kho.coKhoa("scenes2")) kho.chuoi("scenes2") else null)
        L.init(); L.set(kho.so("lang", 0))
        Theme.mode.intValue = kho.so("themeMode2", 2).coerceIn(0, 2)
        Theme.accent.intValue = kho.so("themeAccent", 0).coerceIn(0, Theme.ACCENTS.size - 1)
        Theme.font.intValue = kho.so("themeFont2", 3).coerceIn(0, Theme.FONTS.size - 1)
        Theme.style.intValue = kho.so("themeStyle2", 3).coerceIn(0, Theme.STYLES.size - 1)
        // 1.4.104: chủ dự án duyệt giao diện "Kính neon 3D"; chuyển sang một lần, sau đó người dùng đổi lại được trong Cài đặt giao diện
        if (!kho.co("uiGlass1", false)) { Theme.style.intValue = Theme.GLASS; kho.ghi { dat("uiGlass1", true); dat("themeStyle2", Theme.GLASS) } }
        idleClock.intValue = kho.so("idleClock", 0).coerceIn(0, 5)
        idleBg.intValue = kho.so("idleBg", 0).coerceIn(0, 6)
        if (idleStyle.intValue == 3) { idleStyle.intValue = 1; idleBg.intValue = 6 }      // kiểu cũ "Ảnh của tôi" = bố cục Chỉ đồng hồ + hình nền ảnh
        Theme.corner.intValue = kho.so("themeCorner", 1).coerceIn(0, Theme.CORNERS.size - 1)
        Theme.fx.value = kho.co("themeFx2", true)        // mặc định TẮT "Giảm hiệu ứng" trên mọi máy (khóa mới từ 0.5.59, bỏ giá trị cũ do app tự đặt cho máy yếu)
        Theme.scale.intValue = kho.so("themeScale", 1).coerceIn(0, Theme.SCALES.size - 1)
        kho.chuoi("customs").split(",").mapNotNull { it.toIntOrNull() }.forEach { customs.add(it) }
        kho.chuoi("pins").split(",").mapNotNull { it.toIntOrNull() }.distinct().take(MAX_PINS).forEach { pins.add(it) }
        kho.chuoi("boxPos").split(",").mapNotNull { it.toIntOrNull() }.forEachIndexed { i, v -> if (i < boxPos.size) boxPos[i] = v }
        boxPosMac = (if (kho.coKhoa("boxPosMac")) kho.chuoi("boxPosMac") else savedMac).uppercase()      // bản cũ lưu chung: coi là của hộp nối gần nhất
        kho.chuoi("col").split(",").mapNotNull { it.toIntOrNull() }.forEachIndexed { i, v -> if (i < 3) col[i] = v and 0xFFFFFF }
        czone.intValue = kho.so("czone", 0).coerceIn(0, 2)
        Auto.z2.intValue = kho.so("autoZ2", 0).coerceIn(0, Auto.Z2_NAMES.size)
        Seqs.load(kho.chuoi("seqs"))
        Auto.khoiPhuc()
        X.loadSnaps(kho.chuoi("snaps"))
    }
    /** Bắt đầu làm việc với hộp đèn, sau [nap]. */
    fun chay(hop: HopDen) {
        ble = hop
        CarLive.start()                  // 1.4.224: đọc trạng thái xe ngầm khi hộp có firmware CAN báo được
        nightLoop.sau(0)
        Auto.resume()
        Demo.restore()
    }

    fun saveSettings() = kho.ghi {
        dat("invert2", invert.value); dat("speedZoneB", speedZone.intValue); dat("speedWarn", speedWarn.value)
        dat("camWarn", camWarn.value); dat("redCamWarn", redCamWarn.value); dat("banWarn", banWarn.value)
        dat("limitChgWarn", limitChgWarn.value); dat("camDist", camDist.intValue); dat("alertZone", alertZone.joinToString(","))
        dat("alertCol", alertCol.joinToString(",")); dat("drvOn", drvOn.value); dat("drvLech", drvLech.value); dat("drvYield", drvYield.value)
        dat("drvLostOff", drvLostOff.value); dat("drvAuto", drvAuto.value); dat("drvStyle", drvStyle.joinToString(","))
        dat("warnOn", warnOn.value); dat("turnStyle", turnStyle.intValue); dat("turnFlip", turnFlip.value)
        dat("turnDir", turnDir.intValue); dat("txTurnRev", txTurnRev.value); dat("turnFx", turnFx.intValue)
        dat("turnSpd", turnSpd.joinToString(",")); dat("alertDist", alertDist.intValue); dat("alertMaxSec", alertMaxSec.intValue)
        dat("on", on.value); dat("bri", bri.joinToString(",")); dat("dayBri", dayBri?.joinToString(",") ?: "")
        dat("nightOn", nightOn.value); dat("nightMode", nightMode.intValue); dat("nightFrom", nightFrom.intValue)
        dat("nightTo", nightTo.intValue); dat("nightBri", nightBri.intValue); dat("idleOn", idleOn.value)
        dat("idleDelay", idleDelay.intValue); dat("limitOsm", limitOsm.value); dat("idleStyle", idleStyle.intValue)
        dat("idleClock", idleClock.intValue); dat("idleBg", idleBg.intValue); dat("menuTop2", menuTop.value)
        dat("voiceReply", voiceReply.value); dat("z2Speed", z2Speed.intValue); dat("voiceQuiet", voiceQuiet.value)
        dat("scenes2", Scenes.dump()); dat("lang", L.cur.intValue); dat("themeMode2", Theme.mode.intValue)
        dat("themeAccent", Theme.accent.intValue); dat("themeFont2", Theme.font.intValue); dat("themeScale", Theme.scale.intValue)
        dat("themeStyle2", Theme.style.intValue); dat("themeCorner", Theme.corner.intValue); dat("themeFx2", Theme.fx.value)
        dat("customs", customs.joinToString(",")); dat("pins", pins.joinToString(",")); dat("boxPos", boxPos.joinToString(","))
        dat("boxPosMac", boxPosMac); dat("autoZ2", Auto.z2.intValue); dat("seqs", Seqs.dump())
        if (boxPosMac.isNotEmpty()) dat("boxPos_$boxPosMac", boxPos.joinToString(","))
        Cong.luuThem(this)
    }

    fun addDev(d: Dev) {
        val i = devices.indexOfFirst { it.mac == d.mac }
        if (i >= 0) devices[i] = d else devices.add(d)
    }

    fun autoConnect() {
        // lần trước đang điều khiển một nhóm: nối lại cả nhóm
        if (!userOff && !connected.value && !ble.busy && ble.ready && Cong.noiNhom()) return
        val m = savedMac
        try { if (!userOff && m.isNotEmpty() && !connected.value && !ble.busy && ble.ready) ble.connect(m) } catch (_: Exception) {}
    }

    fun onConnected() {}

    // ---------- nhận từ hộp ----------
    /** Chỉ lấy màu và chế độ từ hộp trong vài giây sau khi kết nối (để app hiện đúng cái hộp đang chạy); ngoài lúc đó bỏ qua để không đè lên thao tác của người dùng. */
    @Volatile var syncUntil = 0L
    private fun syncing() = gio() < syncUntil && !Auto.running() && alertKind.intValue == 0

    /** Trả lời 7C 01: cờ (08 = đồng nhất) + màu khu 1 + màu khu 2. */
    fun onColor(flag: Int, c1: Int, c2: Int) {
        if (!syncing()) return
        fun fix(c: Int) = if (invert.value) c xor 0xFFFFFF else c
        fun dark(c: Int) = ((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255) <= 3      // 00 00 00 / 01 01 01 = tắt, không lấy làm màu
        if (flag and 0x08 != 0) { if (!dark(c1)) { col[0] = fix(c1); czone.intValue = 0 } }
        else {
            if (!dark(c1)) col[1] = fix(c1)
            if (!dark(c2)) col[2] = fix(c2)
            if (czone.intValue == 0) czone.intValue = 1
        }
    }

    /** Trả lời 7C 02: (độ nhạy << 4 | mode1) | id hiệu ứng | kiểu con | tốc độ. */
    fun onEffect(b1: Int, id: Int, param: Int, spd: Int) {
        m1 = b1 and 0x0F
        // kiểu vùng 2 của app không đụng tới chế độ của hộp nên vẫn lấy chế độ từ hộp; chỉ bỏ qua khi app đang chạy chế độ tự tạo cả xe
        if (Auto.main.intValue != 0 || alertKind.intValue != 0 || Cong.dangMoPhong()) return
        // Sau mấy giây đầu lúc kết nối vẫn nhận chế độ hộp báo về (đổi bằng giọng nói của hộp, điều khiển khác): đồng bộ chiều hộp -> app.
        // Bỏ qua trong 2,5 giây sau khi app tự gửi lệnh màu / hiệu ứng, để không đè thao tác trên app và không bắt nhầm hiệu ứng báo rẽ.
        val late = gio() >= syncUntil
        if (late && gio() - ble.ownFxMs < 2500) return
        val e = Effects.byId(id) ?: return
        if (id >= 100) return
        if (late && mode.intValue != id) sceneSel.intValue = -1
        mode.intValue = id
        if (e.subs.isNotEmpty()) sub[id] = (param - e.base).coerceIn(0, e.subs.size - 1)
        if (spd in 1..10) speed.intValue = spd
        sens.intValue = (b1 shr 4) and 7
    }

    fun onBright(flag: Int, b1: Int, b2: Int) {
        if (alertKind.intValue != 0) return                   // đang cảnh báo: hộp đang ở mức sáng tạm (cao hơn một nấc), không lấy làm mức người dùng đặt
        on.value = (flag and 0x40) != 0
        if ((flag and 0x08) != 0) { val v = b1.coerceIn(0, 100); bri[0] = v; bri[1] = v; bri[2] = v }   // đồng nhất = cả hai khu cùng mức
        else { bri[1] = b1.coerceIn(0, 100); bri[2] = b2.coerceIn(0, 100) }
    }

    /** Số giá trị hộp trả về ở khối 06; ghi lại đúng chừng đó (app SK Ambient Light gửi 6: táp lô giữa, trước T, trước P, sau T, sau P, đồng hồ). */
    private var ledN = 6
    // 1.4.263: khối 06 (số LED) và 08 (chào mừng) ghi cả khối. Chưa nhận được khối đó từ hộp trong lần nối này thì không ghi,
    // nếu không số mặc định trong app (50 bóng, tốc độ 0) đè lên cài đặt thợ đã làm. Chế độ Demo không có hộp nên không chặn.
    @Volatile var got06 = false
    @Volatile var got08 = false
    private fun blockRead(got: Boolean, q: Int): Boolean {
        if (got || Demo.on.value || !connected.value) return true
        ble.send(Protocol.query(q))
        Notice.show(L.tr("Chưa đọc được cài đặt từ hộp. Kiểm tra kết nối rồi thử lại."))
        return false
    }
    fun onLeds(v: IntArray) {
        got06 = true
        ledN = v.size.coerceIn(6, 16)
        for (i in v.indices) if (i < 16) ledRaw[i] = v[i]
        for (s in 0 until 6) leds[s] = ledRaw[ledIdx[s]]
    }

    fun on08(data1: Int, mid: Int, data3: Int) {
        got08 = true
        for (s in 0 until 6) wDir[s] = (data1 shr dirBit[s]) and 1 == 1
        wSpeed.intValue = (mid shr 3) and 3
        wStart.intValue = mid and 7
        w08d3 = data3
    }

    fun onFactory(b1: Int, b2: Int) {
        fac = intArrayOf(b1, b2)
        z2.intValue = ((b1 shr 3) and 3).coerceAtMost(2)
    }

    /** Đổi cách gửi màu rồi gửi lại màu đang đặt để thấy ngay. */
    fun setInvert(v: Boolean) {
        if (v == invert.value) return
        invert.value = v
        saveSettings()
        try { if (connected.value && mode.intValue == 0 && !Auto.running()) ble.send(colorFrame(), 2) } catch (e: Exception) {}
    }

    // ---------- đèn ----------
    fun setPower(v: Boolean) {
        if (txt.value && connected.value) { on.value = v; Tx.power(v); return }
        on.value = v                                          // chế độ tự tạo tự nghỉ khi tắt và chạy lại khi bật (xem Auto.step)
        if (v) sendBright() else ble.send(Protocol.bright(false, true, 100, 100), 1, true)
        saveSettings()
    }

    fun sendBright() {
        val f = if (zone.intValue == 0) Protocol.bright(on.value, true, bri[0], bri[0])
        else Protocol.bright(on.value, false, bri[1], bri[2])
        ble.send(f, 1, true)
    }

    fun setBright(v: Int) {
        if (zone.intValue == 0) { bri[0] = v; bri[1] = v; bri[2] = v } else bri[zone.intValue] = v   // đồng nhất ghi nhớ cho cả khu 1, khu 2
        on.value = true; sceneSel.intValue = -1
        sendBright(); saveSettings()
    }
    fun setZoneSel(z: Int) { zone.intValue = z; sendBright() }

    fun colorFrame(): ByteArray =
        if (czone.intValue == 0) Protocol.color(true, col[0], col[0], invert.value)
        else Protocol.color(false, col[1], col[2], invert.value)

    fun setColor(rgb: Int) {
        if (txt.value && connected.value) { Tx.color(rgb); return }      // hộp ATW / RCH: lệnh màu riêng (Tx.kt)
        // chế độ tự tạo cả xe không dùng màu gốc (cầu vồng, lửa…): chọn màu là rời chế độ đó. Kiểu vùng 2 của app thì chạy tiếp.
        if (Auto.main.intValue != 0 && !Auto.usesBase()) { Auto.leave(); if (mode.intValue >= 100) mode.intValue = 0 }
        // chế độ chạy đuổi của hộp: chọn màu là về Đơn sắc, cả xe một màu đã chọn
        var wasFx = false
        if (mode.intValue in intArrayOf(52, 6, 10, 12, 13)) { mode.intValue = 0; czone.intValue = 0; sendEffect(); wasFx = true }
        // các hiệu ứng khác của hộp (1..99): hộp chỉ cho khu vực 2 nhận màu, khu vực 1 vẫn chạy hiệu ứng. Đang chọn "Đồng nhất" hoặc "Khu vực 1"
        // mà chọn màu thì về Đơn sắc để màu lên đúng chỗ đã chọn; đang chọn "Khu vực 2" thì giữ hiệu ứng, chỉ đổi màu khu vực 2 như cũ.
        else if (mode.intValue in 1..99 && czone.intValue != 2) { mode.intValue = 0; sendEffect(); wasFx = true }
        col[czone.intValue] = rgb
        on.value = true; sceneSel.intValue = -1
        saveColSoon()
        if (!Auto.running()) ble.send(colorFrame(), 2, true)      // đang có chế độ / kiểu vùng 2 của app thì nhịp kế tiếp tự gửi màu mới
        if (wasFx) {
            // gửi lại lệnh về Đơn sắc một lần nữa rồi mới gửi lại màu, phòng khi hộp bỏ sót khung đầu
            henGio.sau(250) { try { if (connected.value && mode.intValue == 0 && !Auto.running() && alertKind.intValue == 0) ble.send(Protocol.effect(sens.intValue, m1, 0, 0, speed.intValue), 3, true) } catch (_: Exception) {} }
            resendColorSoon()
        }
    }

    /** Gửi lại màu đang đặt sau 0,35 và 0,9 giây: vừa đổi hộp về Đơn sắc mà gửi màu ngay thì hộp có thể bỏ qua khung màu đầu (phỏng đoán, chưa kiểm chứng). */
    fun resendColorSoon() {
        for (d in longArrayOf(350, 900)) henGio.sau(d) {
            try { if (connected.value && mode.intValue == 0 && !Auto.running() && alertKind.intValue == 0) ble.send(colorFrame(), 2, true) } catch (_: Exception) {}
        }
    }

    private val saveCol = Viec { kho.ghi { dat("col", col.joinToString(",")); dat("czone", czone.intValue) } }
    /** Nhớ màu đang chọn (ghi sau nửa giây để kéo bánh xe màu không ghi liên tục). */
    internal fun saveColSoon() { saveCol.sau(500) }

    fun setColorZone(z: Int) { czone.intValue = z; saveColSoon(); if (!Auto.running()) ble.send(colorFrame(), 2, true) }

    fun addCustom() {
        val c = col[czone.intValue]
        if (customs.size >= 8 || customs.contains(c)) return
        customs.add(c); saveSettings()
    }

    fun removeCustom(c: Int) { customs.remove(c); saveSettings() }

    fun sendEffect() {
        if (mode.intValue >= 100) { Auto.startMain(mode.intValue); return }
        Auto.leave()
        val e = Effects.byId(mode.intValue)
        val param = if (e != null && e.subs.isNotEmpty()) e.base + sub[e.id] else 0
        ble.send(Protocol.effect(sens.intValue, m1, mode.intValue, param, speed.intValue), 3, true)
    }

    /** Chạy một chế độ do app tự điều khiển theo id (dùng cho chuỗi màu tự đặt). */
    fun pickAuto(id: Int) { mode.intValue = id; on.value = true; sceneSel.intValue = -1; sendEffect() }
    fun pickEffect(e: Effect) { mode.intValue = e.id; on.value = true; sceneSel.intValue = -1; sendEffect() }
    fun pickSub(e: Effect, i: Int) { sub[e.id] = i; sceneSel.intValue = -1; sendEffect() }

    // ---------- bối cảnh ----------
    /** Cài đặt đang dùng, đóng gói thành một bối cảnh tự tạo. */
    fun currentScene(name: String): Scene {
        val uni = czone.intValue == 0
        val m = mode.intValue
        return Scene(name, uni, if (uni) col[0] else col[1], if (uni) col[0] else col[2], m, if (m in sub.indices) sub[m] else 0,
            speed.intValue, if (Night.active) (dayBri?.get(zone.intValue) ?: bri[zone.intValue]) else bri[zone.intValue], z2.intValue)
    }

    fun applyScene(sc: Scene) {
        on.value = true
        if (sc.uni) { col[0] = sc.c1; czone.intValue = 0 } else { col[1] = sc.c1; col[2] = sc.c2; if (czone.intValue == 0) czone.intValue = 1 }
        mode.intValue = sc.mode
        if (sc.mode in sub.indices) sub[sc.mode] = sc.sub
        speed.intValue = sc.speed
        if (sc.z2 != 0) Auto.clearZ2(false)                    // bối cảnh dùng kiểu vùng 2 của hộp: bỏ kiểu của app
        if (sc.z2 != z2.intValue && Auto.z2.intValue == 0) setZ2(sc.z2)      // chưa đọc được khối 0D thì bỏ qua, giữ nguyên chế độ vùng 2 của hộp
        val b = if (Night.active) minOf(sc.bri, nightBri.intValue) else sc.bri       // ban đêm không sáng quá mức ban đêm
        for (i in 0..2) bri[i] = b
        sendBright()
        ble.send(colorFrame(), 2, true)
        sendEffect()
        saveColSoon(); saveSettings()
    }

    // ---------- khi lái xe ----------
    fun setPlace(la: Double, lo: Double) {
        val first = lat.isNaN()
        if (!first && abs(la - lat) < 0.2 && abs(lo - lon) < 0.2) return     // chỉ lưu lại khi đi xa hẳn
        lat = la; lon = lo; placeVer.intValue++
        kho.ghi { dat("lat", la.toString()); dat("lon", lo.toString()) }
    }

    // chế độ tự tạo (id >= 100) đọc tốc độ trực tiếp, không cần gửi lại lệnh hiệu ứng
    fun setSpeed(v: Int) { if (v != speed.intValue) { speed.intValue = v; if (mode.intValue < 100) sendEffect() else Auto.nho() } }
    fun setSens(v: Int) { if (v != sens.intValue) { sens.intValue = v; if (mode.intValue < 100) sendEffect() else Auto.nho() } }

    /** Chế độ màu vùng 2: đọc-sửa-ghi khối 0D, chỉ đổi bit 3-4 của b1. Trả về false nếu chưa đọc được khối từ hộp (không gửi mò). */
    fun setZ2(v: Int): Boolean {
        val f = fac ?: return false
        val b1 = (f[0] and 0x18.inv()) or ((v and 3) shl 3)
        fac = intArrayOf(b1, f[1])
        z2.intValue = v
        ble.send(Protocol.factory(b1, f[1]), 22, true)
        return true
    }

    // ---------- chào mừng ----------
    fun blkBit(i: Int, mask: Int): Boolean = (blk?.get(i) ?: 0) and mask != 0

    /** Trả về false nếu chưa đọc được khối cài đặt từ hộp (không gửi mò). */
    fun setBlk(i: Int, mask: Int, value: Int): Boolean = setBlkNhieu(listOf(Triple(i, mask, value)))

    /** Ghi nhiều bit ở nhiều byte của khối 05 trong một lần gửi (ví dụ bật điểm mù kèm xi nhan). */
    fun setBlkNhieu(cac: List<Triple<Int, Int, Int>>): Boolean {
        val b = blk?.copyOf() ?: return false
        for ((i, mask, value) in cac) b[i] = (b[i] and mask.inv()) or (value and mask)
        blk = b; blkVer.intValue++
        if (Demo.on.value) return true      // 1.4.266: demo không có hộp để hỏi lại
        ble.send(Protocol.block05(b), 10, true)
        // hộp chỉ nhận ghi khi xe đang bật ACC; xe tắt máy thì bỏ qua và báo lại giá trị cũ (công tắc tự nhảy về). Đọc lại và báo cho người dùng biết.
        blkChk = cac; blkCheck.huy()
        henGio.sau(1000) { ble.send(Protocol.query(0x05)); blkCheck.sau(900) }
        return true
    }
    /** 23/12/2026: bỏ tính năng chào khi mở khóa. Hộp MG5 còn bật (khối 05 b4 bit 5) thì chuyển sang chào khi mở cửa lái (bit 3).
     *  Hộp chỉ nhận ghi khi ACC bật nên thử lại mỗi 20 giây khi hộp trả lời, tối đa 10 lần mỗi lần nối; không báo lỗi vì người dùng không bấm gì. */
    fun boChaoMoKhoa() {
        val b = blk?.copyOf() ?: return
        val now = gio()
        if (!connected.value || !X.unlockWelcome || b[3] and 0x20 == 0 || Cong.dangNap() || moKhoaLan >= 10 || now - moKhoaLuc < 20_000) return
        moKhoaLan++; moKhoaLuc = now
        b[3] = (b[3] and 0x28.inv()) or 0x08
        ble.send(Protocol.block05(b), 10, true)      // không đổi blk trước: đọc lại từ hộp mới biết hộp đã nhận
        henGio.sau(1000) { if (connected.value) ble.send(Protocol.query(0x05)) }
    }
    var moKhoaLan = 0
    private var moKhoaLuc = 0L
    private var blkChk: List<Triple<Int, Int, Int>> = emptyList()
    private val blkCheck: Viec = Viec { kiemBlk() }
    private fun kiemBlk() {
        val cur = blk ?: return
        if (blkChk.any { (i, m, v) -> (cur[i] and m) != (v and m) })
            Notice.show(L.tr("Hộp chưa nhận cài đặt này (thường do xe đang tắt máy). Bật ACC hoặc nổ máy rồi thử lại."))
    }

    private fun send08() {
        var d1 = 0
        for (s in 0 until 6) if (wDir[s]) d1 = d1 or (1 shl dirBit[s])
        ble.send(Protocol.block08(d1, wSpeed.intValue, wStart.intValue, w08d3), 21, true)
        // đọc lại khối 08 sau khi ghi: màn hình hiện đúng tốc độ / vị trí hộp đang giữ, không chỉ số vừa bấm
        reread08.sau(1200)
    }
    private val reread08 = Viec { if (connected.value) ble.send(Protocol.query(0x08)) }

    fun setWSpeed(v: Int) { if (!blockRead(got08, 0x08)) return; wSpeed.intValue = v; send08() }
    fun setWStart(code: Int) { if (!blockRead(got08, 0x08)) return; wStart.intValue = code; send08() }
    fun setWDir(seg: Int, right: Boolean) { if (!blockRead(got08, 0x08)) return; wDir[seg] = right; send08() }

    fun setLed(seg: Int, v: Int) {
        if (!blockRead(got06, 0x06)) return
        val n = v.coerceIn(1, 200)
        leds[seg] = n; ledRaw[ledIdx[seg]] = n
        ble.send(Protocol.leds(ledRaw.copyOf(ledN)), 20, true)      // 1.4.174: trước đây luôn gửi 16 giá trị
    }

    /** 1.4.263: hộp mà sơ đồ ghép cửa [boxPos] đang thuộc về (chữ hoa). Nối hộp khác thì đổi sang sơ đồ của hộp đó, xem Upg.doorMap. */
    private var boxPosMac = ""
    fun loadBoxPos(mac: String) {
        val m = mac.uppercase()
        val v = Upg.doorMap(if (kho.coKhoa("boxPos_$m")) kho.chuoi("boxPos_$m") else null, boxPos.joinToString(","), m == boxPosMac)
        if (m == boxPosMac && kho.coKhoa("boxPos_$m")) return
        val p = v.split(",").mapNotNull { it.toIntOrNull() }
        for (i in boxPos.indices) boxPos[i] = p.getOrElse(i) { -1 }
        pickBox.intValue = 0; boxPosMac = m
        kho.ghi { dat("boxPos", boxPos.joinToString(",")); dat("boxPosMac", m); dat("boxPos_$m", boxPos.joinToString(",")) }
    }

    /** Chạm hộp phụ: hộp đó nháy để biết đang gắn ở cửa nào. */
    fun flashBox(n: Int) {
        if (pickBox.intValue == n) { stopFlash(); return }
        stopFlash()
        pickBox.intValue = n
        ble.send(Protocol.door(n, 0))
    }

    /**
     * 15/12/2026 (anh Sơn báo): chạm hộp phụ cho nháy rồi rời trang / bỏ chọn mà không gán cửa thì hộp cứ nháy học cửa,
     * không chạy theo chế độ đèn. Lệnh nháy (04, mã 0) đưa hộp vào chế độ học; chỉ lệnh gán vị trí mới đưa hộp ra.
     * Nên bỏ chọn / đổi hộp / rời trang thì gửi lại vị trí cũ: đã gán trong app thì đúng vị trí đó, "Khác" = 0,
     * chưa biết ("Theo hộp") thì gán mặc định hộp n = vị trí n (CHƯA kiểm thứ tự mặc định của hộp).
     */
    fun stopFlash() {
        val n = pickBox.intValue
        if (n == 0) return
        pickBox.intValue = 0
        val p = boxPos[n - 1]
        ble.send(Protocol.door(n, when { p >= 2 -> p - 1; p == 0 -> 0; else -> n }))
    }

    /** Gán hộp đang nháy vào đoạn [seg] (2..7), hoặc 0 = Khác. Mã vị trí gửi đi: trước trái 1, trước phải 2, sau trái 3, sau phải 4, đuôi trái 5, đuôi phải 6 (5, 6 chưa kiểm chứng). */
    fun assignBox(seg: Int) {
        val n = pickBox.intValue
        if (n == 0) return
        if (seg >= 2) for (i in boxPos.indices) if (boxPos[i] == seg) boxPos[i] = -1
        boxPos[n - 1] = seg
        pickBox.intValue = 0
        ble.send(Protocol.door(n, if (seg >= 2) seg - 1 else 0))      // "Khác" = mã 0, đúng như app gốc
        saveSettings()
    }

    /** Giữ lâu một hộp phụ: đưa hộp đó về "Khác" (không gắn ở cửa nào). */
    fun unassignBox(n: Int) {
        boxPos[n - 1] = 0
        pickBox.intValue = 0
        ble.send(Protocol.door(n, 0))
        saveSettings()
    }

    fun resetDoors() {
        for (i in boxPos.indices) boxPos[i] = -1
        pickBox.intValue = 0
        ble.send(Protocol.doorReset())
        saveSettings()
    }

    /**
     * Cảnh báo rẽ kiểu "đèn chạy" tạm đổi hướng chạy (khối 07) của hộp. Ghi lại giá trị gốc vào máy để nếu app bị tắt giữa chừng,
     * lần kết nối sau vẫn trả lại được. [p] = null: đã trả xong.
     */
    fun saveSnaps(text: String) = kho.ghi { dat("snaps", text) }
    // 1.4.263: nhớ kèm địa chỉ hộp, để không trả nhầm sang hộp khác
    fun holdP07(p: IntArray?) = kho.ghi { dat("p07Hold", p?.let { savedMac + "|" + it.joinToString(",") } ?: "") }
    /** Gọi sau khi kết nối: còn giá trị gốc chưa trả thì trả lại cho hộp. */
    fun restoreP07() {
        val v = p07Held(kho.chuoi("p07Hold"), savedMac) ?: return      // 1.4.263: nối hộp khác thì không ghi, giữ lại chờ đúng hộp
        ble.send(Protocol.block07(v[0], v[1], v[2]), 23)
        holdP07(null)
    }

    /** Lệnh giọng nói "đổi hướng": đảo hướng ánh sáng chạy của mọi đoạn (khối 07, đọc-sửa-ghi; byte giữa giữ nguyên). */
    fun flipDir(): Boolean {
        val p = p07 ?: run { ble.send(Protocol.query(0x07)); return false }
        val n = intArrayOf(p[0] xor 0xFF, p[1], p[2] xor 0xFF)
        p07 = n
        ble.send(Protocol.block07(n[0], n[1], n[2]), 23, true)
        return true
    }

    fun refreshBlocks() { for (q in intArrayOf(0x00, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0D)) ble.send(Protocol.query(q)) }
}

/** Giá trị khối 07 đang giữ hộ, nếu thuộc về hộp [mac]. Tách riêng để kiểm thử được (P07Test). */
internal fun p07Held(stored: String, mac: String): IntArray? {
    val i = stored.indexOf('|')
    if (i >= 0 && !stored.substring(0, i).equals(mac, ignoreCase = true)) return null
    val v = stored.substring(i + 1).split(",").mapNotNull { it.trim().toIntOrNull() }
    return if (v.size == 3) v.toIntArray() else null
}
