package vn.sklight.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private fun canNhapMa(): Boolean = !Act.ok.value || (S.connected.value && Act.gate.value == Gate.ASK_INFO && !Demo.on.value)
private val pick: () -> Unit = { S.pickNow.value = true }

/** Những phần chỉ Android có, cắm vào khung chung [KhungApp]. */
fun phanAndroid() = PhanRieng(
    trangChaoMung = TrangRieng({ WelcomePage() }, { w, _ -> TwoCol(w, { WelcomeTop() }, { WelcomeDiagram() }) }),
    trangDanDuong = TrangRieng({ NavPage { S.goTab.intValue = 1 } }, { w, _ ->
        val (granted, open) = navAccess()
        // màn hình ngang: cột trái = trạng thái dẫn đường + mô phỏng, cột phải = cài đặt cảnh báo (bật tắt bên phải, xem đèn đổi bên trái)
        TwoCol(w, { NavTop(granted, open) { S.goTab.intValue = 1 }; SimCard() }, { NavBottom(granted, open, false) }, half = true)
    }),
    trangSkDriver = TrangRieng({ DriverTop(); DriverBottom() }, { w, _ -> TwoCol(w, { DriverTop() }, { DriverBottom() }, half = true) }),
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
        else if (p == 1) TwoCol(w, { AppearanceTheme() }, { AppearanceIdle() })
        else TwoCol(w, { SettingsDevice(pick); MyBoxesCard(); if (S.connected.value || S.dev.value) WarrantyCard(); if (!gated) DriveCard() }, { if (S.txt.value && S.connected.value && Act.ok.value) { TxCarCard(); TxBoxCard() }; SettingsFeatures() })
    }),
    nutMic = { MicBtn(it) }, nutChiaDoi = { SplitBtn(it) }, manCho = { IdleScreen(it) },
    bangTren = { m -> UpdateBanner(m); FwBanner(m); PermBanner(m) },
    hangNhom = { GroupStrip(it) }, nhomDangChay = { Group.active.intValue >= 0 }, bangGiong = { VoicePanel(it) },
    lopTren = { SplitPicker(); VoiceOverlay(Modifier.align(Alignment.BottomCenter)); AiChip(Modifier.align(Alignment.BottomEnd)) },
    canNhapMa = ::canNhapMa, trangNhapMa = { ActivationPage(true) }, giuTrang = { Upg.keepPage(it, Iap.active()) },
)
