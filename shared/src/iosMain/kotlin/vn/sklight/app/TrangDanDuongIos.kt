package vn.sklight.app

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import platform.UIKit.UIApplicationOpenSettingsURLString

@Composable
private fun DanDuongTren() {
    LaunchedEffect(Unit) { if (!Demo.on.value) { ViTri.xinPhep(); ViTri.bat() } }
    if (ViTri.quyen.intValue == 2) Card {
        T("Chưa có quyền Vị trí", 15, FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        T("SK Light cần vị trí để đo tốc độ xe và tra giới hạn tốc độ của đoạn đường đang chạy.", 12, color = Grey)
        Spacer(Modifier.height(10.dp))
        OutlineBtn("Mở Cài đặt", Modifier.fillMaxWidth()) { may.moTrang(UIApplicationOpenSettingsURLString) }
    }
    SimCard()
}
@Composable
private fun DanDuongDuoi() = TheGioiHan({}) {
    T("iPhone không cho SK Light đọc Google Maps, Vietmap, nên không có báo rẽ, báo camera và biển.", 11, color = Grey)
}

fun trangDanDuongIphone() = TrangRieng({ DanDuongTren(); DanDuongDuoi() }, { w, _ -> TwoCol(w, { DanDuongTren() }, { DanDuongDuoi() }, half = true) })
