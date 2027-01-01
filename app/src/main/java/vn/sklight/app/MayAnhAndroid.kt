package vn.sklight.app

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Mục "Quyền dẫn đường" của trang Kiểm tra lỗi. */
fun kiemDanDuong(ctx: Context): List<Chk> {
    val perms = Setup.notifOn(ctx) && Setup.accOn(ctx)
    return listOf(Chk("Quyền dẫn đường", if (perms && !Acc.available()) "Đọc thông báo: đã bật" else if (perms) "Đọc thông báo, Hỗ trợ tiếp cận: đã bật" else "Chưa bật đủ quyền: báo rẽ sẽ không chạy", !perms))
}
fun bluetoothDangBat(ctx: Context) = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled == true

@Composable
fun mayAnhAndroid(): MayAnh {
    val ctx = LocalContext.current
    // 1.4.248 (anh Sơn 19/12): TakePicturePreview chỉ trả ảnh thu nhỏ (~250 px) nên gửi Zalo rất mờ. Chụp ảnh gốc bằng TakePicture,
    // ghi thẳng vào thư viện ảnh (Ảnh > SKLight) để khách còn giữ ảnh nét, rồi gửi chính ảnh gốc đó.
    val photos = remember { mutableStateListOf<android.net.Uri>() }
    val thumbs = remember { mutableStateMapOf<android.net.Uri, Bitmap>() }
    var pendingShot by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pendingShot; pendingShot = null
        if (u != null) {
            if (ok && photos.size < 3 && Shot.hasData(ctx, u)) {
                photos.add(u); Shot.thumb(ctx, u)?.let { thumbs[u] = it }
                if (Shot.inGallery(u)) Notice.show(ctx, L.tr("Đã lưu ảnh vào thư viện ảnh (Ảnh > SKLight)."))
            } else Shot.drop(ctx, u)
        }
    }
    fun takePhoto() {
        val u = Shot.create(ctx) ?: run { Notice.show(ctx, L.tr("Máy không mở được camera chụp ảnh.")); return }
        pendingShot = u
        try { cam.launch(u) } catch (_: Exception) { pendingShot = null; Shot.drop(ctx, u); Notice.show(ctx, L.tr("Máy không mở được camera chụp ảnh.")) }
    }
    // 14/12/2026: quay 1 video tối đa 30 giây (đèn nháy loạn, lúc sáng lúc không ảnh không thấy được). Lưu ở cache/update (FileProvider của trình cập nhật)
    val vidFile = remember { java.io.File(java.io.File(ctx.cacheDir, "update").apply { mkdirs() }, "kiem-tra-loi-video.mp4") }
    var hasVid by remember { mutableStateOf(false) }
    val vidCam = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        hasVid = r.resultCode == android.app.Activity.RESULT_OK && vidFile.exists() && vidFile.length() > 0
    }
    fun recordVideo() {
        try {
            vidFile.delete()
            val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".update", vidFile)
            val i = Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, u)
                .putExtra(android.provider.MediaStore.EXTRA_DURATION_LIMIT, 30)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = android.content.ClipData.newRawUri("video", u)
            vidCam.launch(i)
        } catch (e: Exception) { Notice.show(ctx, L.tr("Máy không mở được camera quay video.")) }
    }
    return object : MayAnh {
        override val anh get() = photos.map { thumbs[it]?.asImageBitmap() }
        override val soAnh get() = photos.size
        override val coVideo get() = hasVid
        override val mbVideo get() = (vidFile.length() + 524287) / 1048576
        override val coZalo = true
        override val tenMay = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}"
        override fun chup() = takePhoto()
        override fun quay() = recordVideo()
        override fun xoaAnh() { photos.clear(); thumbs.clear() }
        override fun xoaVideo() { vidFile.delete(); hasVid = false }
        override fun gui(noiDung: String, zalo: Boolean) = guiBaoCao(ctx, noiDung, zalo, photos, if (hasVid) vidFile else null)
    }
}

