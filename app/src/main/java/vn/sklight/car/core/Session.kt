package vn.sklight.car.core

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import vn.sklight.car.proto.*

enum class Step { VERSION, TLS, DISCOVERY, OPEN_VIDEO, OPEN_INPUT, STREAMING }

/**
 * Máy trạng thái bắt tay phía điện thoại: phiên bản -> mã hoá -> khám phá dịch vụ -> mở kênh hình -> mở kênh chạm.
 * Mỗi bước bị chặn bởi [stepTimeoutMs]. [run] chặn tới khi tới STREAMING hoặc lỗi, rồi trả bước cuối cùng
 * (lỗi: đã đóng transport). Vòng đọc/ping sau STREAMING thuộc tầng trên.
 */
class Session(
    private val transport: Transport,
    private val tls: TlsLayer,
    private val stepTimeoutMs: Long,
) {
    private class Fail(val msg: String) : Exception(msg)

    private val inbox = LinkedBlockingQueue<ByteArray>() // mảng rỗng = transport đã đóng
    private val parser = FrameParser()
    private val ready = ArrayDeque<Frame>()
    private var encrypted = false
    private var deadline = 0L

    /**
     * @param onVideoConfig (idKênhHình, danh sách cấu hình hình xe báo) — gọi sau khám phá, trước khi mở kênh.
     * @param onTouchChannel (idKênhChạm, rộngMànCảmỨng, caoMànCảmỨng).
     * @param onError (bước kẹt, lý do tiếng Việt).
     * @param onHeadUnit (hãng, kiểu đầu xe từ khám phá) — gọi ngay trước [onVideoConfig], để tra head_units.json.
     */
    fun run(
        onVideoConfig: (Int, List<VideoConfig>) -> Unit,
        onTouchChannel: (Int, Int, Int) -> Unit,
        onError: (Step, String) -> Unit,
        onHeadUnit: (make: String, model: String) -> Unit = { _, _ -> },
    ): Step {
        val reader = Thread({
            try {
                while (true) {
                    val b = transport.read()
                    inbox.put(b)
                    if (b.isEmpty()) break
                }
            } catch (_: Throwable) {
                inbox.put(ByteArray(0))
            }
        }, "session-reader").apply { isDaemon = true; start() }

        var step = Step.VERSION
        try {
            begin()
            // Đầu xe (DHU) GỬI VersionRequest trước (thô: major:2, minor:2, flags 0x03). Điện thoại ĐÁP
            // VersionResponse thô (major:2, minor:2, status:2=0 khớp). Không phải protobuf, không mã hoá.
            val vreq = await(0, MSG_VERSION_REQUEST)
            val verEcho = byteArrayOf(
                vreq.getOrElse(0) { 0 }, vreq.getOrElse(1) { 1 },
                vreq.getOrElse(2) { 0 }, vreq.getOrElse(3) { 1 },
            )
            send(0, Frame.FLAG_SINGLE, MSG_VERSION_RESPONSE, verEcho + byteArrayOf(0, 0))

            step = Step.TLS
            begin()
            var incoming = ByteArray(0)
            while (true) {
                val out = tls.handshakeStep(incoming) ?: break
                if (out.isNotEmpty()) send(0, Frame.FLAG_SINGLE, MSG_SSL_HANDSHAKE, out)
                if (tls.handshakeComplete()) break // flight cuối của server: xe không gửi thêm, đừng chờ
                incoming = await(0, MSG_SSL_HANDSHAKE)
            }
            encrypted = true
            // Sau TLS, ĐẦU XE gửi AuthComplete(4) thô cho ta (ta bỏ qua, không gửi lại). Rồi TA hỏi khám phá:
            // gửi ServiceDiscoveryRequest, đầu xe đáp Response khai báo màn hình + kênh của NÓ.

            step = Step.DISCOVERY
            begin()
            send(0, Frame.FLAG_SINGLE, MSG_DISCOVERY_REQUEST,
                ServiceDiscoveryRequest.newBuilder().setDeviceName("SK CarPlay").setDeviceBrand("SK").build().toByteArray())
            val d = ServiceDiscoveryResponse.parseFrom(await(0, MSG_DISCOVERY_RESPONSE))
            // Kênh hình = av_channel CÓ video_configs. DHU không đặt stream_type cho hình (chỉ đặt =1 cho tiếng),
            // nên nhận diện theo sự có mặt của video_configs, đừng dựa vào stream_type.
            val video = d.channelsList.firstOrNull {
                it.hasAvChannel() && it.avChannel.videoConfigsList.isNotEmpty()
            } ?: throw Fail("xe không có kênh hình")
            val input = d.channelsList.firstOrNull { it.hasInputChannel() } ?: throw Fail("xe không có kênh chạm")
            val ts = input.inputChannel.touchScreenConfig
            onHeadUnit(d.headunitManufacturer, d.headunitModel)
            onVideoConfig(video.channelId, video.avChannel.videoConfigsList)
            onTouchChannel(input.channelId, ts.width, ts.height)

            step = Step.OPEN_VIDEO
            openChannel(video.channelId)
            step = Step.OPEN_INPUT
            openChannel(input.channelId)
            return Step.STREAMING
        } catch (e: Fail) {
            failed(step, e.msg, onError)
        } catch (e: Throwable) {
            failed(step, "lỗi: ${e.message ?: e.javaClass.simpleName}", onError)
        }
        return step
    }

    private fun failed(step: Step, msg: String, onError: (Step, String) -> Unit) {
        try { onError(step, msg) } finally { transport.close() }
    }

    /**
     * Sau STREAMING: lấy khung kế (kể cả khung đã đệm lúc bắt tay), null nếu hết [timeoutMs].
     * Ném IOException khi xe ngắt kết nối. Chỉ gọi từ một luồng; payload còn mã hoá, dùng [unwrapFrame].
     */
    fun nextFrame(timeoutMs: Long): Frame? {
        deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        return try { nextFrame() } catch (e: Fail) {
            if (e.msg == "quá hạn") null else throw java.io.IOException(e.msg)
        }
    }

    /** Giải mã payload của khung nếu có cờ ENCRYPTED. */
    fun unwrapFrame(f: Frame): ByteArray =
        if (f.flags and Frame.FLAG_ENCRYPTED != 0) tls.unwrap(f.payload) else f.payload

    /** Gửi thông điệp [msgId] (2 byte đầu payload) + [body] trên [channel]; tự mã hoá. [flags] mặc định SINGLE. */
    fun send(channel: Int, msgId: Int, body: ByteArray, flags: Int = Frame.FLAG_SINGLE) =
        send(channel, flags, msgId, body)

    /**
     * Nhu [send] nhung chia mang lon (vd IDR > 65535 byte) thanh nhieu manh FIRST/MIDDLE/LAST, moi manh ma hoa rieng.
     * Cung chi goi tu luong vong lap.
     */
    fun sendFragmented(channel: Int, msgId: Int, body: ByteArray, flags: Int = 0) {
        val plain = byteArrayOf((msgId shr 8).toByte(), msgId.toByte()) + body
        val base = if (encrypted) flags or Frame.FLAG_ENCRYPTED else flags
        for (w in buildFragments(channel, base, plain, MAX_FRAGMENT, if (encrypted) tls::wrap else { b -> b })) {
            transport.write(w)
        }
    }

    private fun begin() { deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(stepTimeoutMs) }

    /** Ta GỬI ChannelOpenRequest trên kênh [id] (kèm cờ CONTROL); đầu xe đáp ChannelOpenResponse. */
    private fun openChannel(id: Int) {
        begin()
        send(id, Frame.FLAG_SINGLE or Frame.FLAG_CONTROL, MSG_CHANNEL_OPEN_REQUEST,
            ChannelOpenRequest.newBuilder().setPriority(0).setChannelId(id).build().toByteArray())
        val r = ChannelOpenResponse.parseFrom(await(id, MSG_CHANNEL_OPEN_RESPONSE))
        if (r.status != ChannelOpenResponse.Status.STATUS_OK) throw Fail("xe từ chối mở kênh $id")
    }

    private fun send(channel: Int, flags: Int, id: Int, body: ByteArray) {
        var payload = byteArrayOf((id shr 8).toByte(), id.toByte()) + body
        var f = flags
        if (encrypted) { payload = tls.wrap(payload); f = f or Frame.FLAG_ENCRYPTED }
        transport.write(encodeFrame(Frame(channel, f, payload)))
    }

    /** Chờ tới khi có thông điệp [id] trên [channel]; trả phần thân. Tự trả lời ping; bỏ qua thông điệp khác. */
    private fun await(channel: Int, id: Int): ByteArray {
        while (true) {
            val f = nextFrame()
            val p = unwrapFrame(f)
            if (p.size < 2) continue
            val mid = ((p[0].toInt() and 0xFF) shl 8) or (p[1].toInt() and 0xFF)
            val body = p.copyOfRange(2, p.size)
            if (f.channel == 0 && mid == MSG_PING_REQUEST) {
                val ping = PingRequest.parseFrom(body)
                send(0, Frame.FLAG_SINGLE, MSG_PING_RESPONSE,
                    PingResponse.newBuilder().setTimestamp(ping.timestamp).build().toByteArray())
            } else if (f.channel == channel && mid == id) return body
        }
    }

    private fun nextFrame(): Frame {
        while (ready.isEmpty()) {
            val left = deadline - System.nanoTime()
            if (left <= 0) throw Fail("quá hạn")
            val b = inbox.poll(left, TimeUnit.NANOSECONDS) ?: throw Fail("quá hạn")
            if (b.isEmpty()) throw Fail("xe ngắt kết nối")
            ready.addAll(parser.feed(b))
        }
        return ready.removeFirst()
    }

    private companion object {
        const val MSG_VERSION_REQUEST = 1
        const val MSG_VERSION_RESPONSE = 2
        const val MSG_SSL_HANDSHAKE = 3
        const val MSG_AUTH_COMPLETE = 4
        const val MSG_DISCOVERY_REQUEST = 5
        const val MSG_DISCOVERY_RESPONSE = 6
        const val MSG_CHANNEL_OPEN_REQUEST = 7
        const val MSG_CHANNEL_OPEN_RESPONSE = 8
    }
}
