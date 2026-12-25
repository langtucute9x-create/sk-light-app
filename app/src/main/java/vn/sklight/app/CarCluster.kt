package vn.sklight.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 1.4.241 — "Trạng thái xe trực tiếp" cho người dùng (Cài đặt nhà máy), giao diện kiểu đồng hồ xe điện, luôn nền tối.
 * Không hiện dữ liệu thô của hộp (bảng ô thô vẫn ở Khu kiểm tra, trang 23). Dữ liệu lấy từ vòng đọc ngầm CarLive;
 * "Xem mô phỏng" chạy vòng mẫu 40 giây của CarDemo để xem giao diện khi không nối hộp.
 * Chỉ vẽ những gì hộp thật sự báo: không có áp suất lốp, quãng đường còn lại, pin.
 */
private val CBg0 = Color(0xFF05080F)
private val CBg1 = Color(0xFF111A2C)
private val CLine = Color(0xFF26324A)
private val CTxt = Color(0xFFF2F6FF)
private val CDim = Color(0xFF7C8AA5)
private val CAmber = Color(0xFFFFB020)
private val CRed = Color(0xFFFF4558)
private val CGreen = Color(0xFF35E08A)
private val CCyan = Color(0xFF35D6FF)
private val CBlue = Color(0xFF3D8BFF)
private val COff = Color(0xFF2E3B57)
private const val VMAX = 220f

private val BLANK = CarView(false, 0, 0, false, 0, 0, true, true, false, 0, -1f, 0, src = "")

/**
 * Các tín hiệu CHƯA đo được trên xe nên hộp chưa gửi: đèn báo động cơ, áp suất dầu, ắc quy, nhiệt độ nước, áp suất lốp, ABS, túi khí,
 * sắp hết xăng (xe xăng); đang sạc, pin sắp hết (xe điện); áp suất 4 lốp, mức xăng / pin, quãng đường còn lại.
 * 18/12/2026 (chủ dự án): bảng đã có sẵn chỗ và hình cho các tín hiệu này, nhưng chỉ HIỆN khi xe có gửi (xem have). Ngoài vòng mẫu hiện luôn null nên không hiện gì. KHÔNG đoán byte nào của hộp ở đây.
 * [warn] bit0 động cơ, 1 dầu, 2 ắc quy, 3 nước làm mát, 4 áp suất lốp, 5 ABS, 6 túi khí, 7 sắp hết xăng, 8 đang sạc, 9 pin xe điện yếu.
 * [tpms] bar theo thứ tự trước trái, trước phải, sau trái, sau phải. [fuel] / [soc] phần trăm, -1 = không có. [range] km, -1 = không có.
 */
class CarMore(val warn: Int, val tpms: FloatArray?, val fuel: Int, val soc: Int, val range: Int, val tpmsC: IntArray? = null, val have: Int = 0)
// tpmsC: nhiệt độ lốp (°C), cùng thứ tự với tpms.
// have: mặt nạ bit cùng thứ tự với warn, đèn báo nào XE NÀY CÓ GỬI tín hiệu thì bit đó = 1. 18/12/2026 (chủ dự án): chỉ hiện đèn báo của tín hiệu xe có gửi;
// không để sẵn đèn mờ, vì người dùng sẽ hiểu nhầm là xe có chức năng đó nhưng đang tắt. Áp suất lốp và mức xăng / pin cũng chỉ hiện khi có số.

private fun demoMore(t: Float): CarMore {
    val s = t % 40f
    val low = s in 28f..36f                                    // có đoạn lốp sau trái non hơi
    val w = if (s < 2.5f) 0x3FF else if (low) 0x10 else 0      // đầu vòng: mọi đèn sáng thử như lúc bật chìa
    return CarMore(w, floatArrayOf(2.50f, 2.48f, if (low) 1.72f else 2.42f, 2.52f), 62, -1, 410, intArrayOf(46, 36, 53, 38), have = 0xFF)   // vòng mẫu giả một xe xăng có đủ đèn báo (không có 2 đèn xe điện)
}

/** Thêm dữ liệu v5s (cốp, đèn, khóa, phanh chân, vòng tua, ODO) cho vòng mẫu để giao diện hiện đủ ô. */
private fun demoView(t: Float): CarView {
    val v = CarDemo.at(t); val s = t % 40f
    var f = 0
    if (s >= 37f) f = f or 1                                  // cốp mở cuối vòng
    if (v.lights) f = f or (if (s in 14f..20f) 8 else 4)      // cos, có đoạn bật pha
    if (s < 3f) f = f or 0x10                                 // đầu vòng xe còn khóa
    if (s in 20f..27f || s in 30f..33f) f = f or 0x40         // đạp phanh lúc giảm tốc
    val rpm = if (v.speed > 0) 900 + v.speed * 34 else 780
    return CarView(v.acc, v.speed, v.gear, v.handbrake, v.turn, v.doors, v.belt, v.belt2, v.lights, v.mod, v.tempC, v.fan, src = "mẫu",
        ext = intArrayOf(f, rpm / 64 * 64, 12480))
}

@Composable
fun CarStatusPage() {
    var demo by remember { mutableStateOf(!CarLive.fresh()) }
    var t by remember { mutableFloatStateOf(0f) }
    var blink by remember { mutableStateOf(false) }
    var roll by remember { mutableFloatStateOf(0f) }
    CarLive.at.longValue                                       // vẽ lại khi hộp trả lời
    val liveOk = S.connected.value && CarLive.raw != null && System.currentTimeMillis() - CarLive.at.longValue < 4000
    val v = if (demo) demoView(t) else if (liveOk) CarDemo.fromBox() else null
    val spd = rememberUpdatedState(v?.speed ?: 0)
    LaunchedEffect(Unit) {
        var n = 0
        while (true) {
            // 10 lần/giây là đủ cho mắt nhìn, mỗi lần đổi là vẽ lại cả bảng đồng hồ nên không chạy nhanh hơn (Android box yếu)
            delay(100); n++
            if (demo) t += 0.1f
            if (!car3dOn.value) roll = (roll + spd.value * 0.012f) % 1000f      // vạch đường chỉ có ở hình xe 2D
            if (n % 4 == 0) blink = !blink
            if (n % 5 == 0 && !demo && !CarLive.polling) CarLive.ask()
        }
    }
    BackRow(8, "Cài đặt nhà máy")
    Spacer(Modifier.height(10.dp))
    Cluster(v ?: BLANK, v != null, demo, blink, roll, more = if (demo) demoMore(t) else null)
    Spacer(Modifier.height(12.dp))
    Card {
        SwitchRow("Xem mô phỏng", "Chạy dữ liệu mẫu để xem giao diện khi chưa nối hộp hoặc xe đang tắt", demo) { demo = it; t = 0f }
        val ctx3 = androidx.compose.ui.platform.LocalContext.current
        car3dLoad(ctx3)
        SwitchRow("Xe 3D", "Tắt nếu máy yếu, bị giật hoặc nóng; khi tắt sẽ hiện hình xe 2D", car3dOn.value) { car3dSet(ctx3, it) }
        if (car3dAuto.value) Hint("Máy này vẽ xe 3D không kịp hoặc bị lỗi nên app đã tự chuyển sang hình xe 2D.", 12)
        Hint("Mô hình xe 3D: Car Concept, Eric Chadwick / Darmstadt Graphics Group, CC BY 4.0. Hình minh hoạ, không phải đúng dòng xe của bạn.", 11)
        if (!demo && v == null) Hint("Chưa có dữ liệu từ xe. Cần nối hộp đèn, bật ACC, và hộp có phần mềm CAN hỗ trợ đọc trạng thái xe.", 12)
    }
}

