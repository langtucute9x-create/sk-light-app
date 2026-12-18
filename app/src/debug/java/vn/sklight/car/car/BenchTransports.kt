package vn.sklight.car.car

import vn.sklight.car.core.Transport

/** Ban debug/release: KHONG co duong TCP. Chi ban `bench` moi co cai that (src/bench). */
object BenchTransports {
    @Suppress("UNUSED_PARAMETER")
    fun open(host: String?): Transport? = null
}
