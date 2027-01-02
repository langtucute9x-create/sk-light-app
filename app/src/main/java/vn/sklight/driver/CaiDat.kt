package vn.sklight.driver

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import kotlin.concurrent.thread

/**
 * Cài bản mới, 02/01/2027. Trước đây chỉ mở trình cài của máy rồi để nó tự chép tệp 180 MB từ bộ nhớ tạm của app, trong lúc camera và AI vẫn chạy:
 * trên màn hình xe (Android 10) anh phải bấm hơn 10 lần mới cài được, máy không nói lý do.
 * Nay: dừng camera và AI, app tự chép tệp vào phiên cài, chép xong mới hỏi người dùng; hỏng thì tự thử lại, hết lượt thì báo đúng lý do máy trả về.
 */
object CaiDat {
    /** Đang cài: màn hình SK Driver hiện lại cũng chưa được bật camera và AI. */
    @Volatile var dang = false
        private set
    private const val TOI_DA = 3
    private const val VIEC = "vn.sklight.driver.KET_QUA_CAI"
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var nghe: BroadcastReceiver? = null
    private var luot = 0

    /** Có nên tự thử lại không: lỗi chung chung hoặc thiếu chỗ tạm thời thì có; người dùng bấm Hủy, sai chữ ký, máy không hợp thì không. */
    fun thuLai(ma: Int, luot: Int) = luot < TOI_DA && (ma == PackageInstaller.STATUS_FAILURE || ma == PackageInstaller.STATUS_FAILURE_INVALID)

    fun lyDo(ma: Int, chu: String?): String = when (ma) {
        PackageInstaller.STATUS_FAILURE_ABORTED -> "Chưa cài. Bấm Cài đặt để cài lại"
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Máy không đủ chỗ trống. Xóa bớt ứng dụng hoặc tệp rồi bấm lại"
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Máy chặn cài ứng dụng này"
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "Bản đang dùng khác chữ ký. Gỡ SK Driver rồi cài lại"
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Máy này không hợp với bản mới"
        PackageInstaller.STATUS_FAILURE_INVALID -> "Tệp tải về bị lỗi. Tải lại"
        else -> "Máy báo cài không được. Bấm Cài đặt để thử lại"
    } + if (chu.isNullOrBlank() || ma == PackageInstaller.STATUS_FAILURE_ABORTED) "" else " (${chu.take(90)})"

    /** [bao] chạy trên luồng chính: (chữ hiện, xong lượt này chưa). [cachCu] mở trình cài của máy như trước, dùng khi máy không có cách mới. */
    fun cai(c: Context, f: File, bao: (String, Boolean) -> Unit, cachCu: () -> Unit) {
        if (dang) return
        val app = c.applicationContext
        dang = true; luot = 0
        if (DriverService.running) try { app.startService(Intent(app, DriverService::class.java).setAction(DriverService.STOP)) } catch (_: Throwable) {}
        fun thoi(chu: String) { dang = false; boNghe(app); bao(chu, true); if (MainActivity.shown) DriverService.start(app) }
        fun lam() {
            luot++
            bao(if (luot == 1) "Đang chuẩn bị cài…" else "Máy cài chưa được, đang thử lại lần $luot…", false)
            thread {
                try {
                    Thread.sleep(if (luot == 1) 800L else 2500L)            // chờ camera và AI dừng hẳn, máy rảnh tay
                    val may = app.packageManager.packageInstaller
                    for (s in may.mySessions) try { may.abandonSession(s.sessionId) } catch (_: Throwable) {}     // phiên hỏng lần trước còn chiếm chỗ
                    val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                    p.setAppPackageName(app.packageName); p.setSize(f.length())
                    val id = may.createSession(p)
                    may.openSession(id).use { s ->
                        s.openWrite("sk-driver", 0, f.length()).use { ra -> f.inputStream().use { it.copyTo(ra, 256 * 1024) }; s.fsync(ra) }
                        val co = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                        s.commit(PendingIntent.getBroadcast(app, id, Intent(VIEC).setPackage(app.packageName), co).intentSender)
                    }
                } catch (e: Throwable) {
                    Log.w("SKDCAI", "khong tao duoc phien cai", e)
                    main.post { dang = false; boNghe(app); bao("Bấm Cài đặt ở bảng của máy để cài", true); cachCu() }
                }
            }
        }
        boNghe(app)
        nghe = object : BroadcastReceiver() {
            override fun onReceive(x: Context, i: Intent) {
                val ma = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                val chu = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.i("SKDCAI", "luot $luot ket qua $ma $chu")
                when {
                    ma == PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        bao("Bấm Cài đặt ở bảng vừa hiện", false)
                        @Suppress("DEPRECATION") val hoi = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        try { c.startActivity(hoi!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) { dang = false; boNghe(app); cachCu() }
                    }
                    ma == PackageInstaller.STATUS_SUCCESS -> { f.delete(); thoi("Đã cài xong, mở lại SK Driver") }
                    thuLai(ma, luot) -> lam()
                    else -> thoi(lyDo(ma, chu))
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(nghe, IntentFilter(VIEC), Context.RECEIVER_NOT_EXPORTED) else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(nghe, IntentFilter(VIEC))
        lam()
    }

    private fun boNghe(app: Context) { nghe?.let { try { app.unregisterReceiver(it) } catch (_: Throwable) {} }; nghe = null }
}
