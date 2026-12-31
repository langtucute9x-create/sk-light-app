package vn.sklight.app

import android.content.Context
import android.view.Choreographer
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.android.UiHelper
import com.google.android.filament.utils.Manipulator
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 1.4.241 — xe 3D ở trang "Trạng thái xe trực tiếp" (Google Filament).
 * Mô hình: assets/car3d.glb = Khronos "Car Concept" (CC BY 4.0, xem car3d-LICENSE.txt). Xe 2 cửa: cửa sau không vẽ được, chỉ có đèn báo.
 * Trục trong mô hình: x ngang (trái = +x), y dọc (đầu xe = -y), z lên. Cửa quay quanh z tại bản lề, cốp sau quay quanh x.
 */
class Car3D(ctx: Context) {
    companion object { init { Utils.init() } }

    val textureView = TextureView(ctx).apply { isOpaque = false }
    private val engine = Engine.create()
    private val ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply { isOpaque = false }
    private val manip = Manipulator.Builder().targetPosition(0f, -0.04f, -4f).orbitHomePosition(1.8f, 0.85f, -2.0f).viewport(800, 500).build(Manipulator.Mode.ORBIT)
    private val viewer = ModelViewer(textureView, engine, ui, manip)
    private val tm = engine.transformManager

    private class Part(val inst: Int, val base: FloatArray)
    private fun part(name: String): Part? {
        val e = viewer.asset?.getFirstEntityByName(name) ?: 0
        if (e == 0) return null
        val i = tm.getInstance(e); if (i == 0) return null
        return Part(i, tm.getTransform(i, FloatArray(16)))
    }
    private var doorL: Part? = null; private var doorR: Part? = null; private var hatch: Part? = null
    private var wheels: List<Part> = emptyList()
    private var mHead: MaterialInstance? = null; private var mBrake: MaterialInstance? = null; private var mSig: MaterialInstance? = null
    // 1.4.243 — quầng sáng hắt xuống mặt đường (thêm vào car3d.glb bằng công cụ, vật liệu không nhận sáng, mờ dần ra mép): dải đèn của xe mẫu quá mảnh,
    // còn đèn phanh / đèn lùi nằm sau đuôi nên nhìn từ phía trước không thấy. Trong tệp các nút này để tỉ lệ 0 (khung bao xe không đổi), ở đây đặt lại vị trí thật.
    private class Fx(val name: String, val ox: Float, val oz: Float, val r: Float, val g: Float, val b: Float) { var inst = 0; var mi: MaterialInstance? = null; var a = 0f; var shown = -1f; var sz = 1f; var szShown = -1f }
    private val fxHead = Fx("FxHead", 0f, 2.2f, 0.82f, 0.92f, 1f); private val fxBrake = Fx("FxBrake", 0f, -1.9f, 1f, 0.06f, 0.04f); private val fxRev = Fx("FxRev", 0f, -1.9f, 1f, 1f, 1f)
    private val fxSigL = Fx("FxSigL", 0f, 0f, 1f, 0.58f, 0.04f); private val fxSigR = Fx("FxSigR", 0f, 0f, 1f, 0.58f, 0.04f)
    private val fxAll = listOf(fxHead, fxBrake, fxRev, fxSigL, fxSigR)

    // trạng thái muốn hiện (trang gán mỗi lần vẽ lại)
    @Volatile var tDoorL = false; @Volatile var tDoorR = false; @Volatile var tHatch = false
    @Volatile var head = 0          // 0 tắt, 1 cos / vị trí, 2 pha
    @Volatile var brake = false; @Volatile var signal = false; @Volatile var sigL = false; @Volatile var sigR = false; @Volatile var speed = 0; @Volatile var reverse = false
    private var aL = 0f; private var aR = 0f; private var aH = 0f; private var spin = 0f; private var last = 0L
    private var running = false
    /** Máy RAM dưới 9 GB hoặc từ 4 nhân trở xuống (Android box): tắt quầng sáng, khử răng cưa nhiều mẫu, bóng đổ, và không quay bánh xe (để lúc xe chạy không phải vẽ 3D liên tục). Khúc xạ kính phải giữ, tắt thì kính thành mảng trắng đục. */
    var lite = false; private set
    /** Gọi một lần khi máy vẽ giao diện quá chậm trong lúc xe 3D đang chạy, để trang chuyển về hình 2D. */
    var onSlow: (() -> Unit)? = null
    private var busyUntil = 0L; private var lastDraw = 0L; private var sig = 0; private var t0 = 0L
    private var slowN = 0; private var slowSum = 0L; private var prevT = 0L
    @Volatile private var kick = true

