package vn.sklight.car.car

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.view.Display
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import vn.sklight.car.core.VideoCfg

/** Mot buffer H.264 da ma hoa: [data] la Annex-B; [config] la SPS/PPS; [keyFrame] la IDR. */
class EncodedFrame(val data: ByteArray, val ptsUs: Long, val config: Boolean, val keyFrame: Boolean)

/**
 * Dung mot lan: sau [stop] khong start lai duoc, tao VideoSink moi.
 * Callback MediaCodec chay tren luong mac dinh cua codec (du cho viec chi copy byte + trySend).
 * Man hinh ao + bo ma hoa H.264 theo [cfg]. Chi Android (khong test duoc tren JVM; kiem o Task 9).
 * Luong dung: [start] -> doc [frames]/[encodedFrames] -> [stop]. [stop] dung ma hoa va huy man hinh ao, goi lai nhieu lan an toan.
 * Buffer cau hinh (SPS/PPS) duoc phat truoc tien va co `config = true`; xe can no truoc khung hinh dau.
 */
class VideoSink(private val cfg: VideoCfg) {
    private var codec: MediaCodec? = null
    private var display: VirtualDisplay? = null
    private val out = Channel<EncodedFrame>(capacity = 8, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    @Volatile private var stopped = false

    /** Khung da ma hoa (kem co config/keyframe/pts). */
    fun encodedFrames(): Flow<EncodedFrame> = out.receiveAsFlow()

    /** Chi cac byte da ma hoa, theo thu tu phat. */
    fun frames(): Flow<ByteArray> = kotlinx.coroutines.flow.flow { encodedFrames().collect { emit(it.data) } }

    /**
     * Frame config (SPS/PPS) moi nhat, KHONG bao gio roi (khac [encodedFrames] co the roi frame cu).
     * Task 8: gui lai truoc moi IDR / khi consumer vao muon. null neu codec chua phat config.
     */
    @Volatile var configFrame: EncodedFrame? = null
        private set

    /** Doi tuong [Display] cua man hinh ao (khong phai id), dung cho Presentation; chi hop le sau [start]. */
    val virtualDisplay: Display? get() = display?.display

    @Synchronized
    fun start(ctx: Context) {
        check(codec == null) { "VideoSink da chay" }
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var surface: android.view.Surface? = null
        try {
            val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, cfg.width, cfg.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, encoderBitrate(cfg))
                setInteger(MediaFormat.KEY_FRAME_RATE, cfg.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                // Man hinh tinh khong sinh khung moi: lap lai khung cuoi de xe khong bi den.
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L / cfg.fps)
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
            }
            c.setCallback(object : MediaCodec.Callback() {
                override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {}
                override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                    try {
                        if (info.size > 0 && !stopped) {
                            val buf = codec.getOutputBuffer(index)!!
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            val bytes = ByteArray(info.size).also { buf.get(it) }
                            val ef = EncodedFrame(
                                bytes, info.presentationTimeUs,
                                config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0,
                                keyFrame = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0,
                            )
                            if (ef.config) configFrame = ef
                            out.trySend(ef)
                        }
                        codec.releaseOutputBuffer(index, false)
                    } catch (_: IllegalStateException) { /* codec da dung */ }
                }
                override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) { out.close(e) }
                override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {}
            })
            c.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = c.createInputSurface()
            c.start()
            codec = c
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            display = dm.createVirtualDisplay(
                "SKCar", cfg.width, cfg.height, cfg.dpi, surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
            )
        } catch (e: Throwable) {
            runCatching { display?.release() }
            display = null
            codec = null
            runCatching { surface?.release() }
            runCatching { c.stop() }
            runCatching { c.release() }
            throw e
        }
    }

    /** Xin khung IDR ngay (vi du xe gui yeu cau lai hinh). */
    fun requestKeyFrame() {
        try { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
        catch (_: IllegalStateException) {}
    }

    @Synchronized
    fun stop() {
        stopped = true
        runCatching { display?.release() }
        display = null
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        out.close()
    }
}
