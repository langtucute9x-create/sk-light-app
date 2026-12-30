package vn.sklight.app

import kotlin.test.Test
import kotlin.test.assertEquals

/** Chốt từng byte lệnh hộp đèn: iPhone và Android phải gửi giống hệt nhau. */
class ProtocolTest {
    private fun hex(b: ByteArray) = b.joinToString(" ") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
    @Test fun hoiKhoi00() = assertEquals("2E 90 02 7C 00 F1", hex(Protocol.query(0x00)))
    @Test fun batSangChung() = assertEquals("2E 8D 04 00 48 64 64 5E", hex(Protocol.bright(true, true, 100, 100)))
    @Test fun mauDenThanh1() = assertEquals("2E 8D 08 01 48 01 01 01 01 01 01 1B", hex(Protocol.color(true, 0x000000, 0x000000, false)))
}