    init {
        viewer.scene.skybox = null
        viewer.view.blendMode = View.BlendMode.TRANSLUCENT
        viewer.renderer.clearOptions = Renderer.ClearOptions().apply { clear = true }
        lite = car3dWeak(ctx)
        val vw = viewer.view
        vw.bloomOptions = vw.bloomOptions.apply { enabled = !lite; strength = 0.22f }
        // 1.4.274: nền trong suốt quanh xe bị nhiễu hạt (OPPO, Adreno 830, Android 17), đo bằng cách vẽ thử trên chính máy đó:
        // rải hạt (dithering) chấm hạt lên chỗ trong suốt; khử răng cưa FXAA và tự hạ độ phân giải vẽ qua một ảnh trung gian, ảnh đó lúc mới mở còn rác của lần trước.
        // Máy mạnh ghi thẳng ra màn hình (đã có khử răng cưa nhiều mẫu nên không cần FXAA). Máy yếu vẫn tự hạ độ phân giải cho khỏi giật.
        vw.dithering = View.Dithering.NONE
        if (!lite) vw.antiAliasing = View.AntiAliasing.NONE
        vw.dynamicResolutionOptions = vw.dynamicResolutionOptions.apply { enabled = lite; minScale = 0.5f; maxScale = 1f; quality = View.QualityLevel.LOW }
        if (lite) {
            vw.renderQuality = vw.renderQuality.apply { hdrColorBuffer = View.QualityLevel.LOW }
            vw.multiSampleAntiAliasingOptions = vw.multiSampleAntiAliasingOptions.apply { enabled = false }
            vw.ambientOcclusionOptions = vw.ambientOcclusionOptions.apply { enabled = false }
            vw.setShadowingEnabled(false)
        }
        viewer.cameraFocalLength = 34f
        viewer.scene.indirectLight = studioLight()
        val bytes = ctx.assets.open("car3d.glb").use { it.readBytes() }
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()); buf.put(bytes); buf.rewind()
        viewer.loadModelGlb(buf)
        viewer.transformToUnitCube()
        doorL = part("BodyDoorLColor1"); doorR = part("BodyDoorRColor1"); hatch = part("BodyRearPanelsColor1")
        wheels = listOfNotNull(part("WheelFrontL"), part("WheelFrontR"), part("WheelRearL"), part("WheelRearR"))
        part("License Plate")?.let { tm.setTransform(it.inst, FloatArray(16).also { m -> m[15] = 1f }) }   // logo Khronos không nằm trong giấy phép
        viewer.asset?.root?.let { e -> val i = tm.getInstance(e); if (i != 0) root = Part(i, tm.getTransform(i, FloatArray(16))) }
        viewer.asset?.instance?.materialInstances?.forEach { mi ->
            when (mi.name) { "Headlight" -> mHead = mi; "Brakelight" -> mBrake = mi; "Signallight" -> mSig = mi }
            fxAll.firstOrNull { it.name == mi.name }?.mi = mi
        }
        for (f in fxAll) { val e = viewer.asset?.getFirstEntityByName(f.name) ?: 0; if (e != 0) f.inst = tm.getInstance(e) }
    }

    /**
     * Ánh sáng phòng chụp tự vẽ (không cần tệp môi trường): trần sáng, hai dải đèn ngang, sàn tối, để sơn xe có phản chiếu.
     * 1.4.242: trên máy yếu (Android box) thân xe hiện thành nhiễu màu. Bản trước dùng ảnh RGBA16F rồi nhờ máy tự tạo các mức thu nhỏ (generateMipmaps);
     * chip đồ hoạ đời thấp không tạo được mức thu nhỏ cho định dạng đó nên các mức ấy là rác, mà sơn xe lại đọc đúng các mức ấy.
     * Giờ tự tính mọi mức trên CPU và dùng định dạng R11F_G11F_B10F (định dạng Filament vẫn dùng cho ánh sáng môi trường, mọi máy OpenGL ES 3.0 đều đọc được).
     */
    // Nạp từng mức bằng hàm nạp cả 6 mặt một lần: hàm nạp từng mặt (setImage có vùng) của Filament 1.56 tính sai kích thước từ mức 1 trở đi và làm thoát app (gặp trên điện thoại 19/12).
    private fun studioLight(): IndirectLight {
        val n0 = 64; val levels = 7
        val tex = Texture.Builder().width(n0).height(n0).levels(levels).sampler(Texture.Sampler.SAMPLER_CUBEMAP).format(Texture.InternalFormat.R11F_G11F_B10F).build(engine)
        // mức 0 của 6 mặt: tính theo hướng nhìn
        var cur = Array(6) { face ->
            FloatArray(n0 * n0).also { a ->
                for (j in 0 until n0) for (i in 0 until n0) {
                    val u = (i + 0.5f) / n0 * 2 - 1; val v = (j + 0.5f) / n0 * 2 - 1
                    val (x, y, z) = when (face) {
                        0 -> Triple(1f, -v, -u); 1 -> Triple(-1f, -v, u); 2 -> Triple(u, 1f, v)
                        3 -> Triple(u, -1f, -v); 4 -> Triple(u, -v, 1f); else -> Triple(-u, -v, -1f)
                    }
                    val l = sqrt(x * x + y * y + z * z); val dy = y / l; val dx = x / l
                    var c = 0.10f + 0.25f * (dy + 1f) * 0.5f
                    if (dy > 0.80f) c = 7f                                              // trần đèn
                    else if (dy in 0.18f..0.36f && (dx > 0.35f || dx < -0.35f)) c = 3.2f  // hai dải đèn bên
                    else if (dy < -0.15f) c = 0.03f
                    a[j * n0 + i] = c
                }
            }
        }
        var n = n0
        for (lv in 0 until levels) {
            val faceBytes = n * n * 12
            val b = ByteBuffer.allocateDirect(faceBytes * 6).order(ByteOrder.nativeOrder()); val fb = b.asFloatBuffer()
            for (face in 0 until 6) for (k in 0 until n * n) { val c = cur[face][k]; fb.put(c * 0.95f); fb.put(c); fb.put(c * 1.08f) }
            tex.setImage(engine, lv, Texture.PixelBufferDescriptor(b, Texture.Format.RGB, Texture.Type.FLOAT), IntArray(6) { it * faceBytes })
            if (n == 1) break
            // mức kế: trung bình 2 x 2 của mức trước
            val h = n / 2; val m = n
            cur = Array(6) { face -> val src = cur[face]; FloatArray(h * h) { q -> val jj = q / h; val ii = q % h
                (src[2 * jj * m + 2 * ii] + src[2 * jj * m + 2 * ii + 1] + src[(2 * jj + 1) * m + 2 * ii] + src[(2 * jj + 1) * m + 2 * ii + 1]) * 0.25f } }
            n = h
        }
        return IndirectLight.Builder().reflections(tex).irradiance(1, floatArrayOf(0.55f, 0.6f, 0.7f)).intensity(26000f).build(engine)
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            if (!running) return
            Choreographer.getInstance().postFrameCallback(this)
            if (!textureView.isAttachedToWindow) return
            if (t0 == 0L) t0 = t
            // chỉ vẽ lại khi có thay đổi: trạng thái đổi, cửa/cốp đang chuyển động, bánh đang quay, đang xoay xe
            val now = (if (tDoorL) 1 else 0) or (if (tDoorR) 2 else 0) or (if (tHatch) 4 else 0) or (head shl 3) or (if (brake) 32 else 0) or
                (if (signal) 64 else 0) or (if (reverse) 128 else 0) or (if (sigL) 256 else 0) or (if (sigR) 512 else 0) or (yaw.toRawBits() * 31)
            val moving = (speed > 0 && !lite) || kotlin.math.abs(aL - (if (tDoorL) 1f else 0f)) > 0.003f || kotlin.math.abs(aR - (if (tDoorR) 1f else 0f)) > 0.003f ||
                kotlin.math.abs(aH - (if (tHatch) 1f else 0f)) > 0.003f || fxBusy
            if (now != sig || moving || kick || t - t0 < 4_000_000_000L) { sig = now; kick = false; busyUntil = t + 500_000_000L }
            if (t > busyUntil) { last = 0L; prevT = 0L; return }
            // máy vẽ giao diện trung bình dưới 15 khung/giây suốt 90 khung liền thì báo để trang về hình 2D
            if (prevT != 0L && t - t0 > 5_000_000_000L) {
                slowSum += t - prevT; slowN++
                if (slowN >= 90) { if (slowSum / slowN > 66_000_000L) { onSlow?.invoke(); onSlow = null }; slowN = 0; slowSum = 0L }
            }
            prevT = t
            if (t - lastDraw < 30_000_000L) return      // tối đa khoảng 30 khung/giây
            lastDraw = t
            val dt = if (last == 0L) 0f else min(0.1f, (t - last) / 1e9f); last = t
            step(dt)
            viewer.render(t)
        }
    }
    /** Phóng to xe khi khung hiển thị rộng ngang (màn hình ngang), 1 = như màn dọc. */
    fun zoom(z: Float) { if (kotlin.math.abs(z - zoomNow) < 0.02f) return; zoomNow = z; viewer.cameraFocalLength = 34f * z; kick = true }
    private var zoomNow = 1f

    /** Màu sơn có sẵn trong mô hình: 0 đỏ, 1 trắng ngọc, 2 xám than. */
    fun paint(i: Int) { kick = true; try { viewer.asset?.instance?.applyMaterialVariant(i) } catch (_: Throwable) {} }

    /** Góc xoay xe quanh trục đứng (rad), trang đổi khi người dùng vuốt ngang trên xe. */
    @Volatile var yaw = 0f
    private var root: Part? = null

    fun start() { if (running) return; running = true; last = 0L; t0 = 0L; kick = true; Choreographer.getInstance().postFrameCallback(frame) }
    /** ModelViewer tự hủy engine khi TextureView rời cửa sổ; ở đây chỉ dừng vòng vẽ. */
    fun stop() { running = false; Choreographer.getInstance().removeFrameCallback(frame) }

    private fun step(dt: Float) {
        fun go(a: Float, on: Boolean) = a + ((if (on) 1f else 0f) - a) * min(1f, dt * 3.5f)
        root?.let { tm.setTransform(it.inst, mul(it.base, rotY(yaw))) }
        aL = go(aL, tDoorL); aR = go(aR, tDoorR); aH = go(aH, tHatch)
        doorL?.let { tm.setTransform(it.inst, mul(it.base, rotZ(-1.05f * aL))) }
        doorR?.let { tm.setTransform(it.inst, mul(it.base, rotZ(1.05f * aR))) }
        hatch?.let { tm.setTransform(it.inst, mul(it.base, rotX(-0.62f * aH))) }
        if (!lite) spin = (spin + (if (reverse) -1f else 1f) * speed / 3.6f / 0.34f * dt) % 6.2831855f
        val rw = rotX(-spin)
        for (w in wheels) tm.setTransform(w.inst, mul(w.base, rw))
        glow(mHead, when (head) { 2 -> 9f; 1 -> 4f; else -> 0f }, 1f, 1f, 1f)
        glow(mBrake, if (brake) 9f else if (head > 0) 1.2f else 0f, 1f, 0.03f, 0.03f)
        glow(mSig, if (signal) 9f else 0f, 1f, 0.55f, 0.02f)
        // quầng sáng: đèn cos ngắn, đèn pha dài và sáng hơn; đèn hậu đỏ nhạt khi bật đèn, đỏ đậm khi phanh; trắng sau đuôi khi lùi; cam bên rẽ
        fun ease(f: Fx, to: Float, toSz: Float = 1f, fast: Boolean = false) { val k = min(1f, dt * (if (fast) 14f else 6f)); f.a += (to - f.a) * k; f.sz += (toSz - f.sz) * k
            if (kotlin.math.abs(to - f.a) < 0.004f) f.a = to; if (kotlin.math.abs(toSz - f.sz) < 0.004f) f.sz = toSz }
        ease(fxHead, when (head) { 2 -> 1f; 1 -> 0.62f; else -> 0f }, if (head == 2) 1.5f else 1f)
        ease(fxBrake, if (brake) 1f else if (head > 0) 0.22f else 0f)
        ease(fxRev, if (reverse) 0.9f else 0f)
        ease(fxSigL, if (sigL) 1f else 0f, fast = true); ease(fxSigR, if (sigR) 1f else 0f, fast = true)
        var busy = false
        for (f in fxAll) {
            if (f.inst != 0 && f.sz != f.szShown) { f.szShown = f.sz; tm.setTransform(f.inst, floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, f.sz, 0f, f.ox, 0f, f.oz, 1f)); busy = true }
            if (f.a != f.shown) { f.shown = f.a; busy = true; try { f.mi?.let { if (it.material.hasParameter("baseColorFactor")) it.setParameter("baseColorFactor", f.r, f.g, f.b, f.a) } } catch (_: Throwable) {} }
        }
        fxBusy = busy
    }
    private var fxBusy = false

    private fun glow(mi: MaterialInstance?, k: Float, r: Float, g: Float, b: Float) {
        mi ?: return
        try {
            if (mi.material.hasParameter("emissiveStrength")) { mi.setParameter("emissiveStrength", k); if (mi.material.hasParameter("emissiveFactor")) mi.setParameter("emissiveFactor", r, g, b) }
            else if (mi.material.hasParameter("emissiveFactor")) mi.setParameter("emissiveFactor", r * k, g * k, b * k)
        } catch (_: Throwable) {}
    }

    private fun rotZ(a: Float): FloatArray { val c = cos(a); val s = sin(a); return floatArrayOf(c, s, 0f, 0f, -s, c, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f) }
    private fun rotY(a: Float): FloatArray { val c = cos(a); val s = sin(a); return floatArrayOf(c, 0f, -s, 0f, 0f, 1f, 0f, 0f, s, 0f, c, 0f, 0f, 0f, 0f, 1f) }
    private fun rotX(a: Float): FloatArray { val c = cos(a); val s = sin(a); return floatArrayOf(1f, 0f, 0f, 0f, 0f, c, s, 0f, 0f, -s, c, 0f, 0f, 0f, 0f, 1f) }
    private fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(16)
        for (c in 0 until 4) for (r in 0 until 4) { var s = 0f; for (k in 0 until 4) s += a[k * 4 + r] * b[c * 4 + k]; o[c * 4 + r] = s }
        return o
    }
}

