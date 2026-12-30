package vn.sklight.app

/** Kết quả hỏi danh sách kênh của hộp vừa nối: còn chờ, đủ để chọn kênh, hoặc hỏi dở dang (rớt sóng) phải nối lại. */
enum class KetQuaDo { CHO, DU, HONG }

/** Theo dõi việc hỏi dịch vụ và kênh Bluetooth. Lỗi giữa chừng là rớt sóng, không phải sai loại hộp. */
class DoKenh<K> {
    private val cho = ArrayList<K>()
    fun xoa() { cho.clear() }
    /** Hộp trả danh sách dịch vụ [l]. [conNoi] = máy vẫn báo đang nối. */
    fun dichVu(l: List<K>, loi: Boolean, conNoi: Boolean): KetQuaDo { xoa(); if (!loi) cho.addAll(l); return ket(loi, conNoi) }
    /** Hộp trả danh sách kênh của dịch vụ [k]. */
    fun kenh(k: K, loi: Boolean, conNoi: Boolean): KetQuaDo { if (!cho.remove(k)) return KetQuaDo.CHO; return ket(loi, conNoi) }
    private fun ket(loi: Boolean, conNoi: Boolean) = if (loi || !conNoi) { cho.clear(); KetQuaDo.HONG } else if (cho.isEmpty()) KetQuaDo.DU else KetQuaDo.CHO
}
