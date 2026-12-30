package vn.sklight.app

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// ===================== KIỂM TRA LỖI =====================
// 4 bước: 1 app tự kiểm phần mềm, 2 thử đèn từng chỗ bằng 4 màu và chọn điều mình thấy, 3 chụp ảnh chỗ lỗi (lưu để đưa gara, chưa có AI đọc ảnh),
// 4 kết luận: lỗi phần mềm tự sửa được, lỗi phần cứng thì quay lại gara đã lắp. Bản này chỉ thử theo Cả xe / Khu vực 1 / Khu vực 2
// (app chưa điều khiển riêng từng cửa). Nguyên nhân thường gặp theo mô tả của anh Sơn, chưa có bảng lỗi + ảnh mẫu chính thức.

private class Chk(val name: String, val note: String, val bad: Boolean, val fixLabel: String = "", val fix: (() -> Unit)? = null)
private class Ans(val id: String, val label: String, val title: String, val cause: String)

private val ANS = listOf(
    Ans("ok", "Sáng đủ, đúng màu", "", ""),
    Ans("dark", "Tối hẳn cả chỗ này", "Tối hẳn", "hộp phụ mất ghép với hộp tổng; nếu đã ghép lại mà vẫn tối thì do mất nguồn hoặc đứt dây."),
    Ans("half", "Sáng một nửa, tắt từ một điểm", "Sáng một nửa thanh", "cháy một mắt LED, các mắt phía sau không nhận tín hiệu."),
    Ans("flash", "Nháy loạn nhiều màu", "Nháy loạn màu", "cháy một mắt LED làm chập tín hiệu."),
    Ans("inter", "Lúc sáng lúc không", "Lúc sáng lúc không", "lỏng giắc cắm."),
    Ans("both", "Cả hai dây trong khu đều lỗi", "Cả hai dây cùng lỗi", "một dây LED hỏng làm ảnh hưởng sang dây còn lại trong cùng khu.")
)
private val PLACES = listOf("Cả xe" to 0, "Khu vực 1" to 1, "Khu vực 2" to 2)
private val COLS = listOf("Đỏ" to 0xFF0000, "Xanh lá" to 0x00FF00, "Xanh dương" to 0x0000FF, "Trắng" to 0xFFFFFF)

private fun softChecks(ctx: Context): List<Chk> {
    val bt = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled == true
    val nb = S.nBox(); val unpaired = S.boxPos.take(nb).count { it == -1 }      // 1.4.263: chỉ đếm số hộp phụ xe có, không đếm đủ 6 ô
    val perms = Setup.notifOn(ctx) && Setup.accOn(ctx)
    return listOf(
        Chk("Bluetooth", if (bt) "Đã bật" else "Đang tắt: bật Bluetooth của máy", !bt),
        Chk("Kết nối hộp tổng", if (S.connected.value) "Đã nối" else "Chưa nối hộp đèn", !S.connected.value, "Chọn hộp") { S.pickNow.value = true },
        Chk("Kích hoạt", if (Act.ok.value) "Đã kích hoạt" else "Chưa kích hoạt: nhập mã trên tem hộp", !Act.ok.value),
        Chk("Hộp trả lời lệnh", if (S.blk != null) "Đọc được cài đặt hộp" else "Chưa đọc được cài đặt hộp: nối lại rồi kiểm tra lại", S.blk == null),
        Chk("Hộp phụ đã gán cửa", if (unpaired == 0) "Cả $nb hộp phụ đã gán" else "$unpaired hộp phụ chưa gán cửa (bỏ qua nếu xe không dùng đủ $nb hộp)", unpaired > 0, "Ghép lại") { S.subPage.intValue = 5 },
        Chk("Quyền dẫn đường", if (perms && !Acc.available()) "Đọc thông báo: đã bật" else if (perms) "Đọc thông báo, Hỗ trợ tiếp cận: đã bật" else "Chưa bật đủ quyền: báo rẽ sẽ không chạy", !perms)
    )
}

@Composable
private fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) Pink else ChipBg).border(1.dp, if (on) Pink else Bd, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center
    ) { T(text, 13, FontWeight.SemiBold, if (on) Color.White else Txt) }
}

