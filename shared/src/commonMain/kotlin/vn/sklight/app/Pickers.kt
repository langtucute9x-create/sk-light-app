package vn.sklight.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** "Pocket Link CTH2-10" → ("Hộp đèn số 10", là hộp hàm gốc?). Chủ dự án yêu cầu không hiện chữ CTH2 / CZH2. */
private fun friendly(name: String): Pair<String, Boolean> {
    val czh = name.contains("CZH2", true)
    val num = Regex("(?:CTH2|CZH2)[- ]?(\\w+)", RegexOption.IGNORE_CASE).find(name)?.groupValues?.get(1)
        ?: (if (name.contains("ATW", true) || name.startsWith("RCH", true)) name.substringAfterLast('-', "") else "")
    return (L.tr(if (czh) "Hộp hàm gốc" else "Hộp đèn") + if (num.isNotEmpty()) " " + L.tr("số") + " " + num else "") to czh
}

/** Mức sóng 1..4 và chữ mô tả. */
private fun level(rssi: Int): Pair<Int, String> = when {
    rssi >= -60 -> 4 to "Rất gần"
    rssi >= -70 -> 3 to "Gần"
    rssi >= -80 -> 2 to "Vừa"
    else -> 1 to "Xa"
}

@Composable
private fun Bars(n: Int, c: Color) {
    Row(Modifier.height(16.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) Box(Modifier.width(4.dp).height((4 * i).dp).clip(RoundedCornerShape(1.dp)).background(if (i <= n) c else Bd))
    }
}

@Composable
private fun Pulse(on: Boolean) {
    val a = Pink
    val t = rememberInfiniteTransition(label = "pulse")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Canvas(Modifier.size(34.dp)) {
        val c = center
        if (on && Fx) drawCircle(a.copy(alpha = (1f - p) * 0.6f), radius = size.minDimension * (0.18f + 0.32f * p), center = c)
        drawCircle(if (on) a else Grey, radius = size.minDimension * 0.14f, center = c)
    }
}

