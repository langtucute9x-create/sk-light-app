package vn.sklight.car.car

import android.app.Activity
import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle

/** Nhan su kien cam phu kien USB, giao cho [CarService] roi dong ngay. */
class UsbEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val acc: UsbAccessory? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
        } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)
        }
        if (acc != null) {
            startForegroundService(Intent(this, CarService::class.java).putExtra(UsbManager.EXTRA_ACCESSORY, acc))
        }
        finish()
    }
}
