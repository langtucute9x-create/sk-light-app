package vn.sklight.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.widget.Toast

const val TAI_NGUYEN = "composeResources/vn.sklight.app.res/"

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
