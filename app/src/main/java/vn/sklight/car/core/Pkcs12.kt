package vn.sklight.car.core

import java.io.ByteArrayInputStream
import java.net.Socket
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager

/**
 * Nạp khoá riêng + chuỗi chứng chỉ từ PKCS#12 KHÔNG qua KeyStore "PKCS12" của nền tảng.
 *
 * Lý do: BouncyCastle (cả bản trong Android lẫn bản chính thức) ném
 * `IOException: exception unwrapping private key - password empty` khi mở bag khoá kiểu
 * PBES2 với mật khẩu RỖNG — trong khi identity.p12 thật của AA (iscle) lại dùng mật khẩu rỗng.
 * Ở đây tự đọc ASN.1, tự PBKDF2-HMAC (cho phép khoá rỗng) + AES-CBC bằng JCE chuẩn, nên chạy
 * đồng nhất trên JVM và Android.
 *
 * Hỗ trợ: pkcs8ShroudedKeyBag (PBES2: PBKDF2-HMAC-SHA1/224/256/384/512, AES-128/192/256-CBC),
 * certBag cả trong pkcs7-data (không mã hoá) lẫn pkcs7-encryptedData (PBES2), khoá RSA.
 * Gặp định dạng khác thì ném lỗi rõ ràng.
 */
object Pkcs12 {
    private const val OID_DATA = "2A864886F70D010701"
    private const val OID_ENCDATA = "2A864886F70D010706"
    private const val OID_SHROUDED = "2A864886F70D010C0A0102"
    private const val OID_CERTBAG = "2A864886F70D010C0A0103"
    private const val OID_PBES2 = "2A864886F70D01050D"
    private const val OID_PBKDF2 = "2A864886F70D01050C"

    class Parsed(val privateKey: PrivateKey, val chain: Array<X509Certificate>)

    /** Đọc p12, trả khoá RSA + chuỗi cert (lá đầu tiên). Ném lỗi nếu định dạng không hỗ trợ / hỏng. */
    fun load(p12: ByteArray, password: CharArray): Parsed {
        val pw = String(password).toByteArray(Charsets.UTF_8) // rỗng -> mảng rỗng
        var epki: ByteArray? = null
        val certs = ArrayList<ByteArray>()

        // PFX ::= SEQ { version INT, authSafe ContentInfo{ OID data, [0] OCTET = AuthenticatedSafe } }
        val pfx = tlv(p12, 0)
        val ver = tlv(p12, pfx[1])
        val aci = tlv(p12, ver[3])
        val aOid = tlv(p12, aci[1])
        val a0 = tlv(p12, aOid[3])
        val aOs = tlv(p12, a0[1])
        val safe = tlv(p12, aOs[1])         // SEQ OF ContentInfo
        var p = safe[1]
        val safeEnd = safe[1] + safe[2]
        while (p < safeEnd) {
            val ci = tlv(p12, p)            // ContentInfo SEQ
            val oid = oidHex(p12, ci[1])
            val ciOid = tlv(p12, ci[1])
            val c0 = tlv(p12, ciOid[3])    // [0] EXPLICIT
            val scDer: ByteArray = when (oid) {
                OID_DATA -> {              // content = OCTET STRING( SafeContents )
                    val os = tlv(p12, c0[1])
                    slice(p12, os[1], os[2])
                }
                OID_ENCDATA -> {           // content = EncryptedData -> giải mã ra SafeContents
                    decryptEncryptedData(p12, c0[1], pw)
                }
                else -> throw IllegalArgumentException("ContentInfo khong ho tro: OID=$oid")
            }
            // SafeContents ::= SEQ OF SafeBag
            val sc = tlv(scDer, 0)
            var bp = sc[1]
            val scEnd = sc[1] + sc[2]
            while (bp < scEnd) {
                val bag = tlv(scDer, bp)
                val id = tlv(scDer, bag[1])
                val bagOid = oidHex(scDer, bag[1])
                val value = tlv(scDer, id[3]) // bagValue [0] EXPLICIT
                when (bagOid) {
                    OID_SHROUDED -> epki = slice(scDer, value[1], value[2])
                    OID_CERTBAG -> {
                        val cb = tlv(scDer, value[1])
                        val cid = tlv(scDer, cb[1])
                        val cv = tlv(scDer, cid[3])
                        val cos = tlv(scDer, cv[1])
                        certs.add(slice(scDer, cos[1], cos[2]))
                    }
                }
                bp = bag[3]
            }
            p = ci[3]
        }

        val keyBag = requireNotNull(epki) { "khong tim thay bag khoa" }
        require(certs.isNotEmpty()) { "khong tim thay cert" }
        // EncryptedPrivateKeyInfo ::= SEQ { AlgorithmIdentifier(PBES2), OCTET encryptedData }
        val top = tlv(keyBag, 0)
        val ctT = tlv(keyBag, tlv(keyBag, top[1])[3])
        val pkcs8 = pbes2Decrypt(keyBag, top[1], slice(keyBag, ctT[1], ctT[2]), pw)
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
        val cf = CertificateFactory.getInstance("X.509")
        val chain = certs.map { cf.generateCertificate(ByteArrayInputStream(it)) as X509Certificate }
        return Parsed(key, chain.toTypedArray())
    }

