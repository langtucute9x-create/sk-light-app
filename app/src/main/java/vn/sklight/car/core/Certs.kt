package vn.sklight.car.core

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import javax.net.ssl.KeyManager
import javax.net.ssl.KeyManagerFactory

/**
 * Nguồn chứng chỉ AAP: không nhúng trong kho/APK, tải lúc chạy bằng nút, ghim SHA-256 của identity.p12.
 * Phần thuần JVM ([sha256Hex], [verify], [keyManagers], [fetchVerified]) test được; phần Android là [ensure]/[load].
 */
object Certs {
    const val SRC = "https://raw.githubusercontent.com/iscle/android-auto-certificates/main/android-auto/latest/"

    /** Ghim SHA-256 (hex) của identity.p12. Để trống tới khi tải thật lần đầu rồi điền; trống = từ chối mọi thứ. */
    const val P12_SHA256 = ""

    /** Mật khẩu tệp p12 công khai của nguồn; xác nhận khi tải thật lần đầu cùng với [P12_SHA256]. */
    const val P12_PASSWORD = "android"

    private const val DIR = "certs"
    private const val P12 = "identity.p12"
    private const val META = "metadata.json"

    fun sha256Hex(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /** Đúng băm đã ghim (không phân biệt hoa thường). Băm ghim rỗng luôn sai. */
    fun verify(data: ByteArray, expectedHex: String): Boolean =
        expectedHex.isNotBlank() && sha256Hex(data).equals(expectedHex.trim(), ignoreCase = true)

    /** Lấy byte qua [fetch] (lỗi mạng = null) và chỉ trả khi khớp băm. */
    fun fetchVerified(fetch: () -> ByteArray, expectedHex: String): ByteArray? {
        val b = try { fetch() } catch (_: Exception) { return null }
        return if (verify(b, expectedHex)) b else null
    }

    /** Dựng KeyManager từ p12 (ném lỗi nếu sai mật khẩu / hỏng). */
    fun keyManagers(p12: ByteArray, password: CharArray): Array<KeyManager> {
        val ks = KeyStore.getInstance("PKCS12").apply { load(ByteArrayInputStream(p12), password) }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, password)
        return kmf.keyManagers
    }

    private fun download(name: String): ByteArray {
        val c = URL(SRC + name).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private fun p12File(ctx: Context) = File(File(ctx.filesDir, DIR), P12)

    /**
     * Tải identity.p12 + metadata.json về bộ nhớ riêng, kiểm băm. Chặn mạng: gọi ngoài luồng chính.
     * @return true nếu đã có bản đúng băm trong máy; false nếu thiếu/sai băm (không ghi gì).
     */
    fun ensure(ctx: Context): Boolean {
        p12File(ctx).takeIf { it.exists() }?.let { if (verify(it.readBytes(), P12_SHA256)) return true }
        val p12 = fetchVerified({ download(P12) }, P12_SHA256) ?: return false
        val meta = try { download(META) } catch (_: Exception) { null }
        val dir = File(ctx.filesDir, DIR).apply { mkdirs() }
        File(dir, P12).writeBytes(p12)
        meta?.let { File(dir, META).writeBytes(it) }
        return true
    }

    /** KeyManager từ bản đã tải; null nếu chưa có / sai băm / hỏng. */
    fun load(ctx: Context): Array<KeyManager>? {
        val f = p12File(ctx).takeIf { it.exists() } ?: return null
        val b = f.readBytes()
        if (!verify(b, P12_SHA256)) return null
        return try { keyManagers(b, P12_PASSWORD.toCharArray()) } catch (_: Exception) { null }
    }
}
