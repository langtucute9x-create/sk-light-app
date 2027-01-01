@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package vn.sklight.app

import kotlinx.cinterop.ObjCSignatureOverride
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.*
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

/** Màn hình đang hiện trên cùng, để mở thêm bảng của máy. */
fun manTren(): UIViewController? {
    var v = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (true) v = v?.presentedViewController ?: return v
}

private var giuChonTep: NSObject? = null                   // UIKit chỉ giữ tham chiếu yếu tới nơi nhận kết quả

/** Mở trình chọn tệp của iPhone. Bấm Hủy thì không làm gì. */
fun moChonTep(xong: (String, ByteArray?) -> Unit) {
    val goc = manTren() ?: return
    val nhan = object : NSObject(), UIDocumentPickerDelegateProtocol {
        @ObjCSignatureOverride
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            giuChonTep = null
            val u = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return
            val duoc = u.startAccessingSecurityScopedResource()
            val d = NSData.dataWithContentsOfURL(u)?.toBytes()
            if (duoc) u.stopAccessingSecurityScopedResource()
            xong(u.lastPathComponent ?: "", d)
        }
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { giuChonTep = null }
    }
    giuChonTep = nhan
    val p = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
    p.delegate = nhan
    goc.presentViewController(p, true, null)
}
