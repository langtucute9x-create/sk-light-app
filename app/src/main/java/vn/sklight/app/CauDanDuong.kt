package vn.sklight.app

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cầu từ thông báo và màn hình app dẫn đường (Java, nhiều luồng) sang [AlertBridge] dùng chung. */
object CauDanDuong {
    private val SPEED = Regex("(\\d{2,3})\\s*km\\s*/\\s*h", RegexOption.IGNORE_CASE)

    @JvmStatic fun onNav(s: NavState) = AlertBridge.nav(s.dir.toString(), s.distM, s.street ?: "", s.pkg ?: "")
    @JvmStatic fun onNavOff() = AlertBridge.navOff()

    /** Ghi lại thông báo thô của app dẫn đường để xem trong trang Dẫn đường. */
    @JvmStatic fun onRaw(s: NavState) {
        val parts = listOf(s.title, s.text, s.sub, s.big).map { it ?: "" }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return
        val body = parts.joinToString(" | ")
        val line = (s.pkg ?: "") + ": " + body
        val kmh = SPEED.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        henGio.sau(0) {
            if (SA.navLog.firstOrNull() != line) {
                SA.navLog.add(0, line)
                while (SA.navLog.size > 15) SA.navLog.removeAt(SA.navLog.size - 1)
            }
            if (kmh > 0) SA.signSeen.value = "$kmh km/h (${s.pkg})"
        }
    }

    /** Ghi thông báo thô đủ trường (kể cả khi không có chữ tiêu đề/nội dung) để dò app dẫn đường như Vietmap S2OBU. */
    @JvmStatic fun onDump(line: String) {
        henGio.sau(0) {
            if (SA.navDump.firstOrNull() != line) {
                SA.navDump.add(0, line)
                while (SA.navDump.size > 8) SA.navDump.removeAt(SA.navDump.size - 1)
            }
        }
    }
}

// Màn xe đời cũ (lỗi 30/11/2026: "Trust anchor for certification path not found"): máy thiếu chứng chỉ gốc hoặc đồng hồ sai ngày.
// Chỉ dùng cho máy chủ Overpass: thử cách kiểm của máy trước; không được thì tự kiểm chuỗi chứng chỉ với bộ chứng chỉ gốc Mozilla
// gói trong app (res/raw/osm_cas.pem), lấy ngày giữa hạn của chứng chỉ máy chủ thay cho đồng hồ của máy. Tên miền vẫn được kiểm như thường.
private val sslf: javax.net.ssl.SSLSocketFactory? by lazy {
    try {
        val cf = java.security.cert.CertificateFactory.getInstance("X.509")
        val roots = SA.app.resources.openRawResource(R.raw.osm_cas).use { cf.generateCertificates(it) }.map { it as java.security.cert.X509Certificate }
        val tmf = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as java.security.KeyStore?)
        val sys = tmf.trustManagers.first { it is javax.net.ssl.X509TrustManager } as javax.net.ssl.X509TrustManager
        val anchors = (roots + sys.acceptedIssuers.toList()).map { java.security.cert.TrustAnchor(it, null) }.toSet()
        val tm = object : javax.net.ssl.X509TrustManager {
            override fun checkClientTrusted(c: Array<java.security.cert.X509Certificate>, a: String) { throw java.security.cert.CertificateException("không dùng") }
            override fun checkServerTrusted(chain: Array<java.security.cert.X509Certificate>, auth: String) {
                try { sys.checkServerTrusted(chain, auth); return } catch (_: Exception) {}
                if (chain.isEmpty()) throw java.security.cert.CertificateException("chuỗi rỗng")
                val leaf = chain[0]
                val p = java.security.cert.PKIXParameters(anchors).apply { isRevocationEnabled = false; date = java.util.Date((leaf.notBefore.time + leaf.notAfter.time) / 2) }
                val v = java.security.cert.CertPathValidator.getInstance("PKIX")
                var err: Exception? = null
                for (n in 1..chain.size) {          // bỏ dần các chứng chỉ cuối (chứng chỉ ký chéo bởi gốc cũ đã hết hạn)
                    try { v.validate(cf.generateCertPath(chain.take(n)), p); return } catch (e: Exception) { err = e }
                }
                // 1.4.179: ghi tên nơi cấp từng nấc của chuỗi máy chủ gửi về, để biết vì sao không khớp chứng chỉ gốc (lỗi 01/12/2026 dù máy đúng ngày)
                val who = chain.joinToString(" › ") { c -> c.issuerX500Principal.name.split(",").firstOrNull { it.trim().startsWith("CN=") }?.trim()?.removePrefix("CN=") ?: c.issuerX500Principal.name.take(30) }
                throw java.security.cert.CertificateException("nơi cấp: $who · ${err?.message}")
            }
            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = sys.acceptedIssuers
        }
        javax.net.ssl.SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }.socketFactory
    } catch (_: Exception) { null }
}

suspend fun goiOsmAndroid(url: String, than: String): TraLoi = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        sslf?.let { f -> (c as? javax.net.ssl.HttpsURLConnection)?.sslSocketFactory = f }
        c.connectTimeout = 6000; c.readTimeout = 18000; c.requestMethod = "POST"; c.doOutput = true
        for ((k, v) in Limit.DAU) c.setRequestProperty(k, v)
        c.outputStream.use { it.write(than.toByteArray()) }
        val ma = c.responseCode
        TraLoi(ma, if (ma == 200) c.inputStream.bufferedReader().use { it.readText() } else "")
    } finally { c.disconnect() }
}
