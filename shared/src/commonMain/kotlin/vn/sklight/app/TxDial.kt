package vn.sklight.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// ===================== MÃ XE CÔNG TẮC GẠT CỦA HỘP ATW / RCH (1.4.180, 01/12/2026) =====================
// Chọn xe theo bảng PDF của nhà sản xuất (TxCars.kt) hoặc gạt tay 8 công tắc mã xe + 8 công tắc chức năng (xe chưa có trong bảng).
// Lệnh <20…> lấy nguyên từ app gốc; riêng chiều LÊN = 1 hay 0 là đoán, nên trang cho xem mã hộp đang đặt đọc theo cả hai chiều
// để anh thợ đối chiếu với xe thật rồi bấm Đảo chiều nếu sai. Chưa chạy thử trên hộp thật.

private fun carOf(up: String): TxCar? = TX_CARS.firstOrNull { it.up == up }
private fun inv(s: String) = s.map { if (it == '1') '0' else '1' }.joinToString("")

/** Một hàng 8 công tắc gạt; [up] = "1" là gạt lên. Chạm để gạt (nếu [onFlip] khác null). */
@Composable
private fun DipRow(up: String, onFlip: ((Int) -> Unit)? = null, small: Boolean = false) {
    val w = if (small) 16.dp else 30.dp; val hh = if (small) 26.dp else 46.dp
    Row(horizontalArrangement = Arrangement.spacedBy(if (small) 3.dp else 6.dp)) {
        for (i in 0 until 8) {
            val on = up.getOrNull(i) == '1'
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.width(w).height(hh).clip(RoundedCornerShape(5.dp)).background(ChipBg).border(1.dp, Bd, RoundedCornerShape(5.dp))
                        .then(if (onFlip != null) Modifier.clickable { onFlip(i) } else Modifier),
                    contentAlignment = if (on) Alignment.TopCenter else Alignment.BottomCenter
                ) { Box(Modifier.padding(2.dp).fillMaxWidth().fillMaxHeight(0.48f).clip(RoundedCornerShape(4.dp)).background(if (on) Pink else Grey)) }
                if (!small) T("${i + 1}", 11, color = Grey)
            }
        }
    }
}

