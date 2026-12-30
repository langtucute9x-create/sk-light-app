package vn.sklight.app

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import kotlin.math.abs

/**
 * Chạy nền cùng máy (1.4.270). Trước đây chỉ trông vào tín hiệu "khởi động xong" của Android; nhiều màn hình xe / Android box chặn tín hiệu này với app cài thêm, hoặc chỉ ngủ
 * rồi thức chứ không khởi động lại thật nhưng đã tắt hết app, nên SK Light không chạy và không có lời chào (báo 26/12/2026).
 * Giờ có nhiều cửa vào: tín hiệu khởi động (kể cả tên riêng của hãng), quyền đọc thông báo, quyền Hỗ trợ tiếp cận (hai cửa này do chính Android gọi app dậy), Bluetooth vừa nối, máy vừa chỉnh giờ.
 * Cửa nào tới trước cũng bật dịch vụ nền; lời chào mỗi lần khởi động chỉ phát một lần.
 */
object KhoiDong {
    /** Tín hiệu khởi động của Android và tên riêng của vài hãng (khởi động nhanh). */
    val BOOT = setOf(Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON", "android.intent.action.ACTION_BOOT_IPO")

    /**
     * Có phải máy vừa khởi động mà chưa chào không. [boot] = tới từ tín hiệu khởi động; [lan] số lần máy đã khởi động (-1 không biết), [lanDaChao] số đó ở lần chào trước,
     * [upMs] máy đã bật bao lâu, [tuLanChao] mili giây từ lần chào trước (âm hoặc rất lớn khi đồng hồ vừa chỉnh).
     * [upLanChao] máy đã bật bao lâu ở lần chào trước, [nhanh] = tín hiệu khởi động nhanh riêng của hãng (tín hiệu thường có thể tới trễ vài phút nên phải cách xa hơn mới tính là lần mới).
     */
    fun vuaKhoiDong(boot: Boolean, lan: Int, lanDaChao: Int, upMs: Long, tuLanChao: Long, upLanChao: Long, nhanh: Boolean = false): Boolean =
        if (lan > 0 && lan != lanDaChao) boot || upMs < 600_000L
        else if (lan <= 0) boot && abs(tuLanChao) > 120_000L          // máy không cho biết số lần khởi động: chỉ còn cách nhìn đồng hồ
        else boot && (upMs < upLanChao || upMs - upLanChao > if (nhanh) 120_000L else 600_000L)          // khởi động nhanh: số lần không tăng. Đo bằng thời gian máy đã bật vì màn xe hay chỉnh lại đồng hồ lúc khởi động

    /** Máy không có pin thật: khai không có pin, hoặc khai có pin nhưng điện áp bằng 0 (nhiều Android box khai pin giả). */
    fun khongCoPin(coPin: Boolean, dienAp: Int): Boolean = !coPin || dienAp == 0

    private fun sp(c: Context) = c.getSharedPreferences("sklight", Context.MODE_PRIVATE)
    private fun lanMo(c: Context) = try { Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, -1) } catch (_: Exception) { -1 }

    /** Một cửa vào vừa gọi app dậy. [ten] để hiện trong Cài đặt; [xong] gọi khi không cần giữ app nữa. */
    fun vao(ctx: Context, ten: String, boot: Boolean, nhanh: Boolean = false, xong: () -> Unit = {}) {
        val c = ctx.applicationContext
        try {
            SA.init(c)
            if (SA.autoBoot.value && !KeepService.alive && (boot || SA.bgAlways())) SA.syncService(c, true)
            val p = sp(c); val lan = lanMo(c); val up = SystemClock.elapsedRealtime()
            if (!vuaKhoiDong(boot, lan, p.getInt("kdLan", -1), up, System.currentTimeMillis() - p.getLong("kdLuc", 0L), p.getLong("kdUp", 0L), nhanh)) {
                // người dùng mở app trước khi tín hiệu khởi động tới: máy vẫn cho tự chạy
                if (boot && p.getString("kdCua", null) == "") p.edit().putString("kdCua", ten).putInt("kdGiay", (up / 1000).toInt()).apply()
                xong(); return
            }
            p.edit().putInt("kdLan", lan).putLong("kdLuc", System.currentTimeMillis()).putLong("kdUp", up).putString("kdCua", ten).putInt("kdGiay", (up / 1000).toInt()).apply()
            Greet.onBoot(c, xong)
            // tự mở giao diện nếu người dùng bật. Box khởi động xong còn tự bật launcher / app của hãng lên trước nên một lần mở hay bị đè: thử lại nhiều lần (app đã lên thì openUi tự dừng)
            if (SA.autoOpen.value) { val h = Handler(Looper.getMainLooper()); for (t in longArrayOf(4000, 12000, 25000, 45000, 70000)) h.postDelayed({ SA.openUi(c, true) }, t) }
        } catch (_: Exception) { xong() }
    }

    /** Người dùng tự mở app: nếu từ lúc máy khởi động chưa cửa nào chạy thì ghi lại là máy này không cho SK Light tự chạy. */
    fun moTay(ctx: Context) {
        try {
            val c = ctx.applicationContext; val p = sp(c); val lan = lanMo(c); val moi = lan > 0 && lan != p.getInt("kdLan", -1)
            val dau = !p.contains("kdLan")          // mới cài hoặc mới lên bản này: chưa biết máy có cho tự chạy không
            val e = p.edit(); if (moi) { e.putInt("kdLan", lan); if (!dau) e.putString("kdCua", "") }
            if (moi) e.putLong("kdLuc", System.currentTimeMillis()).putLong("kdUp", SystemClock.elapsedRealtime())
            e.apply()
        } catch (_: Exception) {}
    }

    /** Lần máy khởi động gần nhất: null chưa biết, "" = không tự chạy, còn lại = cửa đã gọi app dậy và sau bao nhiêu giây. */
    fun ketQua(c: Context): Pair<String, Int>? = sp(c).getString("kdCua", null)?.let { it to sp(c).getInt("kdGiay", 0) }
}