/** Máy yếu: RAM dưới 9 GB hoặc từ 4 nhân trở xuống (Android box 4 GB / 8 GB). Máy này mặc định hình xe 2D và chạy xe 3D ở chế độ nhẹ. */
fun car3dWeak(ctx: Context): Boolean {
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
    val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    return am.isLowRamDevice || mi.totalMem < 9L * 1024 * 1024 * 1024 || Runtime.getRuntime().availableProcessors() <= 4 ||
        android.provider.Settings.Global.getInt(ctx.contentResolver, "sk3d_lite", 0) == 1   // để thử trên máy mạnh: adb shell settings put global sk3d_lite 1
}

/** Công tắc xe 3D lưu ở prefs "car3d"/"on". */
private var car3dLoaded = false
fun car3dLoad(ctx: Context) {
    if (car3dLoaded) return; car3dLoaded = true
    val sp = ctx.getSharedPreferences("car3d", 0)
    // 1.4.243 — chốt an toàn: cờ "trying" được ghi ngay trước khi dựng xe 3D và xoá sau khi vẽ ổn 3 giây. Mở app mà cờ còn nguyên nghĩa là lần trước
    // app thoát giữa lúc dựng xe 3D (lỗi trong thư viện đồ hoạ không bắt được bằng try/catch), nên tắt xe 3D để không thoát lặp lại.
    if (sp.getBoolean("trying", false)) { sp.edit().putBoolean("trying", false).putBoolean("on", false).commit(); car3dOn.value = false; car3dAuto.value = true; return }
    car3dOn.value = sp.getBoolean("on", !car3dWeak(ctx))
}
fun car3dSet(ctx: Context, on: Boolean) { car3dOn.value = on; if (on) car3dAuto.value = false; ctx.getSharedPreferences("car3d", 0).edit().putBoolean("on", on).apply() }