/**
 * Bảng đồng hồ xe cho màn hình chờ (bố cục "Mô phỏng xe 3D"): lấy trạng thái xe trực tiếp từ hộp, chưa có dữ liệu thì hiện gạch.
 * [preview] = hình xem thử thu nhỏ trong Cài đặt giao diện: dùng một khung mẫu đứng yên và hình xe 2D, không dựng bộ máy 3D.
 */
@Composable
fun IdleCluster(preview: Boolean, avail: androidx.compose.ui.unit.Dp) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    car3dLoad(ctx)
    // hình xem thử: khung mẫu đứng yên; xe 3D hay 2D theo đúng công tắc "Xe 3D" để người dùng thấy ngay kết quả
    if (preview) {
        // để thử từng cảnh của dữ liệu mẫu: adb shell settings put global sk3d_t 23 (phanh + rẽ phải), 28 (lùi); 17 (đèn pha + rẽ trái); đặt số này thì luôn vẽ số mẫu dù hộp không báo trạng thái xe
        val tp = remember { try { android.provider.Settings.Global.getFloat(ctx.contentResolver, "sk3d_t", -1f) } catch (_: Throwable) { -1f } }
        // 1.4.246 (anh Sơn 19/12, thử trên CRV): hình xem thử chỉ vẽ những ô mà hộp đang nối thật sự gửi. Hộp không báo trạng thái xe (firmware gốc)
        // thì xem thử đúng như màn chờ thật: tốc độ GPS, xe, giờ. Hộp có báo thì vẽ số mẫu của các ô hộp đọc được; áp suất lốp, xăng, đèn báo
        // mở rộng chưa hộp nào gửi nên không vẽ.
        CarLive.at.longValue
        val support = CarLive.polling || (S.connected.value && CarLive.raw != null && System.currentTimeMillis() - CarLive.at.longValue < 4000)
        if (support || tp >= 0f) Cluster(remember { demoView(if (tp >= 0f) tp else 17f) }, true, true, true, 0f, flat = !car3dOn.value, avail = avail, bare = true, hud = remember { Hud(50, true, "R", 350, -1) })
        else Cluster(BLANK, false, false, true, 0f, flat = !car3dOn.value, avail = avail, bare = true, hud = Hud(S.speedLimit.intValue, false, if (S.navOn.value) S.navDir.value else null, S.navDist.intValue, S.carSpeed()))
        return
    }
    var blink by remember { mutableStateOf(false) }
    var roll by remember { mutableFloatStateOf(0f) }
    CarLive.at.longValue
    val liveOk = S.connected.value && CarLive.raw != null && System.currentTimeMillis() - CarLive.at.longValue < 4000
    val v = if (liveOk) CarDemo.fromBox() else null
    val spd = rememberUpdatedState(v?.speed ?: 0)
    LaunchedEffect(Unit) {
        var n = 0
        while (true) {
            delay(100); n++
            if (!car3dOn.value) roll = (roll + spd.value * 0.012f) % 1000f
            if (n % 4 == 0) blink = !blink
            if (n % 5 == 0 && !CarLive.polling && X.skSig) CarLive.ask()      // 1.4.263: chỉ hỏi dồn hộp có firmware SK; hộp nguyên bản không có số liệu xe để trả
            CarLive.fastUntil = System.currentTimeMillis() + 1500
        }
    }
    // biển giới hạn tốc độ, cảnh báo quá tốc độ và chỉ dẫn rẽ nằm ngay trên hai đồng hồ (1.4.243); hộp không báo tốc độ thì đồng hồ hiện tốc độ GPS
    val limit = S.speedLimit.intValue
    val spdNow = v?.speed ?: S.carSpeed()
    val hud = Hud(limit, Upg.quaGioiHan(Limit.source, limit, spdNow), if (S.navOn.value) S.navDir.value else null, S.navDist.intValue, if (v == null) S.dialSpeed() else -1)
    Cluster(v ?: BLANK, v != null, false, blink, roll, avail = avail, bare = true, hud = hud)
}

/** Công tắc và ghi nguồn của bố cục "Mô phỏng xe 3D", hiện trong Cài đặt giao diện > Màn hình chờ. */
@Composable
fun IdleClusterOptions() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    car3dLoad(ctx)
    SwitchRow("Xe 3D", "Tắt nếu máy yếu, bị giật hoặc nóng; khi tắt sẽ hiện hình xe 2D", car3dOn.value) { car3dSet(ctx, it) }
    if (car3dAuto.value) Hint("Máy này vẽ xe 3D không kịp hoặc bị lỗi nên app đã tự chuyển sang hình xe 2D.", 12)
    Hint("Hiện tốc độ, số, cửa, đèn, điều hoà lấy từ hộp đèn. Cần hộp có phần mềm CAN hỗ trợ đọc trạng thái xe và xe đang bật ACC.", 11)
    Hint("Mô hình xe 3D: Car Concept, Eric Chadwick / Darmstadt Graphics Group, CC BY 4.0. Hình minh hoạ, không phải đúng dòng xe của bạn.", 11)
}

