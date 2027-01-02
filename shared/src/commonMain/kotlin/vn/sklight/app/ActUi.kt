package vn.sklight.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ===================== GIAO DIỆN KÍCH HOẠT + BẢO HÀNH (bản làm mới 24/11) =====================

/** Vòng tròn số ngày còn bảo hành trên tổng số ngày của mã (12 hoặc 24 tháng). */
@Composable
private fun DaysRing(left: Int, total: Int, size: Int = 92) {
    val a = Pink
    val frac = (left.coerceAtLeast(0) / total.toFloat()).coerceIn(0f, 1f)
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 9.dp.toPx()
            val r = Size(this.size.width - w, this.size.height - w)
            drawArc(Bd, 0f, 360f, false, Offset(w / 2, w / 2), r, style = Stroke(w))
            drawArc(Brush.sweepGradient(listOf(a, lite(a, 0.35f), a)), -90f, 360f * frac, false, Offset(w / 2, w / 2), r, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            T("${left.coerceAtLeast(0)}", 22, FontWeight.ExtraBold)
            T("ngày", 11, color = Grey)
        }
    }
}

/** Thẻ Bảo hành ở trang Cài đặt: ngày kích hoạt và số ngày còn bảo hành. Chưa kích hoạt thì có nút nhập mã. */
@Composable
fun WarrantyCard() {
    LaunchedEffect(S.connected.value) { if (S.connected.value) Act.refreshOnce() }
    Card {
        GroupTitle(Icons.Filled.VerifiedUser, "Bảo hành", 16)
        Spacer(Modifier.height(10.dp))
        if (!S.connected.value) {
            T("Nối hộp đèn để xem bảo hành của hộp.", 13, color = SubTxt)
        } else if (Act.master.value.isNotEmpty()) {
            // 1.4.263: máy đang dùng mã đại lý thì không cho hiện mã (khách đọc lại được), và có lối vào trang gỡ mã
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Đang dùng mã đại lý", 14, FontWeight.Bold); T(Act.master.value, 12, color = Grey)
                    if (Act.masterLeft.longValue >= 0) T("Còn ${(Act.masterLeft.longValue + 59_999L) / 60_000L} phút", 13, FontWeight.Bold, AccentText)
                }
                OutlineBtn("Quản lý", Modifier.width(96.dp)) { S.subPage.intValue = 13 }
            }
        } else if (Act.trial.value) {
            T("Bảo hành chưa bắt đầu. Điền thông tin để được bảo hành nhanh, không cần giấy tờ.", 13, color = SubTxt)
            Spacer(Modifier.height(10.dp))
            FillBtn("Điền thông tin bảo hành", Icons.Filled.VerifiedUser, Pink, Modifier.fillMaxWidth()) { S.subPage.intValue = 13 }
        } else if (Act.ok.value) {
            val left = Act.daysLeft()
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (left != null) { DaysRing(left, ActRule.totalDays(Act.at.value, Act.until.value)); Spacer(Modifier.width(16.dp)) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, null, tint = OkGreen, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        T(if (Act.noWarranty.value) "Đã kích hoạt" else if (left != null && left < 0) "Đã hết hạn" else "Đang bảo hành", 15, FontWeight.Bold, if (left != null && left < 0) Color(0xFFF44336) else Txt)
                    }
                    T(L.tr("Kích hoạt") + ": " + (if (Act.at.value.isEmpty()) "—" else Act.vn(Act.at.value)), 13, color = SubTxt)
                    if (Act.noWarranty.value) T("Mã chuyển app, không kèm bảo hành.", 13, color = SubTxt)
                    else T(L.tr("Hết hạn") + ": " + (if (Act.until.value.isEmpty()) "—" else Act.vn(Act.until.value)), 13, color = SubTxt)
                }
            }
            // mã kích hoạt đang dùng: mặc định ẩn, bấm nút mới hiện
            Spacer(Modifier.height(10.dp))
            var showCode by remember { mutableStateOf(false) }
            val cd = Act.code.value
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Mã kích hoạt đang dùng", 13, FontWeight.Bold)
                    if (cd.isEmpty()) T("Chưa lưu trên máy này (hộp kích hoạt trước bản 1.4.115).", 12, color = Grey)
                    else androidx.compose.foundation.text.selection.SelectionContainer { T(if (showCode) cd else "•".repeat(cd.length.coerceIn(6, 16)), 15, FontWeight.ExtraBold, if (showCode) AccentText else SubTxt) }
                }
                if (cd.isNotEmpty()) OutlineBtn(if (showCode) "Ẩn mã" else "Hiện mã", Modifier.width(96.dp)) { showCode = !showCode }
            }
            if (Act.needCust.value) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.r(10))).background(Color(0x1AFFA000)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.ErrorOutline, null, tint = Color(0xFFFFA000), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    T(if (Act.needPlate.value) "Hồ sơ bảo hành còn thiếu biển số xe." else "Hộp này chưa có thông tin bảo hành của khách. Cần điền để được bảo hành.", 13, FontWeight.SemiBold, Txt, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                FillBtn("Điền thông tin bảo hành", Icons.Filled.VerifiedUser, Pink, Modifier.fillMaxWidth()) { S.subPage.intValue = 13 }
            }
        } else {
            T("App chưa kích hoạt trên máy này.", 13, color = SubTxt)
            Spacer(Modifier.height(10.dp))
            FillBtn("Nhập mã kích hoạt", Icons.Filled.Key, Pink, Modifier.fillMaxWidth()) { S.subPage.intValue = 13 }
        }
    }
}

