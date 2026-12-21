package vn.sklight.app

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Giới hạn tốc độ của đoạn đường đang chạy, từ hai nguồn:
 * 1) biển đọc được trên màn hình app bản đồ (ScreenReader), tươi trong 10 giây; hoặc số Waze gửi thẳng (WazeLink, ưu tiên, tươi 6 giây);
 * 2) dữ liệu OpenStreetMap theo vị trí GPS (tag maxspeed), tra qua Overpass khi không có nguồn 1. Cần mạng; nhiều đoạn đường chưa có dữ liệu.
 * Kết quả ghi vào [S.speedLimit] (0 = chưa biết). Chưa kiểm chứng trên xe thật.
 */
object Limit {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var scr = 0
    @Volatile private var scrAt = 0L
    @Volatile private var osm = 0
    @Volatile private var osmAt = 0L
    private var qAt = 0L
    private var qLat = Double.NaN
    private var qLon = Double.NaN
    @Volatile private var busy = false
    /** Nguồn của giới hạn đang dùng (đọc từ luồng khác): 1 app bản đồ, 2 bản đồ mở, 0 chưa có. */
    @Volatile var source = 0
    private var src = 0          // nguồn của giới hạn đang dùng: 1 màn hình app bản đồ, 2 bản đồ mở, 0 chưa có

    @Volatile private var wz = 0
    @Volatile private var wzAt = 0L
    /** Giới hạn Waze gửi thẳng qua SK Light Plus (0 = đoạn này Waze không có số). Chắc hơn biển đọc từ màn hình nên được ưu tiên. */
    fun setWaze(v: Int) { if (v == wz && v == 0) return; wz = v; wzAt = System.currentTimeMillis(); update() }

    /** Biển đọc được trên màn hình (km/h). */
    fun setScreen(v: Int) { scr = v; scrAt = System.currentTimeMillis(); update() }
    fun clearScreen() { scr = 0; update() }
    fun clearOsm() { osm = 0; update() }

    fun update() {
        val now = System.currentTimeMillis()
        // Waze trực tiếp tính chung nguồn 1 (app bản đồ): SK Driver và bộ xác nhận biển hiểu nguồn 1 là "biển của app bản đồ"
        val wzOk = wz > 0 && now - wzAt < 6000
        val from = if (wzOk || (scr > 0 && now - scrAt < 10000)) 1 else if (S.limitOsm.value && osm > 0 && now - osmAt < 90000) 2 else 0
        val v = when (from) { 1 -> if (wzOk) wz else scr; 2 -> osm; else -> 0 }
        // 1.4.182: đã tải được dữ liệu bản đồ mở quanh xe mà đoạn đang đi không ghi giới hạn → hiện "Chưa có dữ liệu đoạn này" thay vì để trống
        val nd = from == 0 && S.limitOsm.value && !areaLat.isNaN() && now - areaAt < 15 * 60000L
        main.post {
            if (S.limitNoData.value != nd) S.limitNoData.value = nd
            val o = S.speedLimit.intValue; val same = from == src; src = from; source = from
            // "giới hạn giảm" chỉ báo khi cùng một nguồn đổi số; đổi nguồn (biển trên màn hình hết hạn, chuyển sang số của bản đồ mở) không phải biển mới
            if (o != v) { S.speedLimit.intValue = v; if (same && o > 0 && v > 0 && o - v >= 10) AlertBridge.event(7); AlertBridge.refresh() }
            LimitSign.sync()
        }
    }

    // Vùng đường đã tải (1.4.149): tải một lần các đoạn có maxspeed trong bán kính 400 m rồi tra tại máy cho mọi vị trí trong vùng,
    // ra gần mép vùng (cách tâm > 250 m) hoặc quá 15 phút mới tải lại. Trước đây mỗi 12 giây gọi máy chủ một lần → hay hết giờ chờ.
    private class Way(val v: Int, val g: List<DoubleArray>)
    @Volatile private var ways: List<Way> = emptyList()
    @Volatile private var areaLat = Double.NaN
    @Volatile private var areaLon = Double.NaN
    @Volatile private var areaAt = 0L
    private var fails = 0

