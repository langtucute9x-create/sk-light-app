package vn.sklight.driver

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.app.AlertDialog
import android.widget.Button
import android.widget.EditText
import android.text.InputType
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * Cập nhật ứng dụng: so mã phiên bản với bản mới nhất trên GitHub Releases (thẻ sk-driver-latest), tải APK rồi mở trình cài đặt của máy.
 * Kiểu nút đổi dần theo tiến độ tham khảo kho Lucian UX/UI Prompt #004 (MIT License (c) 2026 Seokwoooo, https://lucianlabs.dev/uxui-prompt/).
 */
object Updater {
    // 0.6.15 (01/12/2026): kho mã nguồn chuyển riêng tư, file cài nằm ở kho công khai chỉ chứa bản phát hành (tai_apk_sk)
    private const val BASE = "https://github.com/langtucute9x-create/tai_apk_sk/releases/download/sk-driver-latest/"

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 30000; c.instanceFollowRedirects = true
        return c
    }

    /** Trả về (mã phiên bản, tên phiên bản) của bản mới nhất; lỗi mạng thì ném ngoại lệ. */
    fun latest(): Pair<Long, String> {
        val c = open(BASE + "sk-driver-version.txt")
        try {
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            val s = c.inputStream.bufferedReader().readText().trim().split("|")
            return (s[0].trim().toLong()) to (s.getOrNull(1)?.trim() ?: "")
        } finally { c.disconnect() }
    }

    /** Tải file cài; mạng trên màn xe hay ngắt giữa chừng nên tự thử lại tới 6 lần và tải tiếp từ chỗ đã có (Range). */
    fun download(dir: File, onPct: (Int) -> Unit): File {
        dir.mkdirs()
        val out = File(dir, "sk-driver.apk")
        out.delete()
        var total = -1L
        var last = -1
        var err: Throwable? = null
        for (attempt in 1..6) {
            val have = out.length()
            val c = open(BASE + "sk-driver.apk")
            try {
                if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                val code = c.responseCode
                if (code != 200 && code != 206) throw IllegalStateException("HTTP $code")
                if (code == 200 && have > 0) out.delete() // máy chủ không hỗ trợ tải tiếp: tải lại từ đầu
                val start = if (code == 206) have else 0L
                if (total < 0) total = start + c.contentLengthLong
                var done = start
                c.inputStream.use { ins -> java.io.FileOutputStream(out, code == 206).use { os ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf); if (n < 0) break
                        os.write(buf, 0, n); done += n
                        if (total > 0) { val pct = (done * 100 / total).toInt(); if (pct != last) { last = pct; onPct(pct) } }
                    }
                } }
                if (total > 0 && out.length() < total) throw java.io.IOException("thiếu ${total - out.length()} byte")
                if (out.length() < 1_000_000L) throw IllegalStateException("file quá nhỏ")
                return out
            } catch (e: Throwable) { err = e; try { Thread.sleep(1500L * attempt) } catch (_: InterruptedException) {} } finally { c.disconnect() }
        }
        throw err ?: IllegalStateException("tải lỗi")
    }
}

/** Màn Cài đặt. */
@SuppressLint("ViewConstructor")
class SettingsScreen(private val act: MainActivity, onDrive: () -> Unit, onCalib: () -> Unit) : LinearLayout(act) {
    private var colsV: LinearLayout? = null
    private var leftV: View? = null
    private var rightV: View? = null
    private var portNow = false
    private val cfg = act.cfg
    private var upState = 0 // 0 chưa kiểm tra, 1 đang kiểm tra, 2 có bản mới, 3 đang tải, 4 đã tải xong
    private var apk: File? = null
    private lateinit var upSub: TextView
    private lateinit var upBtn: Button
    private lateinit var urlBox: EditText
    private lateinit var srcStatus: TextView
    private lateinit var srcHint: TextView
    private lateinit var probeMsg: TextView
    private lateinit var fmtRow: LinearLayout
    private lateinit var srcSeg: LinearLayout
    private lateinit var manual: LinearLayout
    private lateinit var autoSw: android.widget.Switch
    private val tick = object : Runnable {
        override fun run() {
            if (visibility != VISIBLE) return
            srcStatus.text = if (!DriverService.running) "Chưa chạy" else Engine.status.ifEmpty { "Đang kết nối…" } + (if (Engine.frames > 0) " · ${Engine.frames} khung hình" else "")
            postDelayed(this, 700)
        }
    }