/** Biểu tượng tròn lớn đầu trang kích hoạt. */
@Composable
private fun Hero(icon: ImageVector) {
    val a = Pink
    Box(
        Modifier.size(64.dp).clip(CircleShape).background(Brush.linearGradient(listOf(lite(a, 0.25f), dim(a, 0.12f)))),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
}

/** Hai bước: Nhập mã → Thông tin bảo hành. */
@Composable
private fun Steps(step: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
        listOf("Nhập mã", "Thông tin bảo hành").forEachIndexed { i, s ->
            val on = i <= step
            if (i > 0) Box(Modifier.padding(horizontal = 8.dp).width(28.dp).height(2.dp).clip(CircleShape).background(if (on) Pink else Bd))
            Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) Pink else ChipBg).border(1.dp, if (on) Pink else Bd, CircleShape), contentAlignment = Alignment.Center) {
                T("${i + 1}", 11, FontWeight.Bold, if (on) Color.White else Grey)
            }
            Spacer(Modifier.width(6.dp))
            T(s, 12, if (i == step) FontWeight.Bold else FontWeight.Normal, if (on) Txt else Grey)
        }
    }
}

/** Lệnh 435: máy đang dùng mã đại lý / VIP. Không có hạn bảo hành, không hồ sơ khách. */
@Composable
private fun MasterCard() {
    Card {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Hero(Icons.Filled.VerifiedUser)
            Spacer(Modifier.height(12.dp))
            T("Đang dùng mã đại lý", 20, FontWeight.ExtraBold, align = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            T(Act.master.value, 15, FontWeight.Bold, AccentText, align = TextAlign.Center)
            if (Act.masterUntil.value.isNotEmpty()) { Spacer(Modifier.height(4.dp)); T(L.tr("Dùng đến") + ": " + Act.vn(Act.masterUntil.value), 13, color = SubTxt, align = TextAlign.Center) }
            if (Act.masterLeft.longValue >= 0) { Spacer(Modifier.height(4.dp)); T("Còn ${(Act.masterLeft.longValue + 59_999L) / 60_000L} phút", 15, FontWeight.Bold, align = TextAlign.Center) }
            Spacer(Modifier.height(8.dp))
            T("Dùng được app với mọi hộp đèn, không cần điền thông tin khách.", 13, color = SubTxt, align = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            FillBtn("Gỡ mã đại lý khỏi máy này", Icons.Filled.ArrowBack, Pink, Modifier.fillMaxWidth()) { Act.clearMaster() }
        }
    }
}

/** Ô gõ mã, biển số: bảo bàn phím đừng bỏ dấu. Bàn phím tiếng Việt (Telex, VNI) tự ghép "AX" thành "Ã", "DD" thành "Đ"
 *  nên mã bị mất chữ. TYPE_NULL: bàn phím gửi thẳng từng phím. Không dùng kiểu mật khẩu vì máy OPPO che đen màn khi chụp. */
@Composable
private fun RawKeys(content: @Composable () -> Unit) = phimTho(content)
/** Android gán cách tắt ghép dấu; bàn phím chữ không dấu của iPhone vốn không ghép. */
var phimTho: @Composable (@Composable () -> Unit) -> Unit = { it() }

/** Ô nhập mã 6 ký tự (chữ và số) kiểu từng ô riêng. */
@Composable
private fun CodeBoxes(code: String, enabled: Boolean, onChange: (String) -> Unit) = RawKeys {
    val fr = remember { FocusRequester() }
    val a = Pink
    BasicTextField(
        value = code, onValueChange = { v -> onChange(v.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)) },
        enabled = enabled, singleLine = true, cursorBrush = SolidColor(Color.Transparent), textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth().focusRequester(fr),
        decorationBox = { inner ->
            Box {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    for (i in 0 until 6) {
                        val ch = code.getOrNull(i)?.toString() ?: ""
                        val cur = enabled && i == code.length.coerceAtMost(5)
                        val sh = RoundedCornerShape(Theme.r(12))
                        Box(
                            Modifier.weight(1f, fill = false).widthIn(max = 54.dp).fillMaxWidth().height(60.dp).clip(sh).background(if (ch.isNotEmpty()) mix(a, 0.08f) else ChipBg)
                                .border(if (cur) 2.dp else 1.dp, if (cur) a else if (ch.isNotEmpty()) mix(a, 0.45f) else Bd, sh).clickable(enabled) { fr.requestFocus() },
                            contentAlignment = Alignment.Center
                        ) { T(ch, 26, FontWeight.ExtraBold, if (enabled) Txt else Grey) }
                    }
                }
                Box(Modifier.size(1.dp)) { inner() }
            }
        }
    )
    LaunchedEffect(enabled) { if (enabled) try { fr.requestFocus() } catch (_: Exception) {} }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, icon: ImageVector, modifier: Modifier = Modifier.fillMaxWidth(),
                  hint: String = "", kb: KeyboardOptions = KeyboardOptions.Default) {
    if (kb.keyboardType == KeyboardType.Ascii) RawKeys { FieldBox(value, onChange, label, icon, modifier, hint, kb) }
    else FieldBox(value, onChange, label, icon, modifier, hint, kb)
}