@Composable
private fun Cluster(v: CarView, has: Boolean, demo: Boolean, blink: Boolean, roll: Float, flat: Boolean = false, chrome: Int = 270, maxRow: Int = 340, avail: androidx.compose.ui.unit.Dp? = null, bare: Boolean = false, more: CarMore? = null, hud: Hud? = null) {
    val x = v.ext
    // hộp không gửi trạng thái xe: bỏ hàng đèn báo, đồng hồ vòng tua / số và thanh điều hoà / ODO, không để ô trống gạch ngang (1.4.246)
    val noData = !has && !demo
    val shape = RoundedCornerShape(22.dp)
    val clock = remember(blink) { java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date()) }
    val car: @Composable (Modifier, Float) -> Unit = { m0, tagK ->
        BoxWithConstraints(m0) {
            val m = Modifier.fillMaxSize()
            if (flat) CarTopDark(v, x, blink, roll, m) else Car3DView(v, blink, m) { CarTopDark(v, x, blink, roll, m) }
            // áp suất 4 lốp: số nằm cạnh từng bánh quanh xe (kiểu màn hình xe, chủ dự án chọn 18/12/2026)
            if (maxHeight >= 150.dp && more?.tpms != null) {
                val top2d = flat || !car3dOn.value
                // xe 3D góc nhìn mặc định: mũi xe hướng sang trái, sườn trái xe quay về phía người xem. Xe 2D: nhìn từ trên, mũi xe hướng lên.
                val pos = if (top2d) listOf(-1f to -0.8f, 1f to -0.8f, -1f to 0.8f, 1f to 0.45f)
                          else listOf(-0.3f to 1f, -1f to -0.75f, 1f to 0.3f, 0.5f to -1f)
                // thẻ bám quanh xe chứ không dạt ra mép khi vùng xe rộng ngang; chữ to lên cùng tỉ lệ với đồng hồ (tagK)
                val d0 = androidx.compose.ui.platform.LocalDensity.current
                Box(Modifier.align(Alignment.Center).size(minOf(maxWidth, maxHeight * 2.05f), maxHeight)) {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d0.density * tagK, d0.fontScale)) {
                        for (i in 0..3) TireTag(more, i, blink, Modifier.align(androidx.compose.ui.BiasAlignment(pos[i].first, pos[i].second)).padding(4.dp))
                    }
                }
            }
        }
    }
    BoxWithConstraints(
        // màn hình chờ (bare): không khung nền đen, bảng nằm thẳng trên nền màn hình chờ
        if (bare) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().clip(shape).background(Brush.verticalGradient(listOf(CBg1, CBg0))).border(1.dp, CLine, shape).padding(14.dp)
    ) {
        // chiều cao hàng đồng hồ + xe theo bề ngang, nhưng không vượt phần màn hình còn lại dưới thanh trên cùng (Android box 1024x600, 1280x720)
        val rowH = (maxWidth * 0.27f).coerceIn(210.dp, (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp - chrome.dp).coerceIn(210.dp, maxRow.dp))
        // màn hình chờ: biết chính xác chiều cao còn trống thì chia theo đó; quá thấp (điện thoại nằm ngang) thì bỏ thanh điều hoà / ODO
        val slim = avail != null && avail < 300.dp
        // hàng trên (đèn báo) và thanh dưới to lên theo tỉ lệ k = rowH2 / 210, nên phải giải rowH2 sao cho tổng vừa đúng chiều cao còn trống
        val rowH2 = if (avail == null) rowH else {
            val fixed = if (slim) 32f else 76f                                   // dp ở k = 1: hàng đèn báo (+ thanh điều hoà / ODO)
            val room = avail.value - (if (bare) 0f else 28f) - (if (slim) 6f else 14f)
            val r = if (room - fixed <= 210f) room - fixed else maxOf(210f, room / (1f + fixed / 210f))
            minOf(maxWidth.value * 0.27f, r).coerceAtLeast(90f).dp
        }
        if (maxWidth > 560.dp) Column {
            // ---- màn hình ngang: đồng hồ tốc độ | xe 3D | đồng hồ vòng tua ----
            // màn lớn (Android box): hàng đèn báo, mũi tên, giờ và thanh dưới to lên cùng tỉ lệ với đồng hồ
            val k = (rowH2 / 210.dp).coerceIn(1f, 1.7f)
            val d0 = androidx.compose.ui.platform.LocalDensity.current
            val big = androidx.compose.ui.unit.Density(d0.density * k, d0.fontScale)
            val fullW = this@BoxWithConstraints.maxWidth
            // đèn báo cân giữa bảng; giờ nằm cạnh mũi tên trái
            if (!noData) CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides big) { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TurnArrow(true, v.turn and 1 != 0 && blink)
                    Spacer(Modifier.width(14.dp))
                    T(clock, 15, FontWeight.SemiBold, CTxt)
                    Spacer(Modifier.weight(1f))
                    TurnArrow(false, v.turn and 2 != 0 && blink)
                }
                TellRow(v, blink, Modifier.width((fullW / k - 200.dp).coerceIn(250.dp, if (more != null && more.have != 0) 660.dp else 440.dp)), more, true)
            } }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpeedDial(v, has, Modifier.weight(1f).height(rowH2), hud, blink)
                car(Modifier.weight(1.8f).height(rowH2), k)
                if (noData) ClockPanel(clock, hud, Modifier.weight(1f).height(rowH2)) else RpmDial(v, has, Modifier.weight(1f).height(rowH2), hud)
            }
            if (!slim && !noData) { Spacer(Modifier.height(8.dp)); CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides big) { InfoBar(v, has, demo, more) } }
        } else Column {
            // ---- màn hình dọc ----
            if (!noData) Row(verticalAlignment = Alignment.CenterVertically) {
                TurnArrow(true, v.turn and 1 != 0 && blink)
                Spacer(Modifier.weight(1f))
                T(clock, 15, FontWeight.SemiBold, CTxt)
                Spacer(Modifier.weight(1f))
                TurnArrow(false, v.turn and 2 != 0 && blink)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpeedDial(v, has, Modifier.weight(1f).aspectRatio(1f), hud, blink)
                if (noData) ClockPanel(clock, hud, Modifier.weight(1f).aspectRatio(1f)) else RpmDial(v, has, Modifier.weight(1f).aspectRatio(1f), hud)
            }
            Spacer(Modifier.height(12.dp))
            if (!noData) TellRow(v, blink, Modifier.fillMaxWidth().padding(horizontal = 4.dp), more, false)
            car(Modifier.fillMaxWidth().height(250.dp), 1f)
            if (!noData) InfoBar(v, has, demo, more, narrow = true)      // màn dọc hẹp: bỏ bớt chữ phụ để không tràn
        }
    }
}

private fun dots(n: Int) = String.format(java.util.Locale.US, "%,d", n).replace(',', '.')

@Composable
private fun InfoBar(v: CarView, has: Boolean, demo: Boolean, more: CarMore?, narrow: Boolean = false) {
    val x = v.ext
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.AcUnit, null, tint = if (v.fan > 0) CCyan else COff, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        T(if (v.fan == 0) "OFF" else if (v.tempC < 0) "—" else "%.1f°".format(v.tempC), 16, FontWeight.Bold, if (v.fan > 0) CTxt else CDim)
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            for (i in 1..7) Box(Modifier.width(4.dp).height((4 + i * 2).dp).clip(RoundedCornerShape(2.dp)).background(if (i <= v.fan) CCyan else CLine))
        }
        Spacer(Modifier.weight(1f))
        if (x != null) { if (!narrow) T("ODO ", 10, FontWeight.SemiBold, CDim); T(dots(x[2]), 15, FontWeight.Bold, CTxt, maxLines = 1); T(" km", 10, color = CDim) }
        Spacer(Modifier.weight(1f))
        // mức xăng (xe xăng) hoặc pin (xe điện) và quãng đường còn lại: chỉ hiện khi xe có gửi số này
        if (more != null && (more.soc >= 0 || more.fuel >= 0)) {
            val ev = more != null && more.soc >= 0
            val pct = if (more == null) -1 else if (ev) more.soc else more.fuel
            Telltale(if (ev) T_EVB else T_FUEL, if (pct < 0) null else if (pct < 15) CAmber else CGreen, 22.dp)
            Spacer(Modifier.width(4.dp))
            T(if (pct < 0) "– –" else "$pct%", 14, FontWeight.Bold, if (pct < 0) CDim else CTxt, maxLines = 1)
            if (!narrow && more != null && more.range >= 0) T("  ${more.range} km", 11, color = CDim, maxLines = 1)
            Spacer(Modifier.weight(1f))
        }
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (!has) CDim else if (v.acc) CGreen else CAmber))
        if (!narrow) { Spacer(Modifier.width(6.dp)); T(if (demo) "DEMO" else if (!has) "— —" else if (v.acc) "ACC ON" else "ACC OFF", 11, FontWeight.Bold, CDim) }
    }
}

