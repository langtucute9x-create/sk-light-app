package vn.sklight.car.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.X509KeyManager

class Pkcs12Test {

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    private fun unhex(s: String) = ByteArray(s.length / 2) { ((s[it * 2].digitToInt(16) shl 4) or s[it * 2 + 1].digitToInt(16)).toByte() }

    @Test
    fun `PBKDF2-HMAC-SHA1 mat khau rong khop vector openssl`() {
        // openssl kdf PBKDF2, digest SHA1, pass rong, salt 28a0c4c87312faca, iter 2048, 16 byte
        val out = Pkcs12.pbkdf2(ByteArray(0), unhex("28a0c4c87312faca"), 2048, 16, "SHA-1")
        assertEquals("89ffd679ff85825195e2e63f951ca5c1", hex(out))
    }

    @Test
    fun `nap p12 mat khau rong lay duoc khoa RSA va chuoi cert`() {
        val p12 = Base64.getDecoder().decode(FIXTURE_B64)
        val parsed = Pkcs12.load(p12, CharArray(0))
        assertEquals("RSA", parsed.privateKey.algorithm)
        assertTrue("phai co it nhat 1 cert", parsed.chain.isNotEmpty())
        // cert la tu p12 (bam DER khop fixture)
        val der = parsed.chain[0].encoded
        assertEquals("7da59f87e64298d30f49e5efc706fd8aacdc3c4dc895f2e3c2fa1cb3c74f8c50", hex(sha256(der)))
        // khoa khop cert: ky bang khoa rieng, kiem bang khoa cong trong cert
        val data = "sk-carplay".toByteArray()
        val sg = Signature.getInstance("SHA256withRSA").apply { initSign(parsed.privateKey); update(data) }
        val sig = sg.sign()
        val vf = Signature.getInstance("SHA256withRSA").apply { initVerify(parsed.chain[0].publicKey); update(data) }
        assertTrue("khoa rieng phai khop khoa cong cua cert", vf.verify(sig))
    }

    @Test
    fun `keyManagers tra ve X509KeyManager co khoa va chuoi`() {
        val p12 = Base64.getDecoder().decode(FIXTURE_B64)
        val kms = Pkcs12.keyManagers(p12, CharArray(0))
        assertEquals(1, kms.size)
        val km = kms[0] as X509KeyManager
        val alias = km.chooseServerAlias("RSA", null, null)
        val chain = km.getCertificateChain(alias)
        val key = km.getPrivateKey(alias)
        assertTrue(chain.isNotEmpty() && chain[0] is X509Certificate)
        assertEquals("RSA", key.algorithm)
    }

    private fun sha256(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b)

    companion object {
        // p12 GIẢ (khoá+cert tự sinh, KHÔNG phải chứng chỉ Google): CN=SK CarPlay Test.
        // Đúng định dạng thật: cert bag không mã hoá, khoá PBES2/PBKDF2/AES-128-CBC, mật khẩu rỗng.
        private const val FIXTURE_B64 =
            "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"
    }
}