@Composable
private fun FieldBox(value: String, onChange: (String) -> Unit, label: String, icon: ImageVector, modifier: Modifier, hint: String, kb: KeyboardOptions) {
    OutlinedTextField(
        value, onChange, singleLine = true, modifier = modifier,
        label = { T(label, 12, color = Grey) },
        placeholder = if (hint.isEmpty()) null else ({ T(hint, 13, color = Grey) }),
        leadingIcon = { Icon(icon, null, tint = Pink, modifier = Modifier.size(20.dp)) },
        shape = RoundedCornerShape(Theme.r(12)), keyboardOptions = kb,
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pink, unfocusedBorderColor = Bd, focusedContainerColor = CardBg, unfocusedContainerColor = ChipBg, cursorColor = Pink)
    )
}

/** Ô bấm để mở danh sách chọn (không gõ trực tiếp). */
@Composable
private fun PickField(value: String, label: String, icon: ImageVector, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val sh = RoundedCornerShape(Theme.r(12))
    Row(
        modifier.alpha(if (enabled) 1f else 0.5f).heightIn(min = 56.dp).clip(sh).background(ChipBg).border(1.dp, Bd, sh)
            .clickable(enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = Pink, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            if (value.isNotEmpty()) T(label, 10, color = Grey)
            T(if (value.isEmpty()) label else value, 14, color = if (value.isEmpty()) Grey else Color.Unspecified)
        }
        Icon(Icons.Filled.ArrowDropDown, null, tint = Grey)
    }
}

/** Hộp chọn có ô tìm. [allowCustom]: cho dùng đúng chữ đã gõ khi danh sách không có (xe lạ, đời xe cũ). */
@Composable
private fun PickDialog(title: String, options: List<String>, allowCustom: Boolean, validCustom: (String) -> Boolean, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val s = q.trim()
    val shown = remember(q, options) { if (s.isEmpty()) options else options.filter { it.contains(s, ignoreCase = true) } }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).clip(RoundedCornerShape(Theme.r(16))).background(CardBg).padding(14.dp)) {
            T(title, 16, FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                q, { q = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { T(if (allowCustom) "Gõ để tìm, hoặc gõ tên xe khác" else "Gõ để tìm", 13, color = Grey) },
                leadingIcon = { Icon(Icons.Filled.Search, null, tint = Pink, modifier = Modifier.size(20.dp)) },
                shape = RoundedCornerShape(Theme.r(12)),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pink, unfocusedBorderColor = Bd, focusedContainerColor = CardBg, unfocusedContainerColor = ChipBg, cursorColor = Pink)
            )
            Spacer(Modifier.height(6.dp))
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(shown) { o ->
                    Box(Modifier.fillMaxWidth().clickable { onPick(o) }.padding(horizontal = 6.dp, vertical = 12.dp)) { T(o, 15, FontWeight.SemiBold) }
                }
                if (allowCustom && s.isNotEmpty() && validCustom(s) && shown.none { it.equals(s, ignoreCase = true) }) {
                    item {
                        Box(Modifier.fillMaxWidth().clickable { onPick(s) }.padding(horizontal = 6.dp, vertical = 12.dp)) { T(L.tr("Dùng") + " \"$s\"", 15, FontWeight.ExtraBold, AccentText) }
                    }
                }
            }
        }
    }
}