@Composable
fun TxDial() {
    LaunchedEffect(Unit) { Tx.loadDial(); Tx.askDial() }
    var q by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var pick by remember { mutableStateOf<TxCar?>(null) }
    var manual by remember { mutableStateOf(false) }
    var mCar by remember { mutableStateOf("00000000") }
    var mFeat by remember { mutableStateOf("00000000") }
    val raw = Tx.dialCar.value; val rawF = Tx.dialFeat.value
    val curUp = if (raw.length == 8) Tx.fromRaw(raw) else ""
    val featUp = if (rawF.length == 8) Tx.fromRaw(rawF) else ""

    Spacer(Modifier.height(10.dp))
    T(L.tr("Mã xe (công tắc gạt)"), 15, FontWeight.Bold)
    Hint(L.tr("Chọn dòng xe theo bảng của nhà sản xuất, hoặc gạt tay nếu xe chưa có trong bảng. Đổi mã xe sai thì hộp đọc sai tín hiệu xe."), 12)

    // ---- mã hộp đang đặt ----
    if (curUp.isEmpty()) {
        Hint(L.tr("Chưa đọc được mã hộp đang đặt."), 12)
        OutlineBtn(L.tr("Đọc lại mã từ hộp"), Modifier.fillMaxWidth()) { Tx.askDial() }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            T(L.tr("Hộp đang đặt"), 13, FontWeight.SemiBold, modifier = Modifier.weight(1f)); DipRow(curUp, small = true)
        }
        val a = carOf(curUp); val b = carOf(inv(curUp))
        T(L.tr("Theo chiều đang dùng") + ": " + (a?.let { "${it.brand} · ${it.name}" } ?: L.tr("không có trong bảng")), 13, color = AccentText)
        T(L.tr("Nếu đảo chiều") + ": " + (b?.let { "${it.brand} · ${it.name}" } ?: L.tr("không có trong bảng")), 12, color = Grey)
        if (Tx.sentCar.value.isNotEmpty()) {
            if (Tx.sentCar.value == raw) T(L.tr("Hộp đã nhận mã vừa gửi."), 13, FontWeight.SemiBold, color = Color(0xFF2EB872))
            else T(L.tr("Hộp chưa báo lại mã vừa gửi. Bấm Đọc lại mã."), 12, color = Grey)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T(L.tr("Chiều công tắc") + ": " + L.tr(if (Tx.upOne.value) "gạt LÊN = 1" else "gạt LÊN = 0"), 12, color = Grey, modifier = Modifier.weight(1f))
        OutlineBtn(L.tr("Đảo chiều"), Modifier.width(110.dp)) { Tx.setUpOne(!Tx.upOne.value) }
        if (curUp.isNotEmpty()) OutlineBtn(L.tr("Đọc lại"), Modifier.width(90.dp)) { Tx.askDial() }
    }
    Hint(L.tr("Cách kiểm chiều: xem dòng \"Theo chiều đang dùng\" có đúng xe đang lắp không. Đúng thì giữ; dòng \"Nếu đảo chiều\" mới đúng thì bấm Đảo chiều. Hai dòng đều không khớp thì báo lại để kiểm tra."), 11)

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
        Chip(L.tr("Chọn theo bảng xe"), !manual, Modifier.weight(1f)) { manual = false }
        Chip(L.tr("Gạt tay"), manual, Modifier.weight(1f)) { manual = true; if (curUp.isNotEmpty()) mCar = curUp; if (featUp.isNotEmpty()) mFeat = featUp }
    }

    if (!manual) {
        OutlinedTextField(
            q, { q = it.take(30); pick = null }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { T(L.tr("Gõ tên xe để tìm (vd. Camry, BYD, Q5)"), 13, color = Grey) },
            leadingIcon = { Icon(Icons.Filled.Search, null, tint = Pink, modifier = Modifier.size(20.dp)) },
            shape = RoundedCornerShape(Theme.r(12)),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pink, unfocusedBorderColor = Bd, focusedContainerColor = CardBg, unfocusedContainerColor = ChipBg, cursorColor = Pink)
        )
        val brands = remember { TX_CARS.map { it.brand }.distinct() }
        if (q.isBlank()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            brands.forEach { b -> Chip(b, brand == b, h = 36.dp, size = 12) { brand = if (brand == b) "" else b; pick = null } }
        }
        val key = q.trim().lowercase()
        val list = when {
            key.isNotEmpty() -> TX_CARS.filter { (it.brand + " " + it.name).lowercase().contains(key) }.take(40)
            brand.isNotEmpty() -> TX_CARS.filter { it.brand == brand }
            else -> emptyList()
        }
        if (key.isNotEmpty() && list.isEmpty()) Hint(L.tr("Không có xe này trong bảng. Dùng Gạt tay."), 12)
        list.forEach { c ->
            val sel = pick === c
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(Theme.r(8))).background(if (sel) Pink.copy(alpha = 0.16f) else ChipBg)
                    .border(1.dp, if (sel) Pink else Bd, RoundedCornerShape(Theme.r(8))).clickable { pick = if (sel) null else c }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    T(c.name, 13, FontWeight.SemiBold)
                    T(listOf(c.brand, c.ctrl.ifEmpty { null }, if (c.up == curUp) L.tr("đang đặt") else null).filterNotNull().joinToString(" · "), 11, color = Grey)
                }
                DipRow(c.up, small = true)
            }
        }
        pick?.let { c ->
            if (featUp.isEmpty()) Hint(L.tr("Chưa đọc được công tắc chức năng của hộp nên chưa gửi được. Bấm Đọc lại, hoặc dùng Gạt tay."), 12)
            else FillBtn(L.tr("Gửi mã xe này vào hộp"), Icons.Filled.Send, Pink, Modifier.fillMaxWidth().padding(top = 6.dp)) { Tx.sendDial(c.up, featUp) }
        }
    } else {
        T(L.tr("Mã xe (công tắc 1–8)"), 13, FontWeight.SemiBold)
        DipRow(mCar, { i -> mCar = mCar.substring(0, i) + (if (mCar[i] == '1') '0' else '1') + mCar.substring(i + 1) })
        T(carOf(mCar)?.let { "${it.brand} · ${it.name}" } ?: L.tr("Mã này không có trong bảng"), 12, color = Grey)
        Spacer(Modifier.height(6.dp))
        T(L.tr("Chức năng (công tắc 1–8)"), 13, FontWeight.SemiBold)
        DipRow(mFeat, { i -> mFeat = mFeat.substring(0, i) + (if (mFeat[i] == '1') '0' else '1') + mFeat.substring(i + 1) })
        Hint(L.tr("Gạt giống hệt công tắc trên hộp / bảng của nhà sản xuất (ô hồng ở trên = gạt LÊN)."), 11)
        FillBtn(L.tr("Gửi mã gạt tay vào hộp"), Icons.Filled.Send, Pink, Modifier.fillMaxWidth().padding(top = 6.dp)) { Tx.sendDial(mCar, mFeat) }
    }
}
