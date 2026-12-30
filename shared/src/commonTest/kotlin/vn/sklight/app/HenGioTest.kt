package vn.sklight.app

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Hẹn giờ giả: thời gian chỉ trôi khi gọi [qua]. */
class HenGioGia : HenGio {
    private class Muc(val luc: Long, val so: Int, val viec: () -> Unit) : Hen { var bo = false; override fun huy() { bo = true } }
    var bayGio = 0L; private var dem = 0
    private val ds = ArrayList<Muc>()
    override fun sau(ms: Long, viec: () -> Unit): Hen = Muc(bayGio + ms, dem++, viec).also { ds.add(it) }
    /** Máy ngủ: giờ trôi mà không việc nào được chạy. */
    fun ngu(ms: Long) { bayGio += ms }
    fun qua(ms: Long) {
        val toi = bayGio + ms
        while (true) {
            val m = ds.filter { !it.bo && it.luc <= toi }.minWithOrNull(compareBy<Muc> { it.luc }.thenBy { it.so }) ?: break
            ds.remove(m); bayGio = maxOf(bayGio, m.luc); m.viec()
        }
        bayGio = toi
    }
}

class HenGioTest {
    private val gia = HenGioGia(); private val cu = henGio
    @BeforeTest fun dat() { henGio = gia }
    @AfterTest fun tra() { henGio = cu }

    @Test fun huyViecGiua() {
        val ra = ArrayList<Int>()
        henGio.sau(10) { ra.add(1) }; val h = henGio.sau(20) { ra.add(2) }; henGio.sau(30) { ra.add(3) }
        h.huy(); gia.qua(100); assertEquals(listOf(1, 3), ra)
    }
    @Test fun viecHenLaiThiBoLanTruoc() {
        var n = 0; val v = Viec { n++ }
        v.sau(100); gia.qua(60); v.sau(100); gia.qua(60); assertEquals(0, n); gia.qua(60); assertEquals(1, n)
        v.sau(50); v.huy(); gia.qua(100); assertEquals(1, n)
    }
    @Test fun viecTuHenLaiChayDeu() {
        var n = 0; lateinit var v: Viec; v = Viec { n++; v.sau(200) }
        v.sau(0); gia.qua(1000); assertEquals(6, n)
    }
}
