package vn.sklight.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private fun canNhapMa(): Boolean = !Act.ok.value || (S.connected.value && Act.gate.value == Gate.ASK_INFO && !Demo.on.value)
private val pick: () -> Unit = { S.pickNow.value = true }

/** Trang con [trang] có ở [ban] không: trang của tính năng bản đó không có thì ẩn cả mục dẫn tới lẫn trang. */
fun coTrangAndroid(trang: Int, ban: Ban): Boolean = when (trang) {
    3, 16, 20, 21, 22 -> co(TinhNang.KHU_KIEM_TRA, ban)
    23 -> co(TinhNang.DU_LIEU_THO, ban)
    18 -> co(TinhNang.LOI_CHAO, ban)
    25 -> co(TinhNang.MAN_HINH_CHO, ban)
    26 -> co(TinhNang.GHI_LICH_SU_XE, ban)
    else -> true
}

/** Các tình huống mô phỏng được, chỉ gồm cảnh báo mà [ban] có. */
fun loaiMoPhong(ban: Ban = Cong.ban): List<Pair<String, Int>> = listOf(
    Triple("Rẽ trái", 1, TinhNang.CANH_BAO_RE), Triple("Rẽ phải", 2, TinhNang.CANH_BAO_RE), Triple("Quá tốc độ", 3, TinhNang.QUA_TOC_DO_BIEN),
    Triple("Camera", 4, TinhNang.CAMERA_PHAT_NGUOI), Triple("Camera đèn đỏ", 5, TinhNang.CAMERA_DEN_DO),
    Triple("Biển cấm", 6, TinhNang.BIEN_CAM), Triple("Giới hạn giảm", 7, TinhNang.GIOI_HAN_GIAM)
).filter { co(it.third, ban) }.map { it.first to it.second }

/** Tắt cài đặt của những tính năng [ban] không có. Cần khi bản CH Play cài đè lên bản cũ đã bật nút nổi, màn hình chờ, tự chạy... */
fun boPhanThieu(ban: Ban = Cong.ban) {
    fun tat(t: TinhNang, vararg c: MutableState<Boolean>) { if (!co(t, ban)) c.forEach { it.value = false } }
    tat(TinhNang.CHAY_NEN_BAT_MAY, SA.autoBoot, SA.alwaysBg)
    tat(TinhNang.TU_MO_APP, SA.autoOpen)
    tat(TinhNang.NUT_NOI, SA.floatOn)
    tat(TinhNang.MAN_HINH_CHO, S.idleOn)
    tat(TinhNang.DOC_MAN_HINH, SA.screenAuto)
    tat(TinhNang.CANH_BAO_RE, S.warnOn)
    tat(TinhNang.QUA_TOC_DO_BIEN, S.speedWarn)
    tat(TinhNang.CAMERA_PHAT_NGUOI, S.camWarn)
    tat(TinhNang.CAMERA_DEN_DO, S.redCamWarn)
    tat(TinhNang.BIEN_CAM, S.banWarn)
    tat(TinhNang.GIOI_HAN_GIAM, S.limitChgWarn)
    tat(TinhNang.SK_DRIVER, S.drvOn, S.drvAuto)
}