    /** Gọi mỗi lần mở màn Cài đặt: đồng bộ ô địa chỉ theo nguồn đang chọn và bắt đầu cập nhật trạng thái. */
    fun sync() {
        urlBox.setText(cfg.url)
        manual.visibility = if (cfg.auto) GONE else VISIBLE
        urlBox.visibility = if (cfg.src == 3) GONE else VISIBLE
        srcHint.visibility = VISIBLE
        fmtRow.visibility = if (cfg.src == 3) VISIBLE else GONE
        srcHint.text = if (cfg.src == 3) "Camera hành trình cắm sẵn vào màn hình xe, lấy hình qua app uCarDvr của hãng. Chỉ dùng được trên màn hình có app đó." else if (cfg.src == 1) "Địa chỉ luồng MJPEG, ví dụ http://192.168.1.1:8080/?action=stream. Máy phải nối Wi-Fi của camera." else "Địa chỉ RTSP, ví dụ rtsp://192.168.1.1:554/live. Máy phải nối Wi-Fi của camera."
        urlBox.hint = if (cfg.src == 1) "http://…" else "rtsp://…"
        removeCallbacks(tick); post(tick)
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(Ui.BLACK)
        val d = { v: Float -> Ui.dp(act, v) }
        setPadding(d(22f), d(16f), d(22f), 0)
        val head = LinearLayout(act).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.pill(act, "Lái xe") { cfg.save(); onDrive() }, LayoutParams(-2, d(52f)))
        head.addView(Ui.text(act, "Cài đặt", 26f, Ui.WHITE, true), LayoutParams(0, -2, 1f).apply { leftMargin = d(16f) })
        head.addView(Ui.pill(act, "Cân chỉnh lại") { cfg.save(); onCalib() }, LayoutParams(-2, d(52f)))
        addView(head)

        val cols = LinearLayout(act).apply { orientation = HORIZONTAL }
        val left = LinearLayout(act).apply { orientation = VERTICAL }
        val right = LinearLayout(act).apply { orientation = VERTICAL }
        cols.addView(left, LayoutParams(0, -2, 1f).apply { rightMargin = d(8f) })
        cols.addView(right, LayoutParams(0, -2, 1f).apply { leftMargin = d(8f) })
        colsV = cols; leftV = left; rightV = right
        fun card(parent: LinearLayout, title: String, vararg rows: View) {
            val c = Ui.card(act)
            c.addView(Ui.text(act, title, 14f, Ui.GREEN, true))
            for (r in rows) c.addView(r)
            parent.addView(c, LayoutParams(-1, -2).apply { topMargin = d(14f) })
        }

