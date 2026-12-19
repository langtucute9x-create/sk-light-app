package vn.sklight.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Chữ đọc được trên màn hình, đã gom thành dữ liệu thường (không còn dính vào dịch vụ Hỗ trợ tiếp cận),
 * để cùng một cách hiểu màn hình ([ScreenLogic]) chạy được với hai nguồn:
 * - bản đầy đủ: dịch vụ Hỗ trợ tiếp cận của chính SK Light ([ScreenReader]);
 * - bản CH Play: app "SK Light Plus" gửi sang qua [PlusLink] (Plus gom đúng theo định dạng [SnapIO], xem module plus).
 */
class SNode(val win: Int, val id: String, val text: String, val desc: String, val image: Boolean, val rect: Rect)
class SWin(val pkg: String, val rect: Rect, val isMap: Boolean)
class Snap(val wins: List<SWin>, val nodes: List<SNode>)

/** Nơi lấy chữ và ảnh màn hình của app khác. Mọi lời gọi lại chạy trên luồng chính. */
interface ScreenSource {
    /** Đọc các cửa sổ đang hiện: [all] = mọi app (đọc thử), không thì chỉ app bản đồ. */
    fun snap(all: Boolean, cb: (Snap?) -> Unit)
    /** Chụp màn hình (Android 11 trở lên); null khi không chụp được. */
    fun shot(cb: (Bitmap?) -> Unit)
    /** Bật / tắt chia đôi màn hình của máy. */
    fun split(): Boolean
    /** SK Light đang cần đọc không ([active]) và đọc mọi app hay chỉ app bản đồ ([all]): nguồn ngoài dùng để bớt gửi sự kiện thừa. */
    fun config(active: Boolean, all: Boolean) {}
}

/**
 * Gom cây giao diện thành [Bundle] và đọc lại. Định dạng này phải giữ GIỐNG HỆT bản trong module plus (vn.sklight.plus.SnapIO):
 * SK Light trên CH Play nhận Bundle do Plus gom.
 */
object SnapIO {
    const val VER = 1
    private const val BUDGET = 1500          // số nút giao diện tối đa một lần đọc (như ScreenReader trước 1.4.247)
    private const val OTHER_MAX = 80         // cửa sổ không phải app bản đồ chỉ để xem thử: tối đa 80 dòng

    fun collect(svc: AccessibilityService, all: Boolean, isMap: (String) -> Boolean, skip: (String) -> Boolean): Bundle {
        val pk = ArrayList<String>(); val wr = ArrayList<Int>(); val wm = ArrayList<Boolean>()
        val nw = ArrayList<Int>(); val ids = ArrayList<String>(); val tx = ArrayList<String>(); val ds = ArrayList<String>()
        val im = ArrayList<Boolean>(); val nr = ArrayList<Int>()
        var budget = BUDGET
        for (w in try { svc.windows } catch (_: Throwable) { emptyList() }) {
            val root = w.root ?: continue
            val p = root.packageName?.toString() ?: continue
            if (skip(p)) continue
            val map = isMap(p)
            if (!all && !map) continue
            val wb = Rect(); w.getBoundsInScreen(wb)
            val wi = pk.size
            pk.add(p); wm.add(map); wr.add(wb.left); wr.add(wb.top); wr.add(wb.right); wr.add(wb.bottom)
            var lines = 0
            fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                if (n == null || depth > 40 || !n.isVisibleToUser || --budget < 0) return
                if (!map && lines >= OTHER_MAX) return
                val id = n.viewIdResourceName?.substringAfter(":id/") ?: ""
                val t = n.text?.toString()?.trim().orEmpty()
                val d = n.contentDescription?.toString()?.trim().orEmpty()
                val image = (n.className?.toString() ?: "").contains("Image")
                if (t.isNotEmpty() || d.isNotEmpty() || id.isNotEmpty()) {
                    val r = Rect(); n.getBoundsInScreen(r)
                    nw.add(wi); ids.add(id); tx.add(t); ds.add(d); im.add(image)
                    nr.add(r.left); nr.add(r.top); nr.add(r.right); nr.add(r.bottom)
                    if (t.isNotEmpty() || d.isNotEmpty() || image) lines++
                }
                for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
            }
            walk(root, 0)
        }
        return Bundle().apply {
            putInt("v", VER)
            putStringArray("pk", pk.toTypedArray()); putIntArray("wr", wr.toIntArray()); putBooleanArray("wm", wm.toBooleanArray())
            putIntArray("nw", nw.toIntArray()); putStringArray("id", ids.toTypedArray()); putStringArray("tx", tx.toTypedArray())
            putStringArray("ds", ds.toTypedArray()); putBooleanArray("im", im.toBooleanArray()); putIntArray("nr", nr.toIntArray())
        }
    }

    fun decode(b: Bundle?): Snap? {
        if (b == null) return null
        return try {
            val pk = b.getStringArray("pk") ?: return null
            val wr = b.getIntArray("wr")!!; val wm = b.getBooleanArray("wm")!!
            val wins = pk.indices.map { i -> SWin(pk[i], Rect(wr[i * 4], wr[i * 4 + 1], wr[i * 4 + 2], wr[i * 4 + 3]), wm[i]) }
            val nw = b.getIntArray("nw")!!; val ids = b.getStringArray("id")!!; val tx = b.getStringArray("tx")!!
            val ds = b.getStringArray("ds")!!; val im = b.getBooleanArray("im")!!; val nr = b.getIntArray("nr")!!
            val nodes = nw.indices.map { i -> SNode(nw[i], ids[i], tx[i], ds[i], im[i], Rect(nr[i * 4], nr[i * 4 + 1], nr[i * 4 + 2], nr[i * 4 + 3])) }
            Snap(wins, nodes)
        } catch (_: Throwable) { null }
    }
}
