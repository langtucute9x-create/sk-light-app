package vn.sklight.car.core

import org.json.JSONObject
import vn.sklight.car.proto.VideoConfig
import vn.sklight.car.proto.VideoFps
import vn.sklight.car.proto.VideoResolution

/** Cau hinh hinh (thuan Kotlin, tach khoi protobuf de test tren JVM). */
data class VideoCfg(
    val width: Int,
    val height: Int,
    val fps: Int,
    val marginW: Int,
    val marginH: Int,
    val dpi: Int,
)

/** Dau xe da khai bao (make/name) kem cac gioi han tu head_units.json. */
data class HeadUnit(
    val make: String,
    val name: String,
    val maxHeight: Int? = null,
    val maxWidth: Int? = null,
    val maxFps: Int? = null,
    val micSetup: Boolean? = null,
)

/** Mot luat: khop make/name (chuoi con, khong phan biet hoa thuong) thi ap gioi han. */
data class HeadUnitRule(
    val make: String?,
    val name: String?,
    val maxHeight: Int?,
    val maxWidth: Int?,
    val maxFps: Int?,
    val micSetup: Boolean?,
) {
    fun matches(hMake: String, hName: String): Boolean =
        (make == null || hMake.contains(make, ignoreCase = true)) &&
            (name == null || hName.contains(name, ignoreCase = true)) &&
            (make != null || name != null)
}

class HeadUnitRules(val rules: List<HeadUnitRule>) {
    /** Gop moi luat khop (luat sau ghi de luat truoc) vao mot HeadUnit. */
    fun resolve(make: String, name: String): HeadUnit {
        var hu = HeadUnit(make, name)
        for (r in rules) if (r.matches(make, name)) {
            hu = hu.copy(
                maxHeight = r.maxHeight ?: hu.maxHeight,
                maxWidth = r.maxWidth ?: hu.maxWidth,
                maxFps = r.maxFps ?: hu.maxFps,
                micSetup = r.micSetup ?: hu.micSetup,
            )
        }
        return hu
    }

    companion object {
        /** Doc noi dung head_units.json (lop Android doc asset roi truyen chuoi vao day). */
        fun parse(json: String): HeadUnitRules {
            val arr = JSONObject(json).optJSONArray("rules") ?: return HeadUnitRules(emptyList())
            val out = ArrayList<HeadUnitRule>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val m = o.optJSONObject("match")
                val a = o.optJSONObject("apply")
                out += HeadUnitRule(
                    make = m?.optString("make")?.takeIf { it.isNotEmpty() },
                    name = m?.optString("name")?.takeIf { it.isNotEmpty() },
                    maxHeight = a?.takeIf { it.has("maxHeight") }?.getInt("maxHeight"),
                    maxWidth = a?.takeIf { it.has("maxWidth") }?.getInt("maxWidth"),
                    maxFps = a?.takeIf { it.has("maxFps") }?.getInt("maxFps"),
                    micSetup = a?.takeIf { it.has("micSetup") }?.getBoolean("micSetup"),
                )
            }
            return HeadUnitRules(out)
        }
    }
}

const val DEFAULT_MAX_HEIGHT = 720

/**
 * Chon cau hinh tot nhat trong danh sach xe chao: cao nhat roi fps cao nhat,
 * trong tran chieu cao (mac dinh 720, luat dau xe ghi de). Khong co cau hinh
 * nao trong tran thi lui 800x480 neu xe chao, khong thi cau hinh nho nhat xe chao.
 */
fun pickVideoConfig(offered: List<VideoCfg>, hu: HeadUnit?): VideoCfg {
    require(offered.isNotEmpty()) { "Xe khong chao cau hinh hinh nao (danh sach rong)" }
    val maxH = hu?.maxHeight ?: DEFAULT_MAX_HEIGHT
    val maxW = hu?.maxWidth ?: Int.MAX_VALUE
    val maxFps = hu?.maxFps ?: Int.MAX_VALUE
    val fit = offered.filter { it.height <= maxH && it.width <= maxW && it.fps <= maxFps }
    if (fit.isNotEmpty()) {
        return fit.maxWithOrNull(compareBy({ it.height }, { it.width }, { it.fps }))!!
    }
    offered.filter { it.width == 800 && it.height == 480 }
        .maxByOrNull { it.fps.coerceAtMost(maxFps) }?.let { return it }
    return offered.minWithOrNull(compareBy({ it.height }, { it.width }, { it.fps }))!!
}

/** Cau noi tu protobuf: danh sach VideoConfig xe chao -> VideoCfg. Bo qua cau hinh khong xac dinh. */
fun VideoConfig.toVideoCfg(): VideoCfg? {
    val (w, h) = when (videoResolution) {
        VideoResolution.VIDEO_800x480 -> 800 to 480
        VideoResolution.VIDEO_1280x720 -> 1280 to 720
        VideoResolution.VIDEO_1920x1080 -> 1920 to 1080
        else -> return null
    }
    val f = when (videoFps) {
        VideoFps.VIDEO_FPS_30 -> 30
        VideoFps.VIDEO_FPS_60 -> 60
        else -> return null
    }
    return VideoCfg(w, h, f, marginWidth, marginHeight, dpi)
}