    /** Gọi mỗi lần GPS có vị trí mới. */
    fun onLocation(lat: Double, lon: Double, kmh: Float) {
        if (kmh < 5f && osm > 0) osmAt = System.currentTimeMillis()      // xe đứng yên (chờ đèn đỏ): vẫn là đoạn đường đó, giữ giới hạn đã tra
        if (S.limitOsm.value && kmh >= 5f && !areaLat.isNaN() && dist(lat, lon, areaLat, areaLon) < 380.0) {
            val v = nearest(lat, lon); osm = v; osmAt = System.currentTimeMillis()
        }
        update()
        if (!S.limitOsm.value || kmh < 5f || busy) return
        val now = System.currentTimeMillis()
        val inArea = !areaLat.isNaN() && dist(lat, lon, areaLat, areaLon) < 250.0 && now - areaAt < 15 * 60000L
        if (inArea) return
        val wait = if (fails > 0) minOf(10000L * fails, 60000L) else 5000L
        if (now - qAt < wait) return
        qAt = now; qLat = lat; qLon = lon; busy = true
        Thread {
            try {
                val w = load(lat, lon)
                ways = w; areaLat = lat; areaLon = lon; areaAt = System.currentTimeMillis(); fails = 0
                osm = nearest(lat, lon); osmAt = System.currentTimeMillis()
                note("tra OSM " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + ": " + qInfo + " → " + (if (osm > 0) "${osm} km/h" else "chỗ này chưa có số"))
            } catch (e: Exception) { fails++; note("tra OSM lỗi (lần $fails): ${e.javaClass.simpleName} ${e.message?.take(220) ?: ""} · ngày trên máy: ${java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US).format(java.util.Date())}") }
            busy = false
            update()
        }.start()
    }

    private fun nearest(lat: Double, lon: Double): Int {
        var best = 0; var bestD = Double.MAX_VALUE
        for (w in ways) {
            var d = Double.MAX_VALUE
            for (j in 0 until w.g.size - 1) d = minOf(d, segDist(lat, lon, w.g[j], w.g[j + 1]))
            if (d < bestD) { bestD = d; best = w.v }
        }
        return if (bestD <= 30.0) best else 0
    }

    @Volatile private var qInfo = ""
    private fun note(t: String) { main.post { S.limitNote.value = t } }

    private fun dist(a: Double, b: Double, c: Double, d: Double): Double {
        val k = 111320.0
        return hypot((a - c) * k, (b - d) * k * cos(Math.toRadians(a)))
    }

    /** Khoảng cách (m) từ điểm tới đoạn thẳng AB, tính trên mặt phẳng cục bộ. */
    private fun segDist(lat: Double, lon: Double, a: DoubleArray, b: DoubleArray): Double {
        val k = 111320.0; val kx = k * cos(Math.toRadians(lat))
        val px = (lon - a[1]) * kx; val py = (lat - a[0]) * k
        val bx = (b[1] - a[1]) * kx; val by = (b[0] - a[0]) * k
        val l2 = bx * bx + by * by
        val t = if (l2 < 1e-6) 0.0 else ((px * bx + py * by) / l2).coerceIn(0.0, 1.0)
        return hypot(px - bx * t, py - by * t)
    }

    private fun parse(s: String): Int {
        val t = s.trim().lowercase()
        Regex("^(\\d{2,3})(\\s*km/h)?$").find(t)?.let { return it.groupValues[1].toInt().takeIf { v -> v in 5..130 } ?: 0 }
        Regex("^(\\d{2,3})\\s*mph$").find(t)?.let { return Math.round(it.groupValues[1].toInt() * 1.609).toInt().takeIf { v -> v in 5..130 } ?: 0 }
        return 0
    }

    // Máy chủ Overpass: thử lần lượt, máy chủ nào trả lời trước thì dùng tiếp lần sau
    private val SERVERS = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter", "https://maps.mail.ru/osm/tools/overpass/api/interpreter")
    @Volatile private var good = 0

