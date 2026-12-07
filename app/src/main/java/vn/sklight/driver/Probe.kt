package vn.sklight.driver

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/** Mạng Wi-Fi đang nối. Wi-Fi của camera không có internet nên Android hay đẩy kết nối sang 4G: mọi kết nối tới camera phải ép đi qua Wi-Fi. */
object Net {
    fun wifi(c: Context): Network? = try {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    } catch (_: Throwable) { null }

    /** Trước khi mở luồng hình: nếu địa chỉ hình chính là camera đang nối Wi-Fi thì bảo camera (dòng Novatek) bật xem trực tiếp. */
    fun wake(c: Context, host: String?) {
        try { val n = wifi(c) ?: return; if (host != null && host == gateway(c)) Probe.novatekWake(n, host, false) } catch (_: Throwable) {}
    }

    /** Địa chỉ của camera (cổng mạng của Wi-Fi đang nối), ví dụ 192.168.1.254. */
    fun gateway(c: Context): String? = try {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val lp = wifi(c)?.let { cm.getLinkProperties(it) }
        lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
            ?: lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress?.substringBeforeLast('.')?.plus(".1")
    } catch (_: Throwable) { null }
}

/**
 * Địa chỉ luồng hình của các dòng camera hành trình thông dụng (theo cách app xem camera của hãng kết nối) và việc tự dò.
 * src: 1 MJPEG, 2 RTSP.
 */
object Probe {
    class Preset(val name: String, val src: Int, val url: String)

    val LIST = listOf(
        Preset("Novatek (192.168.1.254), RTSP", 2, "rtsp://192.168.1.254/xxx.mov"),
        Preset("Novatek (192.168.1.254), MJPEG", 1, "http://192.168.1.254:8192"),
        Preset("MStar / SigmaStar (192.168.1.1), camera trước", 2, "rtsp://192.168.1.1:554/264_rt/XXX.sd"),
        Preset("MStar / SigmaStar (192.168.1.1), camera sau", 2, "rtsp://192.168.1.1:554/264_rt/rear.sd"),
        Preset("AIT / iCatch (192.72.1.1)", 2, "rtsp://192.72.1.1/liveRTSP/av4"),
        Preset("HiSilicon (192.168.0.1), kênh 12 (đoán)", 2, "rtsp://192.168.0.1:554/livestream/12"),
        Preset("HiSilicon (192.168.0.1), kênh 11 (đoán)", 2, "rtsp://192.168.0.1:554/livestream/11")
    )

    /** Kết quả: preset tìm được (null nếu không), kèm câu mô tả để hiện cho người dùng. */
    class Result(val hit: Preset?, val msg: String)

    @Volatile var busy = false

    fun run(c: Context, progress: (String) -> Unit): Result {
        busy = true
        try {
            val net = Net.wifi(c) ?: return Result(null, "Máy chưa nối Wi-Fi. Nối vào Wi-Fi của camera rồi dò lại.")
            val gw = Net.gateway(c)
            val cands = ArrayList<Preset>()
            var refused = ""
            val seen = HashMap<String, Int>()
            // địa chỉ camera thật (cổng mạng Wi-Fi) thử trước với mọi kiểu đường dẫn, rồi tới các địa chỉ cố định của từng dòng
            if (gw != null) for (p in LIST) if (!p.name.contains("camera sau")) {
                val u = Uri.parse(p.url)
                cands.add(Preset("Camera ở $gw", p.src, p.url.replace(u.host ?: "", gw)))
            }
            for (p in LIST) if (!p.name.contains("camera sau") && cands.none { it.url == p.url }) cands.add(p)
            // Camera dòng Novatek (cổng mạng thường là 192.168.1.254) chỉ mở luồng hình sau khi app bảo nó "bắt đầu xem trực tiếp":
            // gọi trước lệnh đó (giống app của hãng). Camera dòng khác không hiểu lệnh thì bỏ qua.
            val web = if (gw != null) novatekWake(net, gw, false) else -1
            fun pass(): Preset? {
                val dead = HashSet<String>() // máy chủ:cổng không mở, khỏi thử lại
                for ((i, p) in cands.withIndex()) {
                    val u = Uri.parse(p.url)
                    val host = u.host ?: continue
                    val port = if (u.port > 0) u.port else if (p.src == 2) 554 else 80
                    progress("Đang dò ${i + 1}/${cands.size}: $host")
                    if ("$host:$port" in dead) continue
                    val r = if (p.src == 2) rtsp(net, host, port, p.url) else mjpeg(net, p.url)
                    if (r == 1) return p
                    if (r < 0) dead.add("$host:$port") else if (refused.isEmpty()) refused = "$host:$port"
                    seen["$host:$port"] = r
                }
                return null
            }
            pass()?.let { return Result(it, "Đã tìm thấy camera: ${it.url}") }
            // Camera có trả lời ở cổng web mà chưa có hình: chuyển sang chế độ quay phim rồi bật xem trực tiếp, chờ một chút, dò lại
            if (gw != null && web >= 0) {
                progress("Đang bật xem trực tiếp trên camera…")
                novatekWake(net, gw, true)
                try { Thread.sleep(1500) } catch (_: InterruptedException) {}
                pass()?.let { return Result(it, "Đã tìm thấy camera: ${it.url}") }
            }
            // Không thấy: ghi rõ từng cổng của camera để người dùng chụp gửi SK
            val diag = if (gw == null) " [${netInfo(c)}]" else {
                fun st(k: String) = when (seen["$gw:$k"]) { null, -1 -> "đóng"; else -> "mở" }
                " [$gw · web ${if (web >= 0) "có trả lời" else "không trả lời"} · cổng 554 ${st("554")} · cổng 8192 ${st("8192")} · ${netInfo(c)} · ${portScan(net, gw)}]"
            }
            return Result(null, if (refused.isNotEmpty() || web >= 0) "Thấy camera nhưng chưa lấy được hình.$diag Chụp màn hình này gửi SK kèm tên camera."
                else "Không thấy camera nào.$diag Kiểm tra máy đã nối đúng Wi-Fi của camera chưa; tắt app xem camera của hãng nếu đang mở.")
        } catch (e: Throwable) { return Result(null, "Lỗi khi dò: ${e.javaClass.simpleName}") } finally { busy = false }
    }

