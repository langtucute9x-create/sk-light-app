package vn.sklight.car.core

enum class ConnStatus { WAITING, HANDSHAKE, STREAMING, DISCONNECTED, ERROR }

/** Trang thai hien thi tren dien thoai, suy tu van ban cua phien gan nhat trong [SessionLog]. */
data class SessionStatus(
    val status: ConnStatus,
    val videoConfig: String? = null,
    val errorStep: String? = null,
) {
    companion object {
        private val errRe = Regex("LOI \\[([^\\]]*)\\]")
        private val cfgRe = Regex(
            "VideoCfg\\(width=(\\d+), height=(\\d+), fps=(\\d+), marginW=\\d+, marginH=\\d+, dpi=(\\d+)\\)"
        )

        /** @param lastSession phien gan nhat (cac dong noi bang xuong dong), null/rong = chua co phien. */
        fun from(lastSession: String?): SessionStatus {
            if (lastSession.isNullOrBlank()) return SessionStatus(ConnStatus.WAITING)
            val err = errRe.find(lastSession)?.groupValues?.get(1)
            val streaming = lastSession.contains("STREAMING")
            val ended = lastSession.contains("don dep:")
            val cfg = cfgRe.find(lastSession)?.let {
                val (w, h, f, d) = it.destructured
                "${w}x$h @${f}fps, $d dpi"
            }
            return when {
                err != null -> SessionStatus(ConnStatus.ERROR, cfg.takeIf { streaming }, err)
                ended -> SessionStatus(ConnStatus.DISCONNECTED)
                streaming -> SessionStatus(ConnStatus.STREAMING, cfg)
                else -> SessionStatus(ConnStatus.HANDSHAKE)
            }
        }
    }
}