/** Mẫu A: bảng trượt từ dưới để tìm và chọn hộp đèn. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevDialog(onClose: () -> Unit) {
    val close = { S.ble.stopScan(); onClose() }
    val all = S.devices.toList()          // giữ thứ tự tìm thấy: xếp theo sóng làm các hộp đổi chỗ liên tục (1.4.134)
    val list = all.filter { !Cong.hopDaCo(it.mac) }      // hộp đã ở Hộp của tôi thì chọn ở hàng ô trang Đèn, không hiện lại ở đây (1.4.154)
    val mine = all.size - list.size
    var sel by remember { mutableStateOf("") }
    val cur = sel.ifEmpty { list.firstOrNull { it.mac == S.savedMac }?.mac ?: list.firstOrNull()?.mac ?: "" }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = CardBg) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 22.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Tìm hộp đèn", 19, FontWeight.ExtraBold)
                    T(if (S.scanning.value) "Đang quét · bật nguồn xe và đứng gần hộp" else "Đã quét xong", 12, color = Grey)
                }
                Pulse(S.scanning.value)
            }
            Spacer(Modifier.height(10.dp))
            if (list.isEmpty() && mine > 0) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.r(12))).background(ChipBg).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    T(L.tr("Không có hộp mới"), 14, FontWeight.Bold, align = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    T(L.tr("# hộp ở gần đã có trong Hộp của tôi. Chọn các hộp này ở hàng ô trên trang Đèn.").replace("#", "$mine"), 12, color = Grey, align = TextAlign.Center)
                }
            } else if (list.isEmpty()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.r(12))).background(ChipBg).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val bt = S.ble.btState
                    T(when { bt == 1 -> "Máy này không có Bluetooth"; bt == 2 -> "Bluetooth đang tắt"; bt == 3 && laIphone -> "SK Light chưa được phép dùng Bluetooth"; S.scanning.value -> "Đang tìm hộp đèn…"; else -> "Chưa thấy hộp nào" }, 14, FontWeight.Bold, align = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    T(when (bt) {
                        1 -> "Máy này không có Bluetooth nên không nối được hộp đèn. Hãy dùng máy có Bluetooth, hoặc cắm USB Bluetooth nếu máy hỗ trợ."
                        2 -> "Bật Bluetooth trong Cài đặt của máy, rồi bấm tìm lại."
                        3 if laIphone -> "Mở Cài đặt của iPhone, chọn SK Light rồi bật Bluetooth."
                        else -> if (laIphone) "Kiểm tra hộp đã có điện, Bluetooth của máy đang bật, và không có máy khác đang nối với hộp." else "Kiểm tra hộp đã có điện, Bluetooth và vị trí của máy đang bật, và không có máy khác đang nối với hộp."
                    }, 12, color = Grey, align = TextAlign.Center)
                    // Chẩn đoán: phân biệt "máy không quét được Bluetooth LE" (màn hình xe dùng module Bluetooth riêng cho gọi điện) với "không có hộp ở gần"
                    val err = S.scanErr.value; val n = S.ble.thayHet
                    if (bt == 0 && (err.isNotEmpty() || (!S.scanning.value && n >= (if (laIphone) 1 else 0)))) {
                        Spacer(Modifier.height(8.dp))
                        T(when {
                            err.isNotEmpty() -> err
                            n == 0 -> "Lần quét vừa rồi không thấy thiết bị Bluetooth nào. Máy này có thể không quét được Bluetooth LE (nhiều màn hình xe chỉ có Bluetooth gọi điện). Hãy dùng điện thoại."
                            else -> "Máy quét thấy $n thiết bị Bluetooth nhưng không có hộp đèn SK."
                        }, 12, FontWeight.SemiBold, align = TextAlign.Center)
                    }
                }
            }
            if (list.isNotEmpty() && mine > 0) Hint(L.tr("Đã ẩn # hộp có sẵn trong Hộp của tôi.").replace("#", "$mine"), 11)
            for (d in list) {
                val other = d.name.contains("ATW", true) || d.name.startsWith("RCH", true)      // hộp ATW / RCH: hiện đúng tên Bluetooth để dễ tìm
                val (title0, czh) = friendly(d.name)
                val title = if (other) d.name else title0
                val (lv, lvTxt) = level(d.rssi)
                val on = d.mac == cur
                val sh = RoundedCornerShape(Theme.r(12))
                Column(
                    Modifier.padding(top = 8.dp).fillMaxWidth().clip(sh).background(if (on) mix(Pink, 0.07f) else CardBg)
                        .border(if (on) 2.dp else 1.dp, if (on) Pink else Bd, sh).clickable { sel = d.mac }.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(RoundedCornerShape(Theme.r(10))).background(if (czh) ChipBg else tint(0.18f)), contentAlignment = Alignment.Center) {
                            Icon(if (czh) Icons.Filled.DirectionsCar else Icons.Filled.Lightbulb, null, tint = if (czh) SubTxt else Pink, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            T(title, 15, FontWeight.Bold)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T(if (other) (if (d.name.contains("ATW", true)) "ATW" else "RCH") else "Pocket Link", 12, color = Grey)
                                if (d.mac == S.savedMac) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(Modifier.clip(CircleShape).background(tint(0.16f)).padding(horizontal = 8.dp, vertical = 1.dp)) { T("Đã dùng trước", 11, FontWeight.SemiBold, AccentText) }
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) { Bars(lv, Pink); T(lvTxt, 11, color = Grey) }
                    }
                    if (on) {
                        Spacer(Modifier.height(10.dp))
                        FillBtn("Kết nối", Icons.Filled.Link, Pink, Modifier.fillMaxWidth()) { S.userOff = false; S.switching(); S.ble.stopScan(); S.ble.connect(d.mac); onClose() }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.clip(RoundedCornerShape(Theme.r(8))).clickable { S.ble.stopScan(); S.ble.scan() }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Refresh, null, tint = SubTxt, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); T("Quét lại", 13, FontWeight.SemiBold, SubTxt)
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.clip(RoundedCornerShape(Theme.r(8))).clickable { close() }.padding(8.dp)) { T("Đóng", 13, FontWeight.SemiBold, SubTxt) }
            }
        }
    }
}

