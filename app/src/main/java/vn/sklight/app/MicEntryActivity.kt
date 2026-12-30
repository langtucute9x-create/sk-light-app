package vn.sklight.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** 1.4.214: cửa vào của app "SK Light Mic". Đặt cờ nghe rồi đưa màn hình chính lên; MainActivity.onResume bật mic. */
open class MicEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SA.pendingMic = true
        startActivity(Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
