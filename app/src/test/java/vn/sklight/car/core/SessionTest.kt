package vn.sklight.car.core

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sklight.car.proto.*

private class FakeTransport(private val script: List<ByteArray>) : Transport {
    private val q = LinkedBlockingQueue(script)
    private val closed = CountDownLatch(1)
    val isClosed get() = closed.count == 0L
    val written = ArrayList<ByteArray>()
    override fun read(): ByteArray {
        q.poll()?.let { return it }
        closed.await()
        return ByteArray(0)
    }
    override fun write(b: ByteArray) { synchronized(written) { written += b } }
    override fun close() { closed.countDown() }
}

private class PassTls : TlsLayer {
    private var n = 0
    override fun handshakeStep(incoming: ByteArray): ByteArray? =
        if (n++ == 0) byteArrayOf(1, 2, 3) else null
    override fun handshakeComplete() = n >= 2
    override fun wrap(b: ByteArray) = b
    override fun unwrap(b: ByteArray) = b
}

/** Bước đầu đã trả flight cuối và báo xong: xe không gửi thêm khung TLS nào. */
private class FinalFlightTls : TlsLayer {
    private var done = false
    override fun handshakeStep(incoming: ByteArray): ByteArray? { done = true; return byteArrayOf(9) }
    override fun handshakeComplete() = done
    override fun wrap(b: ByteArray) = b
    override fun unwrap(b: ByteArray) = b
}

private fun msg(ch: Int, flags: Int, id: Int, body: ByteArray = ByteArray(0)): ByteArray =
    encodeFrame(Frame(ch, flags, byteArrayOf((id shr 8).toByte(), id.toByte()) + body))

class SessionTest {
    private val plain = Frame.FLAG_SINGLE
    private val enc = Frame.FLAG_SINGLE or Frame.FLAG_ENCRYPTED
    private val encCtl = enc or Frame.FLAG_CONTROL

    private fun discovery(): ByteArray {
        val video = AVChannel.newBuilder().setStreamType(AVStreamType.AV_STREAM_VIDEO)
            .addVideoConfigs(VideoConfig.newBuilder().setVideoResolution(VideoResolution.VIDEO_1280x720)
                .setVideoFps(VideoFps.VIDEO_FPS_30).setDpi(160))
            .addVideoConfigs(VideoConfig.newBuilder().setVideoResolution(VideoResolution.VIDEO_800x480)
                .setVideoFps(VideoFps.VIDEO_FPS_30).setDpi(140)).build()
        val input = InputChannel.newBuilder()
            .setTouchScreenConfig(TouchScreenConfig.newBuilder().setWidth(1280).setHeight(720)).build()
        return ServiceDiscoveryResponse.newBuilder()
            .addChannels(ChannelDescriptor.newBuilder().setChannelId(3).setAvChannel(video))
            .addChannels(ChannelDescriptor.newBuilder().setChannelId(1).setInputChannel(input))
            .build().toByteArray()
    }

    private fun ok() = ChannelOpenResponse.newBuilder().setStatus(ChannelOpenResponse.Status.STATUS_OK).build().toByteArray()

    @Test
    fun reachesStreamingAndEmitsCarConfig() {
        val ver = VersionResponse.newBuilder().setMajor(1).setMinor(1).setStatus(VersionResponse.Status.MATCH).build().toByteArray()
        val script = listOf(
            msg(0, plain, 2, ver),
            msg(0, plain, 3, byteArrayOf(9)),
            // dồn hai khung trong một lần đọc
            msg(0, enc, 6, discovery()) + msg(3, encCtl, 8, ok()),
            msg(1, encCtl, 8, ok()),
        )
        val t = FakeTransport(script)
        var video: Pair<Int, List<VideoConfig>>? = null
        var touch: Triple<Int, Int, Int>? = null
        var err: Pair<Step, String>? = null
        val end = Session(t, PassTls(), 500).run(
            { ch, cfgs -> video = ch to cfgs },
            { ch, w, h -> touch = Triple(ch, w, h) },
            { s, m -> err = s to m },
        )
        assertEquals(null, err)
        assertEquals(Step.STREAMING, end)
        assertEquals(3, video!!.first)
        assertEquals(2, video!!.second.size)
        assertEquals(Triple(1, 1280, 720), touch)
    }

    @Test
    fun afterStreamingBufferedFramesAndSendAreUsable() {
        val ver = VersionResponse.newBuilder().setMajor(1).setMinor(1).setStatus(VersionResponse.Status.MATCH).build().toByteArray()
        val t = FakeTransport(listOf(
            msg(0, plain, 2, ver), msg(0, plain, 3, byteArrayOf(9)),
            msg(0, enc, 6, discovery()) + msg(3, encCtl, 8, ok()),
            // khung dữ liệu dồn chung lần đọc với phản hồi mở kênh cuối
            msg(1, encCtl, 8, ok()) + msg(3, enc, 0x8001, byteArrayOf(7)),
        ))
        val s = Session(t, PassTls(), 500)
        assertEquals(Step.STREAMING, s.run({ _, _ -> }, { _, _, _ -> }, { _, _ -> }))
        val f = s.nextFrame(200)!!
        assertEquals(3, f.channel)
        assertEquals(listOf<Byte>(0x80.toByte(), 1, 7), s.unwrapFrame(f).toList())
        assertEquals(null, s.nextFrame(50))
        s.send(3, 0x8002, byteArrayOf(5))
        val last = FrameParser().feed(synchronized(t.written) { t.written.last() }).single()
        assertEquals(3, last.channel)
        assertTrue(last.flags and Frame.FLAG_ENCRYPTED != 0) // PassTls không thêm gì; cờ chỉ có khi đã mã hoá
    }

    @Test
    fun finalFlightWithHandshakeCompleteDoesNotWaitForCarFrame() {
        val ver = VersionResponse.newBuilder().setMajor(1).setMinor(1).setStatus(VersionResponse.Status.MATCH).build().toByteArray()
        val t = FakeTransport(listOf(
            msg(0, plain, 2, ver), // không có khung TLS từ xe
            msg(0, enc, 6, discovery()) + msg(3, encCtl, 8, ok()),
            msg(1, encCtl, 8, ok()),
        ))
        val end = Session(t, FinalFlightTls(), 500).run({ _, _ -> }, { _, _, _ -> }, { _, _ -> })
        assertEquals(Step.STREAMING, end)
        val sent = synchronized(t.written) { t.written.toList() }.flatMap { FrameParser().feed(it) }
        assertTrue(sent.any { it.channel == 0 && it.payload.toList() == listOf<Byte>(0, 3, 9) })
    }

    @Test
    fun discoveryTimeoutReportsErrorAndStops() {
        val ver = VersionResponse.newBuilder().setMajor(1).setMinor(1).setStatus(VersionResponse.Status.MATCH).build().toByteArray()
        val t = FakeTransport(listOf(msg(0, plain, 2, ver), msg(0, plain, 3, byteArrayOf(9))))
        var err: Pair<Step, String>? = null
        var video = false
        val t0 = System.currentTimeMillis()
        val end = Session(t, PassTls(), 200).run({ _, _ -> video = true }, { _, _, _ -> }, { s, m -> err = s to m })
        assertNotNull(err)
        assertEquals(Step.DISCOVERY, err!!.first)
        assertEquals("quá hạn", err!!.second)
        assertEquals(Step.DISCOVERY, end)
        assertTrue(!video)
        assertTrue(t.isClosed)
        assertTrue(System.currentTimeMillis() - t0 < 2000)
    }
}