@Composable
private fun SpeedDial(v: CarView, has: Boolean, modifier: Modifier, hud: Hud? = null, blink: Boolean = false) {
    val gps = !has && hud != null && hud.gps >= 0          // hộp không báo tốc độ: dùng tốc độ GPS
    val speed = if (gps) hud!!.gps else v.speed
    val sp = eased(speed.toFloat().coerceIn(0f, VMAX), 0.5f)
    val over = hud != null && hud.over
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val d = minOf(maxWidth, maxHeight)
        val sign = hud != null && hud.limit > 0
        // có biển giới hạn: thu nhỏ mặt đồng hồ về góc dưới trái để biển nằm ngoài vành, không đè lên số đo và cung đồng hồ
        Dial(sp / VMAX, 22, 4, { "${it * 10}" }, if (over) CRed else Pink, -1f, if (sign) Modifier.size(d * 0.78f).align(Alignment.BottomStart) else Modifier.fillMaxSize()) {
            Big(if (has || gps) "$speed" else "–", if (over) (if (blink) CRed else CAmber) else CTxt)
            Sub(if (gps) "km/h GPS" else "km/h")
        }
        // biển giới hạn tốc độ ở góc trên phải mặt đồng hồ; quá tốc độ thì số và cung đồng hồ đổi đỏ
        if (hud != null && hud.limit > 0) Box(Modifier.size(d)) { Box(Modifier.align(Alignment.TopEnd)) { SpeedSign(hud.limit, d * 0.24f, over) } }
    }
}

/** Ô bên phải khi hộp không gửi trạng thái xe: giờ lớn, kèm biển rẽ và khoảng cách nếu app bản đồ đang dẫn đường. */
@Composable
private fun ClockPanel(clock: String, hud: Hud?, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val d = minOf(maxWidth, maxHeight)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (hud?.dir != null) {
                TurnIcon(hud.dir, d * 0.36f)
                val m = hud.dist
                if (m >= 0) Text(if (m >= 1000) "${m / 100 / 10.0} km" else "$m m", color = CTxt, fontSize = (d.value * 0.1f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.height(d * 0.04f))
            }
            Text(clock, color = CTxt, fontSize = (d.value * (if (hud?.dir != null) 0.16f else 0.24f)).sp, fontWeight = FontWeight.Light, fontFamily = FontFamily.SansSerif, maxLines = 1)
        }
    }
}

/** Phần chồng lên bảng đồng hồ ở màn hình chờ: giới hạn tốc độ ([limit] 0 = không có), đang quá tốc độ, hướng rẽ kế ([dir] null = không dẫn đường) và khoảng cách (m), tốc độ GPS khi hộp không báo ([gps] -1 = không dùng). */
class Hud(val limit: Int, val over: Boolean, val dir: String?, val dist: Int, val gps: Int)

/** Kim trượt dần tới giá trị mới ở khoảng 15 bước/giây rồi dừng hẳn, thay cho hoạt ảnh chạy theo tần số màn hình (vẽ lại 60 đến 90 lần/giây). */
@Composable
private fun eased(target: Float, eps: Float): Float {
    var cur by remember { mutableFloatStateOf(target) }
    LaunchedEffect(target) {
        while (kotlin.math.abs(cur - target) > eps) { cur += (target - cur) * 0.6f; delay(50) }
        cur = target
    }
    return cur
}

/** Tỉ lệ cỡ đồng hồ so với cỡ chuẩn 190 dp, để chữ ở ụ giữa co theo. */
private val LocalDialScale = compositionLocalOf { 1f }
@Composable private fun Sub(t: String) { val k = LocalDialScale.current; if (k >= 0.6f) Text(t, color = CDim, fontSize = (10 * k).sp, lineHeight = (12 * k).sp, fontWeight = FontWeight.Medium, maxLines = 1) }

