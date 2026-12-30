package vn.sklight.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

/** Trạng thái và việc chỉ bản Android có: chạy nền, tự mở app, nút nổi, đọc màn hình bản đồ. Khóa cài đặt vẫn nằm chung kho "sklight" với [S]. */
object SA {
    lateinit var app: Context
    /** Bản Bluetooth của Android; phần chung chỉ thấy nó qua [S.ble]. */
    lateinit var ble: BleLed
    private var inited = false
    private val kho by lazy { may.kho("sklight") }
    var ttsVoice: String                                  // giọng đọc tiếng Việt đã chọn bằng lệnh "đổi giọng nói"
        get() = kho.chuoi("ttsVoice")
        set(v) = kho.ghi { dat("ttsVoice", v) }
    val navDump = mutableStateListOf<String>()            // thông báo thô đủ các trường (kênh, loại, extras) của app dẫn đường, mới nhất ở đầu
    val navLog = mutableStateListOf<String>()             // thông báo thô của app dẫn đường, mới nhất ở đầu
    val floatSize = mutableIntStateOf(150)                // kích thước nút nổi, % (50–250)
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
    fun bgAlways() = co(TinhNang.CHAY_NEN_BAT_MAY) && (S.isCar.value || alwaysBg.value || GhiXe.on)      // đang ghi lịch sử xe: giữ kết nối cả khi vuốt tắt app
    val alwaysBg = mutableStateOf(false)                    // luôn chạy nền (màn hình xe / Android box); tắt thì mất kết nối hộp quá 1 phút là dừng chạy nền
    val autoOpen = mutableStateOf(false)                  // tự mở giao diện app khi máy khởi động / khi nối lại hộp sau lúc xe tắt máy (cần quyền Hiện trên ứng dụng khác)
    private var autoOpenedAt = 0L
    val autoBoot = mutableStateOf(true)                   // tự kết nối khi khởi động máy
    val floatMascot = mutableIntStateOf(4)                // nhân vật trên nút nổi: 0 = logo SK, 1..5 = Mascot.IDS
    val floatStyle = mutableIntStateOf(5)                 // kiểu nút nổi + màn hình nổi (FloatButton.STYLES)
    val micKey = mutableIntStateOf(0)                     // mã phím vô lăng / phím trên màn hình xe dùng để mở mic (0 = tắt)
    val keyLast = mutableStateOf("")                          // 1.4.206: phím vừa nhận được qua Hỗ trợ tiếp cận (hiện ở trang Trợ lý để dò lỗi)
    val micLearn = mutableStateOf(false)                      // đang chờ người dùng bấm phím để học
    var pendingMic = false                                // bấm mic ở màn hình nổi: mở app rồi nghe ngay
    val floatOn = mutableStateOf(false)                   // nút nổi trên ứng dụng khác
    private fun detectCar(c: Context) {
        try {
            val b = c.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val noBattery = b != null && KhoiDong.khongCoPin(b.getBooleanExtra(android.os.BatteryManager.EXTRA_PRESENT, true), b.getIntExtra(android.os.BatteryManager.EXTRA_VOLTAGE, -1))
            S.isCar.value = noBattery                          // chủ dự án chốt 27/11: chỉ nhận theo pin (máy không có pin = màn hình xe / Android box), không chọn tay
        } catch (_: Exception) {}
    }
    /** Tự đưa giao diện app lên màn hình. Android 10 trở lên chỉ cho app nền làm việc này khi có quyền Hiện trên ứng dụng khác. Chưa thử trên xe thật. */
    fun openUi(c: Context, force: Boolean = false) {
        if (!autoOpen.value || S.appVisible) return
        val now = System.currentTimeMillis()
        if (!force && now - autoOpenedAt < 20000) return
        try {
            if (!android.provider.Settings.canDrawOverlays(c)) return
            val i = c.packageManager.getLaunchIntentForPackage(c.packageName) ?: return
            autoOpenedAt = now
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        } catch (_: Exception) {}
    }
    /**
     * Bật dịch vụ nền khi cần giữ kết nối: luôn chạy nền, vừa khởi động máy ([boot]), đang nối hoặc đang thử nối lại hộp.
     * Không bật khi người dùng đã bấm Ngắt kết nối hoặc app đã bỏ cuộc sau 1 phút mất kết nối (xem KeepService).
     */
    fun syncService(ctx: Context = app, boot: Boolean = false) {
        val c = ctx.applicationContext
        try {
            if (!(bgAlways() || boot || S.connected.value || S.ble.wants)) {
                // 1.4.269: vừa bảo bật mà dịch vụ chưa kịp chạy thì tắt ngay là Android cho sập app; để dịch vụ chạy lên rồi tự tắt
                if (KeepService.dangBat) KeepService.tatNgay = true else c.stopService(Intent(c, KeepService::class.java))
                return
            }
            if (Build.VERSION.SDK_INT >= 31 && c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
            KeepService.tatNgay = false; KeepService.dangBat = true
            c.startForegroundService(Intent(c, KeepService::class.java))
        } catch (_: Exception) { KeepService.dangBat = false }
    }

    fun init(c: Context) {
        if (inited) return
        inited = true
        app = c.applicationContext
        Crash.install(app)
        noiPhanChung()
        Act.init(app)
        Group.init(app)
        detectCar(app)
        Voice.unstick(app)
        docCaiDat()
        S.dev.value = false; Act.batNghienCuu()                             // chế độ nghiên cứu không lưu qua lần mở sau, trừ máy đã nhập mã riêng của chủ dự án
        S.nap(); boPhanThieu()
        Weather.load(app); Ai.load(app)
        ble = BleLed(app)
        S.chay(ble)
    }

    internal fun docCaiDat() {
        screenAuto.value = kho.co("screenAuto2", true)      // mặc định TỰ ĐỌC app dẫn đường không có thông báo (Gofa); khóa mới từ 1.0.0
        autoBoot.value = kho.co("autoBoot", true); autoOpen.value = kho.co("autoOpen", false)
        // bản cũ: đã chọn Màn hình xe (2) hoặc chưa chọn (0) thì giữ chạy nền liên tục; chọn Điện thoại (1) hoặc cài mới thì tắt
        alwaysBg.value = if (kho.coKhoa("alwaysBg")) kho.co("alwaysBg", false) else (kho.coKhoa("runMode") && kho.so("runMode", 0) != 1)
        floatSize.intValue = kho.so("floatSize", 150).coerceIn(50, 250); floatMascot.intValue = kho.so("floatMascot", 4).let { if (it == 1 || it == 5) it else 4 };      // 1.4.106: bỏ Logo SK, Tia Sáng, Mimi
        floatOn.value = kho.co("floatOn", false)
        floatStyle.intValue = kho.so("floatStyle2", 5).coerceIn(1, 5)     // bỏ Kiểu gốc (24/11), mặc định Cột neon
        if (!kho.co("floatDef2", false)) {      // một lần: mặc định mới của nút nổi (25/11) = Robo SK tròn, 150%, Cột neon
            floatMascot.intValue = 4; floatSize.intValue = 150; floatStyle.intValue = 5
            kho.ghi { dat("floatDef2", true); dat("floatMascot", 4); dat("floatSize", 150); dat("floatStyle2", 5) }
        }
        micKey.intValue = kho.so("micKey", 0)
    }

    private fun luu(g: GhiKho) = g.run {
        dat("screenAuto2", screenAuto.value); dat("alwaysBg", alwaysBg.value); dat("autoBoot", autoBoot.value)
        dat("autoOpen", autoOpen.value); dat("floatSize", floatSize.intValue); dat("floatMascot", floatMascot.intValue)
        dat("floatOn", floatOn.value); dat("floatStyle2", floatStyle.intValue); dat("micKey", micKey.intValue)
    }

    private fun u(d: ByteArray, i: Int) = d[i].toInt() and 0xFF
    private fun noiPhanChung() {
        Cong.ban = if (BuildConfig.PLAY) Ban.CH_PLAY else Ban.APK          // trước hết: các dòng dưới hỏi bảng tính năng
        Cong.duocGui = { d -> (Act.ok.value || S.dev.value) &&
            // mô phỏng khoảng cách ở chế độ chỉ xem trên hình: không gửi lệnh nào xuống hộp đèn
            !(DriverSim.on.value && !DriverSim.real.value && d.size > 1 && u(d, 1) == Protocol.T_WRITE) }
        Cong.choXuong = { d -> !((Iap.busy || ble.rawHold) && !(d.size > 1 && u(d, 1) == 0xD9)) }
        Cong.duocDieuKhien = { Act.canControl() }
        Cong.hopDaCo = { Group.ver.intValue; Group.byMac(it) != null }
        Cong.chamLogo = { Group.toggleStrip() }
        Cong.denBao = { AlertBridge.lit(it) }
        Cong.mauBao = { AlertBridge.showOf(it) }
        Cong.nhanBan = { Group.mirror(it) }
        Cong.khungRieng = { d -> khungRieng(d) }
        Cong.dangNap = { Iap.busy }
        Cong.choNap = { ble.rawNext }
        Cong.giuDuong = { ble.rawHold }
        Cong.dangGhiXe = { GhiXe.on }
        Cong.thamSo9C = { GhiXe.askParam() }
        Cong.khiTrangThaiXe = { GhiXe.onStatus(it) }
        Cong.dangMoPhong = { Sim.running.value }
        Cong.noiNhom = { val g = Group.lastGroup(); if (Group.active.intValue < 0 && g >= 0) { try { Group.useGroup(g) } catch (_: Exception) {}; true } else false }
        Cong.luuThem = { luu(it) }
        Cong.doiDemo = { on -> Act.ok.value = on || (Act.master.value.isNotEmpty() && Act.masterLeft.longValue != 0L) }
        Cong.baoCaoThem = { if (navLog.isEmpty()) "" else "\n== Thông báo app dẫn đường (mới nhất) ==\n" + navLog.take(5).joinToString("") { it + "\n" } }
        Cong.banHop = { listOfNotNull(if (Iap.appVer.isNotEmpty() && Iap.appVer != "No") "Phiên bản CAN (hộp báo)" to Iap.appVer else null, if (Iap.iapVer.isNotEmpty()) "Phiên bản bộ nạp" to Iap.iapVer else null) }
        Cong.coTrang = { coTrangAndroid(it, Cong.ban) }
        Cong.daKichHoat = { Act.ok.value }
        Cong.dungMatKhau = if (co(TinhNang.KHU_KIEM_TRA)) { { Upg.pwOk(it, BuildConfig.DEV_HASH) } } else null
        ganDongRieng()
        Cong.nguonGioiHan = { Limit.source }
        XeHinh.co3D = true; XeHinh.dat3D = { car3dSet(app, it) }; car3dLoad(app)
        XeHinh.ve = { v, blink, m, hinh2D -> Car3DView(v, blink, m, hinh2D) }
        // để thử từng cảnh của dữ liệu mẫu: adb shell settings put global sk3d_t 23 (phanh + rẽ phải), 28 (lùi); 17 (đèn pha + rẽ trái); đặt số này thì luôn vẽ số mẫu dù hộp không báo trạng thái xe
        XeHinh.mauThu = { try { android.provider.Settings.Global.getFloat(app.contentResolver, "sk3d_t", -1f) } catch (_: Throwable) { -1f } }
        phongHep = androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL))
        khongDem = { it.copy(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)) }
        Cong.nhatKy = { android.util.Log.i("SKBT", it) }      // bàn thử: máy tính đọc qua adb logcat -s SKBT
    }
    private fun khungRieng(d: ByteArray): Boolean {
        val t = u(d, 1)
        // nâng cấp CAN: hộp trả lời bằng mã 69 (theo mã firmware hộp) hoặc D9, cùng bố cục
        if (t == 0xD9 || t == 0x69) { Iap.onFrame(d); return true }
        if (t != 0x9C) return false
        // v6a: trả lời 9C D1 (chế độ đọc lỗi) kèm khung chẩn đoán dấu 'D'
        if (d.size >= 24 && u(d, 2) == 0x15 && u(d, 6) == 0x44) { GhiXe.onDiag(d); return true }
        // v6c: trả lời 9C D3 kèm khung góc lái
        GocLai.giai(d)?.let { GocLai.on(it); return true }
        return false
    }
}

/** Như Notice.show của phần chung, gọi được từ mọi luồng. */
fun Notice.show(@Suppress("UNUSED_PARAMETER") c: Context, text: String, long: Boolean = false) {
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) show(text, long) else android.os.Handler(android.os.Looper.getMainLooper()).post { show(text, long) }
}
