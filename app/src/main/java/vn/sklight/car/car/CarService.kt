package vn.sklight.car.car

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.MotionEvent
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.google.protobuf.InvalidProtocolBufferException
import vn.sklight.car.BuildConfig
import vn.sklight.car.core.*
import vn.sklight.car.proto.AVChannelSetupRequest
import vn.sklight.car.proto.AVChannelStartIndication
import vn.sklight.car.proto.InputEventIndication
import vn.sklight.car.proto.MediaCodecType
import vn.sklight.car.proto.PingRequest
import vn.sklight.car.proto.PingResponse
import vn.sklight.car.proto.TouchAction

/**
 * Dich vu nen truoc dieu phoi mot phien chieu: Session + VideoSink + CarPresentation + vong chay + wake lock.
 * Chi Android; kiem o Task 9. Khong dung MediaProjection (man hinh ao tao bang DisplayManager).
 *
 * Luong: moi phien co MOT luong "car-session"; moi loi goi Session.nextFrame/send/unwrapFrame deu tu luong do.
 * Dung phien tu luong khac (rut cap, phien moi) chi dat co + dong transport; luong phien tu don dep trong [Run.teardown].
 */
class CarService : Service() {
    private val lock = Any()
    private var current: Run? = null
    private val main = Handler(Looper.getMainLooper())

