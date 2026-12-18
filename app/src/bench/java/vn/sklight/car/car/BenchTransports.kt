package vn.sklight.car.car

import vn.sklight.car.core.Transport

/** Ban `bench`: mo duong TCP cho DHU. host rong = nghe cong 5277 (DHU noi vao); co host = chu dong noi toi host:5277. */
object BenchTransports {
    fun open(host: String?): Transport? =
        if (host.isNullOrBlank()) TcpTransport.listen() else TcpTransport.connect(host.trim())
}
