package vn.sklight.app

import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Giới hạn tốc độ của đoạn đường đang chạy, từ hai nguồn:
 * 1) biển đọc được trên màn hình app bản đồ (ScreenReader), tươi trong 10 giây;
 * 2) dữ liệu OpenStreetMap theo vị trí GPS (tag maxspeed), tra qua Overpass khi không có nguồn 1. Cần mạng; nhiều đoạn đường chưa có dữ liệu.
 * Kết quả ghi vào [S.speedLimit] (0 = chưa biết). Chưa kiểm chứng trên xe thật.
 */
object Limit {
    /** Gọi máy chủ bản đồ. Android thay bằng cách có bộ chứng chỉ gốc riêng cho màn xe đời cũ. */
    var goiOsm: suspend (String, String) -> TraLoi = { url, than -> may.goi(url, than, DAU, 18000) }
    val DAU get() = mapOf("Content-Type" to "application/x-www-form-urlencoded", "User-Agent" to "SK-Light/${S.VER}")
    /** Giới hạn vừa xét lại (Android: biển nổi trên app khác). */
    var khiDoi: () -> Unit = {}
    /** Nơi đọc bảng đường tải về, không để trên luồng giao diện. */
    var luongNen: CoroutineContext = Dispatchers.Default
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

    /** Biển đọc được trên màn hình (km/h). */
    fun setScreen(v: Int) { scr = v; scrAt = gio(); update() }
    fun clearScreen() { scr = 0; update() }
    fun clearOsm() { osm = 0; update() }

    fun update() {
        val now = gio()
        val from = if (scr > 0 && now - scrAt < 10000) 1 else if (S.limitOsm.value && osm > 0 && now - osmAt < 90000) 2 else 0
        val v = when (from) { 1 -> scr; 2 -> osm; else -> 0 }
        // 1.4.182: đã tải được dữ liệu bản đồ mở quanh xe mà đoạn đang đi không ghi giới hạn → hiện "Chưa có dữ liệu đoạn này" thay vì để trống
        val nd = from == 0 && S.limitOsm.value && !areaLat.isNaN() && now - areaAt < 15 * 60000L
        henGio.sau(0) {
            if (S.limitNoData.value != nd) S.limitNoData.value = nd
            val o = S.speedLimit.intValue; val same = from == src; src = from; source = from
            // "giới hạn giảm" chỉ báo khi cùng một nguồn đổi số; đổi nguồn (biển trên màn hình hết hạn, chuyển sang số của bản đồ mở) không phải biển mới
            if (o != v) { S.speedLimit.intValue = v; if (same && from != 2 && o > 0 && v > 0 && o - v >= 10) AlertBridge.event(7); AlertBridge.refresh() }
            khiDoi()
        }
    }

    // Vùng đường đã tải (1.4.149): tải một lần các đoạn có maxspeed trong bán kính 400 m rồi tra tại máy cho mọi vị trí trong vùng,
    // ra gần mép vùng (cách tâm > 250 m) hoặc quá 15 phút mới tải lại. Trước đây mỗi 12 giây gọi máy chủ một lần → hay hết giờ chờ.
    // 1.4.268: tải cả đường KHÔNG ghi giới hạn, để biết xe đang ở đường nào thay vì mượn số của đường bên (xem KhopDuong)
    @Volatile private var ways: List<KhopDuong.Duong> = emptyList()
    @Volatile private var huong: Float? = null          // hướng xe chạy theo GPS, giữ số cuối khi xe chậm
    @Volatile private var areaLat = Double.NaN
    @Volatile private var areaLon = Double.NaN
    @Volatile private var areaAt = 0L
    private var fails = 0

    /** Gọi mỗi lần GPS có vị trí mới. */
    fun onLocation(lat: Double, lon: Double, kmh: Float, bearing: Float? = null) {
        if (bearing != null && kmh >= 8f) huong = bearing
        if (kmh < 5f && osm > 0) osmAt = gio()      // xe đứng yên (chờ đèn đỏ): vẫn là đoạn đường đó, giữ giới hạn đã tra
        if (S.limitOsm.value && kmh >= 5f && !areaLat.isNaN() && dist(lat, lon, areaLat, areaLon) < 380.0) {
            val v = nearest(lat, lon); osm = v; osmAt = gio()
        }
        update()
        if (!S.limitOsm.value || kmh < 5f || busy) return
        val now = gio()
        val inArea = !areaLat.isNaN() && dist(lat, lon, areaLat, areaLon) < 250.0 && now - areaAt < 15 * 60000L
        if (inArea) return
        val wait = if (fails > 0) minOf(10000L * fails, 60000L) else 5000L
        if (now - qAt < wait) return
        qAt = now; qLat = lat; qLon = lon; busy = true
        Act.chay {
            try {
                val w = load(lat, lon)
                ways = w; areaLat = lat; areaLon = lon; areaAt = gio(); fails = 0
                osm = nearest(lat, lon); osmAt = gio()
                note("tra OSM " + lich().let { "${hai(it.gio)}:${hai(it.phut)}:${hai(it.giay)}" } + ": " + qInfo + " → " + (if (osm > 0) "${osm} km/h" else "chỗ này chưa có số"))
            } catch (e: Exception) { fails++; note("tra OSM lỗi (lần $fails): ${e::class.simpleName} ${e.message?.take(220) ?: ""} · ngày trên máy: ${lich().let { "${hai(it.ngay)}/${hai(it.thang)}/${it.nam}" }}") }
            busy = false
            update()
        }
    }

