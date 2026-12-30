package vn.sklight.app

import kotlin.test.assertEquals
import kotlin.test.Test

/** 1.4.263: xoá một "Chế độ của tôi" thì bối cảnh đã lưu vẫn phải trỏ đúng chế độ (id = 200 + vị trí trong danh sách). */
class ThuChuoiTest {
    @Test fun cheDoDungSauBiDonLen() { assertEquals(200, seqModeAfterDelete(201, 0)); assertEquals(202, seqModeAfterDelete(203, 1)) }
    @Test fun cheDoDungTruocGiuNguyen() { assertEquals(200, seqModeAfterDelete(200, 1)) }
    @Test fun boiCanhCuaCheDoBiXoaVeDonSac() { assertEquals(0, seqModeAfterDelete(201, 1)) }
    @Test fun cheDoCoSanKhongDoi() { assertEquals(51, seqModeAfterDelete(51, 0)); assertEquals(7, seqModeAfterDelete(7, 3)) }
}
