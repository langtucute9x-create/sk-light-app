package vn.sklight.app

import kotlin.test.*

/** Điện thoại không chào: chỉ nói đã kết nối và đã ngắt kết nối, mỗi lần đúng một câu. */
class BaoNoiTest {
    private val g = dungS(HopGia())
    init { L.set(0); BaoNoi.quen(); MayGia.daNoi.clear() }
    @AfterTest fun tra() { BaoNoi.quen(); Cong.dangNap = { false }; Cong.giuDuong = { false }; Cong.ban = Ban.IPHONE; L.set(0); traS() }
    private fun noi(vararg c: String) = assertEquals(c.toList(), MayGia.daNoi)

    @Test fun moiLanMotCau() {
        BaoNoi.ketNoi("A"); noi(BaoNoi.DA_NOI); BaoNoi.ketNoi("A"); noi(BaoNoi.DA_NOI)
        BaoNoi.ngat(true); noi(BaoNoi.DA_NOI, BaoNoi.DA_NGAT); BaoNoi.ngat(true); g.qua(20_000); noi(BaoNoi.DA_NOI, BaoNoi.DA_NGAT)
        BaoNoi.ketNoi("A"); noi(BaoNoi.DA_NOI, BaoNoi.DA_NGAT, BaoNoi.DA_NOI)
    }
    @Test fun hopMatDien() { BaoNoi.ketNoi("A"); BaoNoi.ngat(); g.qua(9_000); noi(BaoNoi.DA_NOI); g.qua(2_000); noi(BaoNoi.DA_NOI, BaoNoi.DA_NGAT) }
    @Test fun chapChonThiKhongNoi() { BaoNoi.ketNoi("A"); BaoNoi.ngat(); g.qua(5_000); BaoNoi.ketNoi("A"); g.qua(20_000); noi(BaoNoi.DA_NOI) }
    @Test fun bamNgatLucDangCho() { BaoNoi.ketNoi("A"); BaoNoi.ngat(); g.qua(3_000); BaoNoi.ngat(true); g.qua(20_000); noi(BaoNoi.DA_NOI, BaoNoi.DA_NGAT) }
    @Test fun doiSangHopKhac() { BaoNoi.ketNoi("A"); BaoNoi.ketNoi("B"); noi(BaoNoi.DA_NOI, BaoNoi.DA_NOI) }
    @Test fun chuaTungNoi() { BaoNoi.ngat(); BaoNoi.ngat(true); g.qua(20_000); noi() }
    @Test fun dangNapHopThiIm() {
        BaoNoi.ketNoi("A"); Cong.dangNap = { true }; BaoNoi.ngat(); g.qua(15_000); BaoNoi.ketNoi("A"); noi(BaoNoi.DA_NOI)
        Cong.dangNap = { false }; BaoNoi.ngat(true); noi(BaoNoi.DA_NOI, BaoNoi.DA_NGAT)
    }
    /** Câu vẫn đưa sang cho giọng máy; phần đọc tự dịch (CauDoc). */
    @Test fun ngonNguKhacVanNoi() { L.set(1); BaoNoi.ketNoi("A"); BaoNoi.ngat(true); noi(BaoNoi.DA_NOI, BaoNoi.DA_NGAT) }
    @Test fun banApkCoLoiChaoRieng() { Cong.ban = Ban.APK; BaoNoi.ketNoi("A"); BaoNoi.ngat(true); noi() }
}
