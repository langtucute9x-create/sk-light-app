package vn.sklight.car.car

import vn.sklight.car.core.VideoCfg

/** Diem toa do thuan Kotlin (khong phu thuoc Compose/Android) de test tren JVM. */
data class TouchPoint(val x: Float, val y: Float)

/**
 * Quy doi toa do cham tu he toa do man cam ung cua xe ([touchW] x [touchH], dung kich thuoc
 * khai trong TouchScreenConfig) sang pixel man hinh ao ([cfg].width x [cfg].height).
 * Ti le doc lap theo tung truc; ket qua kep vao [0, width] x [0, height] nen diem o mep khong lech ra ngoai.
 * Kich thuoc cam ung <= 0 tra (0,0) thay vi chia cho 0.
 * Luu y: khong tru le (margin) vi xe khai toa do cham tren toan man cam ung, hinh da duoc xe dat vao khung.
 */
fun mapTouch(raw: TouchPoint, touchW: Int, touchH: Int, cfg: VideoCfg): TouchPoint {
    if (touchW <= 0 || touchH <= 0) return TouchPoint(0f, 0f)
    val x = (raw.x * cfg.width / touchW).coerceIn(0f, cfg.width.toFloat())
    val y = (raw.y * cfg.height / touchH).coerceIn(0f, cfg.height.toFloat())
    return TouchPoint(x, y)
}

/** Toc do bit H.264 theo do phan giai va fps: 720p30 = 4 Mbps, ti le theo so pixel x fps. */
fun encoderBitrate(cfg: VideoCfg): Int {
    val ref = 1280L * 720L * 30L
    return (4_000_000L * cfg.width * cfg.height * cfg.fps / ref).toInt()
}

/** Tach luong Annex-B thanh cac NAL (bo ma bat dau 00 00 01 / 00 00 00 01), dung de kiem tra SPS/PPS. */
fun splitAnnexB(d: ByteArray): List<ByteArray> {
    val starts = ArrayList<Pair<Int, Int>>() // (vi tri ma, do dai ma)
    var i = 0
    while (i + 2 < d.size) {
        if (d[i].toInt() == 0 && d[i + 1].toInt() == 0) {
            if (d[i + 2].toInt() == 1) { starts += i to 3; i += 3; continue }
            if (i + 3 < d.size && d[i + 2].toInt() == 0 && d[i + 3].toInt() == 1) { starts += i to 4; i += 4; continue }
        }
        i++
    }
    return starts.mapIndexed { k, (pos, len) ->
        val end = if (k + 1 < starts.size) starts[k + 1].first else d.size
        d.copyOfRange(pos + len, end)
    }
}