    private val detachReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            SessionLog.step("rut cap USB")
            synchronized(lock) { current }?.requestStop("rut cap USB")
        }
    }

    override fun onCreate() {
        super.onCreate()
        val f = IntentFilter(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(detachReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(detachReceiver, f)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        val acc: UsbAccessory? = intent?.let {
            if (Build.VERSION.SDK_INT >= 33) it.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
            else @Suppress("DEPRECATION") it.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)
        }
        val bench = BuildConfig.BENCH && intent?.getBooleanExtra(EXTRA_BENCH, false) == true
        if (acc == null && !bench) {
            // Intent thieu phu kien: dang co phien song thi giu nguyen, khong thi moi tat dich vu.
            if (synchronized(lock) { current } == null) stopSelf()
            return START_NOT_STICKY
        }
        synchronized(lock) {
            val old = current
            old?.requestStop("phien moi thay the")
            val run = Run(acc, if (bench) intent?.getStringExtra(EXTRA_BENCH_HOST) else null, bench, old)
            current = run
            run.thread.start()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { unregisterReceiver(detachReceiver) }
        synchronized(lock) { current }?.requestStop("dich vu dung")
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Chiếu màn hình lên xe", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("SK CarPlay")
            .setContentText("Đang kết nối với xe")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else startForeground(NOTIF_ID, n)
    }

    private fun loadRules(): HeadUnitRules = try {
        HeadUnitRules.parse(assets.open("head_units.json").bufferedReader().use { it.readText() })
    } catch (e: Throwable) {
        SessionLog.step("khong doc duoc head_units.json (${e.message}); dung luat rong")
        HeadUnitRules(emptyList())
    }

    /** Mot phien tu luc nhan phu kien toi luc don dep. */
    private inner class Run(
        private val accessory: UsbAccessory?,
        private val benchHost: String?,
        private val bench: Boolean,
        private var previous: Run?,
    ) : Runnable {
        val thread = Thread(this, "car-session")
        private val stopRequested = AtomicBoolean(false)
        private val tornDown = AtomicBoolean(false)
        @Volatile private var transport: Transport? = null
        @Volatile private var reason = "ket thuc"

        private var sink: VideoSink? = null
        @Volatile private var presentation: CarPresentation? = null
        private var wake: PowerManager.WakeLock? = null
        private var scope: CoroutineScope? = null
        private val queue = LinkedBlockingQueue<EncodedFrame>(30)
        @Volatile private var waitIdr = true

        fun requestStop(why: String) {
            if (stopRequested.compareAndSet(false, true)) reason = why
            transport?.close() // danh thuc luong dang chan o read/handshake
        }

        override fun run() {
            previous?.thread?.let { runCatching { it.join(3000) } }
            previous = null // khong giu day tham chieu cac phien cu
            SessionLog.begin()
            if (bench) SessionLog.step("ban thu ban: TCP ${benchHost?.takeIf { it.isNotBlank() } ?: "nghe cong ${BENCH_PORT}"}")
            else SessionLog.step("nhan phu kien ${accessory?.manufacturer}/${accessory?.model}")
            try {
                stream()
            } catch (e: Throwable) {
                SessionLog.error("RUN", e.message ?: e.javaClass.simpleName)
                reason = "loi: ${e.message}"
            } finally {
                teardown()
            }
        }

        private fun stream() {
            // Certs.ensure/load chan mang: chay o luong phien, khong phai luong chinh.
            if (!Certs.ensure(this@CarService)) {
                SessionLog.error("CERT", "chua co chung chi hop le; mo ung dung de tai chung chi")
                return
            }
            val km = Certs.load(this@CarService) ?: run {
                SessionLog.error("CERT", "chung chi hong hoac sai mat khau")
                return
            }
            val rules = loadRules()
            val usb: Transport = if (bench) {
                try { BenchTransports.open(benchHost) } catch (e: IOException) {
                    SessionLog.error("TCP", e.message ?: "khong noi duoc"); return
                } ?: run { SessionLog.error("TCP", "ban nay khong co duong TCP"); return }
            } else {
                accessory?.let { UsbTransport.open(getSystemService(UsbManager::class.java), it) } ?: run {
                    SessionLog.error("USB", "khong mo duoc phu kien"); return
                }
            }
            transport = usb
            if (stopRequested.get()) return

            // DHU noi qua adb-forward co the lau hon 10s moi gui VersionRequest -> noi thoi gian cho o ban thu ban.
            val session = Session(usb, RealTls(km), if (bench) 45_000 else 10_000)
            var cfg: VideoCfg? = null
            var hu = HeadUnit("", "")
            var videoCh = -1
            var touchCh = -1
            var touchW = 0
            var touchH = 0
            val end = session.run(
                onVideoConfig = { ch, offered ->
                    videoCh = ch
                    cfg = pickVideoConfig(offered.mapNotNull { it.toVideoCfg() }, hu)
                    SessionLog.step("chon hinh ${cfg}")
                },
                onTouchChannel = { ch, w, h -> touchCh = ch; touchW = w; touchH = h },
                onError = { step, msg -> SessionLog.error(step.name, msg); reason = "bat tay $step: $msg" },
                onHeadUnit = { make, model ->
                    hu = rules.resolve(make, model)
                    SessionLog.step("dau xe $make / $model -> $hu")
                },
            )
            if (end != Step.STREAMING) return
            SessionLog.step("STREAMING")
            val c = cfg ?: return

            // Giu CPU khi khoa man hinh dien thoai; nha trong teardown.
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sk:car").apply { acquire(WAKE_MAX_MS) }

            val s = VideoSink(c).also { sink = it }
            s.start(this@CarService)
            val sc = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scope = it }
            sc.launch {
                s.encodedFrames().collect { ef ->
                    if (!queue.offer(ef)) { // luong gui cham: bo het, doi IDR moi
                        queue.clear(); waitIdr = true; s.requestKeyFrame()
                    }
                }
            }
            showPresentation(s, c)
            loop(session, s, c, videoCh, touchCh, touchW, touchH)
        }

        private fun showPresentation(s: VideoSink, c: VideoCfg) {
            val display = s.virtualDisplay ?: throw IllegalStateException("khong co man hinh ao")
            val done = CountDownLatch(1)
            var err: Throwable? = null
            main.post {
                try {
                    // Runnable tre sau khi da teardown khong duoc hien Presentation (khong ai dismiss nua).
                    if (stopRequested.get() || tornDown.get()) return@post
                    presentation = CarPresentation(this@CarService, display, c).also { it.show() }
                } catch (t: Throwable) { err = t } finally { done.countDown() }
            }
            if (!done.await(5, TimeUnit.SECONDS)) throw IllegalStateException("man hinh ao khong len")
            err?.let { throw it }
        }

        /** Vong chay: MOT luong. Doc khung (tra loi ping, chu y kenh hinh/cham) roi day khung hinh da ma hoa ra. */
        private fun loop(session: Session, s: VideoSink, c: VideoCfg, videoCh: Int, touchCh: Int, tw: Int, th: Int) {
            var started = false
            // Chieu CHUAN (da kiem voi DHU that): dien thoai CHU DONG thiet lap kenh hinh.
            // Gui AVChannelSetupRequest(H264) -> doi AVChannelSetupResponse -> gui AVChannelStartIndication -> day media.
            session.send(videoCh, MSG_AV_SETUP_REQUEST,
                AVChannelSetupRequest.newBuilder().setMediaCodecType(MediaCodecType.MEDIA_CODEC_VIDEO_H264).build().toByteArray())
            SessionLog.step("gui AVChannelSetupRequest(H264)")
            try {
                while (!stopRequested.get()) {
                    val f = session.nextFrame(if (queue.isEmpty()) 20 else 1)
                    if (f != null) {
                        val m = splitMessage(session.unwrapFrame(f))
                        if (m != null) try { when {
                            isPingRequest(f.channel, m.id) -> {
                                val ts = PingRequest.parseFrom(m.body).timestamp
                                session.send(0, MSG_PING_RESPONSE, PingResponse.newBuilder().setTimestamp(ts).build().toByteArray())
                            }
                            f.channel == 0 && m.id == MSG_SHUTDOWN_REQUEST -> {
                                session.send(0, MSG_SHUTDOWN_RESPONSE, ByteArray(0))
                                requestStop("xe yeu cau ngat"); break
                            }
                            f.channel == videoCh -> when (m.id) {
                                MSG_AV_SETUP_RESPONSE -> {
                                    // Xe chap nhan thiet lap -> bao bat dau, roi day hinh.
                                    session.send(videoCh, MSG_AV_START_INDICATION,
                                        AVChannelStartIndication.newBuilder().setSession(1).setConfig(0).build().toByteArray())
                                    started = true; waitIdr = true
                                    s.requestKeyFrame()
                                    SessionLog.step("xe nhan thiet lap hinh -> bat dau day hinh")
                                }
                                MSG_VIDEO_FOCUS_INDICATION -> SessionLog.step("xe cap video focus")
                                MSG_AV_MEDIA_ACK -> {} // dieu tiet luong: bo qua
                            }
                            f.channel == touchCh -> when (m.id) {
                                MSG_INPUT_BINDING_REQUEST -> session.send(touchCh, MSG_INPUT_BINDING_RESPONSE, byteArrayOf(0x08, 0x00))
                                MSG_INPUT_EVENT -> onTouch(InputEventIndication.parseFrom(m.body), tw, th, c)
                            }
                        } } catch (e: InvalidProtocolBufferException) { // tin meo: bo qua, khong giet phien
                            SessionLog.step("bo tin meo ch=${f.channel} id=0x${m.id.toString(16)}: ${e.message}")
                        }
                    }
                    // Day khung hinh da ma hoa. SPS/PPS gan vao dau moi IDR (Annex-B inline), khong gui rieng.
                    while (true) {
                        val ef = queue.poll() ?: break
                        if (!started) continue
                        if (ef.config) continue // da lay qua s.configFrame; khong gui rieng
                        val payload: ByteArray
                        if (ef.keyFrame) {
                            waitIdr = false
                            val cfgBytes = s.configFrame?.data
                            payload = if (cfgBytes != null) cfgBytes + ef.data else ef.data
                        } else {
                            if (waitIdr) continue
                            payload = ef.data
                        }
                        session.sendFragmented(videoCh, MSG_MEDIA_DATA, mediaDataBody(ef.ptsUs, payload))
                    }
                }
            } catch (e: IOException) { // diem danh dau mat ket noi chi ban mot lan; dung vong tai day
                if (!stopRequested.get()) reason = "mat ket noi: ${e.message}"
                SessionLog.step("vong chay dung: ${e.message}")
            }
        }

        private fun onTouch(ev: InputEventIndication, tw: Int, th: Int, c: VideoCfg) {
            val te = ev.touchEvent
            val p = te.pointersList.firstOrNull() ?: return
            val action = when (te.action) {
                TouchAction.ACTION_DOWN -> MotionEvent.ACTION_DOWN
                TouchAction.ACTION_UP -> MotionEvent.ACTION_UP
                TouchAction.ACTION_MOVE -> MotionEvent.ACTION_MOVE
                else -> return // bo qua POINTER_* (da cham) va khong xac dinh
            }
            val pt = mapTouch(TouchPoint(p.x.toFloat(), p.y.toFloat()), tw, th, c)
            main.post { presentation?.dispatchTouch(pt.x, pt.y, action) }
        }

        /** Don dep mot lan duy nhat (idempotent). */
        private fun teardown() {
            if (!tornDown.compareAndSet(false, true)) return
            SessionLog.step("don dep: $reason")
            runCatching { scope?.cancel() }
            presentation?.let { p ->
                val done = CountDownLatch(1)
                main.post { runCatching { p.dismiss() }; done.countDown() }
                runCatching { done.await(2, TimeUnit.SECONDS) }
            }
            presentation = null
            runCatching { sink?.stop() }
            runCatching { wake?.takeIf { it.isHeld }?.release() }
            wake = null
            runCatching { transport?.close() }
            synchronized(lock) {
                if (current === this) { // phien moi da thay thi khong tat dich vu
                    current = null
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    stopSelf()
                }
            }
        }
    }

    companion object {
        /** Chi co tac dung o ban `bench`. */
        const val EXTRA_BENCH = "vn.sklight.car.BENCH"
        const val EXTRA_BENCH_HOST = "vn.sklight.car.BENCH_HOST"
        const val BENCH_PORT = 5277
        private const val CHANNEL = "sk_car"
        private const val NOTIF_ID = 1001
        private const val WAKE_MAX_MS = 6 * 3600_000L

        // Ma thong diep AAP. Kenh dieu khien (shutdown) rieng; cac ma kenh AV xem core/AapMedia.kt.
        private const val MSG_SHUTDOWN_REQUEST = 0x0F
        private const val MSG_SHUTDOWN_RESPONSE = 0x10
        // Chieu dien-thoai-chu-dong (da kiem voi DHU): gui SETUP_REQUEST/START_INDICATION/MEDIA; nhan SETUP_RESPONSE/FOCUS/ACK.
        private const val MSG_MEDIA_DATA = MSG_AV_MEDIA_WITH_TIMESTAMP   // 0x0000: 8 byte moc gio + H.264
        private const val MSG_AV_SETUP_REQUEST = vn.sklight.car.core.MSG_AV_SETUP_REQUEST   // 0x8000
        private const val MSG_AV_START_INDICATION = vn.sklight.car.core.MSG_AV_START_INDICATION // 0x8001
        private const val MSG_AV_SETUP_RESPONSE = vn.sklight.car.core.MSG_AV_SETUP_RESPONSE // 0x8003
        private const val MSG_AV_MEDIA_ACK = vn.sklight.car.core.MSG_AV_MEDIA_ACK           // 0x8004
        private const val MSG_VIDEO_FOCUS_INDICATION = MSG_AV_VIDEO_FOCUS_INDICATION        // 0x8008
        private const val MSG_INPUT_EVENT = MSG_INPUT_EVENT_INDICATION   // 0x8001 (kenh input)
        private const val MSG_INPUT_BINDING_REQUEST = vn.sklight.car.core.MSG_INPUT_BINDING_REQUEST   // 0x8002
        private const val MSG_INPUT_BINDING_RESPONSE = vn.sklight.car.core.MSG_INPUT_BINDING_RESPONSE // 0x8003
    }
}
