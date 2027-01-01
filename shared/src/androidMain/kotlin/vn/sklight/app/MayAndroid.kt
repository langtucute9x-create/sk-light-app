package vn.sklight.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val TAI_NGUYEN = "composeResources/vn.sklight.app.res/"

@SuppressLint("HardwareIds")
class MayAndroid(c: Context, override val phienBan: String) : May {
    val ctx: Context = c.applicationContext ?: c
    override val laIphone = false
    override fun kho(ten: String): Kho = KhoAndroid(ctx.getSharedPreferences(ten, Context.MODE_PRIVATE))
    override fun docTep(duong: String): ByteArray = ctx.assets.open(TAI_NGUYEN + duong).use { it.readBytes() }
    override fun bao(chu: String, lau: Boolean) { try { Toast.makeText(ctx, chu, if (lau) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show() } catch (_: Exception) {} }
    override fun moTrang(url: String) { try { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
    override fun giuManSang(giu: Boolean) {}                 // màn hình chờ của Android tự giữ sáng ở IdleScreen
    override fun saoChep(nhan: String, chu: String) { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(nhan, chu)) }
    /** App gắn bộ đọc của mình vào (Speaker ở phần Android). */
    var doc: (String) -> Unit = {}
    override fun noi(cau: String) = doc(cau)
    var docLoi: (String) -> Unit = {}
    override fun noiLoi(cau: String) = docLoi(cau)
    override fun goiDien(so: String) {
        try { ctx.startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$so")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: Exception) { Notice.show(L.tr("Hotline: 0868 055 555"), true) }
    }
    override val tenMay: String get() = Build.MANUFACTURER + " " + Build.MODEL
    override val maMay: String by lazy {
        val a = try { Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "" } catch (_: Exception) { "" }
        if (a.length >= 8) "a-$a" else ""
    }
    override val lanBat: Int get() = try { Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT) } catch (_: Exception) { 0 }
    override val coMang: Boolean get() = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    } catch (_: Exception) { true }
    override suspend fun goi(url: String, than: String?, dau: Map<String, String>, choMs: Int): TraLoi = withContext(Dispatchers.IO) {
        val u = URL(url).openConnection() as HttpURLConnection
        try {
            u.connectTimeout = 10000; u.readTimeout = choMs
            if (than != null) { u.requestMethod = "POST"; u.doOutput = true; u.setRequestProperty("Content-Type", "application/json") }
            for ((k, v) in dau) u.setRequestProperty(k, v)
            if (than != null) {
                u.outputStream.use { it.write(than.toByteArray(Charsets.UTF_8)) }
            }
            val ma = u.responseCode
            TraLoi(ma, (if (ma in 200..299) u.inputStream else u.errorStream)?.bufferedReader()?.use { it.readText() } ?: "")
        } catch (_: SocketTimeoutException) { throw HetGio() }
    }
    @Suppress("DEPRECATION")
    override val soBan: Int by lazy { try { val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0); if (Build.VERSION.SDK_INT >= 28) p.longVersionCode.toInt() else p.versionCode } catch (_: Exception) { 0 } }
    override suspend fun tai(url: String, toiDa: Int, co: Long, tien: (Int) -> Unit): ByteArray = withContext(Dispatchers.IO) {
        val u = URL(url).openConnection() as HttpURLConnection
        try {
            u.connectTimeout = 10000; u.readTimeout = 20000
            if (u.responseCode != 200) throw Exception("HTTP ${u.responseCode}")
            val het = if (u.contentLengthLong > 0) u.contentLengthLong else co
            val ra = java.io.ByteArrayOutputStream(); val b = ByteArray(16 * 1024); var cu = -1
            u.inputStream.use { v ->
                while (true) {
                    val n = v.read(b); if (n < 0) break
                    ra.write(b, 0, n); if (ra.size() > toiDa) throw Exception("tệp quá lớn")
                    if (het > 0) { val p = (ra.size() * 100L / het).toInt().coerceIn(0, 100); if (p != cu) { cu = p; withContext(Dispatchers.Main) { tien(p) } } }
                }
            }
            ra.toByteArray()
        } catch (_: SocketTimeoutException) { throw HetGio() }
    }
    override fun chiaSe(chu: String) {
        val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, chu) }
        ctx.startActivity(Intent.createChooser(i, "SK Light").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Đọc sai kiểu (tệp cài đặt hỏng) thì trả về mặc định, không sập. */
class KhoAndroid(private val sp: SharedPreferences) : Kho {
    private inline fun <T> thu(d: T, f: () -> T): T = try { f() } catch (_: ClassCastException) { d }
    override fun chuoi(k: String, d: String) = thu(d) { sp.getString(k, d) ?: d }
    override fun so(k: String, d: Int) = thu(d) { sp.getInt(k, d) }
    override fun soLon(k: String, d: Long) = thu(d) { sp.getLong(k, d) }
    override fun co(k: String, d: Boolean) = thu(d) { sp.getBoolean(k, d) }
    override fun coKhoa(k: String) = sp.contains(k)
    @SuppressLint("CommitPrefEdits")
    override fun ghi(f: GhiKho.() -> Unit) {
        val e = sp.edit()
        object : GhiKho {
            override fun dat(k: String, v: String) { e.putString(k, v) }
            override fun dat(k: String, v: Int) { e.putInt(k, v) }
            override fun dat(k: String, v: Long) { e.putLong(k, v) }
            override fun dat(k: String, v: Boolean) { e.putBoolean(k, v) }
            override fun xoa(k: String) { e.remove(k) }
        }.f()
        e.apply()
    }
}

actual fun henGioMay(): HenGio = object : HenGio {
    private val h by lazy { Handler(Looper.getMainLooper()) }
    override fun sau(ms: Long, viec: () -> Unit): Hen { val r = Runnable { viec() }; h.postDelayed(r, ms); return object : Hen { override fun huy() = h.removeCallbacks(r) } }
}
actual fun daBat(): Long = android.os.SystemClock.elapsedRealtime()
actual fun phong(ten: String, dam: androidx.compose.ui.text.font.FontWeight): androidx.compose.ui.text.font.Font =
    androidx.compose.ui.text.font.Font("${TAI_NGUYEN}font/$ten", (may as MayAndroid).ctx.assets, dam)
