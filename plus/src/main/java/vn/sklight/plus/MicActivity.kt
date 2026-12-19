package vn.sklight.plus

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/**
 * Biểu tượng "SK Light Mic" (gộp từ app SK Light Mic cũ, 1.4.247). Chọn làm Ứng dụng điều hướng / trợ lý giọng nói trên màn hình xe:
 * bấm phím NAV là gọi SK Light bật mic rồi tự đóng, không có giao diện.
 */
class MicActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Go.mic(this)
        finish()
    }
}

object Go {
    fun mic(c: Context) {
        val i = Intent().setClassName("vn.sklight.app", "vn.sklight.app.MicEntryActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { c.startActivity(i) }
        catch (e: ActivityNotFoundException) { Toast.makeText(c, "Chưa cài SK Light (bản 1.4.214 trở lên)", Toast.LENGTH_LONG).show() }
        catch (e: SecurityException) { Toast.makeText(c, "SK Light chưa cho SK Light Plus mở mic. Cài SK Light trước rồi cài lại SK Light Plus", Toast.LENGTH_LONG).show() }
    }
}
