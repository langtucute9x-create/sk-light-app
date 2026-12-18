package vn.sklight.car.core

import org.junit.Assert.*
import org.junit.Test

class CertsTest {
    private val p12 = javaClass.getResourceAsStream("/test-identity.p12")!!.readBytes()

    @Test
    fun sha256Hex_dungVoiVectorBietTruoc() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Certs.sha256Hex("abc".toByteArray()))
    }

    @Test
    fun verify_chapNhanDungBam_tuChoiSaiBamVaBamTrong() {
        val good = Certs.sha256Hex(p12)
        assertTrue(Certs.verify(p12, good))
        assertTrue(Certs.verify(p12, good.uppercase()))
        assertFalse(Certs.verify(p12, "0".repeat(64)))
        assertFalse(Certs.verify(p12, ""))
        val tampered = p12.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertFalse(Certs.verify(tampered, good))
    }

    @Test
    fun keyManagers_saiMatKhauThiNem() {
        assertTrue(Certs.keyManagers(p12, "changeit".toCharArray()).isNotEmpty())
        assertThrows(Exception::class.java) { Certs.keyManagers(p12, "sai".toCharArray()) }
    }

    @Test
    fun fetchVerified_dungBamTraVeByte_saiBamTraNull() {
        assertArrayEquals(p12, Certs.fetchVerified({ p12 }, Certs.sha256Hex(p12)))
        assertNull(Certs.fetchVerified({ p12 }, "f".repeat(64)))
        assertNull(Certs.fetchVerified({ throw java.io.IOException("mất mạng") }, Certs.sha256Hex(p12)))
    }
}
