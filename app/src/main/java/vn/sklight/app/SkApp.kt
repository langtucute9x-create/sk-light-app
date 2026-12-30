package vn.sklight.app

import android.app.Application

/** Chạy trước mọi trang, dịch vụ và bộ nhận: giao cho phần chung (module shared) cách dùng máy Android. */
class SkApp : Application() {
    override fun onCreate() { super.onCreate(); may = MayAndroid(this, BuildConfig.VERSION_NAME) }
}
