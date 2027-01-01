@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package vn.sklight.app

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.cinterop.*
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.Network.*
import platform.Security.*
import platform.darwin.dispatch_get_main_queue
import platform.posix.size_tVar
import platform.darwin.sysctlbyname
import platform.posix.uname
import platform.posix.utsname

fun ByteArray.toNSData(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

/** iPhone có mạng hay không, hệ thống tự báo mỗi khi đổi. */
object TheoMang {
    var co = true; private set
    fun chay() {
        val m = nw_path_monitor_create()
        nw_path_monitor_set_update_handler(m) { p -> co = p == null || nw_path_get_status(p) != nw_path_status_unsatisfied }
        nw_path_monitor_set_queue(m, dispatch_get_main_queue()); nw_path_monitor_start(m)
        giu = m
    }
    private var giu: nw_path_monitor_t = null
}

suspend fun goiMang(url: String, than: String?, dau: Map<String, String>, choMs: Int): TraLoi = suspendCancellableCoroutine { k ->
    val r = NSMutableURLRequest(NSURL(string = url))
    r.setTimeoutInterval(choMs / 1000.0)
    if (than != null) { r.setHTTPMethod("POST"); r.setValue("application/json", forHTTPHeaderField = "Content-Type"); r.setHTTPBody(than.encodeToByteArray().toNSData()) }
    for ((ten, v) in dau) r.setValue(v, forHTTPHeaderField = ten)
    val viec = NSURLSession.sharedSession.dataTaskWithRequest(r) { d, p, e ->
        if (k.isActive) {
            if (e != null) k.resumeWithException(if (e.code == NSURLErrorTimedOut) HetGio() else Exception(e.localizedDescription))
            else k.resume(TraLoi((p as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0, d?.toBytes()?.decodeToString() ?: ""))
        }
    }
    k.invokeOnCancellation { viec.cancel() }
    viec.resume()
}

/** Tải một tệp nhỏ (phần mềm hộp vài trăm KB). */
suspend fun taiMang(url: String, toiDa: Int): ByteArray = suspendCancellableCoroutine { k ->
    val r = NSMutableURLRequest(NSURL(string = url)); r.setTimeoutInterval(30.0)
    val viec = NSURLSession.sharedSession.dataTaskWithRequest(r) { d, p, e ->
        if (k.isActive) {
            val ma = (p as? NSHTTPURLResponse)?.statusCode?.toInt() ?: 0
            when {
                e != null -> k.resumeWithException(if (e.code == NSURLErrorTimedOut) HetGio() else Exception(e.localizedDescription))
                ma != 200 -> k.resumeWithException(Exception("HTTP $ma"))
                d == null || d.length.toLong() > toiDa -> k.resumeWithException(Exception("tệp quá lớn"))
                else -> k.resume(d.toBytes())
            }
        }
    }
    k.invokeOnCancellation { viec.cancel() }
    viec.resume()
}

/** Ví dụ "Apple iPhone17,1". */
fun tenMayIos(): String = memScoped { val u = alloc<utsname>(); uname(u.ptr); "Apple " + u.machine.toKString() }

/** Đổi mỗi lần iPhone khởi động lại. */
fun lanBatIos(): Int = memScoped {
    val n = alloc<size_tVar>(); n.value = 64u
    val b = allocArray<ByteVar>(64)
    if (sysctlbyname("kern.bootsessionuuid", b, n.ptr, null, 0u) == 0) b.toKString().hashCode().let { if (it == 0) 1 else it }
    else ((NSDate().timeIntervalSince1970 - daBat() / 1000.0) / 60).toInt()          // phút bật máy; chỉnh đồng hồ thì coi như khởi động lại, phải hỏi máy chủ
}

/** Mã máy nằm trong Keychain nên còn nguyên khi xóa app cài lại. Không ghi được thì trả rỗng, app tự tạo mã và lưu trong app. */
fun maMayKeychain(): String {
    docKhoa()?.let { return it }
    val m = "i-" + NSUUID().UUIDString.lowercase()
    return if (ghiKhoa(m)) m else ""
}
private fun <R> tim(f: (CFMutableDictionaryRef?) -> R): R {
    val d = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
    val dv = CFBridgingRetain("vn.sklight.app"); val tk = CFBridgingRetain("ma-may")
    CFDictionaryAddValue(d, kSecClass, kSecClassGenericPassword)
    CFDictionaryAddValue(d, kSecAttrService, dv); CFDictionaryAddValue(d, kSecAttrAccount, tk)
    try { return f(d) } finally { CFRelease(d); CFRelease(dv); CFRelease(tk) }
}
private fun docKhoa(): String? = tim { d ->
    CFDictionaryAddValue(d, kSecReturnData, kCFBooleanTrue); CFDictionaryAddValue(d, kSecMatchLimit, kSecMatchLimitOne)
    memScoped {
        val r = alloc<CFTypeRefVar>()
        if (SecItemCopyMatching(d, r.ptr) != errSecSuccess) null
        else (CFBridgingRelease(r.value) as? NSData)?.toBytes()?.decodeToString()?.ifEmpty { null }
    }
}
private fun ghiKhoa(m: String): Boolean = tim { d ->
    val v = CFBridgingRetain(m.encodeToByteArray().toNSData())
    CFDictionaryAddValue(d, kSecValueData, v)
    // đọc được cả khi iPhone đang khóa (app được hệ thống bật ở nền), không chép sang máy khác
    CFDictionaryAddValue(d, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
    (SecItemAdd(d, null) == errSecSuccess).also { CFRelease(v) }
}