        // Nguồn hình: chọn loại camera, nhập địa chỉ luồng (Wi-Fi), nút Thử kết nối. Cân chỉnh lưu riêng cho từng nguồn.
        urlBox = EditText(act).apply {
            setTextColor(Ui.WHITE); setHintTextColor(Ui.MUTED); textSize = 14f; isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            background = Ui.bg(0xFF0A0A0B.toInt(), d(12f).toFloat(), 0x55FFFFFF, d(1f))
            setPadding(d(12f), d(8f), d(12f), d(8f))
        }
        srcStatus = Ui.text(act, "", 13f, Ui.MUTED)
        val testBtn = Ui.pill(act, "Thử kết nối") {
            val t = urlBox.text.toString().trim()
            if (cfg.src == 1) cfg.url1 = t else if (cfg.src == 2) cfg.url2 = t
            act.restartSource()
        }
        srcSeg = Ui.seg(act, listOf("MJPEG", "RTSP", "Cam màn hình"), (cfg.src - 1).coerceIn(0, 2)) {
            val t = urlBox.text.toString().trim()
            if (cfg.src == 1) cfg.url1 = t else if (cfg.src == 2) cfg.url2 = t
            cfg.switchSrc(it + 1); act.restartSource(); sync()
        }
        srcHint = Ui.text(act, "", 12f, Ui.MUTED)
        fun use(p: Probe.Preset) {
            cfg.switchSrc(p.src)
            if (p.src == 1) cfg.url1 = p.url else cfg.url2 = p.url
            act.restartSource(); act.recreateSettings()
        }
        probeMsg = Ui.text(act, "Nối máy vào Wi-Fi của camera trước khi dò.", 12f, Ui.MUTED)
        val probeBtn = Ui.pill(act, "Tự dò camera") {
            if (!Probe.busy) thread {
                val r = Probe.run(act.applicationContext) { m -> post { probeMsg.text = m } }
                post { probeMsg.text = r.msg; r.hit?.let { use(it) } }
            }
        }
        val listBtn = Ui.pill(act, "Chọn mẫu") {
            AlertDialog.Builder(act).setTitle("Dòng camera").setItems(Probe.LIST.map { it.name }.toTypedArray()) { _, i -> use(Probe.LIST[i]) }.show()
        }
        val probeRow = LinearLayout(act).apply { orientation = HORIZONTAL; setPadding(0, d(8f), 0, d(4f)) }
        probeRow.addView(probeBtn, LayoutParams(-2, d(46f)))
        probeRow.addView(listBtn, LayoutParams(-2, d(46f)).apply { leftMargin = d(10f) })
        fmtRow = Ui.row(act, "Màu bị sai?", "Hình ra màu lạ (tím, xanh) thì đổi kiểu màu", Ui.seg(act, listOf("1", "2", "3"), cfg.ankFmt.coerceIn(0, 2)) { cfg.ankFmt = it; cfg.save() })
        manual = LinearLayout(act).apply { orientation = VERTICAL }
        manual.addView(Ui.row(act, "Chọn tay loại camera", "Cân chỉnh được lưu riêng cho từng loại", null))
        manual.addView(srcSeg)
        manual.addView(probeRow); manual.addView(probeMsg)
        manual.addView(urlBox); manual.addView(srcHint); manual.addView(fmtRow)
        manual.addView(Ui.row(act, "Thử kết nối", "", testBtn).also { testBtn.layoutParams = LayoutParams(-2, d(46f)).apply { leftMargin = d(12f) } })
        autoSw = Ui.switch(act, cfg.auto) { cfg.auto = it; cfg.save(); act.restartSource(); sync() }
        val autoRow = Ui.row(act, "Tự chọn camera", "Máy có camera tích hợp (uCarDvr) thì dùng luôn, không thì tự dò camera qua Wi-Fi", autoSw)
        val redo = Ui.pill(act, "Dò lại camera") {
            if (cfg.src != 3) { cfg.url1 = ""; cfg.url2 = "" }
            cfg.auto = true; cfg.save(); act.restartSource(); sync()
        }
        // Gửi file cài của app uCarDvr (cùng máy) cho SK để đọc cách nối đúng
        val sendApk = Ui.pill(act, "Gửi file uCarDvr cho SK") {
            try {
                val ai = act.packageManager.getApplicationInfo("com.ankai.cardvr", 0)
                val dir = File(act.cacheDir, "upd").also { it.mkdirs() }
                val out = File(dir, "ucardvr.apk")
                File(ai.sourceDir).inputStream().use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                val uri = FileProvider.getUriForFile(act, act.packageName + ".files", out)
                val it = Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                act.startActivity(Intent.createChooser(it, "Gửi file uCarDvr").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: Throwable) { probeMsg.text = "Không lấy được file uCarDvr: ${e.javaClass.simpleName} ${e.message ?: ""}"; android.widget.Toast.makeText(act, probeMsg.text, android.widget.Toast.LENGTH_LONG).show() }
        }
        val hasAnkai = try { act.packageManager.getPackageInfo("com.ankai.cardvr", 0); true } catch (_: Throwable) { false }
        card(left, "Nguồn hình", autoRow, srcStatus,
            LinearLayout(act).apply { setPadding(0, d(8f), 0, d(4f)); addView(redo, LayoutParams(-2, d(46f))); if (hasAnkai && !BuildConfig.PLAY) addView(sendApk, LayoutParams(-2, d(46f)).apply { leftMargin = d(10f) }) },
            manual)

        val gaps = listOf(1.5f, 2f, 3f); val starts = listOf(30, 40, 60)
        card(left, "Cảnh báo khoảng cách",
            // tên + mô tả nằm trên, ô chọn 4 nút nằm dưới (đặt cùng hàng thì ô chọn ép chữ thành cột hẹp)
            Ui.row(act, "Khoảng cách tối thiểu", "Theo luật = Thông tư 38/2024: 60 km/h giữ 35 m, đến 80 giữ 55 m, đến 100 giữ 70 m, đến 120 giữ 100 m (dưới 60 km/h tính 2 giây). Hoặc tự chọn số giây", null),
            Ui.seg(act, listOf("Theo luật", "1,5 s", "2 s", "3 s"), if (cfg.gapMode == 0) 0 else 1 + gaps.indexOfFirst { it >= cfg.gapSec - 0.01f }.coerceAtLeast(0)) {
                if (it == 0) { cfg.gapMode = 0; cfg.gapSec = 2f } else { cfg.gapMode = 1; cfg.gapSec = gaps[it - 1] }
                cfg.save()
            },
            Ui.row(act, "Bắt đầu cảnh báo từ", "Dưới tốc độ này chỉ hiện số, không báo",
                Ui.seg(act, listOf("30", "40", "60 km/h"), starts.indexOf(cfg.startKmh).coerceAtLeast(0)) { cfg.startKmh = starts[it]; cfg.save() }))

        // chọn loại vật thể: bấm để bật tắt, Ô tô luôn bật
        val chips = LinearLayout(act).apply { orientation = HORIZONTAL }
        Kind.GROUPS.forEachIndexed { i, name ->
            val b = Button(act).apply { isAllCaps = false; textSize = 13f; stateListAnimator = null; minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0; setPadding(d(3f), 0, d(3f), 0); maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP) }  // một dòng, chữ tự nhỏ lại cho vừa (màn dọc hẹp)
            fun paint() {
                val on = (cfg.kinds shr i) and 1 == 1 || i == 0
                b.text = (if (on) "✓ " else "") + name
                b.background = Ui.bg(if (on) 0x26A6F08F else 0xFF0A0A0B.toInt(), d(22f).toFloat(), if (on) Ui.GREEN else 0x55FFFFFF, d(1f))
                b.setTextColor(if (on) Ui.GREEN else Ui.WHITE)
            }
            b.setOnClickListener { if (i != 0) { cfg.kinds = cfg.kinds xor (1 shl i); cfg.save(); paint() } }
            paint()
            chips.addView(b, LayoutParams(0, d(44f), 1f).apply { if (i > 0) leftMargin = d(6f) })
        }
        card(left, "Vật thể nhận diện", chips.apply { setPadding(0, d(8f), 0, d(4f)) },
            Ui.text(act, "Cây cối và vật cản lạ: mô hình hiện tại chưa nhận diện được. Người, xe đạp, chó mèo ở xa có thể bị sót.", 12f, Ui.MUTED))

