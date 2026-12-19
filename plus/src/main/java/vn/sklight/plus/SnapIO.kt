package vn.sklight.plus

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Gom cây giao diện thành [Bundle] gửi cho SK Light. CHÉP NGUYÊN từ vn.sklight.app.SnapIO (app/src/main/java/vn/sklight/app/ScreenSnap.kt):
 * đổi một bên thì phải đổi cả bên kia (SK Light đọc lại bằng SnapIO.decode).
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
}