/** Số lớn giữa đồng hồ: chữ hệ thống nét mảnh, số đều chiều rộng. */
@Composable
private fun Big(t: String, c: Color) {
    val k = LocalDialScale.current
    Text(t, color = c, fontSize = (40 * k).sp, lineHeight = (42 * k).sp, fontWeight = FontWeight.Light, fontFamily = FontFamily.SansSerif, letterSpacing = (-1).sp, maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum", platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)))
}

@Composable
private fun RpmDial(v: CarView, has: Boolean, modifier: Modifier, hud: Hud? = null) {
    val rpm = v.ext?.get(1) ?: 0
    val k = eased((rpm / 8000f).coerceIn(0f, 1f), 0.004f)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val d = minOf(maxWidth, maxHeight)
        val nav = hud?.dir != null
        // đang dẫn đường: thu nhỏ mặt đồng hồ về góc dưới phải để biển rẽ và khoảng cách nằm ngoài vành, không đè lên đồng hồ
        Dial(k, 16, 2, { "${it / 2}" }, CCyan, 6.5f / 8f, if (nav) Modifier.size(d * 0.76f).align(Alignment.BottomEnd) else Modifier.fillMaxSize()) {
            val g = when (v.gear) { 1 -> "P"; 2 -> "R"; 3 -> "N"; 4 -> "D"; else -> "—" }
            Big(if (has) g else "–", if (v.gear == 2) CRed else CTxt)
            Sub(if (v.ext != null) dots(rpm) + " rpm" else "x1000 rpm")
        }
        // app bản đồ đang dẫn đường: biển hướng rẽ kế và khoảng cách ở góc trên trái mặt đồng hồ
        if (hud?.dir != null) Box(Modifier.size(d)) {
            Column(Modifier.align(Alignment.TopStart), horizontalAlignment = Alignment.CenterHorizontally) {
                TurnIcon(hud.dir, d * 0.22f)
                val m = hud.dist
                if (m >= 0) Text(if (m >= 1000) "${m / 100 / 10.0} km" else "$m m", color = CTxt, fontSize = (d.value * 0.065f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

/**
 * Mặt đồng hồ kim kiểu nổi khối: vành kim loại, mặt lõm, vạch chia, cung sáng theo giá trị, kim có bóng, ụ giữa hiện số.
 * [k] 0..1, [ticks] số khoảng chia, nhãn mỗi [labelEvery] vạch, [red] >= 0 là điểm bắt đầu vùng đỏ.
 */
@Composable
private fun Dial(k: Float, ticks: Int, labelEvery: Int, label: (Int) -> String, accent: Color, red: Float, modifier: Modifier, center: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val scale = (minOf(maxWidth, maxHeight).value / 190f).coerceIn(0.42f, 1.7f)
        Canvas(Modifier.fillMaxSize()) {
            val r = min(size.width, size.height) / 2f - 1.dp.toPx()
            val c = Offset(size.width / 2f, size.height / 2f)
            val a0 = 135f; val sw = 270f
            // vành kim loại + mặt lõm
            drawCircle(Brush.sweepGradient(listOf(Color(0xFF6B7892), Color(0xFF131926), Color(0xFF9AA7C2), Color(0xFF131926), Color(0xFF55617A), Color(0xFF6B7892)), c), r, c)
            drawCircle(Color(0xFF04060B), r * 0.945f, c)
            drawCircle(Brush.radialGradient(listOf(Color(0xFF1E2A40), Color(0xFF080B13)), Offset(c.x, c.y - r * 0.35f), r * 1.25f), r * 0.915f, c)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.20f), Color.Transparent), c, r * 0.8f), r * 0.8f, c)
            // cung giá trị
            val ra = r * 0.84f; val tl = Offset(c.x - ra, c.y - ra); val sz = Size(ra * 2, ra * 2)
            drawArc(Color(0xFF1B2437), a0, sw, false, tl, sz, style = Stroke(r * 0.07f, cap = StrokeCap.Round))
            if (red >= 0f) drawArc(CRed.copy(alpha = 0.55f), a0 + sw * red, sw * (1f - red), false, tl, sz, style = Stroke(r * 0.07f, cap = StrokeCap.Round))
            if (k > 0.002f) {
                drawArc(accent.copy(alpha = 0.28f), a0, sw * k, false, tl, sz, style = Stroke(r * 0.15f, cap = StrokeCap.Round))
                drawArc(accent, a0, sw * k, false, tl, sz, style = Stroke(r * 0.06f, cap = StrokeCap.Round))
            }
            // vạch chia + số
            val paint = android.graphics.Paint().apply { isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER; textSize = r * 0.115f; typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL); letterSpacing = 0.04f }
            for (i in 0..ticks) {
                val a = Math.toRadians((a0 + sw * i / ticks).toDouble()); val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                val big = i % (labelEvery / 2).coerceAtLeast(1) == 0
                val r0 = r * 0.76f; val r1 = r0 - r * (if (big) 0.09f else 0.05f)
                val lit = i.toFloat() / ticks <= k + 0.001f
                drawLine(if (lit) Color.White else CDim.copy(alpha = 0.6f), Offset(c.x + ca * r0, c.y + sa * r0), Offset(c.x + ca * r1, c.y + sa * r1), r * (if (big) 0.022f else 0.012f), StrokeCap.Round)
                if (i % labelEvery == 0) {
                    paint.color = (if (lit) CTxt else CDim.copy(alpha = 0.75f)).toArgb()
                    val rt = r * 0.565f
                    drawContext.canvas.nativeCanvas.drawText(label(i), c.x + ca * rt, c.y + sa * rt + r * 0.045f, paint)
                }
            }
            // kim (bóng trước, kim sau)
            val an = a0 + sw * k
            rotate(an, c) {
                val needle = Path().apply { moveTo(c.x + r * 0.66f, c.y - r * 0.02f); lineTo(c.x + r * 0.90f, c.y - r * 0.012f); lineTo(c.x + r * 0.90f, c.y + r * 0.012f); lineTo(c.x + r * 0.66f, c.y + r * 0.02f); close() }
                drawPath(needle, accent.copy(alpha = 0.45f), style = Stroke(r * 0.05f))
                drawPath(needle, Color.White)
            }
            // ụ giữa nổi
            drawCircle(Color.Black.copy(alpha = 0.5f), r * 0.44f, Offset(c.x, c.y + r * 0.03f))
            drawCircle(Brush.sweepGradient(listOf(Color(0xFF8491AC), Color(0xFF1A2132), Color(0xFF6B7892), Color(0xFF1A2132), Color(0xFF8491AC)), c), r * 0.42f, c)
            drawCircle(Brush.radialGradient(listOf(Color(0xFF263350), Color(0xFF0A0E18)), Offset(c.x, c.y - r * 0.2f), r * 0.6f), r * 0.39f, c)
            // ánh kính phía trên
            drawArc(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), c.y - r, c.y - r * 0.2f), 200f, 140f, true, Offset(c.x - r * 0.9f, c.y - r * 0.9f), Size(r * 1.8f, r * 1.8f))
        }
        CompositionLocalProvider(LocalDialScale provides scale) { Column(horizontalAlignment = Alignment.CenterHorizontally, content = center) }
    }
}

/** Hàng đèn báo nét mảnh như trên bảng đồng hồ xe: đang có thì sáng màu kèm quầng sáng, không thì mờ. Không khung, không chữ. */
@Composable
private fun TellRow(v: CarView, blink: Boolean, modifier: Modifier, more: CarMore?, oneRow: Boolean) {
    val x = v.ext
    fun f(bit: Int) = x != null && (x[0] shr bit) and 1 == 1
    fun w(bit: Int) = more != null && (more.warn shr bit) and 1 == 1
    val nBase = if (x != null) 9 else 4
    BoxWithConstraints(modifier) {
        // cỡ đèn báo co theo bề ngang để đủ chỗ cho cả hàng (màn hẹp thì nhỏ lại, tối đa 30 dp)
        val nExtra = if (more == null) 0 else Integer.bitCount(more.have and 0x3FF)
        val sz = (maxWidth / (if (oneRow) nBase + nExtra else maxOf(nBase, nExtra, 1))).coerceIn(18.dp, 30.dp)
        val base: @Composable () -> Unit = {
            if (x != null) Telltale(T_POS, if (f(1) || f(2) || f(3)) CGreen else null, sz)
            Telltale(T_LOW, if (f(2) || (x == null && v.lights)) CGreen else null, sz)
            if (x != null) Telltale(T_HIGH, if (f(3)) CBlue else null, sz)
            Telltale(T_BELT, if (v.belt) null else if (blink) CRed else CRed.copy(alpha = 0.5f), sz)
            Telltale(T_PARK, if (v.handbrake) CRed else null, sz)
            if (x != null) Telltale(T_BRAKE, if (f(6)) CAmber else null, sz)
            DoorTell(v.doors, sz)
            if (x != null) {
                Telltale(T_TRUNK, if (f(0)) CAmber else null, sz)
                Telltale(if (f(4) || f(5)) T_LOCK else T_UNLOCK, if (f(4) || f(5)) CGreen else null, sz)
            }
        }
        // đèn báo của các tín hiệu chưa đo (xe xăng, xe điện): chỉ hiện đèn nào xe này có gửi tín hiệu (CarMore.have)
        val kinds = intArrayOf(T_ENG, T_OIL, T_BATT, T_COOL, T_TPMS, T_ABS, T_AIRBAG, T_FUEL, T_PLUG, T_EVB)
        val cols = arrayOf(CAmber, CRed, CRed, CRed, CAmber, CAmber, CRed, CAmber, CGreen, CAmber)
        val shown = (0..9).filter { more != null && (more.have shr it) and 1 == 1 }
        val extra: @Composable () -> Unit = { for (i in shown) Telltale(kinds[i], if (w(i)) cols[i] else null, sz) }
        if (oneRow) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { base(); extra() }
        else Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { base() }
            if (shown.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (shown.size >= 6) Arrangement.SpaceBetween else Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) { extra() }
            }
        }
    }
}