/** Chọn lần lượt Hãng xe → Dòng xe → Đời xe. [onModel] nhận "Hãng Dòng" (rỗng khi chưa chọn đủ), [onYear] nhận năm 4 số (rỗng khi chưa chọn). */
@Composable
private fun CarPicker(onModel: (String) -> Unit, onYear: (String) -> Unit) {
    var brand by remember { mutableStateOf("") }
    var series by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var open by remember { mutableIntStateOf(0) }
    if (LocalCompact.current) {
        // màn ngang: hãng, dòng, đời nằm trên một hàng cho đỡ dài
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PickField(brand, "Hãng xe", Icons.Filled.DirectionsCar, true, Modifier.weight(1f)) { open = 1 }
            PickField(series, "Dòng xe", Icons.Filled.DirectionsCar, brand.isNotEmpty(), Modifier.weight(1f)) { open = 2 }
            PickField(year, "Đời xe", Icons.Filled.CalendarMonth, series.isNotEmpty(), Modifier.weight(0.8f)) { open = 3 }
        }
    } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PickField(brand, "Hãng xe", Icons.Filled.DirectionsCar, true, Modifier.fillMaxWidth()) { open = 1 }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PickField(series, "Dòng xe", Icons.Filled.DirectionsCar, brand.isNotEmpty(), Modifier.weight(1.5f)) { open = 2 }
            PickField(year, "Đời xe", Icons.Filled.CalendarMonth, series.isNotEmpty(), Modifier.weight(1f)) { open = 3 }
        }
    }
    when (open) {
        1 -> PickDialog("Chọn hãng xe", CarData.brands(), true, { it.length >= 2 }, { b ->
            brand = b; series = ""; year = ""; open = 0; onModel(""); onYear("")
        }, { open = 0 })
        2 -> PickDialog("Chọn dòng xe", CarData.series(brand), true, { it.isNotEmpty() }, { sr ->
            series = sr; year = ""; open = 0
            onModel(if (sr.startsWith(brand, ignoreCase = true)) sr.take(60) else "$brand $sr".take(60)); onYear("")
        }, { open = 0 })
        3 -> PickDialog("Chọn đời xe", CarData.years(brand, series), true, { v -> v.length == 4 && v.all { it.isDigit() } && v.toInt() in 1950..2100 }, { y ->
            year = y; open = 0; onYear(y)
        }, { open = 0 })
    }
}

/** Hộp mới của khách đã khai trên máy này: hiện biển số và số điện thoại đã khai để bấm Đồng ý, khỏi điền lại. */
@Composable
private fun DungLai(k: Js, err: String, hot: Boolean, dongY: () -> Unit, khac: () -> Unit) {
    val g = Act.gate.value
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { Column(Modifier.widthIn(max = 640.dp)) {
    Card {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Hero(Icons.Filled.VerifiedUser)
            Spacer(Modifier.height(12.dp))
            T("Dùng lại thông tin đã khai?", 20, FontWeight.ExtraBold, align = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            T(k.optString("plate").ifEmpty { L.tr("Xe chưa có biển số") }, 24, FontWeight.ExtraBold, align = TextAlign.Center)
            T(k.optString("phone"), 16, FontWeight.SemiBold, align = TextAlign.Center)
            T(k.optString("model") + " " + k.optString("year"), 13, color = SubTxt, align = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            T("Hộp này có bảo hành riêng. Thông tin gửi cho SK chỉ dùng để bảo hành và hỗ trợ anh/chị.", 13, color = SubTxt, align = TextAlign.Center)
        }
        Loi(err)
        Spacer(Modifier.height(16.dp))
        FillBtn(if (Act.busy.value) "Đang lưu…" else "Đồng ý", Icons.Filled.CheckCircle, Pink, Modifier.fillMaxWidth().height(50.dp), dongY)
        Spacer(Modifier.height(10.dp))
        OutlineBtn("Xe khác hoặc máy của thợ", Modifier.fillMaxWidth()) { khac() }
        if (hot || g == Gate.FORCE_INFO) {
            Spacer(Modifier.height(10.dp))
            FillBtn("Gọi hotline 0868 055 555", Icons.Filled.Call, OkGreen, Modifier.fillMaxWidth()) { Act.call() }
        }
        BoQua(g)
    }
    } }
}

@Composable
private fun ColumnScope.Loi(err: String) {
    AnimatedVisibility(err.isNotEmpty()) {
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(Theme.r(10))).background(Color(0x1AF44336)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ErrorOutline, null, tint = Color(0xFFF44336), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
            T(err, 13, FontWeight.SemiBold, Color(0xFFD32F2F), modifier = Modifier.weight(1f))
        }
    }
}