    // Màn xe đời cũ (lỗi 30/11/2026: "Trust anchor for certification path not found"): máy thiếu chứng chỉ gốc hoặc đồng hồ sai ngày.
    // Chỉ dùng cho máy chủ Overpass: thử cách kiểm của máy trước; không được thì tự kiểm chuỗi chứng chỉ với bộ chứng chỉ gốc Mozilla
    // gói trong app (res/raw/osm_cas.pem), lấy ngày giữa hạn của chứng chỉ máy chủ thay cho đồng hồ của máy. Tên miền vẫn được kiểm như thường.
    private val sslf: javax.net.ssl.SSLSocketFactory? by lazy {
        try {
            val cf = java.security.cert.CertificateFactory.getInstance("X.509")
            val roots = S.app.resources.openRawResource(R.raw.osm_cas).use { cf.generateCertificates(it) }.map { it as java.security.cert.X509Certificate }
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

    private fun load(lat: Double, lon: Double): List<Way> {
        val q = "[out:json][timeout:15];way(around:400,$lat,$lon)[\"highway\"][\"maxspeed\"];out tags geom;"
        var last: Exception? = null; var firstErr = ""
        for (k in SERVERS.indices) {
            val i = (good + k) % SERVERS.size
            try {
                val c = URL(SERVERS[i]).openConnection() as HttpURLConnection
                sslf?.let { f -> (c as? javax.net.ssl.HttpsURLConnection)?.sslSocketFactory = f }
                c.connectTimeout = 6000; c.readTimeout = 18000; c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("User-Agent", "SK-Light/${S.VER}")
                c.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
                if (c.responseCode != 200) { val rc = c.responseCode; c.disconnect(); last = Exception("máy chủ ${i + 1} trả mã $rc"); continue }
                val body = c.inputStream.bufferedReader().use { it.readText() }
                c.disconnect()
                val els = JSONObject(body).optJSONArray("elements") ?: throw Exception("trả về rỗng")
                val out = ArrayList<Way>()
                for (n in 0 until els.length()) {
                    val e = els.getJSONObject(n)
                    val v = parse(e.optJSONObject("tags")?.optString("maxspeed") ?: "")
                    if (v == 0) continue
                    val g = e.optJSONArray("geometry") ?: continue
                    out.add(Way(v, (0 until g.length()).map { val p = g.getJSONObject(it); doubleArrayOf(p.getDouble("lat"), p.getDouble("lon")) }))
                }
                good = i
                qInfo = "máy chủ ${i + 1}, ${out.size} đoạn có giới hạn trong 400 m" + if (out.isEmpty()) " (OSM chưa có dữ liệu khu này)" else ""
                return out
            } catch (e: Exception) { last = Exception("máy chủ ${i + 1}: " + (e.message ?: e.javaClass.simpleName).replace("javax.net.ssl.SSLHandshakeException: ", "").replace("java.security.cert.CertificateException: ", "").take(140), e) }
            if (k == 0) firstErr = last?.message ?: ""
        }
        throw Exception(firstErr + if (last?.message != firstErr) " | " + (last?.message ?: "") else "")
    }

    @Suppress("unused")
    private fun query(lat: Double, lon: Double): Int {
        val q = "[out:json][timeout:6];way(around:30,$lat,$lon)[\"highway\"][\"maxspeed\"];out tags geom;"
        val c = URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 7000; c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("User-Agent", "SK-Light/${S.VER}")
        c.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
        if (c.responseCode != 200) { val rc = c.responseCode; c.disconnect(); qInfo = "máy chủ trả mã $rc"; return 0 }
        val body = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        val els = JSONObject(body).optJSONArray("elements") ?: run { qInfo = "trả về rỗng"; return 0 }
        qInfo = if (els.length() == 0) "không có đoạn đường nào trong 30 m ghi giới hạn (OSM chưa có dữ liệu)" else "${els.length()} đoạn có giới hạn trong 30 m"
        var best = 0; var bestD = Double.MAX_VALUE
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val v = parse(e.optJSONObject("tags")?.optString("maxspeed") ?: "")
            if (v == 0) continue
            val g = e.optJSONArray("geometry") ?: continue
            var d = Double.MAX_VALUE
            for (j in 0 until g.length() - 1) {
                val p = g.getJSONObject(j); val n = g.getJSONObject(j + 1)
                d = minOf(d, segDist(lat, lon, doubleArrayOf(p.getDouble("lat"), p.getDouble("lon")), doubleArrayOf(n.getDouble("lat"), n.getDouble("lon"))))
            }
            if (d < bestD) { bestD = d; best = v }
        }
        return if (bestD <= 30.0) best else 0
    }
}
