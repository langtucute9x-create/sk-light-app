package vn.sklight.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*

/** Trạng thái chung của app + các hành động gửi lệnh tới hộp đèn. */
object S {
    const val VER = BuildConfig.VERSION_NAME          // 1.4.250: lấy từ versionName, trước gõ tay nên bản 1.4.247–249 vẫn hiện 1.4.246
    private var inited = false
    lateinit var app: Context
    lateinit var ble: BleLed
    private lateinit var sp: SharedPreferences
    fun scenesV2() = sp.getBoolean("scenesV2", false)
    fun markScenesV2() { sp.edit().putBoolean("scenesV2", true).apply() }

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
    val devices = mutableStateListOf<Dev>()
    var savedMac: String
        get() = sp.getString("mac", "") ?: ""
        set(v) { sp.edit().putString("mac", v).apply() }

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
    var ttsVoice: String                                  // giọng đọc tiếng Việt đã chọn bằng lệnh "đổi giọng nói"
        get() = sp.getString("ttsVoice", "") ?: ""
        set(v) { sp.edit().putString("ttsVoice", v).apply() }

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
    val navDump = mutableStateListOf<String>()            // thông báo thô đủ các trường (kênh, loại, extras) của app dẫn đường, mới nhất ở đầu
    val limitNote = mutableStateOf("")                    // lần tra OpenStreetMap gần nhất: kết quả hoặc lỗi (để kiểm tra)
    val navLog = mutableStateListOf<String>()             // thông báo thô của app dẫn đường, mới nhất ở đầu
    val speedZone = mutableIntStateOf(0)                  // quá tốc độ: khu nào nháy đỏ (0 = cả xe, 1, 2). Mặc định cả xe.
    val camWarn = mutableStateOf(false)                   // báo camera phạt nguội / AI / đo tốc độ
    val redCamWarn = mutableStateOf(false)                // báo camera vượt đèn đỏ
    val banWarn = mutableStateOf(false)                   // báo biển cấm (cấm vượt...)
    val limitChgWarn = mutableStateOf(false)              // báo giới hạn tốc độ giảm mạnh
    val alertCol = mutableStateListOf(0, 0, 0, 2, 1, 2, 0, 0, 2, 0)   // màu đèn cảnh báo theo loại (chỉ số trong AlertBridge.PAL): 3 quá tốc độ, 4 camera, 5 camera đèn đỏ, 6 biển cấm, 7 giới hạn giảm
    val drvOn = mutableStateOf(false)                     // SK Driver (app cảnh báo khoảng cách): nháy đèn khi nhận mức Gần / Quá gần. Loại cảnh báo 8 = quá gần, 9 = gần
    val drvYield = mutableStateOf(true)                   // đang báo rẽ thì mức Gần chờ (Quá gần vẫn chen vào)
    val drvAuto = mutableStateOf(false)                   // mở SK Light thì tự mở SK Driver (máy đã cài SK Driver); mỗi lần mở app chỉ gọi một lần
    val drvLostOff = mutableStateOf(true)                 // mất tín hiệu SK Driver 3 giây thì trả đèn về (tắt: giữ cảnh báo cuối tối đa 30 giây)
    val drvStyle = mutableStateListOf(0, 0)               // kiểu nháy của loại 8, 9: 0 chớp, 1 thở
    val alertZone = mutableStateListOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)  // khu nháy riêng từng loại cảnh báo (3..7): 0 = cả xe, 1 = khu vực 1, 2 = khu vực 2
    val camDist = mutableIntStateOf(300)                  // báo camera khi còn tới (m)
    val speedWarn = mutableStateOf(false)                 // nháy đỏ khi quá tốc độ
    val floatSize = mutableIntStateOf(150)                // kích thước nút nổi, % (50–250)
    val idleDelay = mutableIntStateOf(10)                 // số giây không chạm trước khi vào màn hình chờ
    val limitOsm = mutableStateOf(true)                   // tra giới hạn tốc độ theo vị trí (dữ liệu OpenStreetMap, cần mạng)
    val speedLimit = mutableIntStateOf(0)                 // giới hạn tốc độ đọc được (km/h), 0 = chưa biết
    val limitNoData = mutableStateOf(false)               // đã tra bản đồ mở nhưng đoạn đang đi chưa có giới hạn (hiện chữ thay vì để trống)
    val appSpeed = mutableIntStateOf(-1)                  // tốc độ xe đọc từ app dẫn đường, -1 = chưa biết
    /** Hộp dùng chung (tên có CTH): không có chọn mẫu xe, chức năng gốc, dữ liệu CAN. Chế độ nghiên cứu bật thì hiện hết. */
    fun commonBox() = !dev.value && devName.value.contains("CTH", ignoreCase = true)
    val dev = mutableStateOf(false)                       // chế độ kỹ thuật: hiện mục đang thử (Chức năng gốc xe) và công cụ kiểm tra
    val screenAuto = mutableStateOf(true)                 // tự đọc màn hình app bản đồ
    val arrowThumb = mutableStateOf<android.graphics.Bitmap?>(null)  // hình mũi tên rẽ app cắt từ màn hình Vietmap (để kiểm tra)
    val signThumb = mutableStateOf<android.graphics.Bitmap?>(null)   // ảnh cắt biển tốc độ app đang đọc (để kiểm tra)
    val ocrNote = mutableStateOf("")                      // kết quả đọc biển tốc độ gần nhất (để kiểm tra)
    val screenInfo = mutableStateOf("")                   // kết quả đọc gần nhất, để kiểm tra
    val screenOn = mutableStateOf(false)                  // đang đọc chữ trên màn hình (tự tắt sau 5 phút)
    @Volatile var screenUntil = 0L
    val screenPkg = mutableStateOf("")                    // app đang hiện trên màn hình lần đọc gần nhất
    val screenLines = mutableStateListOf<String>()        // chữ đọc được, để kiểm tra
    val signSeen = mutableStateOf("")                     // con số km/h thấy trong thông báo (nếu có)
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
    /** Máy đang dùng: 0 chưa chọn (giữ cách cũ: chạy nền), 1 điện thoại (chỉ nối khi mở app), 2 màn hình xe / Android box (chạy nền). */
    /** Máy là màn hình xe / Android box (không có pin, hoặc Android khai là thiết bị ô tô): app tự luôn chạy nền, không cần công tắc. */
    val isCar = mutableStateOf(false)
    fun bgAlways() = isCar.value || alwaysBg.value || GhiXe.on      // đang ghi lịch sử xe: giữ kết nối cả khi vuốt tắt app
    private fun detectCar(c: Context) {
        try {
            val b = c.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val noBattery = b != null && KhoiDong.khongCoPin(b.getBooleanExtra(android.os.BatteryManager.EXTRA_PRESENT, true), b.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, -1))
            isCar.value = noBattery                          // chủ dự án chốt 27/11: chỉ nhận theo pin (máy không có pin = màn hình xe / Android box), không chọn tay
        } catch (_: Exception) {}
    }
    val z2Speed = mutableIntStateOf(5)                      // tốc độ riêng của kiểu khu vực 2 do app chạy (Màu thở, Màu chớp, Màu cầu vồng), 1..10
    val alwaysBg = mutableStateOf(false)                    // luôn chạy nền (màn hình xe / Android box); tắt thì mất kết nối hộp quá 1 phút là dừng chạy nền
    val autoOpen = mutableStateOf(false)                  // tự mở giao diện app khi máy khởi động / khi nối lại hộp sau lúc xe tắt máy (cần quyền Hiện trên ứng dụng khác)
    /** Đang chuyển sang hộp / nhóm khác: không đọc lời tạm biệt, lời chào, "đã kết nối", "mất kết nối" (chủ dự án yêu cầu 29/11/2026). */
    /** Thu gọn phần cài đặt cảnh báo ở trang Dẫn đường / Khoảng cách (nhớ lựa chọn). */
    val alertsFold = mutableStateOf(false)
    val drvFold = mutableStateOf(false)
    fun setFold(drv: Boolean, v: Boolean) { (if (drv) drvFold else alertsFold).value = v; try { sp.edit().putBoolean(if (drv) "drvFold" else "alertsFold", v).apply() } catch (_: Exception) {} }
    @Volatile var quietUntil = 0L
    fun quiet() = System.currentTimeMillis() < quietUntil
    fun switching() { if (connected.value || ble.busy) quietUntil = System.currentTimeMillis() + 20000L }
    var lostAt = 0L                                       // lúc mất kết nối hộp gần nhất (0 = chưa mất lần nào từ khi app chạy)
    private var autoOpenedAt = 0L
    /** Tự đưa giao diện app lên màn hình. Android 10 trở lên chỉ cho app nền làm việc này khi có quyền Hiện trên ứng dụng khác. Chưa thử trên xe thật. */
    fun openUi(c: Context, force: Boolean = false) {
        if (!autoOpen.value || appVisible) return
        val now = System.currentTimeMillis()
        if (!force && now - autoOpenedAt < 20000) return
        try {
            if (!android.provider.Settings.canDrawOverlays(c)) return
            val i = c.packageManager.getLaunchIntentForPackage(c.packageName) ?: return
            autoOpenedAt = now
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        } catch (_: Exception) {}
    }
    val autoBoot = mutableStateOf(true)                   // tự kết nối khi khởi động máy
    val nightOn = mutableStateOf(false)                   // tự dịu đèn ban đêm
    val nightMode = mutableIntStateOf(0)                  // 0 theo giờ mặt trời, 1 theo giờ tự đặt
    val nightFrom = mutableIntStateOf(18 * 60)            // phút tính từ 0 giờ
    val nightTo = mutableIntStateOf(6 * 60)
    val nightBri = mutableIntStateOf(30)
    var dayBri: IntArray? = null                          // độ sáng ban ngày đang được giữ lại trong lúc dịu đèn
    val idleOn = mutableStateOf(false)                    // tự mở màn hình chờ khi xe chạy
    val idleStyle = mutableIntStateOf(0)                  // 0 đồng hồ + tốc độ, 1 chỉ đồng hồ, 2 tốc độ lớn, 3 ảnh của tôi
    val idlePhotoVer = mutableIntStateOf(0)
    val idleShow = mutableStateOf(false)
    val idleClock = mutableIntStateOf(0)                  // kiểu đồng hồ số trên màn hình chờ (IDLE_CLOCKS)
    val idleBg = mutableIntStateOf(0)                     // hình nền màn hình chờ (IDLE_BGS)
    val goTab = mutableIntStateOf(-1)                     // yêu cầu chuyển trang từ lệnh giọng nói: 0 Đèn, 1 Chào mừng, 2 Dẫn đường, 3 Cài đặt; -1 = không
    var splashDone = false                                // màn mở app (logo neon) đã hiện trong lần chạy này
    val floatMascot = mutableIntStateOf(4)                // nhân vật trên nút nổi: 0 = logo SK, 1..5 = Mascot.IDS
    val floatStyle = mutableIntStateOf(5)                 // kiểu nút nổi + màn hình nổi (FloatButton.STYLES)
    val pickNow = mutableStateOf(false)                  // yêu cầu mở hộp chọn hộp đèn (từ thẻ mất kết nối)
    val menuTop = mutableStateOf(true)                    // màn ngang: menu nằm trên (true) hay cột bên trái (false)
    val micKey = mutableIntStateOf(0)                     // mã phím vô lăng / phím trên màn hình xe dùng để mở mic (0 = tắt)
    val keyLast = mutableStateOf("")                          // 1.4.206: phím vừa nhận được qua Hỗ trợ tiếp cận (hiện ở trang Trợ lý để dò lỗi)
    val micLearn = mutableStateOf(false)                      // đang chờ người dùng bấm phím để học
    var pendingMic = false                                // bấm mic ở màn hình nổi: mở app rồi nghe ngay
    val floatOn = mutableStateOf(false)                   // nút nổi trên ứng dụng khác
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
    fun dialSpeed(): Int = CarLive.speedNow() ?: if (System.currentTimeMillis() - gpsAt < 5000) Math.round(speedKmh.floatValue) else -1
    fun gpsSpeed(): Int = if (System.currentTimeMillis() - gpsAt < 5000) Math.round(speedKmh.floatValue) else 0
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
    val main = Handler(Looper.getMainLooper())
    val subPage = mutableIntStateOf(0)                    // trang con trong Cài đặt: 0 không, 1 Cài đặt giao diện, 2 Cài đặt ngôn ngữ, 3 Thử chế độ tự tạo, 4 Giọng nói AI
    private val nightLoop = object : Runnable {
        override fun run() {
            try { Theme.nightNow.value = Night.isNightNow(); Night.tick() } catch (_: Exception) {}
            main.postDelayed(this, 30000)
        }
    }

    fun init(c: Context) {
        if (inited) return
        inited = true
        app = c.applicationContext
        Crash.install(app)
        Act.init(app)
        Group.init(app)
        CarLive.start()                  // 1.4.224: đọc trạng thái xe ngầm khi hộp có firmware CAN báo được
        detectCar(app)
        sp = app.getSharedPreferences("sklight", Context.MODE_PRIVATE)
        Voice.unstick(app)
        invert.value = sp.getBoolean("invert2", false)        // khóa mới từ 0.5.28, bỏ giá trị "invert" cũ (mặc định sai)
        warnOn.value = sp.getBoolean("warnOn", false)
        turnStyle.intValue = sp.getInt("turnStyle", 0).coerceIn(0, 1)
        turnFlip.value = sp.getBoolean("turnFlip", false)
        txTurnRev.value = sp.getBoolean("txTurnRev", false)
        alertsFold.value = sp.getBoolean("alertsFold", false)
        drvFold.value = sp.getBoolean("drvFold", false)
        turnDir.intValue = sp.getInt("turnDir", if (turnFlip.value) 0 else 0x3F) and 0x3F      // lần đầu lên 1.4.114: giữ đúng chiều người dùng đang đặt bằng công tắc Đảo chiều
        turnFx.intValue = sp.getInt("turnFx", 0).coerceIn(0, 2)
        (sp.getString("turnSpd", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.take(3).forEachIndexed { i, v -> turnSpd[i] = v.coerceIn(1, 10) }
        alertDist.intValue = sp.getInt("alertDist", 150).coerceIn(50, 300)
        alertMaxSec.intValue = sp.getInt("alertMaxSec", 0)
        speedWarn.value = sp.getBoolean("speedWarn", false)
        camWarn.value = sp.getBoolean("camWarn", false); redCamWarn.value = sp.getBoolean("redCamWarn", false); banWarn.value = sp.getBoolean("banWarn", false); limitChgWarn.value = sp.getBoolean("limitChgWarn", false)
        camDist.intValue = sp.getInt("camDist", 300).coerceIn(100, 300)
        // khu nháy: trước 1.4.64 dùng chung một giá trị (speedZone) cho mọi cảnh báo; lần đầu lên bản mới thì chép giá trị đó cho từng loại
        val az = (sp.getString("alertZone", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }
        for (i in 0 until 10) alertZone[i] = (if (az.size >= 8 && i < az.size) az[i] else if (i < 8) sp.getInt("speedZoneB", 0) else 0).coerceIn(0, 2)
        drvOn.value = sp.getBoolean("drvOn", false); drvYield.value = sp.getBoolean("drvYield", true); drvLostOff.value = sp.getBoolean("drvLostOff", true); drvAuto.value = sp.getBoolean("drvAuto", false)
        (sp.getString("drvStyle", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.take(2).forEachIndexed { i, v -> drvStyle[i] = v.coerceIn(0, 1) }
        (sp.getString("alertCol", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.let { l -> if (l.size >= 8) for (i in 0 until minOf(l.size, 10)) alertCol[i] = l[i].coerceIn(0, 6) }
        speedZone.intValue = sp.getInt("speedZoneB", 0)       // khóa mới từ 0.5.23: mặc định đổi sang cả xe
        screenAuto.value = sp.getBoolean("screenAuto2", true)      // mặc định TỰ ĐỌC app dẫn đường không có thông báo (Gofa); khóa mới từ 1.0.0
        dev.value = Act.owner()                             // chế độ nghiên cứu không lưu qua lần mở sau, trừ máy đã nhập mã riêng của chủ dự án
        (sp.getString("bri", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.forEachIndexed { i, v -> if (i < 3) bri[i] = v.coerceIn(0, 100) }
        on.value = sp.getBoolean("on", true)
        dayBri = (sp.getString("dayBri", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.let { if (it.size == 3) it.toIntArray() else null }
        autoBoot.value = sp.getBoolean("autoBoot", true); autoOpen.value = sp.getBoolean("autoOpen", false)
        // bản cũ: đã chọn Màn hình xe (2) hoặc chưa chọn (0) thì giữ chạy nền liên tục; chọn Điện thoại (1) hoặc cài mới thì tắt
        alwaysBg.value = if (sp.contains("alwaysBg")) sp.getBoolean("alwaysBg", false) else (sp.contains("runMode") && sp.getInt("runMode", 0) != 1)
        nightOn.value = sp.getBoolean("nightOn", false)
        nightMode.intValue = sp.getInt("nightMode", 0)
        nightFrom.intValue = sp.getInt("nightFrom", 18 * 60)
        nightTo.intValue = sp.getInt("nightTo", 6 * 60)
        nightBri.intValue = sp.getInt("nightBri", 30)
        idleOn.value = sp.getBoolean("idleOn", false)
        floatSize.intValue = sp.getInt("floatSize", 150).coerceIn(50, 250); floatMascot.intValue = sp.getInt("floatMascot", 4).let { if (it == 1 || it == 5) it else 4 };      /* 1.4.106: bỏ Logo SK, Tia Sáng, Mimi */ idleDelay.intValue = sp.getInt("idleDelay", 10).coerceIn(3, 120); limitOsm.value = sp.getBoolean("limitOsm", true)
        idleStyle.intValue = sp.getInt("idleStyle", 0)
        floatOn.value = sp.getBoolean("floatOn", false)
        floatStyle.intValue = sp.getInt("floatStyle2", 5).coerceIn(1, 5)     // bỏ Kiểu gốc (24/11), mặc định Cột neon
        menuTop.value = sp.getBoolean("menuTop2", true)
        if (!sp.getBoolean("floatDef2", false)) {      // một lần: mặc định mới của nút nổi (25/11) = Robo SK tròn, 150%, Cột neon
            floatMascot.intValue = 4; floatSize.intValue = 150; floatStyle.intValue = 5
            sp.edit().putBoolean("floatDef2", true).putInt("floatMascot", 4).putInt("floatSize", 150).putInt("floatStyle2", 5).apply()
        }
        voiceReply.value = sp.getBoolean("voiceReply", true)
        Weather.load(app); Ai.load(app)
        z2Speed.intValue = sp.getInt("z2Speed", 5).coerceIn(1, 10)
        voiceQuiet.value = true
        micKey.intValue = sp.getInt("micKey", 0)
        lat = (sp.getString("lat", "") ?: "").toDoubleOrNull() ?: Double.NaN
        lon = (sp.getString("lon", "") ?: "").toDoubleOrNull() ?: Double.NaN
        Scenes.load(if (sp.contains("scenes2")) sp.getString("scenes2", "") ?: "" else null)
        L.init(app); L.set(sp.getInt("lang", 0))
        Theme.mode.intValue = sp.getInt("themeMode2", 2).coerceIn(0, 2)
        Theme.accent.intValue = sp.getInt("themeAccent", 0).coerceIn(0, Theme.ACCENTS.size - 1)
        Theme.font.intValue = sp.getInt("themeFont2", 3).coerceIn(0, Theme.FONTS.size - 1)
        Theme.style.intValue = sp.getInt("themeStyle2", 3).coerceIn(0, Theme.STYLES.size - 1)
        // 1.4.104: chủ dự án duyệt giao diện "Kính neon 3D"; chuyển sang một lần, sau đó người dùng đổi lại được trong Cài đặt giao diện
        if (!sp.getBoolean("uiGlass1", false)) { Theme.style.intValue = Theme.GLASS; sp.edit().putBoolean("uiGlass1", true).putInt("themeStyle2", Theme.GLASS).apply() }
        idleClock.intValue = sp.getInt("idleClock", 0).coerceIn(0, 5)
        idleBg.intValue = sp.getInt("idleBg", 0).coerceIn(0, 6)
        if (idleStyle.intValue == 3) { idleStyle.intValue = 1; idleBg.intValue = 6 }      // kiểu cũ "Ảnh của tôi" = bố cục Chỉ đồng hồ + hình nền ảnh
        Theme.corner.intValue = sp.getInt("themeCorner", 1).coerceIn(0, Theme.CORNERS.size - 1)
        Theme.fx.value = sp.getBoolean("themeFx2", true)        // mặc định TẮT "Giảm hiệu ứng" trên mọi máy (khóa mới từ 0.5.59, bỏ giá trị cũ do app tự đặt cho máy yếu)
        Theme.scale.intValue = sp.getInt("themeScale", 1).coerceIn(0, Theme.SCALES.size - 1)
        (sp.getString("customs", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.forEach { customs.add(it) }
        (sp.getString("pins", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.distinct().take(MAX_PINS).forEach { pins.add(it) }
        (sp.getString("boxPos", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.forEachIndexed { i, v -> if (i < boxPos.size) boxPos[i] = v }
        boxPosMac = (sp.getString("boxPosMac", null) ?: savedMac).uppercase()      // bản cũ lưu chung: coi là của hộp nối gần nhất
        (sp.getString("col", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.forEachIndexed { i, v -> if (i < 3) col[i] = v and 0xFFFFFF }
        czone.intValue = sp.getInt("czone", 0).coerceIn(0, 2)
        Auto.z2.intValue = sp.getInt("autoZ2", 0).coerceIn(0, Auto.Z2_NAMES.size)
        Seqs.load(sp.getString("seqs", "") ?: "")
        X.loadSnaps(sp.getString("snaps", "") ?: "")
        ble = BleLed(app)
        main.post(nightLoop)
        Auto.resume()
        Demo.restore(app)
    }

    fun saveSettings() {
        sp.edit().putBoolean("invert2", invert.value)
            .putInt("speedZoneB", speedZone.intValue).putBoolean("speedWarn", speedWarn.value).putBoolean("camWarn", camWarn.value).putBoolean("redCamWarn", redCamWarn.value).putBoolean("banWarn", banWarn.value).putBoolean("limitChgWarn", limitChgWarn.value).putInt("camDist", camDist.intValue).putString("alertZone", alertZone.joinToString(",")).putString("alertCol", alertCol.joinToString(",")).putBoolean("drvOn", drvOn.value).putBoolean("drvYield", drvYield.value).putBoolean("drvLostOff", drvLostOff.value).putBoolean("drvAuto", drvAuto.value).putString("drvStyle", drvStyle.joinToString(",")).putBoolean("screenAuto2", screenAuto.value).putBoolean("warnOn", warnOn.value).putInt("turnStyle", turnStyle.intValue).putBoolean("turnFlip", turnFlip.value).putInt("turnDir", turnDir.intValue).putBoolean("txTurnRev", txTurnRev.value).putInt("turnFx", turnFx.intValue).putString("turnSpd", turnSpd.joinToString(",")).putInt("alertDist", alertDist.intValue).putInt("alertMaxSec", alertMaxSec.intValue)
            .putBoolean("on", on.value).putString("bri", bri.joinToString(",")).putString("dayBri", dayBri?.joinToString(",") ?: "")
            .putBoolean("alwaysBg", alwaysBg.value).putBoolean("autoBoot", autoBoot.value).putBoolean("autoOpen", autoOpen.value).putBoolean("nightOn", nightOn.value).putInt("nightMode", nightMode.intValue)
            .putInt("nightFrom", nightFrom.intValue).putInt("nightTo", nightTo.intValue).putInt("nightBri", nightBri.intValue)
            .putBoolean("idleOn", idleOn.value).putInt("floatSize", floatSize.intValue).putInt("floatMascot", floatMascot.intValue).putInt("idleDelay", idleDelay.intValue).putBoolean("limitOsm", limitOsm.value).putInt("idleStyle", idleStyle.intValue).putInt("idleClock", idleClock.intValue).putInt("idleBg", idleBg.intValue).putBoolean("floatOn", floatOn.value).putInt("floatStyle2", floatStyle.intValue).putBoolean("menuTop2", menuTop.value)
            .putBoolean("voiceReply", voiceReply.value).putInt("z2Speed", z2Speed.intValue).putBoolean("voiceQuiet", voiceQuiet.value).putInt("micKey", micKey.intValue)
            .putString("scenes2", Scenes.dump())
            .putInt("lang", L.cur.intValue).putInt("themeMode2", Theme.mode.intValue).putInt("themeAccent", Theme.accent.intValue)
            .putInt("themeFont2", Theme.font.intValue).putInt("themeScale", Theme.scale.intValue).putInt("themeStyle2", Theme.style.intValue).putInt("themeCorner", Theme.corner.intValue).putBoolean("themeFx2", Theme.fx.value)
            .putString("customs", customs.joinToString(",")).putString("pins", pins.joinToString(","))
            .putString("boxPos", boxPos.joinToString(",")).putString("boxPosMac", boxPosMac).also { if (boxPosMac.isNotEmpty()) it.putString("boxPos_$boxPosMac", boxPos.joinToString(",")) }.putInt("autoZ2", Auto.z2.intValue).putString("seqs", Seqs.dump()).apply()
    }

    fun addDev(d: Dev) {
        val i = devices.indexOfFirst { it.mac == d.mac }
        if (i >= 0) devices[i] = d else devices.add(d)
    }

    fun autoConnect() {
        // lần trước đang điều khiển một nhóm: nối lại cả nhóm
        if (!userOff && !connected.value && !ble.busy && ble.ready && Group.active.intValue < 0) { val gi = Group.lastGroup(); if (gi >= 0) { try { Group.useGroup(gi) } catch (_: Exception) {}; return } }
        val m = savedMac
        try { if (!userOff && m.isNotEmpty() && !connected.value && !ble.busy && ble.ready) ble.connect(m) } catch (_: Exception) {}
    }

    fun onConnected() {}

    // ---------- nhận từ hộp ----------
    /** Chỉ lấy màu và chế độ từ hộp trong vài giây sau khi kết nối (để app hiện đúng cái hộp đang chạy); ngoài lúc đó bỏ qua để không đè lên thao tác của người dùng. */
    @Volatile var syncUntil = 0L
    private fun syncing() = System.currentTimeMillis() < syncUntil && !Auto.running() && alertKind.intValue == 0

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
        if (Auto.main.intValue != 0 || alertKind.intValue != 0 || Sim.running.value) return
        // Sau mấy giây đầu lúc kết nối vẫn nhận chế độ hộp báo về (đổi bằng giọng nói của hộp, điều khiển khác): đồng bộ chiều hộp -> app.
        // Bỏ qua trong 2,5 giây sau khi app tự gửi lệnh màu / hiệu ứng, để không đè thao tác trên app và không bắt nhầm hiệu ứng báo rẽ.
        val late = System.currentTimeMillis() >= syncUntil
        if (late && System.currentTimeMillis() - ble.ownFxMs < 2500) return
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
        Notice.show(app, L.tr("Chưa đọc được cài đặt từ hộp. Kiểm tra kết nối rồi thử lại."))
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
            main.postDelayed({ try { if (connected.value && mode.intValue == 0 && !Auto.running() && alertKind.intValue == 0) ble.send(Protocol.effect(sens.intValue, m1, 0, 0, speed.intValue), 3, true) } catch (_: Exception) {} }, 250)
            resendColorSoon()
        }
    }

    /** Gửi lại màu đang đặt sau 0,35 và 0,9 giây: vừa đổi hộp về Đơn sắc mà gửi màu ngay thì hộp có thể bỏ qua khung màu đầu (phỏng đoán, chưa kiểm chứng). */
    fun resendColorSoon() {
        for (d in longArrayOf(350, 900)) main.postDelayed({
            try { if (connected.value && mode.intValue == 0 && !Auto.running() && alertKind.intValue == 0) ble.send(colorFrame(), 2, true) } catch (_: Exception) {}
        }, d)
    }

    private val saveCol = Runnable { try { sp.edit().putString("col", col.joinToString(",")).putInt("czone", czone.intValue).apply() } catch (e: Exception) {} }
    /** Nhớ màu đang chọn (ghi sau nửa giây để kéo bánh xe màu không ghi liên tục). */
    private fun saveColSoon() { main.removeCallbacks(saveCol); main.postDelayed(saveCol, 500) }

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
        saveSettings()
    }

    // ---------- khi lái xe ----------
    fun setPlace(la: Double, lo: Double) {
        val first = lat.isNaN()
        if (!first && Math.abs(la - lat) < 0.2 && Math.abs(lo - lon) < 0.2) return     // chỉ lưu lại khi đi xa hẳn
        lat = la; lon = lo; placeVer.intValue++
        sp.edit().putString("lat", la.toString()).putString("lon", lo.toString()).apply()
    }

    /**
     * Bật dịch vụ nền khi cần giữ kết nối: luôn chạy nền, vừa khởi động máy ([boot]), đang nối hoặc đang thử nối lại hộp.
     * Không bật khi người dùng đã bấm Ngắt kết nối hoặc app đã bỏ cuộc sau 1 phút mất kết nối (xem KeepService).
     */
    fun syncService(ctx: Context = app, boot: Boolean = false) {
        val c = ctx.applicationContext
        try {
            if (!(bgAlways() || boot || connected.value || ble.wants)) {
                // 1.4.269: vừa bảo bật mà dịch vụ chưa kịp chạy thì tắt ngay là Android cho sập app; để dịch vụ chạy lên rồi tự tắt
                if (KeepService.dangBat) KeepService.tatNgay = true else c.stopService(Intent(c, KeepService::class.java))
                return
            }
            if (Build.VERSION.SDK_INT >= 31 && c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
            KeepService.tatNgay = false; KeepService.dangBat = true
            c.startForegroundService(Intent(c, KeepService::class.java))
        } catch (_: Exception) { KeepService.dangBat = false }
    }
    // chế độ tự tạo (id >= 100) đọc tốc độ trực tiếp, không cần gửi lại lệnh hiệu ứng
    fun setSpeed(v: Int) { if (v != speed.intValue) { speed.intValue = v; if (mode.intValue < 100) sendEffect() } }
    fun setSens(v: Int) { if (v != sens.intValue) { sens.intValue = v; if (mode.intValue < 100) sendEffect() } }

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
        blkChk = cac; main.removeCallbacks(blkCheck)
        main.postDelayed({ ble.send(Protocol.query(0x05)); main.postDelayed(blkCheck, 900) }, 1000)
        return true
    }
    /** 23/12/2026: bỏ tính năng chào khi mở khóa. Hộp MG5 còn bật (khối 05 b4 bit 5) thì chuyển sang chào khi mở cửa lái (bit 3).
     *  Hộp chỉ nhận ghi khi ACC bật nên thử lại mỗi 20 giây khi hộp trả lời, tối đa 10 lần mỗi lần nối; không báo lỗi vì người dùng không bấm gì. */
    fun boChaoMoKhoa() {
        val b = blk?.copyOf() ?: return
        val now = System.currentTimeMillis()
        if (!connected.value || !X.unlockWelcome || b[3] and 0x20 == 0 || Iap.busy || moKhoaLan >= 10 || now - moKhoaLuc < 20_000) return
        moKhoaLan++; moKhoaLuc = now
        b[3] = (b[3] and 0x28.inv()) or 0x08
        ble.send(Protocol.block05(b), 10, true)      // không đổi blk trước: đọc lại từ hộp mới biết hộp đã nhận
        main.postDelayed({ if (connected.value) ble.send(Protocol.query(0x05)) }, 1000)
    }
    var moKhoaLan = 0
    private var moKhoaLuc = 0L
    private var blkChk: List<Triple<Int, Int, Int>> = emptyList()
    private val blkCheck: Runnable = Runnable {
        val cur = blk ?: return@Runnable
        if (blkChk.any { (i, m, v) -> (cur[i] and m) != (v and m) })
            Notice.show(app, L.tr("Hộp chưa nhận cài đặt này (thường do xe đang tắt máy). Bật ACC hoặc nổ máy rồi thử lại."))
    }

    private fun send08() {
        var d1 = 0
        for (s in 0 until 6) if (wDir[s]) d1 = d1 or (1 shl dirBit[s])
        ble.send(Protocol.block08(d1, wSpeed.intValue, wStart.intValue, w08d3), 21, true)
        // đọc lại khối 08 sau khi ghi: màn hình hiện đúng tốc độ / vị trí hộp đang giữ, không chỉ số vừa bấm
        main.removeCallbacks(reread08); main.postDelayed(reread08, 1200)
    }
    private val reread08 = Runnable { if (connected.value) ble.send(Protocol.query(0x08)) }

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
        val v = Upg.doorMap(sp.getString("boxPos_$m", null), boxPos.joinToString(","), m == boxPosMac)
        if (m == boxPosMac && sp.contains("boxPos_$m")) return
        val p = v.split(",").mapNotNull { it.toIntOrNull() }
        for (i in boxPos.indices) boxPos[i] = p.getOrElse(i) { -1 }
        pickBox.intValue = 0; boxPosMac = m
        sp.edit().putString("boxPos", boxPos.joinToString(",")).putString("boxPosMac", m).putString("boxPos_$m", boxPos.joinToString(",")).apply()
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
    fun saveSnaps(text: String) { try { sp.edit().putString("snaps", text).apply() } catch (e: Exception) {} }
    // 1.4.263: nhớ kèm địa chỉ hộp, để không trả nhầm sang hộp khác
    fun holdP07(p: IntArray?) { try { sp.edit().putString("p07Hold", p?.let { savedMac + "|" + it.joinToString(",") } ?: "").apply() } catch (e: Exception) {} }
    /** Gọi sau khi kết nối: còn giá trị gốc chưa trả thì trả lại cho hộp. */
    fun restoreP07() {
        val v = p07Held(sp.getString("p07Hold", "") ?: "", savedMac) ?: return      // 1.4.263: nối hộp khác thì không ghi, giữ lại chờ đúng hộp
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