        card(right, "Cách báo",
            Ui.row(act, "Tiếng báo khi quá gần", "Một tiếng bíp ngắn, nhắc lại mỗi 2 giây", Ui.switch(act, cfg.beep) { cfg.beep = it; cfg.save() }),
            Ui.row(act, "Gửi tín hiệu sang SK Light", "Chọn màu, khu vực và bật nháy đèn trong SK Light, trang Khoảng cách", Ui.switch(act, cfg.link) { cfg.link = it; cfg.save() }),
            Ui.row(act, "Cửa sổ nổi trên app bản đồ", "Hiện số mét khi đang mở app khác", Ui.soon(act)))

        upBtn = Ui.pill(act, "Kiểm tra") { onUpdateClick() }
        val upRow = Ui.row(act, "Cập nhật ứng dụng", "", upBtn)
        upSub = Ui.text(act, "Đang dùng bản ${versionName()}", 12f, Ui.MUTED)
        ((upRow.getChildAt(0)) as LinearLayout).addView(upSub)
        upBtn.layoutParams = LayoutParams(d(150f), d(46f)).apply { leftMargin = d(12f) }
        card(right, "Khác",
            (if (cfg.isCar) Ui.row(act, "Luôn chạy nền", "Máy này là màn hình xe / Android box nên app luôn chạy nền", null)
            else Ui.row(act, "Luôn chạy nền", "Tắt: mất hình camera quá 1 phút thì tự dừng chạy nền, mở app là chạy lại. Bật: luôn chạy, cứ dò lại camera", Ui.switch(act, cfg.alwaysBg) { cfg.alwaysBg = it; cfg.save() })),
            Ui.row(act, "Nhìn xa", "Soi thêm một ô nhỏ ở cuối đường để thấy xe ở xa. Hình rõ hơn nên máy làm việc nhiều hơn", Ui.switch(act, cfg.tele) { cfg.tele = it; cfg.save(); act.restartSource() }),
            Ui.row(act, "Nhận diện dải giữa hình", "Vật ở xa rõ hơn; vật sát đầu xe (dưới 3 m) bị cắt đáy", Ui.switch(act, cfg.roi) { cfg.roi = it; cfg.save() }),
            Ui.row(act, "Giảm xử lý khi máy nóng", "Tự bỏ bớt một nửa số khung hình", Ui.switch(act, cfg.thermal) { cfg.thermal = it; cfg.save() }),
            Ui.row(act, "Cảnh báo lệch làn", "Đang phát triển, chưa dùng được", Ui.soon(act)),
            Ui.row(act, "Tự mở khi khởi động xe", "Cần quyền Hiện trên ứng dụng khác", Ui.soon(act)),
            // bản CH Play không tự cập nhật (Google không cho phép); cập nhật qua CH Play
            *(if (BuildConfig.PLAY) emptyArray<View>() else arrayOf<View>(upRow)))

