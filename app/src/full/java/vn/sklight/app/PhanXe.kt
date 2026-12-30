package vn.sklight.app

import android.content.Context

/** Phần nặng chỉ bản APK cho màn hình xe có: xe 3D. Bản CH Play có tệp cùng tên, để trống. */
fun ganPhanXe(app: Context) {
    XeHinh.co3D = true; XeHinh.dat3D = { car3dSet(app, it) }; car3dLoad(app)
    XeHinh.ve = { v, blink, m, hinh2D -> Car3DView(v, blink, m, hinh2D) }
    // để thử từng cảnh của dữ liệu mẫu: adb shell settings put global sk3d_t 23 (phanh + rẽ phải), 28 (lùi); 17 (đèn pha + rẽ trái); đặt số này thì luôn vẽ số mẫu dù hộp không báo trạng thái xe
    XeHinh.mauThu = { try { android.provider.Settings.Global.getFloat(app.contentResolver, "sk3d_t", -1f) } catch (_: Throwable) { -1f } }
}