/** Những phần chỉ Android có, cắm vào khung chung [KhungApp]. */
fun phanAndroid(ban: Ban = Cong.ban) = PhanRieng(
    trangDanDuong = TrangRieng({ NavPage { S.goTab.intValue = 1 } }, { w, _ ->
        val (granted, open) = navAccess()
        // màn hình ngang: cột trái = trạng thái dẫn đường + mô phỏng, cột phải = cài đặt cảnh báo (bật tắt bên phải, xem đèn đổi bên trái)
        TwoCol(w, { NavTop(granted, open) { S.goTab.intValue = 1 }; SimCard() }, { NavBottom(granted, open, false) }, half = true)
    }),
    // điện thoại: trang Trạng thái xe như bản iPhone; màn hình xe giữ menu cũ
    trangTrangThai = if (ban == Ban.APK) null else TrangRieng({ CarStatusPage(false) }, { _, _ ->
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, bottom = 10.dp)) { CarStatusPage(false) }
    }),
    trangSkDriver = if (!co(TinhNang.SK_DRIVER, ban)) null else TrangRieng({ DriverTop(); DriverBottom() }, { w, _ -> TwoCol(w, { DriverTop() }, { DriverBottom() }, half = true) }),
    trangCaiDat = TrangRieng({
        val p = S.subPage.intValue
        if (p >= 5) ExtraPage(p) else if (p == 4) VoicePage() else if (p == 3) CustomTestPage() else if (p == 2) LanguagePage() else if (p == 1) AppearancePage() else SettingsPage(pick)
    }, { w, avail ->
        val p = S.subPage.intValue
        val gated = (!S.connected.value || canNhapMa()) && !S.dev.value
        if (p == 25) TwoCol((avail * 0.32f).coerceIn(290f, 340f).dp, { IdleSettingsLeft(true) }, { IdlePreviewCard() })   // cài đặt màn hình chờ: cột trái hẹp là lựa chọn, cột phải là hình xem thử
        else if (p == 13) WideOne { ExtraPage(p) }
        else if (p == 24) Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 4.dp, end = 4.dp, bottom = 10.dp)) { ExtraPage(24) }   // bảng đồng hồ xe: dùng hết bề ngang, không chia hai cột
        else if (p >= 5) WideSub { ExtraPage(p) }
        else if (p == 4) WideSub { VoicePage() }
        else if (p == 3) WideSub { CustomTestPage() }
        else if (p == 2) WideSub { LanguagePage() }
        else if (p == 1) TwoCol(w, { AppearanceTheme() }, { AppearanceIdle(); AppearanceMenu() })
        else TwoCol(w, { SettingsDevice(pick); MyBoxesCard(); if (S.connected.value || S.dev.value) WarrantyCard(); if (!gated) DriveCard() }, { if (S.txt.value && S.connected.value && Act.ok.value) { TxCarCard(); TxBoxCard() }; SettingsFeatures() })
    }),
    nutMic = { MicBtn(it) }, nutChiaDoi = if (co(TinhNang.CHIA_DOI, ban)) { { SplitBtn(it) } } else null, manCho = if (co(TinhNang.MAN_HINH_CHO, ban)) { { IdleScreen(it) } } else null,
    bangTren = { m -> NhacBanXe(m); UpdateBanner(m); FwBanner(m); PermBanner(m) },
    hangNhom = { GroupStrip(it) }, nhomDangChay = { Group.active.intValue >= 0 }, bangGiong = { VoicePanel(it) },
    lopTren = { SplitPicker(); VoiceOverlay(Modifier.align(Alignment.BottomCenter)); AiChip(Modifier.align(Alignment.BottomEnd)) },
    canNhapMa = ::canNhapMa, trangNhapMa = { ActivationPage(true) }, giuTrang = { Upg.keepPage(it, Iap.active()) },
)

/** Những dòng chỉ Android có trong trang Cài đặt dùng chung. */
fun ganDongRieng() {
    // bản không có Khu kiểm tra: nút xóa kích hoạt (chỉ máy dùng mã chủ thấy) nằm ở thẻ Ứng dụng
    DongRieng.ungDung = { RunModeRow(); MicIconRow(); if (!co(TinhNang.KHU_KIEM_TRA)) ResetBoxRow() }
    DongRieng.nghienCuu = { ResetBoxRow() }
    DongRieng.giaoDien = { AppearanceIdle() }
    DongRieng.cauLenh = { CmdList() }
    DongRieng.capNhat = { TheCapNhat() }
}

@Composable
private fun TheCapNhat() {
    val ctx = LocalContext.current
    Card {
        if (BuildConfig.PLAY) Feature(Icons.Filled.SystemUpdate, "Phiên bản", "Đang dùng ${S.VER} · cập nhật qua CH Play") { try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
        else Feature(Icons.Filled.SystemUpdate, "Kiểm tra cập nhật", if (Updater.checking.value) "Đang kiểm tra…" else if (Updater.info.value != null) "Có bản mới ${Updater.info.value?.name}" else "Đang dùng ${S.VER}") { Updater.check(ctx, true) }
    }
}