/** Nút Bỏ qua (còn lượt) hoặc Điền thông tin sau. */
@Composable
private fun BoQua(g: Gate) {
    if (g == Gate.ASK_INFO) {
        val n = Act.skipsLeft.intValue
        Spacer(Modifier.height(10.dp))
        OutlineBtn("Bỏ qua, còn $n lần", Modifier.fillMaxWidth()) { Act.skip(); if (S.subPage.intValue == 13) S.subPage.intValue = 0 }
        if (n == 1) { Spacer(Modifier.height(6.dp)); T("Lần sau phải điền thông tin mới dùng tiếp được.", 13, FontWeight.Bold, Color(0xFFD32F2F), align = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
    } else if (g != Gate.FORCE_INFO) {
        Spacer(Modifier.height(10.dp))
        OutlineBtn("Điền thông tin sau", Modifier.fillMaxWidth()) { S.subPage.intValue = 0 }
    }
}

/** Thông tin khách của hộp. Lệnh 724: 5 lần đầu có nút Bỏ qua, hết thì phải điền; khách cũ và hồ sơ thiếu biển số thì chỉ nhắc. */
@Composable
private fun CustomerForm() {
    var phone by remember { mutableStateOf("") }
    var plate by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var inst by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var hot by remember { mutableStateOf(false) }
    var noPlate by remember { mutableStateOf(false) }
    var agree by remember { mutableStateOf(false) }
    var tho by remember { mutableStateOf(Act.mayTho()) }
    // hộp mới của khách đã khai trên máy này: hỏi dùng lại, khỏi gõ
    var cu by remember { mutableStateOf(Act.khachCu()) }
    val onlyPlate = Act.needPlate.value          // hồ sơ đã có, chỉ thiếu biển số
    val g = Act.gate.value
    LaunchedEffect(err) { if (err.isNotEmpty()) may.noiLoi(err) }
    val gui: (Js, Boolean) -> Unit = { cust, khongBien ->
        err = ""; hot = false
        Act.setCustomer(cust, khongBien, tho) { r ->
            when {
                r == "ok" -> {
                    Notice.show(if (Act.until.value.isEmpty()) L.tr("Đã lưu thông tin bảo hành.") else L.tr("Đã lưu thông tin. Bảo hành đến ") + Act.vn(Act.until.value), true)
                    if (S.subPage.intValue == 13) S.subPage.intValue = 0
                }
                r == "not_activated" -> { err = L.tr("Hộp này chưa gắn mã kích hoạt."); hot = true }
                r == "invalid_input:phone" -> err = L.tr("Số điện thoại chưa đúng.")
                r == "invalid_input:plate" -> err = L.tr("Biển số xe chưa đúng.")
                r == "invalid_input:model" -> err = L.tr("Chưa chọn hãng xe và dòng xe.")
                r == "invalid_input:year" -> err = L.tr("Chưa chọn đời xe.")
                r == "invalid_input:installer" -> err = L.tr("Chưa nhập đơn vị lắp đặt.")
                r == "network" -> err = L.tr("Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại.")
                else -> { err = L.tr("Máy chủ đang bận. Hãy thử lại sau ít phút."); hot = true }
            }
        }
    }
    val save: () -> Unit = save@{
        if (onlyPlate) {
            if (plate.filter { it.isLetterOrDigit() }.length < 4) { err = L.tr("Biển số xe chưa đúng."); return@save }
        } else {
        if (phone.filter { it.isDigit() }.length < 10) { err = L.tr("Số điện thoại chưa đúng."); return@save }
        if (!noPlate && plate.filter { it.isLetterOrDigit() }.length < 4) { err = L.tr("Biển số xe chưa đúng."); return@save }
        if (model.isBlank()) { err = L.tr("Chưa chọn hãng xe và dòng xe."); return@save }
        if (year.length != 4) { err = L.tr("Chưa chọn đời xe."); return@save }
        if (inst.isBlank()) { err = L.tr("Chưa nhập đơn vị lắp đặt."); return@save }
        if (!agree) { err = L.tr("Hãy đánh dấu ô đồng ý trước khi lưu."); return@save }
        }
        val cust = Js().put("phone", phone).put("plate", if (noPlate) "" else plate.trim()).put("model", model.trim()).put("year", year).put("installer", inst.trim())
        gui(cust, noPlate)
    }
    val k = cu
    if (k != null && !onlyPlate && !tho) { DungLai(k, err, hot, { gui(k, k.optString("plate").isEmpty()) }) { phone = k.optString("phone"); inst = k.optString("installer"); err = ""; hot = false; cu = null }; return }
    val wide = LocalCompact.current
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { Column(Modifier.widthIn(max = 640.dp)) {
    Card {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Hero(Icons.Filled.VerifiedUser)
            Spacer(Modifier.height(12.dp))
            T("Thông tin bảo hành", 20, FontWeight.ExtraBold, align = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            T(when {
                onlyPlate -> "Xe đã có biển số thì điền vào đây để đủ hồ sơ bảo hành."
                g == Gate.FORCE_INFO -> "Đã hết 5 lần bỏ qua. Điền thông tin để dùng tiếp và bắt đầu tính bảo hành."
                else -> "Điền thông tin để được bảo hành nhanh, không cần giấy tờ. Thợ lắp có thể điền hộ khách."
            }, 13, color = SubTxt, align = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val fPhone: @Composable (Modifier) -> Unit = { m -> Field(phone, { v -> phone = v.filter { it.isDigit() || it == '+' }.take(14); err = "" }, "Số điện thoại khách", Icons.Filled.Phone, m, kb = KeyboardOptions(keyboardType = KeyboardType.Phone)) }
            val fPlate: @Composable (Modifier) -> Unit = { m -> Box(m.alpha(if (noPlate) 0.45f else 1f)) { Field(if (noPlate) "" else plate, { v -> if (!noPlate) { plate = v.uppercase().take(20); err = "" } }, "Biển số xe", Icons.Filled.Badge, hint = "30A-123.45", kb = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii)) } }
            if (onlyPlate) fPlate(Modifier.fillMaxWidth())
            else {
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { fPhone(Modifier.weight(1f)); fPlate(Modifier.weight(1f)) }
                else { fPhone(Modifier.fillMaxWidth()); fPlate(Modifier.fillMaxWidth()) }
                Tick("Xe chưa có biển số", noPlate) { noPlate = it; err = "" }
                CarPicker({ model = it; err = "" }, { year = it; err = "" })
                Field(inst, { inst = it.take(100); err = "" }, "Đơn vị lắp đặt", Icons.Filled.Storefront, hint = "ABC Auto", kb = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                Tick("Đây là máy của thợ lắp, không phải máy của khách.", tho) { tho = it }
                Tick("Đồng ý gửi thông tin này cho SK. SK chỉ dùng để bảo hành và hỗ trợ anh/chị.", agree) { agree = it; err = "" }
            }
        }
        Loi(err)
        Spacer(Modifier.height(16.dp))
        FillBtn(if (Act.busy.value) "Đang lưu…" else "Lưu thông tin bảo hành", Icons.Filled.VerifiedUser, Pink, Modifier.fillMaxWidth().height(50.dp), save)
        if (hot || g == Gate.FORCE_INFO) {
            Spacer(Modifier.height(10.dp))
            FillBtn("Gọi hotline 0868 055 555", Icons.Filled.Call, OkGreen, Modifier.fillMaxWidth()) { Act.call() }
        }
        BoQua(g)
    }
    } }
}

/** Ô đánh dấu kèm chữ, bấm vào chữ cũng được. */
@Composable
private fun Tick(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.r(8))).clickable { onChange(!on) }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(on, null, colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = Pink, uncheckedColor = Grey))
        Spacer(Modifier.width(10.dp)); T(text, 13, modifier = Modifier.weight(1f))
    }
}

