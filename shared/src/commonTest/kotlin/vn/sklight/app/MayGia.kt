package vn.sklight.app

/** Kho cài đặt trong bộ nhớ. [d] là nội dung như tệp thật: khóa và giá trị đúng kiểu đã lưu. */
class KhoGia(val d: HashMap<String, Any> = HashMap()) : Kho {
    override fun chuoi(k: String, d: String) = this.d[k] as? String ?: d
    override fun so(k: String, d: Int) = this.d[k] as? Int ?: d
    override fun soLon(k: String, d: Long) = this.d[k] as? Long ?: d
    override fun co(k: String, d: Boolean) = this.d[k] as? Boolean ?: d
    override fun coKhoa(k: String) = d.containsKey(k)
    override fun ghi(f: GhiKho.() -> Unit) = object : GhiKho {
        override fun dat(k: String, v: String) { d[k] = v }
        override fun dat(k: String, v: Int) { d[k] = v }
        override fun dat(k: String, v: Long) { d[k] = v }
        override fun dat(k: String, v: Boolean) { d[k] = v }
        override fun xoa(k: String) { d.remove(k) }
    }.f()
}

/** S giữ kho "sklight" từ lần đọc đầu, nên cả lượt kiểm thử dùng chung một [MayGia]. */
object MayGia : May {
    val khoDs = HashMap<String, KhoGia>()
    val daBao = ArrayList<String>()
    override var laIphone = true
    override val phienBan = "thu"
    override fun kho(ten: String) = khoDs.getOrPut(ten) { KhoGia() }
    override fun docTep(duong: String) = ByteArray(0)
    override fun bao(chu: String, lau: Boolean) { daBao.add(chu) }
    override fun moTrang(url: String) {}
    override fun giuManSang(giu: Boolean) {}
    override fun saoChep(nhan: String, chu: String) {}
    override fun chiaSe(chu: String) {}
    val daNoi = ArrayList<String>()
    override fun noi(cau: String) { daNoi.add(cau) }
    override var coMang = true
    override val lanBat = 7
    override val maMay = "i-thu"
    val daGoi = ArrayList<Js>()
    var mayChu: (Js) -> TraLoi = { throw IllegalStateException("khong co mang") }
    override suspend fun goi(url: String, than: String?, dau: Map<String, String>, choMs: Int): TraLoi { val q = Js.doc(than ?: "{}"); daGoi.add(q); return mayChu(q) }
}

/** Hộp giả: ghi lại lệnh, trả lời theo [traLoi]. */
class HopGia : HopChung() {
    var noi = true; var ban = 0; val daGui = ArrayList<String>()
    public override val hang = HangDoi({ noi }, { 40L }) { if (ban > 0) { ban--; false } else { daGui.add(it.hexChu()); true } }
    override val busy = false; override val ready = true; override val wants = false; override val mtu = 247; override val btState = 0; override val thayHet = -1
    override fun scan() {}
    override fun stopScan() {}
    override fun connect(mac: String) {}
    override fun disconnect() {}
    fun datTxt(v: Boolean) { txt = v }
    fun batDau(mac: String) { quenHopTruoc(); X.clear(); S.connected.value = true; hoiHop(mac) }
    fun ve(chu: String) = nhan(chu.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
}
fun ByteArray.hexChu() = joinToString("") { hex2(it.toInt()) }

/** Dựng phần chung với đồng hồ và kho giả; trả lại đồng hồ để cho giờ trôi. */
fun dungS(hop: HopDen): HenGioGia {
    val g = HenGioGia(); g.bayGio = 1_800_000_000_000L
    henGio = g; gioThu = { g.bayGio }; may = MayGia
    S.nap(); S.ble = hop
    Demo.on.value = false; S.connected.value = true; S.txt.value = false; S.userOff = false; S.syncUntil = 0L; S.savedMac = ""
    Auto.z2.intValue = 0; Auto.leave()
    S.on.value = true; S.zone.intValue = 0; S.czone.intValue = 0
    for (i in 0..2) { S.bri[i] = 100; S.col[i] = 0xFF2A48 }
    S.customs.clear(); S.mode.intValue = 0; for (i in S.sub.indices) S.sub[i] = 0
    S.speed.intValue = 5; S.sens.intValue = 6; S.m1 = 0; S.z2.intValue = 0; S.invert.value = false
    S.onFactory(0x05, 0x04); S.blk = intArrayOf(0x11, 0x44, 0x22, 1, 0x08, 0, 0, 0)
    S.onLeds(intArrayOf(50, 40, 41, 30, 31, 20)); S.on08(0, 0, 0)
    S.sceneSel.intValue = -1; Scenes.load(null)
    return g
}
fun traS() { S.connected.value = false; Cong.duocGui = { true }; Cong.choXuong = { true }; gioThu = null; henGio = henGioMay() }