    /** KeyManager (server) từ p12: dùng cho SSLEngine useClientMode=false. */
    fun keyManagers(p12: ByteArray, password: CharArray): Array<KeyManager> {
        val parsed = load(p12, password)
        return arrayOf(SingleKeyManager(parsed.privateKey, parsed.chain))
    }

    /** Giải mã pkcs7-EncryptedData (PBES2) -> SafeContents DER. [pos] trỏ vào EncryptedData SEQ. */
    private fun decryptEncryptedData(buf: ByteArray, pos: Int, pw: ByteArray): ByteArray {
        val ed = tlv(buf, pos)              // EncryptedData SEQ { version, EncryptedContentInfo }
        val edVer = tlv(buf, ed[1])
        val eci = tlv(buf, edVer[3])        // EncryptedContentInfo SEQ
        val ctOid = tlv(buf, eci[1])        // contentType OID (pkcs7-data)
        val algPos = ctOid[3]               // contentEncryptionAlgorithm (PBES2)
        val alg = tlv(buf, algPos)
        val encContent = tlv(buf, alg[3])   // [0] IMPLICIT OCTET STRING (ciphertext)
        return pbes2Decrypt(buf, algPos, slice(buf, encContent[1], encContent[2]), pw)
    }

    /** Giải mã bằng PBES2: [algPos] trỏ AlgorithmIdentifier(PBES2) trong [buf]; [ct] là bản mã. */
    private fun pbes2Decrypt(buf: ByteArray, algPos: Int, ct: ByteArray, pw: ByteArray): ByteArray {
        val alg = tlv(buf, algPos)          // SEQ { OID PBES2, PBES2-params }
        val algOid = tlv(buf, alg[1])
        require(oidHex(buf, alg[1]) == OID_PBES2) { "chi ho tro PBES2" }
        val p2 = tlv(buf, algOid[3])        // SEQ { keyDerivationFunc, encryptionScheme }
        val kdf = tlv(buf, p2[1])           // SEQ keyDerivationFunc
        val kdfOid = tlv(buf, kdf[1])
        require(oidHex(buf, kdf[1]) == OID_PBKDF2) { "chi ho tro PBKDF2" }
        val kdfP = tlv(buf, kdfOid[3])      // SEQ { salt, iter, [keyLength], [prf] }
        val saltT = tlv(buf, kdfP[1])
        val salt = slice(buf, saltT[1], saltT[2])
        val iterT = tlv(buf, saltT[3])
        var iter = 0
        for (i in iterT[1] until iterT[1] + iterT[2]) iter = (iter shl 8) or (buf[i].toInt() and 0xff)
        var prf = "SHA-1"
        var cur = iterT[3]
        val kdfPEnd = kdfP[1] + kdfP[2]
        while (cur < kdfPEnd) {
            val e = tlv(buf, cur)
            if (e[0] == 0x30) prf = prfDigest(oidHex(buf, e[1])) // prf AlgorithmIdentifier
            cur = e[3]
        }
        val enc = tlv(buf, kdf[3])          // SEQ encryptionScheme { OID AES-CBC, OCTET iv }
        val encOid = tlv(buf, enc[1])
        val keyLen = aesKeyLen(oidHex(buf, enc[1]))
        val ivT = tlv(buf, encOid[3])
        val iv = slice(buf, ivT[1], ivT[2])

        val dk = pbkdf2(pw, salt, iter, keyLen, prf)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(dk, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(ct)
    }

    /** PBKDF2 (RFC 2898) với HMAC [prf]; cho phép mật khẩu rỗng (khoá HMAC rỗng). */
    internal fun pbkdf2(pw: ByteArray, salt: ByteArray, iter: Int, dkLen: Int, prf: String): ByteArray {
        val hLen = MessageDigest.getInstance(prf).digestLength
        val blocks = (dkLen + hLen - 1) / hLen
        val out = ByteArray(blocks * hLen)
        val block = ByteArray(salt.size + 4)
        System.arraycopy(salt, 0, block, 0, salt.size)
        for (b in 1..blocks) {
            block[salt.size] = (b ushr 24).toByte()
            block[salt.size + 1] = (b ushr 16).toByte()
            block[salt.size + 2] = (b ushr 8).toByte()
            block[salt.size + 3] = b.toByte()
            var u = hmac(prf, pw, block)
            val f = u.copyOf()
            for (i in 1 until iter) {
                u = hmac(prf, pw, u)
                for (j in 0 until hLen) f[j] = (f[j].toInt() xor u[j].toInt()).toByte()
            }
            System.arraycopy(f, 0, out, (b - 1) * hLen, hLen)
        }
        return out.copyOf(dkLen)
    }

    /** HMAC dựng từ MessageDigest để nhận khoá rỗng (SecretKeySpec cấm khoá rỗng). */
    private fun hmac(digest: String, key: ByteArray, msg: ByteArray): ByteArray {
        val md = MessageDigest.getInstance(digest)
        val blockSize = if (digest == "SHA-384" || digest == "SHA-512") 128 else 64
        var k = key
        if (k.size > blockSize) k = md.digest(k).also { md.reset() }
        val kb = k.copyOf(blockSize)
        val ipad = ByteArray(blockSize)
        val opad = ByteArray(blockSize)
        for (i in 0 until blockSize) {
            ipad[i] = (kb[i].toInt() xor 0x36).toByte()
            opad[i] = (kb[i].toInt() xor 0x5c).toByte()
        }
        md.update(ipad); md.update(msg)
        val inner = md.digest()
        md.reset(); md.update(opad); md.update(inner)
        return md.digest()
    }

    private fun prfDigest(oid: String): String = when (oid) {
        "2A864886F70D0207" -> "SHA-1"
        "2A864886F70D0208" -> "SHA-224"
        "2A864886F70D0209" -> "SHA-256"
        "2A864886F70D020A" -> "SHA-384"
        "2A864886F70D020B" -> "SHA-512"
        else -> throw IllegalArgumentException("PRF khong ho tro: $oid")
    }

    /** keyLen (byte) từ OID AES-nnn-CBC (2.16.840.1.101.3.4.1.{2|22|42}). */
    private fun aesKeyLen(oid: String): Int = when {
        oid.endsWith("03040102") -> 16 // AES-128-CBC
        oid.endsWith("03040116") -> 24 // AES-192-CBC
        oid.endsWith("0304012A") -> 32 // AES-256-CBC
        else -> throw IllegalArgumentException("luoc do ma hoa khong ho tro: $oid")
    }

    // ===== bộ đọc DER tối thiểu: trả [tag, contentStart, len, next] =====
    private fun tlv(b: ByteArray, p: Int): IntArray {
        val tag = b[p].toInt() and 0xff
        var q = p + 1
        var len = b[q].toInt() and 0xff; q++
        if (len and 0x80 != 0) {
            val n = len and 0x7f; len = 0
            repeat(n) { len = (len shl 8) or (b[q++].toInt() and 0xff) }
        }
        return intArrayOf(tag, q, len, q + len)
    }

    private fun oidHex(b: ByteArray, p: Int): String {
        val t = tlv(b, p)
        val sb = StringBuilder()
        for (i in t[1] until t[1] + t[2]) sb.append("%02X".format(b[i].toInt() and 0xff))
        return sb.toString()
    }

    private fun slice(b: ByteArray, s: Int, l: Int) = b.copyOfRange(s, s + l)

    private class SingleKeyManager(
        private val key: PrivateKey,
        private val chain: Array<X509Certificate>,
    ) : X509ExtendedKeyManager() {
        private val alias = "sk"
        private fun pick(keyType: String?) = if (keyType == null || keyType == "RSA") alias else null
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(alias)
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(alias)
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) = pick(keyType)
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = alias
        override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?) = pick(keyType)
        override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = alias
        override fun getCertificateChain(alias: String?): Array<X509Certificate> = chain
        override fun getPrivateKey(alias: String?): PrivateKey = key
    }
}