/**
 * Thẻ áp suất một lốp ([i]: 0 trước trái, 1 trước phải, 2 sau trái, 3 sau phải): nhiệt độ nhỏ ở trên, áp suất lớn, chữ "bar", bên cạnh là vạch dọc báo trạng thái.
 * Chưa có dữ liệu thì hiện gạch và vạch mờ. Lốp dưới 2,0 bar: số và vạch nháy vàng.
 */
@Composable
private fun TireTag(more: CarMore?, i: Int, blink: Boolean, modifier: Modifier) {
    val v = more?.tpms?.getOrNull(i)
    val c = more?.tpmsC?.getOrNull(i)
    val low = v != null && v < 2.0f
    val col = if (v == null) CDim else if (low) (if (blink) CAmber else CAmber.copy(alpha = 0.55f)) else CTxt
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Column(horizontalAlignment = Alignment.End) {
            if (c != null) T("$c°C", 9, color = CDim, maxLines = 1)
            T(if (v == null) "–,––" else String.format(java.util.Locale.US, "%.2f", v).replace('.', ','), 15, FontWeight.Bold, col, maxLines = 1)
            T("bar", 8, color = CDim, maxLines = 1)
        }
        Spacer(Modifier.width(4.dp))
        Box(Modifier.padding(bottom = 4.dp).width(3.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(if (v == null) TELL_OFF else if (low) col else CGreen))
    }
}

private const val T_POS = 0
private const val T_LOW = 1
private const val T_HIGH = 2
private const val T_BELT = 3
private const val T_PARK = 4
private const val T_BRAKE = 5
private const val T_TRUNK = 7
private const val T_LOCK = 8
private const val T_UNLOCK = 9
private const val T_ENG = 10
private const val T_OIL = 11
private const val T_BATT = 12
private const val T_COOL = 13
private const val T_TPMS = 14
private const val T_ABS = 15
private const val T_AIRBAG = 16
private const val T_FUEL = 17
private const val T_PLUG = 18
private const val T_EVB = 19

/** Đường nét (khung 24 x 24, nét 1,5) lấy từ bộ IconOven, Nodo Icons và UIX Icons, đều giấy phép MIT. */
private val TELL_PATHS = mapOf(
    T_POS to "M10.5 8c-2.25 0-3.75 1.75-3.75 4s1.5 4 3.75 4Zm3 0c2.25 0 3.75 1.75 3.75 4s-1.5 4-3.75 4Zm-11 .5l1.75.75M2.5 12h1.75M2.5 15.5l1.75-.75M21.5 8.5l-1.75.75M21.5 12h-1.75m1.75 3.5l-1.75-.75",
    T_LOW to "M9.75 5.5c-3.9 0-7 2.9-7 6.5s3.1 6.5 7 6.5c1 0 1.75-.6 1.75-1.6V7.1c0-1-.75-1.6-1.75-1.6m5 1l6.5 2m-6.5 2l6.5 2m-6.5 2l6.5 2",
    T_HIGH to "M9.75 5.5c-3.9 0-7 2.9-7 6.5s3.1 6.5 7 6.5c1 0 1.75-.6 1.75-1.6V7.1c0-1-.75-1.6-1.75-1.6m3.75 0h7.75M13.5 8.75h7.75M13.5 12h7.75m-7.75 3.25h7.75M13.5 18.5h7.75",
    T_BELT to "M9.25 5.5a2.75 2.75 0 1 0 5.5 0a2.75 2.75 0 1 0 -5.5 0 M5 21v-5a5.5 5.5 0 0 1 5.5-5.5h3A5.5 5.5 0 0 1 19 16v5 M8.5 11L16.5 21",
    T_PARK to "M5.25 12.0a6.75 6.75 0 1 0 13.5 0a6.75 6.75 0 1 0 -13.5 0 M10.25 15.75v-7.5h2.25a2.1 2.1 0 0 1 0 4.25h-2.25m-6-6a12 12 0 0 0 0 11m15.5-11a12 12 0 0 1 0 11",
    T_BRAKE to "M5.25 12.0a6.75 6.75 0 1 0 13.5 0a6.75 6.75 0 1 0 -13.5 0 M12 8.75v3.75m0 2.75v.01M4.25 6.5a12 12 0 0 0 0 11m15.5-11a12 12 0 0 1 0 11",
    T_TRUNK to "M5 16H4a1 1 0 0 1-1-1v-3a1.5 1.5 0 0 1 1.5-1.5H8m0 0V6h5.89a1.25 1.25 0 0 1 .99.48L18 10.5h1.5A1.5 1.5 0 0 1 21 12v3a1 1 0 0 1-1 1h-1 M9 16L15 16 M5.0 16.0a2.0 2.0 0 1 0 4.0 0a2.0 2.0 0 1 0 -4.0 0 M15.0 16.0a2.0 2.0 0 1 0 4.0 0a2.0 2.0 0 1 0 -4.0 0 M4.29 3.92l3.36 1.3a.6.6 0 0 1 .34.78.6.6 0 0 1-.78.34l-3.36-1.3a.6.6 0 0 1-.34-.78.6.6 0 0 1 .78-.34 M8 10.5L18 10.5 M11.5 6L11.5 10.5",
    T_LOCK to "M5 16H4a1 1 0 0 1-1-1v-3a1.5 1.5 0 0 1 1.5-1.5h1l2.14-3.86A1.25 1.25 0 0 1 8.74 6h5.15a1.25 1.25 0 0 1 .99.48L18 10.5h1.5A1.5 1.5 0 0 1 21 12v.022M9 16h2.174 M5.0 16.0a2.0 2.0 0 1 0 4.0 0a2.0 2.0 0 1 0 -4.0 0 M5.5 10.5L18 10.5 M11.5 6L11.5 10.5 M15.25 21c-.69 0-1.25-.56-1.25-1.25v-2c0-.69.56-1.25 1.25-1.25h4.5c.69 0 1.25.56 1.25 1.25v2c0 .69-.56 1.25-1.25 1.25zm.25-4.5V15a2 2 0 1 1 4 0v1.5",
    T_UNLOCK to "M5 16H4a1 1 0 0 1-1-1v-3a1.5 1.5 0 0 1 1.5-1.5h1l2.14-3.86A1.25 1.25 0 0 1 8.74 6h5.15a1.25 1.25 0 0 1 .99.48L18 10.5h1.5A1.5 1.5 0 0 1 21 12v.022M9 16h2.174 M5.0 16.0a2.0 2.0 0 1 0 4.0 0a2.0 2.0 0 1 0 -4.0 0 M5.5 10.5L18 10.5 M11.5 6L11.5 10.5 M15.25 21c-.69 0-1.25-.56-1.25-1.25v-2c0-.69.56-1.25 1.25-1.25h4.5c.69 0 1.25.56 1.25 1.25v2c0 .69-.56 1.25-1.25 1.25zm.25-4.5V15a2 2 0 0 1 3.9-.6",
    // 18/12/2026: đèn báo giữ chỗ, tự vẽ theo ký hiệu chuẩn trên bảng đồng hồ ô tô (không lấy từ bộ icon nào)
    T_ENG to "M9 5.5h5M11.5 5.5V8M7.5 8h7.5l2 2.5h2V9h1.5v7.5H19V15h-2v3.5H10L7.5 16h-2v-5.5h2ZM5.5 13.25H3.25M3.25 10.75v5",
    T_OIL to "M8.25 11h4.5l2 2 5.75-2.25-4.25 7H8.25ZM8.25 12.75L3.5 11.25v3l4.75 1.5M9.5 8.5h3.5M11.25 8.5V11M21.25 14.25c.55.85.85 1.35.85 1.8a.85.85 0 0 1-1.7 0c0-.45.3-.95.85-1.8",
    T_BATT to "M3.25 8h17.5v10.5H3.25ZM6.25 8V5.75h3V8M14.75 8V5.75h3V8M6.25 13h3M14.75 13h3M16.25 11.5v3",
    T_COOL to "M12 3.5v9.75M12 5.5h3.25M12 8.5h3.25M10 15a2 2 0 1 0 4 0a2 2 0 1 0-4 0M2.75 20c1.55-1.2 3.05-1.2 4.6 0s3.1 1.2 4.65 0 3.1-1.2 4.65 0 3.05 1.2 4.6 0",
    T_TPMS to "M7.25 4.25C5 6.4 3.75 9.1 3.75 12c0 2.3.75 4.3 2 6h12.5c1.25-1.7 2-3.7 2-6 0-2.9-1.25-5.6-3.5-7.75M6.5 18v2.25M10.2 18v2.25M13.8 18v2.25M17.5 18v2.25M12 6.75v6.5M12 15.75v.01",
    T_ABS to "M5.25 12a6.75 6.75 0 1 0 13.5 0a6.75 6.75 0 1 0-13.5 0M4.25 6.5a12 12 0 0 0 0 11m15.5-11a12 12 0 0 1 0 11",
    T_AIRBAG to "M6.25 5.75a1.9 1.9 0 1 0 3.8 0a1.9 1.9 0 1 0-3.8 0M7.5 10.25l1.75 7h4.5l2.75 3.5M9 14l4.5-1.25M13.25 8.5a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0-6.8 0",
    T_FUEL to "M5 20V5.5A1.5 1.5 0 0 1 6.5 4h6A1.5 1.5 0 0 1 14 5.5V20M3.5 20h12M7.5 7.25h4v3.5h-4ZM14 12h1.25a1.5 1.5 0 0 1 1.5 1.5v3.25a1.375 1.375 0 0 0 2.75 0V9.5l-2.75-2.75",
    T_PLUG to "M9 3.25v4.25M15 3.25v4.25M6.5 7.5h11v4a5.5 5.5 0 0 1-11 0ZM12 17v3.75",
    T_EVB to "M2.75 7.75h16.5v8.5H2.75ZM19.25 10.25h2v3.5h-2M11.9 9.5l-2.4 3h3.2l-2.4 3",
)
private val TELL_CACHE = HashMap<Int, Path>()
private val TELL_OFF = Color(0xFF3A4868)