@Composable
fun FaultCheckPage() {
    val ctx = LocalContext.current
    var step by remember { mutableIntStateOf(1) }
    var place by remember { mutableIntStateOf(0) }
    var col by remember { mutableIntStateOf(0) }
    val ans = remember { mutableStateMapOf<Int, String>() }
    // 1.4.248 (anh Sơn 19/12): TakePicturePreview chỉ trả ảnh thu nhỏ (~250 px) nên gửi Zalo rất mờ. Chụp ảnh gốc bằng TakePicture,
    // ghi thẳng vào thư viện ảnh (Ảnh > SKLight) để khách còn giữ ảnh nét, rồi gửi chính ảnh gốc đó.
    val photos = remember { mutableStateListOf<android.net.Uri>() }
    val thumbs = remember { mutableStateMapOf<android.net.Uri, Bitmap>() }
    var pendingShot by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pendingShot; pendingShot = null
        if (u != null) {
            if (ok && photos.size < 3 && Shot.hasData(ctx, u)) {
                photos.add(u); Shot.thumb(ctx, u)?.let { thumbs[u] = it }
                if (Shot.inGallery(u)) Notice.show(ctx, L.tr("Đã lưu ảnh vào thư viện ảnh (Ảnh > SKLight)."))
            } else Shot.drop(ctx, u)
        }
    }
    fun takePhoto() {
        val u = Shot.create(ctx) ?: run { Notice.show(ctx, L.tr("Máy không mở được camera chụp ảnh.")); return }
        pendingShot = u
        try { cam.launch(u) } catch (_: Exception) { pendingShot = null; Shot.drop(ctx, u); Notice.show(ctx, L.tr("Máy không mở được camera chụp ảnh.")) }
    }
    // 14/12/2026: quay 1 video tối đa 30 giây (đèn nháy loạn, lúc sáng lúc không ảnh không thấy được). Lưu ở cache/update (FileProvider của trình cập nhật)
    val vidFile = remember { java.io.File(java.io.File(ctx.cacheDir, "update").apply { mkdirs() }, "kiem-tra-loi-video.mp4") }
    var hasVid by remember { mutableStateOf(false) }
    val vidCam = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        hasVid = r.resultCode == android.app.Activity.RESULT_OK && vidFile.exists() && vidFile.length() > 0
    }
    fun recordVideo() {
        try {
            vidFile.delete()
            val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".update", vidFile)
            val i = Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, u)
                .putExtra(android.provider.MediaStore.EXTRA_DURATION_LIMIT, 30)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = android.content.ClipData.newRawUri("video", u)
            vidCam.launch(i)
        } catch (e: Exception) { Notice.show(ctx, L.tr("Máy không mở được camera quay video.")) }
    }
    // lưu màu đang dùng để trả lại khi rời trang
    val tested = remember { booleanArrayOf(false) }
    val keep = remember { intArrayOf(S.col[0], S.col[1], S.col[2], S.czone.intValue, S.mode.intValue) }
    DisposableEffect(Unit) {
        onDispose {
            if (tested[0] && S.connected.value) {        // đã thử đèn thì luôn trả màu cũ khi rời trang (trước chỉ trả nếu còn ở bước 2)
                for (i in 0..2) S.col[i] = keep[i]
                S.czone.intValue = keep[3]
                if (keep[4] != S.mode.intValue) { S.mode.intValue = keep[4]; S.sendEffect() }
                S.setColorZone(keep[3])
            }
        }
    }
    fun light() { if (S.connected.value) { tested[0] = true; S.setColorZone(place); S.setColor(COLS[col].second) } }
    val checks = softChecks(ctx)
    val bad = checks.count { it.bad }

    BackRow(0, "Cài đặt")
    Card {
        GroupTitle(Icons.Filled.BugReport, "Kiểm tra lỗi", 16)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("1 Phần mềm", "2 Thử đèn", "3 Ảnh, video", "4 Kết quả").forEachIndexed { i, n -> Pill(n, step == i + 1, Modifier.weight(1f)) { step = i + 1; if (step == 2) light() } }
        }
    }
    when (step) {
        1 -> Card {
            T("App tự kiểm tra phần mềm. Lỗi nào có nút thì bấm để sửa ngay.", 13, color = SubTxt)
            Spacer(Modifier.height(10.dp))
            checks.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(if (c.bad) Color(0xFFD93025) else Color(0xFF2E9E4F)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) { T(c.name, 14, FontWeight.Bold); T(c.note, 12, color = SubTxt) }
                    if (c.bad && c.fix != null) OutlineBtn(c.fixLabel, Modifier.width(96.dp)) { c.fix.invoke() }
                }
            }
            Spacer(Modifier.height(6.dp))
            T(if (bad > 0) "Còn $bad mục cần xem. Sửa xong rồi bấm Thử đèn." else "Phần mềm ổn. Sang bước Thử đèn.", 13, FontWeight.SemiBold)
        }
        2 -> Card {
            T("App cho từng chỗ sáng lần lượt 4 màu. Nhìn đèn trong xe và chọn điều mình thấy.", 13, color = SubTxt)
            if (!S.connected.value) { Spacer(Modifier.height(8.dp)); T("Chưa nối hộp đèn nên chưa thử được.", 13, FontWeight.Bold, Color(0xFFD93025)) }
            Spacer(Modifier.height(10.dp))
            T("CHỖ ĐANG THỬ", 11, FontWeight.Bold, Grey)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { PLACES.forEach { (n, v) -> Pill(n, place == v, Modifier.weight(1f)) { place = v; col = 0; light() } } }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp)).background(rgbColor(COLS[col].second)).border(1.dp, Bd, RoundedCornerShape(8.dp)))
            Spacer(Modifier.height(4.dp))
            T("Đèn đang sáng: ${PLACES.first { it.second == place }.first} · ${COLS[col].first}", 13, FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            OutlineBtn("Màu tiếp theo", Modifier.fillMaxWidth()) { col = (col + 1) % 4; light() }
            Spacer(Modifier.height(12.dp))
            T("BẠN THẤY GÌ?", 11, FontWeight.Bold, Grey)
            Spacer(Modifier.height(4.dp))
            ANS.forEach { a ->
                val on = ans[place] == a.id
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (on) Pink.copy(alpha = 0.12f) else ChipBg).border(1.dp, if (on) Pink else Bd, RoundedCornerShape(10.dp))
                        .clickable { ans[place] = a.id }.padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.CenterStart
                ) { T(a.label, 14) }
            }
        }
        3 -> Card {
            T("Chụp 1 đến 3 ảnh và quay 1 video (tối đa 30 giây) chỗ đèn lỗi. Ảnh và video được gửi kèm báo cáo cho gara ở bước Kết quả.", 13, color = SubTxt)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0..2) Box(Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Bd, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    val th = photos.getOrNull(i)?.let { thumbs[it] }
                    if (th != null) Image(th.asImageBitmap(), "Ảnh ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else if (i < photos.size) T("Ảnh ${i + 1}", 12, color = Grey) else T("+", 22, color = Grey)
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlineBtn(if (photos.size >= 3) "Đã đủ 3 ảnh" else "Chụp ảnh", Modifier.fillMaxWidth()) { if (photos.size < 3) takePhoto() }
            // Xoá khỏi báo cáo thôi, ảnh vẫn còn trong thư viện ảnh của khách
            if (photos.isNotEmpty()) { Spacer(Modifier.height(6.dp)); OutlineBtn("Xóa ảnh", Modifier.fillMaxWidth()) { photos.clear(); thumbs.clear() } }
            Spacer(Modifier.height(14.dp))
            T("VIDEO", 11, FontWeight.Bold, Grey)
            Spacer(Modifier.height(4.dp))
            T(if (hasVid) "Đã quay 1 video (${(vidFile.length() + 524287) / 1048576} MB)." else "Chưa quay video. Quay khi đèn nháy loạn hoặc lúc sáng lúc không.", 13, color = if (hasVid) Txt else SubTxt)
            Spacer(Modifier.height(6.dp))
            OutlineBtn(if (hasVid) "Quay lại video" else "Quay video", Modifier.fillMaxWidth()) { recordVideo() }
            if (hasVid) { Spacer(Modifier.height(6.dp)); OutlineBtn("Xóa video", Modifier.fillMaxWidth()) { vidFile.delete(); hasVid = false } }
        }
        else -> {
            val unpaired = S.boxPos.any { it == -1 }
            val faults = ans.filter { it.value != "ok" }.mapNotNull { (z, id) -> ANS.firstOrNull { it.id == id }?.let { Triple(PLACES.first { p -> p.second == z }.first, it, id == "dark" && unpaired) } }
            val hasHw = faults.any { !it.third }
            val softBad = checks.filter { it.bad }
            Card {
                if (faults.isEmpty() && softBad.isEmpty()) T("Không thấy lỗi nào. Đèn đang hoạt động bình thường.", 14)
                softBad.forEach { T("Phần mềm: ${it.name}. ${it.note}", 13, color = SubTxt); Spacer(Modifier.height(4.dp)) }
            }
            faults.forEach { (where, a, sw) ->
                Card {
                    T(if (sw) "PHẦN MỀM · TỰ SỬA ĐƯỢC" else "PHẦN CỨNG", 11, FontWeight.Bold, if (sw) Color(0xFF1E5E2C) else Color(0xFF9B1C1C))
                    Spacer(Modifier.height(4.dp))
                    T("$where: ${a.title}", 15, FontWeight.Bold)
                    T("Nguyên nhân thường gặp: ${a.cause}", 13, color = SubTxt)
                    Spacer(Modifier.height(4.dp))
                    T(if (sw) "Vào Cài đặt › Cài đặt nhà máy › Ghép nối hộp phụ để ghép lại, rồi kiểm tra lại." else "Cần thợ kiểm tra dây và mắt LED tại gara.", 13)
                }
            }
            if (hasHw) Card {
                T("Lỗi này nằm ở phần cứng. Vui lòng quay lại gara đã lắp đặt để được kiểm tra cụ thể. Gửi báo cáo bên dưới để gara sửa nhanh hơn.", 14)
            }
            // 14/12/2026 (chủ dự án): nút chia sẻ luôn có ở bước Kết quả, gửi trạng thái lỗi + ảnh vào Zalo cho gara lắp đặt
            Card {
                T("Gửi kết quả cho gara", 15, FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                T(if (photos.isEmpty() && !hasVid) "Gửi nội dung kiểm tra. Muốn gửi kèm ảnh, video thì quay lại bước Ảnh, video." else "Gửi nội dung kiểm tra kèm" + (if (photos.isNotEmpty()) " ${photos.size} ảnh" else "") + (if (photos.isNotEmpty() && hasVid) " và" else "") + (if (hasVid) " 1 video" else "") + ".", 12, color = SubTxt)
                Spacer(Modifier.height(8.dp))
                fun report(): String {
                    val sb = StringBuilder("Báo cáo kiểm tra lỗi đèn SK Light ${S.VER}\n")
                    sb.append("Lúc: ${java.text.SimpleDateFormat("HH:mm dd/MM/yyyy", java.util.Locale.US).format(java.util.Date())}\n")
                    sb.append("Máy: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}\n")
                    if (S.devName.value.isNotEmpty()) sb.append("Hộp: ${S.devName.value}\n")
                    checks.forEach { sb.append("- ${it.name}: ${it.note}${if (it.bad) " (CẦN XEM)" else ""}\n") }
                    if (faults.isEmpty()) sb.append("- Thử đèn: không thấy lỗi\n")
                    faults.forEach { (w, a, sw) -> sb.append("- $w: ${a.title} (${if (sw) "phần mềm" else "phần cứng"}). Nguyên nhân thường gặp: ${a.cause}\n") }
                    if (photos.isNotEmpty()) sb.append("Kèm ${photos.size} ảnh chỗ lỗi\n")
                    if (hasVid) sb.append("Kèm 1 video chỗ lỗi\n")
                    return sb.toString()
                }
                fun share(zalo: Boolean) {
                    val txt = report()
                    // Zalo hay bỏ chữ khi gửi kèm ảnh: chép sẵn nội dung để khách dán vào ô chat
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("kiem-tra-loi", txt))
                    // ảnh lưu tạm vào cache/update (đường FileProvider có sẵn của trình cập nhật)
                    val uris = ArrayList<android.net.Uri>()
                    // 1.4.246 (anh Sơn 19/12): Zalo bỏ phần chữ khi gửi kèm ảnh, video nên gara chỉ nhận được ảnh. Vẽ nội dung báo cáo thành một ảnh
                    // và gửi làm ảnh đầu tiên, để nội dung luôn tới nơi cùng ảnh, video.
                    if (photos.isNotEmpty() || hasVid) try {
                        val f = java.io.File(java.io.File(ctx.cacheDir, "update").apply { mkdirs() }, "kiem-tra-loi-noi-dung.jpg")
                        val bmp = reportImage(txt)
                        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        bmp.recycle()
                        uris.add(androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".update", f))
                    } catch (_: Throwable) {}
                    // ảnh gốc độ phân giải đầy đủ (thư viện ảnh hoặc cache/update), gửi nguyên file không nén lại
                    uris.addAll(photos)
                    val nImg = uris.size
                    if (hasVid && vidFile.exists()) try { uris.add(androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".update", vidFile)) } catch (_: Exception) {}
                    val mime = if (uris.size > nImg) (if (nImg == 0) "video/mp4" else "*/*") else "image/jpeg"
                    val send = when {
                        uris.isEmpty() -> Intent(Intent.ACTION_SEND).setType("text/plain")
                        uris.size == 1 -> Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uris[0])
                        else -> Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    }.putExtra(Intent.EXTRA_TEXT, txt).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    val ok = if (zalo) try { ctx.startActivity(Intent(send).setPackage("com.zing.zalo")); true } catch (_: Exception) { false } else false
                    if (!ok) {
                        if (zalo) Notice.show(ctx, L.tr("Máy chưa cài Zalo, chọn ứng dụng khác."))
                        ctx.startActivity(Intent.createChooser(send, "Gửi báo cáo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    if (uris.isNotEmpty()) Notice.show(ctx, L.tr("Nội dung báo cáo được gửi thành ảnh đầu tiên. Nội dung cũng đã được chép sẵn, dán vào ô chat nếu cần."))
                }
                FillBtn("Gửi qua Zalo", Icons.Filled.Share, Color(0xFF0068FF), Modifier.fillMaxWidth()) { share(true) }
                Spacer(Modifier.height(8.dp))
                OutlineBtn("Chia sẻ ứng dụng khác", Modifier.fillMaxWidth()) { share(false) }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlineBtn("Quay lại", Modifier.weight(1f)) { if (step > 1) step-- }
        OutlineBtn(if (step == 4) "Kiểm tra lại" else "Tiếp tục", Modifier.weight(2f)) { step = if (step == 4) 1 else step + 1; if (step == 2) light() }
    }
}

/** Ảnh chụp chỗ lỗi ở độ phân giải gốc. Android 10 trở lên: ghi thẳng vào thư viện ảnh (Pictures/SKLight), không cần quyền.
 *  Android 8–9: ghi vào cache/update (lưu vào thư viện cần quyền bộ nhớ, app không xin). */
private object Shot {
    fun create(c: Context): android.net.Uri? = try {
        val name = "sklight_loi_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".jpg"
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val v = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/SKLight")
            }
            c.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
        } else {
            val f = java.io.File(java.io.File(c.cacheDir, "update").apply { mkdirs() }, name)
            androidx.core.content.FileProvider.getUriForFile(c, c.packageName + ".update", f)
        }
    } catch (_: Exception) { null }

    fun inGallery(u: android.net.Uri) = u.authority == android.provider.MediaStore.AUTHORITY

    /** Camera báo OK nhưng có máy không ghi gì vào file. */
    fun hasData(c: Context, u: android.net.Uri): Boolean = try {
        c.contentResolver.openInputStream(u)?.use { it.read() >= 0 } ?: false
    } catch (_: Exception) { false }

    /** Bỏ chỗ trống đã tạo khi khách huỷ chụp, để thư viện không có ảnh rỗng. */
    fun drop(c: Context, u: android.net.Uri) {
        try { if (inGallery(u)) c.contentResolver.delete(u, null, null) else java.io.File(java.io.File(c.cacheDir, "update"), u.lastPathSegment ?: return).delete() } catch (_: Exception) {}
    }

    /** Ảnh nhỏ cho ô xem trước (xoay đúng chiều). */
    fun thumb(c: Context, u: android.net.Uri): Bitmap? = try {
        if (android.os.Build.VERSION.SDK_INT >= 29) c.contentResolver.loadThumbnail(u, android.util.Size(320, 320), null)
        else if (android.os.Build.VERSION.SDK_INT < 28) c.contentResolver.openInputStream(u)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }) }      // 1.4.263: Android 8 chưa có ImageDecoder
        else android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(c.contentResolver, u)) { d, info, _ ->
            val s = maxOf(1, maxOf(info.size.width, info.size.height) / 320); d.setTargetSize(info.size.width / s, info.size.height / s)
        }
    } catch (_: Throwable) { null }
}

/** Vẽ nội dung báo cáo thành ảnh nền trắng chữ đen, rộng 1080 px, cao theo số dòng (tối đa 6000 px). */
private fun reportImage(txt: String): Bitmap {
    val w = 1080; val pad = 48
    val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = 38f }
    val lay = android.text.StaticLayout.Builder.obtain(txt, 0, txt.length, tp, w - pad * 2).setLineSpacing(8f, 1f).build()
    val bmp = Bitmap.createBitmap(w, (lay.height + pad * 2).coerceIn(200, 6000), Bitmap.Config.RGB_565)
    val c = android.graphics.Canvas(bmp); c.drawColor(android.graphics.Color.WHITE)
    c.translate(pad.toFloat(), pad.toFloat()); lay.draw(c)
    return bmp
}
