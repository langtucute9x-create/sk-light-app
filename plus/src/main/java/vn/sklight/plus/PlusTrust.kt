package vn.sklight.plus

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * SK Light Plus chỉ làm việc cho SK Light (chép từ vn.sklight.app.Trust). Tin theo chứng chỉ ký (SHA-256), không bắt buộc ký cùng một khóa:
 * bản CH Play của mỗi app có khóa riêng do Google giữ, bản tải ngoài ký khóa sklink.
 * App bên kia được tin khi chứng chỉ của nó nằm trong [CERTS] hoặc trùng chứng chỉ của chính app này.
 */
object PlusTrust {
    val CERTS = setOf(
        "0401A2B06E1E3DAC1DCEE50D91795777FBF2B23554872567" + "1789EDFEF1E983F8", // khóa sklink (bản tải ngoài)
        "CA2EF9DAD2FA66C4B2AF03B8E00817AD53C3D7B685533AC8" + "AC352D5D4A4F2E82", // SK Light trên CH Play
        "0CDC6005D66FEB8365AF20027E2154E6" + "206FA4356DD58292277CF62B9826D0A7", // SK Driver trên CH Play
    )
    private val cache = HashMap<String, Pair<Long, Boolean>>()

    @Suppress("DEPRECATION")
    fun certs(c: Context, pkg: String): Set<String> = try {
        val pm = c.packageManager
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val si = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
            if (si == null) null else if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        } else pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
        (sigs ?: emptyArray()).map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { b -> "%02X".format(b) } }.toSet()
    } catch (_: Throwable) { emptySet() }

    /** App [pkg] có được tin không (kết quả nhớ 60 giây). */
    @Synchronized
    fun ok(c: Context, pkg: String): Boolean {
        val now = System.currentTimeMillis()
        cache[pkg]?.let { if (now - it.first < 60_000) return it.second }
        val peer = certs(c, pkg)
        val r = peer.isNotEmpty() && (peer.any { it in CERTS } || peer.any { it in certs(c, c.packageName) })
        cache[pkg] = now to r
        return r
    }

    /** Tin nhắn đến từ [uid] có đúng là app [pkg] và app đó được tin không. */
    fun uidOk(c: Context, uid: Int, pkg: String): Boolean =
        try { uid > 0 && c.packageManager.getPackagesForUid(uid)?.contains(pkg) == true && ok(c, pkg) } catch (_: Throwable) { false }
}
