package vn.sklight.plus

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/**
 * SK Light mở màn hình này khi người dùng bấm "Cho phép" ở mục Waze: Plus hỏi Waze Mod cho phép Plus đọc dữ liệu
 * (Waze Mod chỉ biết ai hỏi khi mở bằng startActivityForResult). Không có giao diện riêng, xong là tự đóng.
 */
class WazeAccessActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val host = WazeMod.hosts(this).firstOrNull()
        if (host == null) { Toast.makeText(this, "Máy chưa có bản Waze hỗ trợ chia sẻ dữ liệu", Toast.LENGTH_LONG).show(); finish(); return }
        try { startActivityForResult(Intent(WazeMod.REQUEST).setPackage(host), 1) }
        catch (_: Throwable) { Toast.makeText(this, "Không mở được màn hình cho phép của Waze", Toast.LENGTH_LONG).show(); finish() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        WazeMod.connect(this)              // vừa cho phép: đăng ký nhận dữ liệu ngay
        finish()
    }
}
