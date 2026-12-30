package vn.sklight.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp



// ===================== THỬ CHẾ ĐỘ TỰ TẠO (bản thử) =====================
@Composable
fun CustomTestPage() {
    if (!S.dev.value) { LaunchedEffect(Unit) { S.subPage.intValue = 0 }; return }      // trang thử: chỉ chế độ nghiên cứu
    DisposableEffect(Unit) { onDispose { SeqTest.stop() } }
    BackRow(20, "Khu kiểm tra")
    Card {
        GroupTitle(Icons.Filled.Science, "Thử chế độ tự tạo", 16)
        Spacer(Modifier.height(6.dp))
        Hint("App tự gửi lệnh đổi màu liên tục trong 20 giây để xem hộp đèn chuyển màu có mượt không. Hết giờ hoặc bấm Dừng thì đèn trở về như cũ.", 12)
        Spacer(Modifier.height(14.dp))
        T("Số lệnh mỗi giây", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(8.dp))
        Grid(SeqTest.RATES.indices.toList(), 4) { i, m -> Chip("${SeqTest.RATES[i]}", SeqTest.rate.intValue == i, m, 44.dp, 13) { SeqTest.rate.intValue = i } }
        Spacer(Modifier.height(14.dp))
        T("Kiểu thử", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(8.dp))
        Grid(listOf(1, 2, 3), 3) { k, m -> Chip(SeqTest.NAMES[k - 1], SeqTest.kind.intValue == k, m, 52.dp, 12) { SeqTest.start(k) } }
        Spacer(Modifier.height(14.dp))
        val run = SeqTest.kind.intValue != 0
        Hint("Màu app đang gửi (trái: khu vực 1, phải: khu vực 2)", 11)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(Theme.r(8))).border(1.dp, Bd, RoundedCornerShape(Theme.r(8)))) {
            Box(Modifier.weight(1f).fillMaxHeight().background(if (run) rgbColor(SeqTest.c1.intValue) else ChipBg))
            Box(Modifier.weight(1f).fillMaxHeight().background(if (run) rgbColor(SeqTest.c2.intValue) else ChipBg))
        }
        Spacer(Modifier.height(8.dp))
        T(
            if (run) "Đang chạy: còn ${SeqTest.left.intValue} giây, đã gửi ${SeqTest.sent.intValue} lệnh"
            else if (SeqTest.sent.intValue > 0) "Đã dừng. Đã gửi ${SeqTest.sent.intValue} lệnh." else "Chưa chạy.",
            12, FontWeight.SemiBold, SubTxt
        )
        Spacer(Modifier.height(10.dp))
        Chip("Dừng", false, Modifier.fillMaxWidth(), 44.dp, 13) { SeqTest.stop() }
        Spacer(Modifier.height(10.dp))
        Hint("Thử lần lượt 2, 5, 10, 20 lệnh mỗi giây với từng kiểu. Ghi lại mức nào đèn chuyển mượt, mức nào bị giật, đứng hình hoặc sai màu.", 11)
    }
    Card {
        GroupTitle(Icons.Filled.Science, "Thử riêng khu vực 2", 16)
        Spacer(Modifier.height(10.dp))
        T("App tự điều khiển", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(6.dp))
        Hint("App giữ màu khu vực 1, chỉ đổi màu khu vực 2 trong 20 giây. Thử cả lúc khu vực 1 để Đơn sắc và lúc đang chạy một hiệu ứng. Số lệnh mỗi giây lấy theo ô chọn ở thẻ trên.", 12)
        Spacer(Modifier.height(8.dp))
        Grid(listOf(4, 5), 2) { k, m -> Chip(SeqTest.NAMES[k - 1], SeqTest.kind.intValue == k, m, 52.dp, 12) { SeqTest.start(k) } }
        Spacer(Modifier.height(8.dp))
        if (SeqTest.kind.intValue >= 4) { T("Đang chạy: còn ${SeqTest.left.intValue} giây, đã gửi ${SeqTest.sent.intValue} lệnh", 12, FontWeight.SemiBold, SubTxt); Spacer(Modifier.height(8.dp)) }
        Chip("Dừng", false, Modifier.fillMaxWidth(), 44.dp, 13) { SeqTest.stop() }
    }
    Card {
        GroupTitle(Icons.Filled.DirectionsRun, "Thử chạy đuổi (app điều khiển)", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Chỉ có 2 khu vực nên app làm đuổi giữa khu 1 và khu 2, bằng màu đang chọn và các màu tự đặt. Chạy khi app còn mở và đang kết nối.", 12)
        Spacer(Modifier.height(10.dp))
        val chase = listOf(115 to "Lệch pha", 116 to "Qua lại", 117 to "Nháy từng màu")
        Grid(chase, 3) { (id, label), m -> Chip(label, S.mode.intValue == id, m, 48.dp, 12) { S.pickAuto(id) } }
        Spacer(Modifier.height(10.dp))
        T("Tốc độ", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(8.dp))
        Grid((1..10).toList(), 5) { v, m -> Chip("$v", S.speed.intValue == v, m, 40.dp, 13) { S.setSpeed(v) } }
        Spacer(Modifier.height(10.dp))
        Chip("Dừng", false, Modifier.fillMaxWidth(), 44.dp, 13) { stopChase() }
    }
    Card {
        GroupTitle(Icons.Filled.DirectionsRun, "Chạy nhanh hiệu ứng đuổi của hộp", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Hộp tự chạy, màu cố định theo hộp, chỉ chọn được chế độ con và tốc độ.", 12)
        for (id in listOf(12, 10, 6, 13)) {
            val e = Effects.byId(id) ?: continue
            Spacer(Modifier.height(12.dp))
            T(e.name, 13, FontWeight.Bold, SubTxt)
            Spacer(Modifier.height(8.dp))
            Grid(e.subs.indices.toList(), 4) { i, m ->
                Chip(e.subs[i], S.mode.intValue == id && S.sub[id] == i, m, 44.dp, 12) { S.sub[id] = i; S.pickEffect(e) }
            }
        }
        Spacer(Modifier.height(12.dp))
        T("Tốc độ", 13, FontWeight.Bold, SubTxt)
        Spacer(Modifier.height(8.dp))
        Grid((1..10).toList(), 5) { v, m -> Chip("$v", S.speed.intValue == v, m, 40.dp, 13) { S.setSpeed(v) } }
    }
    Card {
        GroupTitle(Icons.Filled.MeetingRoom, "Thử màu chào mừng", 16)
        Spacer(Modifier.height(6.dp))
        Hint("Hộp chỉ có 2 màu chào mừng: chiều thuận và chiều ngược, chưa có màu riêng cho từng cửa. Bấm nút dưới: app đặt chiều thuận đỏ, chiều ngược xanh dương, chọn Tùy chỉnh. Rồi mở từng cửa xe và ghi lại cửa nào ra màu nào, hộp phụ có đổi màu theo từng cửa không.", 12)
        Spacer(Modifier.height(10.dp))
        Chip("Đặt đỏ - xanh và chọn Tùy chỉnh", false, Modifier.fillMaxWidth(), 48.dp, 13) {
            val ok = X.pickWelcome(false, 0, 0xFF0000) && X.pickWelcome(true, 4, 0x0000FF) && S.setBlk(3, 0x07, 7)
            if (!ok) { S.refreshBlocks(); Notice.show(SA.app, L.tr("Chưa đọc được cài đặt từ hộp. Kiểm tra kết nối rồi thử lại.")) }
        }
    }
}