/** Trang nhập mã. [locked] = đang hiện thay cho trang điều khiển vì đã nối hộp đèn mà chưa dùng được. */
@Composable
fun ActivationPage(locked: Boolean) {
    var code by remember { mutableStateOf("") }
    var long by remember { mutableStateOf(false) }      // nhập mã đại lý 8 ký tự
    var err by remember { mutableStateOf("") }
    var hot by remember { mutableStateOf(false) }
    LaunchedEffect(err) { if (err.isNotEmpty()) may.noiLoi(err) }
    // iPhone hết 5 lần bỏ qua: nhập mã lại để dùng tiếp, hoặc điền thông tin luôn ở đây
    var dien by remember { mutableStateOf(false) }
    val nhapLai = laIphone && Act.trial.value
    if (!locked) BackRow(0, "Cài đặt")
    val ck = Act.checking.intValue
    val g = Act.gate.value
    if (Act.master.value.isNotEmpty() && Act.masterLeft.longValue != 0L) { MasterCard(); return }
    if (S.connected.value && Act.master.value.isEmpty()) {
        if (g == Gate.ASK_INFO || g == Gate.FORCE_INFO || (Act.ok.value && Act.needCust.value) || dien) { CustomerForm(); return }
        if (Act.ok.value) { WarrantyCard(); return }
    }
    // chưa nối hộp, hoặc đang hỏi SK Core, hoặc cần mạng mà chưa có
    if (!S.connected.value || g == Gate.NEED_NET || ck == 1 || ck == 2) {
        val over = Act.trial.value               // đã nhập mã, hết 5 lần bỏ qua
        Card {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Hero(Icons.Filled.Key)
                Spacer(Modifier.height(12.dp))
                T(when { !S.connected.value -> "Nối hộp đèn để kích hoạt"; ck == 1 -> "Đang kiểm tra hộp đèn…"; else -> "Cần có mạng" }, 19, FontWeight.ExtraBold, align = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                T(when {
                    !S.connected.value -> "Kích hoạt gắn với hộp đèn. Nối hộp đèn trước, app sẽ tự kiểm tra hộp đã kích hoạt chưa."
                    ck == 1 -> "App đang hỏi máy chủ SK xem hộp này đã kích hoạt chưa."
                    Act.master.value.isNotEmpty() -> "Máy vừa khởi động lại nên cần có mạng để kiểm tra mã đại lý còn giờ không."
                    over -> "Đã hết 5 lần bỏ qua. Cần có mạng để gửi thông tin bảo hành. Bật Wi-Fi hoặc dữ liệu di động rồi thử lại."
                    else -> "Lần đầu nối hộp này trên máy này cần có mạng để kiểm tra kích hoạt. Bật Wi-Fi hoặc dữ liệu di động rồi thử lại."
                }, 13, color = SubTxt, align = TextAlign.Center)
                if (S.connected.value && ck != 1) {
                    Spacer(Modifier.height(14.dp))
                    FillBtn("Thử lại", Icons.Filled.Refresh, Pink, Modifier.fillMaxWidth()) { Act.recheck() }
                    Spacer(Modifier.height(8.dp))
                    FillBtn("Gọi hotline 0868 055 555", Icons.Filled.Call, OkGreen, Modifier.fillMaxWidth()) { Act.call() }      // 1.4.263: máy có mạng mà máy chủ lỗi thì có lối hỏi SK
                }
                if (Act.master.value.isNotEmpty()) { Spacer(Modifier.height(8.dp)); OutlineBtn("Gỡ mã đại lý khỏi máy này", Modifier.fillMaxWidth()) { Act.clearMaster() } }
            }
        }
        return
    }

    val go: () -> Unit = go@{
        when (ActRule.kind(code)) {
            CodeKind.NEED00 -> { err = L.tr("Tem cũ 4 ký tự thì thêm 00 ở đầu, ví dụ 00K7M2."); return@go }
            CodeKind.BAD -> { err = L.tr(if (long) "Mã đại lý gồm 8 ký tự." else "Mã chưa đúng. Kiểm tra lại 6 ký tự trên tem."); return@go }
            else -> {}
        }
        err = ""; hot = false; Act.timeUp.value = false
        Act.activate(code) { r ->
            when {
                r == "ok" -> code = ""           // trạng thái mới tự đưa sang bảng thông tin hoặc trang điều khiển
                r == "invalid_code" -> err = L.tr("Mã kích hoạt không đúng. Kiểm tra lại mã trên tem.")
                r == "old_code_unused" -> { err = L.tr("Mã cũ này chưa từng kích hoạt. Hãy liên hệ SK để được cấp mã mới."); hot = true }
                r == "other_box" -> { err = L.tr("Mã này đã dùng cho hộp khác, hãy nhập mã trên tem của hộp này."); hot = true }
                r == "limit_reached" -> { err = L.tr(if (laIphone) "Mã này đã dùng cho quá số iPhone hoặc quá số hộp cho phép." else "Mã này đã chuyển sang hộp khác quá số lần cho phép."); hot = true }
                r == "master_limit" -> { err = L.tr("Mã đại lý đã hết lượt. Hãy xin lại mã đại lý mới."); hot = true }
                r == "locked" -> { err = L.tr("Mã này đang bị khóa."); hot = true }
                r == "expired" -> { err = L.tr("Mã đại lý đã hết hạn."); hot = true }
                r == "too_many" -> { err = L.tr("Nhập sai quá nhiều lần. Hãy thử lại sau 15 phút."); hot = true }
                r == "network" -> err = L.tr("Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại.")
                else -> { err = L.tr("Máy chủ đang bận. Hãy thử lại sau ít phút."); hot = true }
            }
        }
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { Column(Modifier.widthIn(max = 640.dp)) {
    Card {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Hero(Icons.Filled.Key)
            Spacer(Modifier.height(12.dp))
            T("Kích hoạt SK Light", 20, FontWeight.ExtraBold, align = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            T(if (Act.timeUp.value) Act.TIME_UP else if (nhapLai) "Hộp này chưa có thông tin bảo hành. Nhập lại mã trên tem để dùng tiếp, hoặc điền thông tin để không bị hỏi nữa." else "Nhập mã trên tem dán ở vỏ hộp. Máy này chỉ phải nhập một lần cho hộp này.", 13, color = SubTxt, align = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            Steps(0)
            Spacer(Modifier.height(16.dp))
        }
        if (!long) {
            CodeBoxes(code, !Act.busy.value) { code = it; err = ""; hot = false; if (it.length == 6 && !Act.busy.value) go() }
            Spacer(Modifier.height(8.dp))
            T("Mã 6 ký tự trên tem dán ở vỏ hộp. Tem cũ 4 ký tự: thêm 00 ở đầu, ví dụ 00K7M2.", 12, color = Grey, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        } else {
            Field(code, { v -> code = v.uppercase().filter { it.isLetterOrDigit() || it == '-' }.take(12); err = ""; hot = false }, "Mã đại lý", Icons.Filled.Key,
                kb = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii))
        }
        AnimatedVisibility(err.isNotEmpty()) {
            Row(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(Theme.r(10))).background(Color(0x1AF44336)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.ErrorOutline, null, tint = Color(0xFFF44336), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                T(err, 13, FontWeight.SemiBold, Color(0xFFD32F2F), modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))
        FillBtn(if (Act.busy.value) "Đang kiểm tra…" else "Tiếp tục", Icons.Filled.VerifiedUser, Pink, Modifier.fillMaxWidth().height(50.dp), go)
        if (nhapLai) { Spacer(Modifier.height(10.dp)); OutlineBtn("Điền thông tin bảo hành", Modifier.fillMaxWidth()) { dien = true } }
        if (hot) {
            Spacer(Modifier.height(10.dp))
            FillBtn("Gọi hotline 0868 055 555", Icons.Filled.Call, OkGreen, Modifier.fillMaxWidth()) { Act.call() }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.clip(RoundedCornerShape(Theme.r(8))).clickable { long = !long; code = ""; err = "" }.padding(8.dp)) {
                T(if (long) "Nhập mã 6 ký tự trên tem" else "Tôi có mã đại lý (8 ký tự)", 12, FontWeight.SemiBold, AccentText)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        T("Cần hỗ trợ?", 12, color = Grey); Spacer(Modifier.width(6.dp))
        Box(Modifier.clip(RoundedCornerShape(Theme.r(8))).clickable { Act.call() }.padding(4.dp)) { T("Gọi 0868 055 555", 12, FontWeight.Bold, AccentText) }
    }
    if (locked) T("Trang Cài đặt vẫn dùng được khi chưa kích hoạt.", 11, color = Grey, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    } }
}

/** Lệnh 724: xóa kích hoạt của hộp đang nối (hộp trả lại, hộp trưng bày bán đi). Chỉ máy dùng mã chủ mới thấy. */
@Composable
fun ResetBoxRow() {
    var open by remember { mutableStateOf(false) }
    if (!Act.owner() || !S.connected.value || Demo.on.value) return
    Feature(Icons.Filled.Refresh, "Xóa kích hoạt hộp này", "Hộp và mã tem trở lại như mới") { open = true }
    if (!open) return
    var info by remember { mutableStateOf<Js?>(null) }
    var ask by remember { mutableStateOf(false) }         // SK Core không biết địa chỉ hộp: hỏi mã tem
    var ref by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    val failed: (String) -> Unit = { r ->
        err = L.tr(when (r) {
            "not_found" -> { ask = true; if (ref.isEmpty()) "Không thấy hộp này trong SK Core. Nhập mã trên tem của hộp." else "Không thấy mã này trong SK Core." }
            "not_owner" -> "Mã chủ không còn hiệu lực."
            "locked" -> "Mã này đang bị khóa."
            "too_many" -> "Nhập sai quá nhiều lần. Hãy thử lại sau 15 phút."
            "network" -> "Chưa xóa được. Kiểm tra mạng rồi thử lại."
            else -> "Chưa xóa được. Hãy thử lại sau ít phút."
        })
    }
    val look: () -> Unit = { err = ""; Act.resetBox(ref, false) { r, j -> if (r == "ok") info = j else failed(r) } }
    LaunchedEffect(Unit) { look() }
    Dialog(onDismissRequest = { if (!Act.busy.value) open = false }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.r(16))).background(CardBg).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("Xóa kích hoạt hộp này", 18, FontWeight.ExtraBold)
            val j = info
            if (j != null) {
                fun v(k: String) = if (j.isNull(k)) "" else j.optString(k)
                T(L.tr("Mã tem") + ": " + v("referral"), 15, FontWeight.Bold)
                T(L.tr("Biển số xe") + ": " + v("plate").ifEmpty { "—" }, 14)
                T(L.tr("Kích hoạt") + ": " + (if (v("activated_at").isEmpty()) "—" else Act.vn(v("activated_at"))), 14)
                T("Thông tin khách và ngày bảo hành của hộp sẽ bị xóa. Mã tem dùng lại được từ đầu. SK Core vẫn giữ lịch sử.", 13, color = SubTxt)
            } else if (ask) {
                Field(ref, { r -> ref = ActRule.clean(r).take(6); err = "" }, "Mã trên tem", Icons.Filled.Key, kb = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii))
            } else if (err.isEmpty()) T("Đang kiểm tra…", 13, color = SubTxt)
            if (err.isNotEmpty()) T(err, 13, FontWeight.SemiBold, Color(0xFFD32F2F))
            if (j != null) FillBtn(if (Act.busy.value) "Đang xóa…" else "Xóa", Icons.Filled.ErrorOutline, Color(0xFFD32F2F), Modifier.fillMaxWidth()) {
                err = ""
                Act.resetBox(if (j.isNull("referral")) ref else j.optString("referral"), true) { r, _ ->
                    if (r == "ok") { open = false; Notice.show(L.tr("Đã xóa kích hoạt. Hộp trở lại như mới."), true) } else failed(r)
                }
            } else if (ask || err.isNotEmpty()) FillBtn(if (Act.busy.value) "Đang kiểm tra…" else "Kiểm tra", Icons.Filled.Refresh, Pink, Modifier.fillMaxWidth()) { look() }
            OutlineBtn("Đóng", Modifier.fillMaxWidth()) { if (!Act.busy.value) open = false }
        }
    }
}