/** Xe 3D theo trạng thái [v]; máy không dựng được 3D thì vẽ [fallback] (hình 2D). */
@Composable
fun Car3DView(v: CarView, blink: Boolean, modifier: Modifier, fallback: @Composable () -> Unit) {
    val ctx = LocalContext.current
    car3dLoad(ctx)
    if (!car3dOn.value) { fallback(); return }
    val car = remember { try { ctx.getSharedPreferences("car3d", 0).edit().putBoolean("trying", true).commit(); Car3D(ctx) } catch (e: Throwable) { android.util.Log.w("SK3D", "3D lỗi", e); null } }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(3000); ctx.getSharedPreferences("car3d", 0).edit().putBoolean("trying", false).apply() }
    if (car == null) { fallback(); return }
    val x = v.ext
    fun f(bit: Int) = x != null && (x[0] shr bit) and 1 == 1
    car.tDoorL = v.doors and 1 != 0; car.tDoorR = v.doors and 2 != 0; car.tHatch = f(0)
    car.head = if (f(3)) 2 else if (f(2) || f(1) || v.lights) 1 else 0
    car.brake = f(6); car.signal = v.turn != 0 && blink; car.sigL = v.turn and 1 != 0 && blink; car.sigR = v.turn and 2 != 0 && blink; car.speed = v.speed; car.reverse = v.gear == 2
    val prefs = remember { ctx.getSharedPreferences("car3d", 0) }
    var paint by remember { mutableIntStateOf(prefs.getInt("paint", 1)) }
    LaunchedEffect(paint) { car.paint(paint) }
    BoxWithConstraints(modifier.pointerInput(Unit) { detectHorizontalDragGestures { _, dx -> car.yaw += dx * 0.006f } }) {
        car.zoom(((maxWidth.value / maxHeight.value.coerceAtLeast(1f)) / 1.32f).coerceIn(1f, 1.22f))
        // 1.4.266: quầng đèn pha hắt ra ngoài khung hình bị cắt thành cạnh thẳng (thấy trên máy thật): làm mờ dần 10% ở bốn mép khung
        val fade = arrayOf(0f to Color.Transparent, 0.1f to Color.Black, 0.9f to Color.Black, 1f to Color.Transparent)
        AndroidView({ car.textureView }, Modifier.fillMaxSize()
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(*fade), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(*fade), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            })
        Row(Modifier.align(Alignment.BottomEnd).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Color(0xFFC81E2B), Color(0xFFE9EDF2), Color(0xFF3A3F47)).forEachIndexed { i, c ->
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(c)
                        .border(2.dp, if (paint == i) Color.White else Color(0x55FFFFFF), CircleShape)
                        .clickable { paint = i; prefs.edit().putInt("paint", i).apply() }
                )
            }
        }
    }
    DisposableEffect(Unit) { car.onSlow = { car3dAuto.value = true; car3dSet(ctx, false); car3dAuto.value = true }; car.start(); onDispose { car.stop(); ctx.getSharedPreferences("car3d", 0).edit().putBoolean("trying", false).apply() } }
}