@Composable
private fun Telltale(kind: Int, c: Color?, sz: androidx.compose.ui.unit.Dp = 30.dp) {
    val path = remember(kind) { TELL_CACHE.getOrPut(kind) { androidx.compose.ui.graphics.vector.PathParser().parsePathString(TELL_PATHS[kind] ?: "").toPath() } }
    Canvas(Modifier.size(sz)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            if (c != null) drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.26f), Color.Transparent), Offset(12f, 12f), 17f), 17f, Offset(12f, 12f))
            drawPath(path, c ?: TELL_OFF, style = Stroke(1.45f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            if (kind == T_ABS) drawContext.canvas.nativeCanvas.drawText("ABS", 12f, 14.1f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = (c ?: TELL_OFF).toArgb(); textSize = 5.6f; textAlign = android.graphics.Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
        }
    }
}

/** Đèn báo cửa: xe nhìn từ trên, cửa nào mở thì cánh cửa đó bật ra và sáng đỏ (bit0 tài, bit1 phụ, bit2 sau trái, bit3 sau phải). */
@Composable
private fun DoorTell(doors: Int, sz: androidx.compose.ui.unit.Dp = 30.dp) {
    Canvas(Modifier.size(sz)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            if (doors != 0) drawCircle(Brush.radialGradient(listOf(CRed.copy(alpha = 0.26f), Color.Transparent), Offset(12f, 12f), 17f), 17f, Offset(12f, 12f))
            val body = if (doors != 0) CRed.copy(alpha = 0.75f) else TELL_OFF
            val st = Stroke(1.45f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
            drawRoundRect(body, Offset(8.25f, 2.75f), Size(7.5f, 18.5f), CornerRadius(3.2f), style = st)
            drawLine(body, Offset(9.9f, 7.9f), Offset(14.1f, 7.9f), 1.45f, StrokeCap.Round)
            drawLine(body, Offset(10.1f, 17.4f), Offset(13.9f, 17.4f), 1.45f, StrokeCap.Round)
            fun door(open: Boolean, left: Boolean, y: Float) {
                if (!open) return
                val x0 = if (left) 8.25f else 15.75f; val x1 = if (left) 3.6f else 20.4f
                drawLine(CRed, Offset(x0, y), Offset(x1, y + 3.1f), 1.9f, StrokeCap.Round)
            }
            door(doors and 1 != 0, true, 8.4f); door(doors and 2 != 0, false, 8.4f)
            door(doors and 4 != 0, true, 13.6f); door(doors and 8 != 0, false, 13.6f)
        }
    }
}

@Composable
private fun TurnArrow(left: Boolean, on: Boolean) {
    Canvas(Modifier.size(30.dp, 24.dp)) {
        val w = size.width; val h = size.height
        val p = Path().apply {
            if (left) { moveTo(0f, h / 2); lineTo(w * 0.5f, 0f); lineTo(w * 0.5f, h * 0.28f); lineTo(w, h * 0.28f); lineTo(w, h * 0.72f); lineTo(w * 0.5f, h * 0.72f); lineTo(w * 0.5f, h) }
            else { moveTo(w, h / 2); lineTo(w * 0.5f, 0f); lineTo(w * 0.5f, h * 0.28f); lineTo(0f, h * 0.28f); lineTo(0f, h * 0.72f); lineTo(w * 0.5f, h * 0.72f); lineTo(w * 0.5f, h) }
            close()
        }
        drawPath(p, if (on) CGreen else COff)
    }
}

