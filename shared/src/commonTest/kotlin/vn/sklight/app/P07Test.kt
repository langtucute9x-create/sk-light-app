package vn.sklight.app

import kotlin.test.*

/** 1.4.263: hướng chạy gốc (khối 07) app giữ hộ lúc báo rẽ chỉ được trả lại cho đúng hộp đã lấy. */
class P07Test {
    @Test fun dungHopThiTraLai() { assertContentEquals(intArrayOf(1, 2, 3), p07Held("AA:BB:CC:DD:EE:01|1,2,3", "aa:bb:cc:dd:ee:01")) }
    @Test fun hopKhacThiKhongGhi() { assertNull(p07Held("AA:BB:CC:DD:EE:01|1,2,3", "AA:BB:CC:DD:EE:02")) }
    @Test fun banLuuCuKhongCoDiaChiVanTraLai() { assertContentEquals(intArrayOf(4, 5, 6), p07Held("4,5,6", "AA:BB:CC:DD:EE:02")) }
    @Test fun rongThiKhongGhi() { assertNull(p07Held("", "AA:BB:CC:DD:EE:01")) }
    @Test fun thieuSoThiKhongGhi() { assertNull(p07Held("AA:BB:CC:DD:EE:01|1,2", "AA:BB:CC:DD:EE:01")) }
}
