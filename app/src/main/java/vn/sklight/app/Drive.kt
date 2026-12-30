package vn.sklight.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle


/** Tốc độ và vị trí từ GPS của máy (chỉ chạy khi app đang mở). */
@SuppressLint("MissingPermission")
object Gps {
    private var lm: LocationManager? = null
    private val ll = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            S.speedKmh.floatValue = if (l.hasSpeed()) l.speed * 3.6f else 0f
            if (l.hasSpeed()) S.gpsAt = System.currentTimeMillis()
            S.setPlace(l.latitude, l.longitude)
            Limit.onLocation(l.latitude, l.longitude, S.speedKmh.floatValue, if (l.hasBearing()) l.bearing else null)
            LimitSign.sync()
            AlertBridge.refresh()                               // xét quá tốc độ ngay khi GPS có số mới, không chờ lần đọc màn hình kế tiếp
        }
        @Deprecated("old") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    fun start(ctx: Context) {
        if (lm != null) return
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            val m = ctx.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
                val l = try { m.getLastKnownLocation(p) } catch (e: Exception) { null }
                if (l != null) { S.setPlace(l.latitude, l.longitude); break }
            }
            m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, ll)   // 0 = nhanh nhất máy cho phép, để số km/h bớt trễ
            lm = m
        } catch (e: Exception) { /* máy không có GPS: bỏ qua, tốc độ để 0 */ }
    }

    fun stop() {
        try { lm?.removeUpdates(ll) } catch (_: Exception) {}
        lm = null
        S.speedKmh.floatValue = 0f; S.gpsAt = 0L
    }
}

/** Tên bài hát đang phát trên máy (cần quyền đọc thông báo; không có quyền thì để trống). */
object Media {
    fun refresh(ctx: Context) {
        try {
            val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val c = msm.getActiveSessions(ComponentName(ctx, NavListener::class.java))
                .firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            val md = c?.metadata
            val t = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
            val a = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
            S.song.value = if (t.isEmpty()) "" else if (a.isEmpty()) t else "$t · $a"
        } catch (e: Exception) { S.song.value = "" }
    }
}
