package vn.sklight.driver

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.math.abs
import kotlin.math.atan2

/**
 * SK Driver – BẢN THỬ. Màn hình xem và cài đặt (0.7.0 thêm màn Chuyến đi). Việc nhận hình, nhận diện, tính khoảng cách và gửi sang SK Light nằm trong [DriverService] /
 * [Engine], chạy được cả khi app này không ở phía trước. Nguồn hình: Wi-Fi MJPEG, Wi-Fi RTSP (USB sắp có).
 * Bốn màn: Lái xe, Cân chỉnh, Cài đặt, Chuyến đi. Đây là công cụ hỗ trợ tham khảo, KHÔNG phải hệ thống an toàn.
 */
class MainActivity : ComponentActivity() {
    val cfg: Cfg get() = Engine.cfg
    val roll: Float get() = Engine.roll
    private lateinit var drive: DriveView
    private lateinit var calib: CalibScreen
    private lateinit var settings: SettingsScreen
    private lateinit var trip: TripScreen
    private var screen = 0 // 0 lái xe, 1 cân chỉnh, 2 cài đặt, 3 chuyến đi

    private val accL = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            // máy nằm ngang: trọng lực chủ yếu theo trục x của máy, phần lệch sang trục y là độ nghiêng
            val r = Math.toDegrees(atan2(e.values[1].toDouble(), abs(e.values[0]).toDouble())).toFloat()
            Engine.roll = Engine.roll * 0.85f + r * 0.15f
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { begin() }
    private val camAsk = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok && cfg.src == 0) restartSource() }

    /** Xin quyền Camera khi chọn camera điện thoại làm nguồn hình. Cấp xong thì mở lại nguồn hình. */
    fun askCamera() { if (!granted(Manifest.permission.CAMERA)) camAsk.launch(Manifest.permission.CAMERA) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Engine.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Phủ kín cả vùng "tai thỏ" / camera đục lỗ: không thì trên các máy đó app bị chừa dải trống ở mép.
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        // Màn hình xe / Android box: luôn ngang như trước. Điện thoại: xoay theo máy (dọc hoặc ngang), các màn tự xếp lại.
        requestedOrientation = if (cfg.isCar) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        // Màn dọc: chừa phần camera đục lỗ / tai thỏ ở mép trên (màn ngang thì vẫn phủ kín như cũ)
        root.setOnApplyWindowInsetsListener { v, ins ->
            val top = if (Build.VERSION.SDK_INT >= 28 && v.height > v.width) ins.displayCutout?.safeInsetTop ?: 0 else 0
            v.setPadding(0, top, 0, 0); ins
        }
        root.addOnLayoutChangeListener { v, l, t, r, bt, ol, ot, orr, ob -> if ((r - l > bt - t) != (orr - ol > ob - ot)) v.requestApplyInsets() }
        drive = DriveView(this, { go(1) }, { go(2) }, { go(3) })
        calib = CalibScreen(this) { go(0) }
        settings = SettingsScreen(this, { go(0) }, { go(1) })
        trip = TripScreen(this) { go(0) }
        root.addView(drive, FrameLayout.LayoutParams(-1, -1))
        root.addView(calib, FrameLayout.LayoutParams(-1, -1))
        root.addView(settings, FrameLayout.LayoutParams(-1, -1))
        root.addView(trip, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        go(0)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (screen != 0) go(0) else finish() }
        })
        intent?.getIntExtra("screen", 0)?.let { if (it in 1..3) go(it) }
        testHook(intent)
        // Android 12 trở lên: phải xin Vị trí chính xác CÙNG Vị trí gần đúng trong một lần, nếu chỉ xin chính xác thì hệ thống bỏ qua yêu cầu và không hiện hộp hỏi.
        val need = arrayListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        // Điện thoại (có camera sau, không có camera tích hợp uCarDvr): tự chọn camera có thể dùng camera điện thoại, xin luôn quyền Camera
        val ankai = try { packageManager.getPackageInfo("com.ankai.cardvr", 0); true } catch (_: Throwable) { false }
        if (cfg.src == 0 || (cfg.auto && !ankai && packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA))) need.add(Manifest.permission.CAMERA)
        ask.launch(need.toTypedArray())
    }

    /** SK Light mở app này kèm màn cần hiện (chạm nút Cân chỉnh / Cài đặt trên hình chiếu trong SK Light). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val s = intent.getIntExtra("screen", -1)
        if (s in 0..3) go(s)
        if (intent.getIntExtra("auto", 0) == 1 && DriverService.running && Engine.frames > 0L) moveTaskToBack(true)   // SK Light tự mở: đang chạy và đã có hình thì không cần chen lên
        testHook(intent)
    }

    /**
     * Chỉ dùng trong máy ảo thử nghiệm (GitHub Actions): đặt nguồn hình bằng lệnh `am start --ei src 1 --es url http://10.0.2.2:8099/`
     * vì máy ảo không có camera. Trên máy thật lệnh này bị bỏ qua.
     */
    private fun testHook(i: Intent?) {
        if (i == null || !i.hasExtra("src")) return
        val emu = Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish") || Build.FINGERPRINT.contains("generic")
        if (!emu) return
        val s = i.getIntExtra("src", 0).coerceIn(1, 3)
        val u = i.getStringExtra("url") ?: ""
        cfg.auto = false; cfg.switchSrc(s)
        if (s == 1) cfg.url1 = u else if (s == 2) cfg.url2 = u
        restartSource(); recreateSettings()
    }

    private fun go(s: Int) {
        screen = s
        drive.visibility = if (s == 0) View.VISIBLE else View.GONE
        calib.visibility = if (s == 1) View.VISIBLE else View.GONE
        settings.visibility = if (s == 2) View.VISIBLE else View.GONE
        trip.visibility = if (s == 3) View.VISIBLE else View.GONE
        if (s == 1) calib.sync()
        if (s == 2) settings.sync()
        if (s == 3) trip.sync()
        cfg.save()
    }

    /** Đổi CPU/GPU: dựng lại bộ nhận diện ở khung hình kế tiếp. */
    fun requestRebuild() = Engine.requestRebuild()

    /** Dựng lại màn Cài đặt sau khi nguồn hình bị đổi từ bên ngoài ô chọn (tự dò, chọn mẫu). */
    fun recreateSettings() {
        val root = settings.parent as FrameLayout
        val vis = settings.visibility
        root.removeView(settings)
        settings = SettingsScreen(this, { go(0) }, { go(1) })
        settings.visibility = vis
        root.addView(settings, FrameLayout.LayoutParams(-1, -1))
        settings.sync()
    }

    /** Đổi nguồn hình hoặc địa chỉ: chạy lại dịch vụ với nguồn mới. */
    fun restartSource() { cfg.save(); DriverService.start(this) }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    companion object { @Volatile var shown = false }       // màn hình SK Driver đang hiện: dịch vụ nền không tự dừng lúc này
    private var began = false

    override fun onStart() {
        super.onStart()
        shown = true
        // điện thoại: dịch vụ đã tự dừng vì rời màn hình quá 1 phút, mở lại app thì chạy tiếp
        if (began && !DriverService.running && !CaiDat.dang) DriverService.start(this)
        if (Engine.status.isNotEmpty()) drive.note = Engine.status
        Engine.noteCb = { s -> drive.note = s; drive.postInvalidate() }
        Engine.hinhMoi = { when (screen) { 0 -> drive.postInvalidateOnAnimation(); 1 -> calib.veLai() } }
        Engine.ui = { fr -> when (screen) { 0 -> drive.show(fr); 1 -> calib.show(fr) } }
    }

    override fun onStop() {
        shown = false
        Engine.ui = null; Engine.hinhMoi = null; Engine.noteCb = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        try {
            val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(accL, it, SensorManager.SENSOR_DELAY_UI) }
        } catch (_: Throwable) {}
        // quay lại từ trang cài đặt của máy: kiểm tra lại các quyền còn thiếu
        if (resumedOnce) checkMore()
        resumedOnce = true
    }

    override fun onPause() {
        try { (getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(accL) } catch (_: Throwable) {}
        cfg.save()
        super.onPause()
    }

    /** Sau khi xin quyền: bật dịch vụ nền (nếu đang chạy rồi thì chỉ chạy lại nguồn hình, không sao). */
    private fun begin() { began = true; if (!DriverService.running) DriverService.start(this); checkMore() }

    private var dlg: android.app.AlertDialog? = null
    private var resumedOnce = false

    private fun granted(p: String) = checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * Các quyền còn thiếu, hỏi lần lượt từng cái và đưa thẳng tới trang cài đặt tương ứng:
     * Vị trí (đọc tốc độ xe), Camera khi dùng camera điện thoại, Thông báo (dịch vụ chạy nền), dịch vụ Vị trí của máy đang tắt, tắt tối ưu pin.
     */
    private fun checkMore() {
        if (dlg?.isShowing == true || isFinishing) return
        val appInfo = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))
        val lm = getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        val locOn = try { if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else (lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)) } catch (e: Exception) { true }
        val sp = getSharedPreferences("skdriver", Context.MODE_PRIVATE)
        val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        data class Step(val title: String, val msg: String, val btn: String, val go: Intent?)
        val st: Step? = when {
            !granted(Manifest.permission.ACCESS_FINE_LOCATION) -> Step("Cần quyền Vị trí", "SK Driver đọc tốc độ xe từ GPS để tính khoảng cách an toàn. Không có quyền này thì không cảnh báo được. Bấm Mở cài đặt, chọn Quyền, Vị trí, rồi chọn Cho phép khi dùng ứng dụng.", "Mở cài đặt", appInfo)
            !locOn -> Step("Dịch vụ vị trí đang tắt", "Bật Vị trí (GPS) của máy để SK Driver đọc được tốc độ.", "Mở cài đặt vị trí", Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            cfg.src == 0 && !granted(Manifest.permission.CAMERA) -> Step("Cần quyền Camera", "Đang dùng camera sau của điện thoại làm nguồn hình nên cần quyền Camera. Nếu dùng camera hành trình thì đổi nguồn hình trong Cài đặt.", "Mở cài đặt", appInfo)
            Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS) -> Step("Cần quyền Thông báo", "SK Driver chạy nền và hiện một thông báo cố định có nút Dừng. Không có quyền thì hệ thống có thể tắt dịch vụ.", "Mở cài đặt", appInfo)
            !pm.isIgnoringBatteryOptimizations(packageName) && !sp.getBoolean("battAsked", false) -> Step("Cho chạy nền không bị tắt", "Để SK Driver không bị hệ thống tắt khi đang lái, hãy cho phép bỏ qua tối ưu pin.", "Cho phép", Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName")))
            else -> null
        }
        if (st == null) return
        if (st.title.startsWith("Cho chạy nền")) sp.edit().putBoolean("battAsked", true).apply()
        dlg = android.app.AlertDialog.Builder(this).setTitle(st.title).setMessage(st.msg).setCancelable(true)
            .setPositiveButton(st.btn) { _, _ -> try { startActivity(st.go) } catch (e: Exception) { try { startActivity(appInfo) } catch (e2: Exception) {} } }
            .setNegativeButton("Để sau", null).show()
    }
}