private fun guiBaoCao(ctx: Context, txt: String, zalo: Boolean, photos: List<android.net.Uri>, video: java.io.File?) {
        // Zalo hay bỏ chữ khi gửi kèm ảnh: chép sẵn nội dung để khách dán vào ô chat
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("kiem-tra-loi", txt))
        // ảnh lưu tạm vào cache/update (đường FileProvider có sẵn của trình cập nhật)
        val uris = ArrayList<android.net.Uri>()
        // 1.4.246 (anh Sơn 19/12): Zalo bỏ phần chữ khi gửi kèm ảnh, video nên gara chỉ nhận được ảnh. Vẽ nội dung báo cáo thành một ảnh
        // và gửi làm ảnh đầu tiên, để nội dung luôn tới nơi cùng ảnh, video.
        if (photos.isNotEmpty() || video != null) try {
            val f = java.io.File(java.io.File(ctx.cacheDir, "update").apply { mkdirs() }, "kiem-tra-loi-noi-dung.jpg")
            val bmp = reportImage(txt)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            bmp.recycle()
            uris.add(androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".update", f))
        } catch (_: Throwable) {}
        // ảnh gốc độ phân giải đầy đủ (thư viện ảnh hoặc cache/update), gửi nguyên file không nén lại
        uris.addAll(photos)
        val nImg = uris.size
        if (video != null && video.exists()) try { uris.add(androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".update", video)) } catch (_: Exception) {}
        val mime = if (uris.size > nImg) (if (nImg == 0) "video/mp4" else "*/*") else "image/jpeg"
        val send = when {
            uris.isEmpty() -> Intent(Intent.ACTION_SEND).setType("text/plain")
            uris.size == 1 -> Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uris[0])
            else -> Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }.putExtra(Intent.EXTRA_TEXT, txt).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = if (zalo) try { ctx.startActivity(Intent(send).setPackage("com.zing.zalo")); true } catch (_: Exception) { false } else false
        if (!ok) {
            if (zalo) Notice.show(ctx, L.tr("Máy chưa cài Zalo, chọn ứng dụng khác."))
            ctx.startActivity(Intent.createChooser(send, "Gửi báo cáo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        if (uris.isNotEmpty()) Notice.show(ctx, L.tr("Nội dung báo cáo được gửi thành ảnh đầu tiên. Nội dung cũng đã được chép sẵn, dán vào ô chat nếu cần."))
    }

/** Ảnh chụp chỗ lỗi ở độ phân giải gốc. Android 10 trở lên: ghi thẳng vào thư viện ảnh (Pictures/SKLight), không cần quyền.
 *  Android 8–9: ghi vào cache/update (lưu vào thư viện cần quyền bộ nhớ, app không xin). */
private object Shot {
    fun create(c: Context): android.net.Uri? = try {
        val name = "sklight_loi_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".jpg"
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val v = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/SKLight")
            }
            c.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
        } else {
            val f = java.io.File(java.io.File(c.cacheDir, "update").apply { mkdirs() }, name)
            androidx.core.content.FileProvider.getUriForFile(c, c.packageName + ".update", f)
        }
    } catch (_: Exception) { null }

    fun inGallery(u: android.net.Uri) = u.authority == android.provider.MediaStore.AUTHORITY

    /** Camera báo OK nhưng có máy không ghi gì vào file. */
    fun hasData(c: Context, u: android.net.Uri): Boolean = try {
        c.contentResolver.openInputStream(u)?.use { it.read() >= 0 } ?: false
    } catch (_: Exception) { false }

    /** Bỏ chỗ trống đã tạo khi khách huỷ chụp, để thư viện không có ảnh rỗng. */
    fun drop(c: Context, u: android.net.Uri) {
        try { if (inGallery(u)) c.contentResolver.delete(u, null, null) else java.io.File(java.io.File(c.cacheDir, "update"), u.lastPathSegment ?: return).delete() } catch (_: Exception) {}
    }

    /** Ảnh nhỏ cho ô xem trước (xoay đúng chiều). */
    fun thumb(c: Context, u: android.net.Uri): Bitmap? = try {
        if (android.os.Build.VERSION.SDK_INT >= 29) c.contentResolver.loadThumbnail(u, android.util.Size(320, 320), null)
        else if (android.os.Build.VERSION.SDK_INT < 28) c.contentResolver.openInputStream(u)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }) }      // 1.4.263: Android 8 chưa có ImageDecoder
        else android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(c.contentResolver, u)) { d, info, _ ->
            val s = maxOf(1, maxOf(info.size.width, info.size.height) / 320); d.setTargetSize(info.size.width / s, info.size.height / s)
        }
    } catch (_: Throwable) { null }
}

/** Vẽ nội dung báo cáo thành ảnh nền trắng chữ đen, rộng 1080 px, cao theo số dòng (tối đa 6000 px). */
private fun reportImage(txt: String): Bitmap {
    val w = 1080; val pad = 48
    val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = 38f }
    val lay = android.text.StaticLayout.Builder.obtain(txt, 0, txt.length, tp, w - pad * 2).setLineSpacing(8f, 1f).build()
    val bmp = Bitmap.createBitmap(w, (lay.height + pad * 2).coerceIn(200, 6000), Bitmap.Config.RGB_565)
    val c = android.graphics.Canvas(bmp); c.drawColor(android.graphics.Color.WHITE)
    c.translate(pad.toFloat(), pad.toFloat()); lay.draw(c)
    return bmp
}
