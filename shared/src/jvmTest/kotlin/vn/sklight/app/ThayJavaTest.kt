package vn.sklight.app

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Những thứ viết lại thay lớp có sẵn của Java phải cho đúng kết quả như Java. */
class ThayJavaTest {
    @Test fun utf16NhuJava() {
        val r = Random(7); val cs = charset("Unicode")
        for (s in listOf("", "Honda", "本田 CRV", "xe 🚗 vui")) { assertEquals(String(s.toByteArray(cs), cs), utf16(s.toByteArray(cs))); assertEquals(s, utf16(s.toByteArray(Charsets.UTF_16BE))) }
        repeat(20000) { val b = r.nextBytes(r.nextInt(0, 12)); if (r.nextInt(4) == 0 && b.size > 2) b[0] = 0xD8.toByte(); assertEquals(String(b, cs), utf16(b), b.hexChu()) }
    }
    @Test fun bangXepNhuTreeMap() {
        val r = Random(3); val a = java.util.TreeMap<Int, String>(); val b = BangXep<Int, String>()
        repeat(5000) { val k = r.nextInt(60); if (r.nextInt(4) == 0) assertEquals(a.remove(k), b.remove(k)) else assertEquals(a.put(k, "$it"), b.put(k, "$it")); assertEquals(a.toList(), b.toList()); assertEquals(a[k], b[k]) }
        b.getOrPut(99) { "x" }; assertEquals("x", b[99]); b.clear(); assertEquals(0, b.size)
    }
}