    /** Hỏi camera bằng lệnh RTSP DESCRIBE. 1 = có luồng hình, 0 = camera trả lời nhưng không có đường dẫn này, -1 = không nối được. */
    private fun rtsp(net: Network, host: String, port: Int, url: String): Int {
        var s: Socket? = null
        try {
            s = net.socketFactory.createSocket()
            s.connect(InetSocketAddress(host, port), 2500)
            s.soTimeout = 2000
            s.getOutputStream().write("DESCRIBE $url RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: SKDriver\r\nAccept: application/sdp\r\n\r\n".toByteArray())
            val buf = ByteArray(64)
            val n = s.getInputStream().read(buf)
            if (n <= 0) return 0
            val line = String(buf, 0, n).substringBefore('\r')
            return if (line.startsWith("RTSP/") && line.contains(" 200")) 1 else 0
        } catch (_: java.net.SocketTimeoutException) { return if (s?.isConnected == true) 0 else -1 } catch (_: Throwable) { return -1 } finally { try { s?.close() } catch (_: Throwable) {} }
    }

    /** Thông tin mạng để chẩn đoán: số mạng Wi-Fi đang nối, địa chỉ của máy trên từng mạng, có VPN không. */
    private fun netInfo(c: Context): String = try {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION") val all = cm.allNetworks
        val wifis = all.filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        val vpn = all.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
        "Wi-Fi ${wifis.size}: " + wifis.joinToString(" / ") { n ->
            val lp = cm.getLinkProperties(n)
            (lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress ?: "?") + "→" +
                (lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress ?: "không có cổng mạng")
        } + (if (vpn) " · ĐANG BẬT VPN" else "")
    } catch (e: Throwable) { "mạng: ${e.javaClass.simpleName}" }

    /** Thử nối thẳng các cổng thường gặp của camera, ghi rõ lỗi: qua Wi-Fi (ép) và qua mạng mặc định của máy. */
    private fun portScan(net: Network, host: String): String {
        fun tryPort(port: Int, bound: Boolean): String {
            var s: Socket? = null
            return try {
                s = if (bound) net.socketFactory.createSocket() else Socket()
                s.connect(InetSocketAddress(host, port), 2000); "mở"
            } catch (e: Throwable) { (e.message ?: e.javaClass.simpleName).take(40) } finally { try { s?.close() } catch (_: Throwable) {} }
        }
        val open = ArrayList<Int>(); var err = ""
        for (p in intArrayOf(80, 554, 8192, 8080, 8081, 3333, 6666, 7878, 8554, 443)) { val r = tryPort(p, true); if (r == "mở") open.add(p) else if (err.isEmpty()) err = r }
        return "cổng mở: ${if (open.isEmpty()) "không có" else open.joinToString(",")} · lỗi: $err · không ép Wi-Fi, cổng 80: ${tryPort(80, false)}"
    }

    /**
     * Gọi lệnh web của camera dòng Novatek: [full] = chuyển về chế độ quay phim (3001) trước, rồi bật xem trực tiếp (2015).
     * Trả về mã HTTP của lệnh cuối, -1 nếu cổng web không trả lời.
     */
    fun novatekWake(net: Network, host: String, full: Boolean): Int {
        fun get(q: String): Int {
            var c: HttpURLConnection? = null
            return try {
                c = (net.openConnection(URL("http://$host/?custom=1&$q")) as HttpURLConnection).apply { connectTimeout = 2500; readTimeout = 4000 }
                val code = c.responseCode
                try { c.inputStream.use { it.readBytes() } } catch (_: Throwable) {}
                code
            } catch (_: Throwable) { -1 } finally { try { c?.disconnect() } catch (_: Throwable) {} }
        }
        if (full && get("cmd=3001&par=1") < 0) return -1
        return get("cmd=2015&par=1")
    }

    private fun mjpeg(net: Network, url: String): Int {
        var c: HttpURLConnection? = null
        try {
            c = (net.openConnection(URL(url)) as HttpURLConnection).apply { connectTimeout = 2500; readTimeout = 3000 }
            val ct = c.contentType ?: ""
            return if (c.responseCode == 200 && (ct.startsWith("multipart") || ct.startsWith("image/"))) 1 else 0
        } catch (_: Throwable) { return -1 } finally { try { c?.disconnect() } catch (_: Throwable) {} }
    }
}