/** Xe nhìn từ trên, đầu xe hướng lên, ghế tài bên trái. Cửa sau: bit2 = sau trái, bit3 = sau phải (chưa kiểm trên xe, xem CarDash.kt). */
@Composable
private fun CarTopDark(v: CarView, x: IntArray?, blink: Boolean, roll: Float, modifier: Modifier) {
    fun f(bit: Int) = x != null && (x[0] shr bit) and 1 == 1
    Canvas(modifier.clipToBounds()) {
        val w = size.width; val h = size.height
        val bw = min(w * 0.40f, h * 0.36f); val bh = bw * 2.15f
        val bx = (w - bw) / 2f; val by = (h - bh) / 2f
        val u = bw / 100f
        // vạch làn chạy theo tốc độ
        val per = h * 0.26f; val off = (roll * per) % per
        for (lx in listOf(bx - bw * 0.62f, bx + bw * 1.62f)) {
            var y = -per + off
            while (y < h) { drawLine(CLine, Offset(lx, y), Offset(lx, y + per * 0.5f), 3f * u, StrokeCap.Round); y += per }
        }
        // đèn pha
        if (v.lights || f(2) || f(3)) for (sx in listOf(bx + bw * 0.2f, bx + bw * 0.8f)) {
            val far = if (f(3)) by + 6 * u - bh * 0.42f else by + 6 * u - bh * 0.26f
            val p = Path().apply { moveTo(sx - 8 * u, by + 6 * u); lineTo(sx - 34 * u, far); lineTo(sx + 34 * u, far); lineTo(sx + 8 * u, by + 6 * u); close() }
            drawPath(p, Brush.verticalGradient(listOf(Color.Transparent, (if (f(3)) CCyan else Color.White).copy(alpha = 0.38f)), far, by + 6 * u))
        }
        // vệt lùi
        if (v.gear == 2) for (i in 0..2) drawArc(CRed.copy(alpha = 0.75f - i * 0.22f), 30f, 120f, false, Offset(bx - i * 10 * u, by + bh - 20 * u + i * 4 * u), Size(bw + i * 20 * u, 34 * u + i * 12 * u), style = Stroke(4 * u, cap = StrokeCap.Round))
        // bánh
        for ((wx, wy) in listOf(bx - 5 * u to by + bh * 0.15f, bx + bw - 6 * u to by + bh * 0.15f, bx - 5 * u to by + bh * 0.70f, bx + bw - 6 * u to by + bh * 0.70f))
            drawRoundRect(Color(0xFF0A0D14), Offset(wx, wy), Size(11 * u, bh * 0.14f), CornerRadius(4 * u))
        // thân xe
        val cr = CornerRadius(bw * 0.30f)
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF4A5876), Color(0xFF232C40)), by, by + bh), Offset(bx, by), Size(bw, bh), cr)
        drawRoundRect(Color(0xFF9BB0D6), Offset(bx, by), Size(bw, bh), cr, style = Stroke(1.6f * u))
        // gương
        drawRoundRect(Color(0xFF9BB0D6), Offset(bx - 9 * u, by + bh * 0.30f), Size(10 * u, 6 * u), CornerRadius(3 * u))
        drawRoundRect(Color(0xFF9BB0D6), Offset(bx + bw - 1 * u, by + bh * 0.30f), Size(10 * u, 6 * u), CornerRadius(3 * u))
        // kính trước, nóc, kính sau
        val glass = Color(0xFF0B1220)
        val ws = Path().apply { moveTo(bx + 14 * u, by + bh * 0.30f); quadraticBezierTo(bx + bw / 2, by + bh * 0.20f, bx + bw - 14 * u, by + bh * 0.30f); lineTo(bx + bw - 20 * u, by + bh * 0.38f); lineTo(bx + 20 * u, by + bh * 0.38f); close() }
        drawPath(ws, glass)
        drawRoundRect(Color(0xFF323D55), Offset(bx + 18 * u, by + bh * 0.395f), Size(bw - 36 * u, bh * 0.33f), CornerRadius(8 * u))
        val rw = Path().apply { moveTo(bx + 20 * u, by + bh * 0.74f); lineTo(bx + bw - 20 * u, by + bh * 0.74f); lineTo(bx + bw - 15 * u, by + bh * 0.80f); quadraticBezierTo(bx + bw / 2, by + bh * 0.85f, bx + 15 * u, by + bh * 0.80f); close() }
        drawPath(rw, glass)
        // ghế: tài (trái) theo dây an toàn, phụ theo dây ghế phụ
        val seatY = by + bh * 0.42f; val seatS = Size(22 * u, 24 * u)
        drawRoundRect(if (v.belt) CGreen else if (blink) CRed else CRed.copy(alpha = 0.35f), Offset(bx + 22 * u, seatY), seatS, CornerRadius(6 * u))
        drawRoundRect(if (v.belt2) CGreen.copy(alpha = 0.75f) else Color(0xFF55627F), Offset(bx + bw - 44 * u, seatY), seatS, CornerRadius(6 * u))
        drawRoundRect(Color(0xFF55627F), Offset(bx + 22 * u, by + bh * 0.58f), Size(bw - 44 * u, 20 * u), CornerRadius(6 * u))
        // cửa
        fun door(open: Boolean, left: Boolean, y0: Float) {
            if (!open) return
            val hx = if (left) bx else bx + bw; val d = if (left) -1f else 1f
            val len = bh * 0.19f
            val e = Offset(hx + d * len * 0.80f, by + bh * y0 + len * 0.60f)
            val p = Path().apply { moveTo(hx, by + bh * y0); lineTo(e.x, e.y); lineTo(hx, by + bh * y0 + len); close() }
            drawPath(p, CAmber.copy(alpha = 0.22f))
            drawLine(CAmber, Offset(hx, by + bh * y0), e, 6 * u, StrokeCap.Round)
        }
        door(v.doors and 1 != 0, true, 0.36f); door(v.doors and 2 != 0, false, 0.36f)
        door(v.doors and 4 != 0, true, 0.55f); door(v.doors and 8 != 0, false, 0.55f)
        // cốp mở
        if (f(0)) drawRoundRect(CAmber, Offset(bx + 12 * u, by + bh - 3 * u), Size(bw - 24 * u, 9 * u), CornerRadius(4 * u))
        // đèn phanh
        if (f(6)) for (sx in listOf(bx + 16 * u, bx + bw - 16 * u)) {
            drawCircle(CRed.copy(alpha = 0.30f), 16 * u, Offset(sx, by + bh - 6 * u)); drawCircle(CRed, 6 * u, Offset(sx, by + bh - 6 * u))
        }
        // xi nhan 4 góc
        if (blink) {
            fun lamp(px: Float, py: Float) { drawCircle(CAmber.copy(alpha = 0.30f), 15 * u, Offset(px, py)); drawCircle(CAmber, 6 * u, Offset(px, py)) }
            if (v.turn and 1 != 0) { lamp(bx + 8 * u, by + 14 * u); lamp(bx + 8 * u, by + bh - 14 * u) }
            if (v.turn and 2 != 0) { lamp(bx + bw - 8 * u, by + 14 * u); lamp(bx + bw - 8 * u, by + bh - 14 * u) }
        }
    }
}
