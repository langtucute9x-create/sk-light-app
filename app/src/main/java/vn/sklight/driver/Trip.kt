package vn.sklight.driver

import android.content.Context
import android.location.Location
import org.json.JSONArray
import org.json.JSONObject

/** Một chuyến đã lưu (đọc lại từ máy). */
class TripRec(
    val start: Long, val end: Long, val driveMs: Long, val distM: Double, val nNear: Int, val nClose: Int, val nOver: Int,
    val msLevel: LongArray, val events: List<TripEvent>,
)

/**
 * 0.7.0: chuyến đi đang chạy và 20 chuyến gần nhất (SharedPreferences "skdriver_trips", JSON). Engine gọi [feed] mỗi khung hình đã xử lý;
 * GPS gọi [onLocation] để cộng quãng đường. Dịch vụ nền dừng thì gọi [close] để lưu chuyến đang dở.
 */
object Trip {
    private const val KEEP = 20
    private lateinit var app: Context
    private var inited = false
    @Volatile var cur = TripLog(); private set
    private var lastLoc: Location? = null
    private var pendingM = 0.0
    private val lock = Any()

    fun init(c: Context) { if (!inited) { app = c.applicationContext; inited = true } }

    /** Vị trí GPS mới: cộng quãng đường (bỏ bước nhảy quá 200 m, thường là GPS chập chờn). */
    fun onLocation(l: Location) {
        synchronized(lock) {
            val p = lastLoc
            if (p != null) { val d = p.distanceTo(l).toDouble(); if (d < 200.0) pendingM += d }
            lastLoc = l
        }
    }

    fun feed(kmh: Float, level: Int, dist: Float, limit: Int) {
        if (!inited) return
        val step = synchronized(lock) { val s = pendingM; pendingM = 0.0; s }
        val t = cur
        if (t.feed(System.currentTimeMillis(), kmh, level, dist, limit, step)) {
            if (t.driveMs >= 60_000L) save(t)
            cur = TripLog()
        }
    }

    fun close() {
        if (!inited) return
        val t = cur
        if (t.close(System.currentTimeMillis())) save(t)
        cur = TripLog()
    }

    private fun prefs() = app.getSharedPreferences("skdriver_trips", Context.MODE_PRIVATE)

    private fun save(t: TripLog) {
        try {
            val o = JSONObject().put("s", t.start).put("e", t.end).put("d", t.driveMs).put("m", t.distM)
                .put("n2", t.nNear).put("n3", t.nClose).put("n5", t.nOver)
                .put("l", JSONArray().put(t.msLevel[1]).put(t.msLevel[2]).put(t.msLevel[3]))
            val ev = JSONArray()
            for (e in t.events) ev.put(JSONArray().put(e.at).put(e.type).put(e.dist.toDouble()).put(e.kmh.toDouble()).put(e.limit))
            o.put("ev", ev)
            val old = try { JSONArray(prefs().getString("list", "[]")) } catch (_: Throwable) { JSONArray() }
            val out = JSONArray().put(o)
            for (i in 0 until minOf(old.length(), KEEP - 1)) out.put(old.get(i))
            prefs().edit().putString("list", out.toString()).apply()
        } catch (_: Throwable) {}
    }

    /** Các chuyến đã lưu, mới nhất trước. */
    fun saved(): List<TripRec> {
        if (!inited) return emptyList()
        val a = try { JSONArray(prefs().getString("list", "[]")) } catch (_: Throwable) { return emptyList() }
        val out = ArrayList<TripRec>()
        for (i in 0 until a.length()) try {
            val o = a.getJSONObject(i)
            val l = o.optJSONArray("l")
            val lv = LongArray(4).also { if (l != null) for (k in 0 until minOf(3, l.length())) it[k + 1] = l.getLong(k) }
            val ev = ArrayList<TripEvent>()
            o.optJSONArray("ev")?.let { e -> for (j in 0 until e.length()) { val x = e.getJSONArray(j); ev.add(TripEvent(x.getLong(0), x.getInt(1), x.getDouble(2).toFloat(), x.getDouble(3).toFloat(), x.getInt(4))) } }
            out.add(TripRec(o.getLong("s"), o.getLong("e"), o.getLong("d"), o.getDouble("m"), o.getInt("n2"), o.getInt("n3"), o.getInt("n5"), lv, ev))
        } catch (_: Throwable) {}
        return out
    }

    /** Chuyến đang chạy dưới dạng bản ghi để hiện cùng kiểu (null nếu chưa bắt đầu). */
    fun current(): TripRec? {
        val t = cur
        if (t.start == 0L) return null
        val ev = try { ArrayList(t.events) } catch (_: Throwable) { ArrayList() }   // luồng xử lý có thể đang thêm vào
        return TripRec(t.start, System.currentTimeMillis(), t.driveMs, t.distM, t.nNear, t.nClose, t.nOver, t.msLevel.copyOf(), ev)
    }
}