        val foot = Ui.text(act, "SK Driver ${versionName()} · bản thử. Công cụ hỗ trợ tham khảo, không phải hệ thống an toàn. Người lái luôn tự quan sát và chịu trách nhiệm.", 12f, Ui.MUTED)
        val inner = LinearLayout(act).apply { orientation = VERTICAL }
        inner.addView(cols)
        inner.addView(foot, LayoutParams(-1, -2).apply { topMargin = d(14f); bottomMargin = d(20f) })
        val sv = ScrollView(act).apply { isVerticalScrollBarEnabled = false; addView(inner) }
        addView(sv, LayoutParams(-1, 0, 1f))
    }


    /** Màn dọc (điện thoại cầm đứng): hai cột thẻ xếp thành một cột. */
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val port = h > w * 1.15f
        if (w <= 0 || h <= 0 || port == portNow) return
        portNow = port
        post {
            val c = colsV ?: return@post; val l = leftV ?: return@post; val r = rightV ?: return@post
            val g = Ui.dp(act, 8f)
            c.orientation = if (port) VERTICAL else HORIZONTAL
            l.layoutParams = if (port) LayoutParams(-1, -2) else LayoutParams(0, -2, 1f).apply { rightMargin = g }
            r.layoutParams = if (port) LayoutParams(-1, -2) else LayoutParams(0, -2, 1f).apply { leftMargin = g }
            val pad = Ui.dp(act, if (port) 14f else 22f); setPadding(pad, paddingTop, pad, 0)
            c.requestLayout()
        }
    }

    private fun versionName(): String = try { act.packageManager.getPackageInfo(act.packageName, 0).versionName ?: "?" } catch (_: Throwable) { "?" }
    private fun versionCode(): Long = try { act.packageManager.getPackageInfo(act.packageName, 0).longVersionCode } catch (_: Throwable) { 0L }

    private fun setUp(state: Int, sub: String, btn: String) {
        upState = state; upSub.text = sub; upBtn.text = btn
        Ui.stylePill(upBtn, state == 2 || state == 4, if (state == 4) Ui.GREEN else Ui.WHITE)
        upBtn.isEnabled = state != 1 && state != 3
    }

    private fun onUpdateClick() {
        when (upState) {
            0 -> {
                setUp(1, "Đang kiểm tra bản mới…", "Đang kiểm tra")
                thread {
                    try {
                        val (code, name) = Updater.latest()
                        post { if (code > versionCode()) setUp(2, "Có bản $name", "Tải bản mới") else setUp(0, "Đang dùng bản mới nhất (${versionName()})", "Kiểm tra") }
                    } catch (e: Throwable) { post { setUp(0, "Không kiểm tra được, xem lại mạng (${e.message ?: e.javaClass.simpleName})", "Thử lại") } }
                }
            }
            2 -> {
                setUp(3, "Đang tải 0%", "0%")
                thread {
                    try {
                        val f = Updater.download(File(act.cacheDir, "upd")) { pct -> post { upSub.text = "Đang tải $pct%"; upBtn.text = "$pct%" } }
                        apk = f
                        post { setUp(4, "Đã tải xong (${(f.length() / 1048576f).roundToInt()} MB), bấm để cài", "Cài đặt") }
                    } catch (e: Throwable) { post { setUp(2, "Tải lỗi, thử lại (${e.message ?: e.javaClass.simpleName})", "Tải lại") } }
                }
            }
            4 -> install()
        }
    }

    private fun install() {
        val f = apk ?: return
        try {
            if (!act.packageManager.canRequestPackageInstalls()) {
                // máy chưa cho SK Driver cài ứng dụng: mở đúng trang cấp quyền, xong quay lại bấm Cài đặt lần nữa
                upSub.text = "Bật \"Cho phép từ nguồn này\" rồi quay lại bấm Cài đặt"
                act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.packageName)))
                return
            }
            val uri = FileProvider.getUriForFile(act, act.packageName + ".files", f)
            act.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Throwable) { upSub.text = "Không mở được trình cài đặt: ${e.javaClass.simpleName}" }
    }
}
