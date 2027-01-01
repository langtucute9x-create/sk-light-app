@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package vn.sklight.app

import androidx.compose.runtime.mutableIntStateOf
import kotlinx.cinterop.useContents
import platform.CoreLocation.*
import platform.Foundation.NSError
import platform.darwin.NSObject

/** Tốc độ và vị trí của iPhone. Chỉ chạy khi app đang mở; chỉ xin phép khi người dùng vào trang Dẫn đường. */
object ViTri {
    /** 0 chưa hỏi, 1 đã cho phép, 2 không cho phép hoặc đang tắt Dịch vụ định vị. */
    val quyen = mutableIntStateOf(0)
    private var chay = false
    private var muon = false                                 // app đang mở, được chạy ngay khi có quyền
    private val nhan = object : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) { xemQuyen(); if (muon) bat() }
        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            val l = didUpdateLocations.lastOrNull() as? CLLocation ?: return
            if (!chay) return
            val coTocDo = l.speed >= 0.0
            S.speedKmh.floatValue = if (coTocDo) (l.speed * 3.6).toFloat() else 0f
            if (coTocDo) S.gpsAt = gio()
            l.coordinate.useContents {
                S.setPlace(latitude, longitude)
                Limit.onLocation(latitude, longitude, S.speedKmh.floatValue, if (l.course >= 0.0) l.course.toFloat() else null)
            }
            AlertBridge.refresh()
        }
        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {}
    }
    private val lm by lazy {
        CLLocationManager().apply {
            delegate = nhan; desiredAccuracy = kCLLocationAccuracyBestForNavigation; distanceFilter = kCLDistanceFilterNone
            activityType = CLActivityTypeAutomotiveNavigation; pausesLocationUpdatesAutomatically = false
        }
    }
    private fun xemQuyen() {
        quyen.intValue = when (lm.authorizationStatus) {
            kCLAuthorizationStatusAuthorizedWhenInUse, kCLAuthorizationStatusAuthorizedAlways -> 1
            kCLAuthorizationStatusNotDetermined -> 0
            else -> 2
        }
    }
    fun xinPhep() { xemQuyen(); if (quyen.intValue == 0) lm.requestWhenInUseAuthorization() }
    fun bat() {
        muon = true; xemQuyen()
        if (chay || quyen.intValue != 1) return
        chay = true; lm.startUpdatingLocation()
    }
    fun tat() {
        muon = false
        if (!chay) return
        chay = false; lm.stopUpdatingLocation()
        S.speedKmh.floatValue = 0f; S.gpsAt = 0L
    }
}
