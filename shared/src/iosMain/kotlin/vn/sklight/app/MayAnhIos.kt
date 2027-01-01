@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package vn.sklight.app

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.useContents
import platform.AVFoundation.AVAuthorizationStatusDenied
import platform.AVFoundation.AVAuthorizationStatusRestricted
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.NSObject

/** Chụp ảnh, quay video chỗ đèn lỗi và gửi báo cáo trên iPhone. Tệp nằm ở thư mục tạm của app. */
object MayAnhIos : MayAnh {
    private class Anh(val tep: NSURL, val nho: ImageBitmap?)
    private val ds = mutableStateListOf<Anh>()
    private val video = mutableStateOf<NSURL?>(null)
    private var nhan: NSObject? = null                       // UIKit chỉ giữ tham chiếu yếu
    private var so = 0
    private fun tam(ten: String) = NSURL.fileURLWithPath(NSTemporaryDirectory() + ten)
    private fun boTep(u: NSURL) { NSFileManager.defaultManager.removeItemAtURL(u, null) }

    override val anh get() = ds.map { it.nho }
    override val soAnh get() = ds.size
    override val coVideo get() = video.value != null
    override val mbVideo: Long get() {
        val p = video.value?.path ?: return 0L
        return (((NSFileManager.defaultManager.attributesOfItemAtPath(p, null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L) + 524287) / 1048576
    }
    override val coZalo = false
    override val tenMay get() = "${may.tenMay}, iOS ${UIDevice.currentDevice.systemVersion}"
    override fun xoaAnh() { ds.forEach { boTep(it.tep) }; ds.clear() }
    override fun xoaVideo() { video.value?.let { boTep(it) }; video.value = null }
    override fun chup() = mo(false)
    override fun quay() = mo(true)

    private fun mo(laVideo: Boolean) {
        val q = AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)
        if (q == AVAuthorizationStatusDenied || q == AVAuthorizationStatusRestricted) { Notice.show(L.tr("Cần quyền Camera. Vào Cài đặt iPhone, mục Ứng dụng, SK Light, bật Camera."), true); return }
        val goc = manTren()
        if (goc == null || !UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)) {
            Notice.show(L.tr(if (laVideo) "Máy không mở được camera quay video." else "Máy không mở được camera chụp ảnh.")); return
        }
        val n = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                if (laVideo) (didFinishPickingMediaWithInfo[UIImagePickerControllerMediaURL] as? NSURL)?.let { luuVideo(it) }
                else (didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage)?.let { luuAnh(it) }
                picker.dismissViewControllerAnimated(true, null); nhan = null
            }
            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) { picker.dismissViewControllerAnimated(true, null); nhan = null }
        }
        nhan = n
        val p = UIImagePickerController()
        p.sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        p.mediaTypes = listOf(if (laVideo) "public.movie" else "public.image")
        if (laVideo) { p.videoMaximumDuration = 30.0; p.videoQuality = UIImagePickerControllerQualityTypeMedium }
        p.delegate = n
        goc.presentViewController(p, true, null)
    }
    private fun luuAnh(a: UIImage) {
        if (ds.size >= 3) return
        val d = UIImageJPEGRepresentation(a, 0.92) ?: return
        val u = tam("sklight_loi_${++so}.jpg")
        if (!d.writeToURL(u, true)) return
        UIImageWriteToSavedPhotosAlbum(a, null, null, null)      // khách giữ ảnh nét trong thư viện ảnh
        ds.add(Anh(u, nho(a)))
    }
    private fun nho(a: UIImage): ImageBitmap? = try {
        val (w, h) = a.size.useContents { width to height }; val k = 320.0 / maxOf(w, h, 1.0)
        val f = UIGraphicsImageRendererFormat.defaultFormat().apply { scale = 1.0 }
        val b = UIGraphicsImageRenderer(CGSizeMake(w * k, h * k), f).imageWithActions { a.drawInRect(CGRectMake(0.0, 0.0, w * k, h * k)) }
        UIImageJPEGRepresentation(b, 0.8)?.toBytes()?.let { org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap() }
    } catch (_: Exception) { null }
    private fun luuVideo(tu: NSURL) {
        xoaVideo()
        val u = tam("sklight_loi_${++so}." + (tu.pathExtension?.lowercase()?.ifEmpty { null } ?: "mov"))
        if (NSFileManager.defaultManager.copyItemAtURL(tu, u, null)) video.value = u
    }

    /** Có ảnh hoặc video thì nội dung cũng được vẽ thành ảnh đầu tiên, vì Zalo hay bỏ phần chữ gửi kèm. */
    override fun gui(noiDung: String, zalo: Boolean) {
        val goc = manTren() ?: return
        may.saoChep("kiem-tra-loi", noiDung)
        val kem = ds.map { it.tep } + listOfNotNull(video.value)
        val gui: List<Any> = if (kem.isEmpty()) listOf(noiDung) else {
            val u = tam("sklight_noi_dung.jpg")
            (if (UIImageJPEGRepresentation(veChu(noiDung), 0.92)?.writeToURL(u, true) == true) listOf(u) else emptyList()) + kem
        }
        val b = UIActivityViewController(gui, null)
        b.popoverPresentationController?.let { it.sourceView = goc.view; it.sourceRect = goc.view.bounds }
        goc.presentViewController(b, true, null)
        if (kem.isNotEmpty()) Notice.show(L.tr("Nội dung báo cáo được gửi thành ảnh đầu tiên. Nội dung cũng đã được chép sẵn, dán vào ô chat nếu cần."))
    }
    private fun veChu(chu: String): UIImage {
        val l = UILabel().apply { text = chu; numberOfLines = 0; font = UIFont.systemFontOfSize(38.0); textColor = UIColor.blackColor }
        val cao = l.sizeThatFits(CGSizeMake(984.0, 100000.0)).useContents { height }.coerceIn(104.0, 5904.0)
        val f = UIGraphicsImageRendererFormat.defaultFormat().apply { scale = 1.0; opaque = true }
        return UIGraphicsImageRenderer(CGSizeMake(1080.0, cao + 96.0), f).imageWithActions { c ->
            UIColor.whiteColor.setFill(); c?.fillRect(CGRectMake(0.0, 0.0, 1080.0, cao + 96.0))
            l.drawTextInRect(CGRectMake(48.0, 48.0, 984.0, cao))
        }
    }
}