    private fun nearest(lat: Double, lon: Double): Int = KhopDuong.chon(lat, lon, huong, ways, osm)

    @Volatile private var qInfo = ""
    private fun hai(v: Int) = v.toString().padStart(2, '0')
    private fun note(t: String) { henGio.sau(0) { S.limitNote.value = t } }

    private fun dist(a: Double, b: Double, c: Double, d: Double): Double {
        val k = 111320.0
        return hypot((a - c) * k, (b - d) * k * cos(a * PI / 180))
    }

    private fun parse(s: String): Int {
        val t = s.trim().lowercase()
        Regex("^(\\d{2,3})(\\s*km/h)?$").find(t)?.let { return it.groupValues[1].toInt().takeIf { v -> v in 5..130 } ?: 0 }
        Regex("^(\\d{2,3})\\s*mph$").find(t)?.let { return (it.groupValues[1].toInt() * 1.609).roundToInt().takeIf { v -> v in 5..130 } ?: 0 }
        return 0
    }

    // Máy chủ Overpass: thử lần lượt, máy chủ nào trả lời trước thì dùng tiếp lần sau
    private val SERVERS = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter", "https://maps.mail.ru/osm/tools/overpass/api/interpreter")
    @Volatile private var good = 0

    private suspend fun load(lat: Double, lon: Double): List<KhopDuong.Duong> {
        val q = "[out:json][timeout:15];way(around:400,$lat,$lon)[\"highway\"~\"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|road)(_link)?$\"];out tags geom;"
        var last: Exception? = null; var firstErr = ""
        for (k in SERVERS.indices) {
            val i = (good + k) % SERVERS.size
            try {
                val r = goiOsm(SERVERS[i], "data=" + maHoaUrl(q))
                if (r.ma != 200) { last = Exception("máy chủ ${i + 1} trả mã ${r.ma}"); if (k == 0) firstErr = last.message ?: ""; continue }
                val out = withContext(luongNen) { docDuong(r.chu) }
                good = i
                qInfo = "máy chủ ${i + 1}, ${out.count { it.v > 0 }} trên ${out.size} đoạn đường có giới hạn trong 400 m" + if (out.none { it.v > 0 }) " (OSM chưa có dữ liệu khu này)" else ""
                return out
            } catch (e: Exception) { last = Exception("máy chủ ${i + 1}: " + (e.message ?: e::class.simpleName ?: "").replace("javax.net.ssl.SSLHandshakeException: ", "").replace("java.security.cert.CertificateException: ", "").take(140), e) }
            if (k == 0) firstErr = last?.message ?: ""
        }
        throw Exception(firstErr + if (last?.message != firstErr) " | " + (last?.message ?: "") else "")
    }

    private fun docDuong(chu: String): List<KhopDuong.Duong> {
        val d = Js.doc(chu); if (d.o["elements"] !is List<*>) throw Exception("trả về rỗng")
        return d.optList("elements").mapNotNull { x ->
            val e = x as? Js ?: return@mapNotNull null
            if (e.o["geometry"] !is List<*>) return@mapNotNull null
            KhopDuong.Duong(parse(e.optJs("tags")?.optString("maxspeed") ?: ""), e.optList("geometry").mapNotNull { g -> (g as? Js)?.let { doubleArrayOf(it.optDouble("lat"), it.optDouble("lon")) } })
        }
    }
}

/** Mã hóa chữ để gửi theo kiểu biểu mẫu web. */
fun maHoaUrl(s: String): String = buildString {
    for (b in s.encodeToByteArray()) { val c = b.toInt() and 0xFF; val k = c.toChar(); if (k in 'a'..'z' || k in 'A'..'Z' || k in '0'..'9' || k in "-_.~") append(k) else { append('%'); append(hex2(c)) } }
}
