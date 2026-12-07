package vn.sklight.driver

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants

/**
 * Camera hành trình USB tích hợp màn hình xe, qua app của hãng chip Ankai (uCarDvr, gói com.ankai.cardvr). Camera này dùng giao thức riêng, nhưng
 * app của hãng có sẵn cổng chia hình cho app khác: dịch vụ com.ankai.binddvr.IDvrService. SK Driver nối vào đó, xin "chia hình YUV" và đọc từng
 * khung từ vùng nhớ dùng chung; app ghi hình của hãng vẫn chạy như thường.
 * Đọc từ mã app bản v1.0.0 (5/2021), CHƯA thử trên máy thật: lệnh 29 = mở (số camera, rộng, cao, callback), lệnh 30 = đóng; callback: 1 = đã mở
 * (vùng nhớ + 5 số, số đầu là cỡ vùng nhớ), 2 = đã đóng, 3 = có khung mới. Vùng nhớ = 20 byte đầu + dữ liệu hình. Ý nghĩa 4 số còn lại và kiểu
 * màu chưa chắc nên lớp này tự dò và ghi rõ các con số ra dòng trạng thái để chẩn đoán.
 */
class AnkaiSrc(private val ctx: Context) : Src {
    override val name = "Camera màn hình xe"
    private val PKG = "com.ankai.cardvr"
    private val IFACE = "com.ankai.binddvr.IDvrService"
    private val CB = "com.ankai.binddvr.IShareYUVCallback"
    @Volatile private var run = false
    private var svc: IBinder? = null
    private var bound = false
    private var worker: Thread? = null
    private val mail = Object()
    private var fresh = false
    @Volatile private var pfd: ParcelFileDescriptor? = null
    @Volatile private var size = 0
    @Volatile private var nums = IntArray(4)
    @Volatile private var opened = false
    private var tryNo = 0
    private val asks = arrayOf(intArrayOf(1280, 720), intArrayOf(640, 360), intArrayOf(0, 0))
    private var info = ""

    private val cb = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            try {
                when (code) {
                    1 -> {
                        data.enforceInterface(CB)
                        val p = if (data.readInt() != 0) ParcelFileDescriptor.CREATOR.createFromParcel(data) else null
                        val s = data.readInt(); val n = IntArray(4) { data.readInt() }
                        try { pfd?.close() } catch (_: Throwable) {}
                        pfd = p; size = s; nums = n; opened = p != null
                        info = "vùng nhớ $s byte, số: ${n.joinToString(" ")}"
                        Engine.note(if (p == null) "uCarDvr không đưa vùng nhớ ($info)" else "uCarDvr đã mở chia hình ($info), đang chờ khung hình…")
                        return true
                    }
                    2 -> { data.enforceInterface(CB); opened = false; if (run) Engine.note("uCarDvr đã đóng chia hình. Camera còn cắm không?"); return true }
                    3 -> { data.enforceInterface(CB); synchronized(mail) { fresh = true; mail.notifyAll() }; return true }
                    IBinder.INTERFACE_TRANSACTION -> { reply?.writeString(CB); return true }
                }
            } catch (e: Throwable) { Engine.note("uCarDvr: lỗi nhận tin (${e.javaClass.simpleName})") }
            return super.onTransact(code, data, reply, flags)
        }
    }

    /** Cổng nhận tin chung của uCarDvr (IDvrServiceCallback): app này không cần nội dung, chỉ cần đưa một binder hợp lệ để đăng ký thiết bị. */
    private val devCb = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == IBinder.INTERFACE_TRANSACTION) { reply?.writeString("com.ankai.binddvr.IDvrServiceCallback"); return true }
            return true
        }
    }
    @Volatile private var devId = 0
    private var reader: ImageReader? = null
    private var rdThread: HandlerThread? = null
    @Volatile private var surfFrames = 0
    private var surfMode = 0          // 0 RGBA_8888, 1 YUV_420_888
    private var surfWait = 0
    private var raw: Bitmap? = null

    /**
     * Cách mượt và đúng màu: lệnh 13 của uCarDvr vẽ thẳng video lên một Surface do app khác đưa vào (chính là cách màn xem của hãng hiển thị).
     * Ta đưa vào Surface của ImageReader rồi lấy từng khung hình ra. Không đọc được thì tự đổi định dạng RGBA -> YUV.
     */
    private fun startSurface() {
        val b = svc ?: return
        val id = devId
        if (id == 0) return
        stopSurface(); surfFrames = 0
        try {
            val th = HandlerThread("ankai-img").also { it.start() }
            rdThread = th
            val fmt = if (surfMode == 0) PixelFormat.RGBA_8888 else ImageFormat.YUV_420_888
            val r = ImageReader.newInstance(1280, 720, fmt, 3)
            r.setOnImageAvailableListener({ rd ->
                try {
                    val img = rd.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val at = SystemClock.elapsedRealtime()
                        val bmp = if (surfMode == 0) rgba(img) else yuvToBmp(img)
                        if (bmp != null) { surfFrames++; Engine.feed(bmp, at) }
                    } finally { img.close() }
                } catch (_: Throwable) {}
            }, Handler(th.looper))
            reader = r
            val d = Parcel.obtain(); val rp = Parcel.obtain()
            try {
                d.writeInterfaceToken(IFACE); d.writeInt(id); d.writeInt(1); d.writeInt(1); r.surface.writeToParcel(d, 0)
                b.transact(13, d, rp, 0); rp.readException()
                val ok = rp.readInt()
                rec("mặt phẳng ${if (surfMode == 0) "RGBA" else "YUV"}: ${if (ok != 0) "đã nhận" else "bị từ chối"}")
            } finally { d.recycle(); rp.recycle() }
        } catch (e: Throwable) { rec("mặt phẳng lỗi ${e.javaClass.simpleName} ${e.message ?: ""}") }
    }

    private fun stopSurface() {
        val b = svc; val id = devId
        if (b != null && id != 0 && reader != null) {
            val d = Parcel.obtain(); val rp = Parcel.obtain()
            try { d.writeInterfaceToken(IFACE); d.writeInt(id); d.writeInt(1); b.transact(14, d, rp, 0) } catch (_: Throwable) {} finally { d.recycle(); rp.recycle() }
        }
        try { reader?.close() } catch (_: Throwable) {}
        reader = null
        try { rdThread?.quitSafely() } catch (_: Throwable) {}
        rdThread = null
    }

    private fun rgba(img: android.media.Image): Bitmap? {
        val pl = img.planes[0]
        val rw = pl.rowStride / pl.pixelStride
        var r = raw
        if (r == null || r.width != rw || r.height != img.height) { r = Bitmap.createBitmap(rw, img.height, Bitmap.Config.ARGB_8888); raw = r }
        pl.buffer.rewind(); r!!.copyPixelsFromBuffer(pl.buffer)
        return Bitmap.createBitmap(r, 0, 0, img.width, img.height)
    }

    private fun yuvToBmp(img: android.media.Image): Bitmap? {
        val w = img.width; val h = img.height
        val y = img.planes[0]; val u = img.planes[1]; val v = img.planes[2]
        val nv = ByteArray(w * h * 3 / 2)
        var o = 0
        for (row in 0 until h) { y.buffer.position(row * y.rowStride); y.buffer.get(nv, o, w); o += w }
        for (row in 0 until h / 2) for (col in 0 until w / 2) {
            val vi = row * v.rowStride + col * v.pixelStride; val ui = row * u.rowStride + col * u.pixelStride
            nv[o++] = v.buffer.get(vi); nv[o++] = u.buffer.get(ui)
        }
        val out = java.io.ByteArrayOutputStream()
        YuvImage(nv, ImageFormat.NV21, w, h, null).compressToJpeg(Rect(0, 0, w, h), 85, out)
        return BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
    }
    private var regTry = 0

    /** uCarDvr nhận camera qua ổ USB gắn ngoài có file đánh dấu akfile / yzfile / jrfile; liệt kê các ổ gắn ngoài và file đánh dấu để chẩn đoán. */
    private fun volumes(): String = try {
        val sm = ctx.getSystemService(Context.STORAGE_SERVICE)
        @Suppress("UNCHECKED_CAST")
        val paths = sm.javaClass.getMethod("getVolumePaths").invoke(sm) as Array<String>
        val ext = android.os.Environment.getExternalStorageDirectory().absolutePath
        val marks = listOf("akfile", "yzfile", "jrfile")
        "Ổ gắn ngoài: " + (paths.filter { it != ext }.joinToString("; ") { pa ->
            val st = try { sm.javaClass.getMethod("getVolumeState", String::class.java).invoke(sm, pa) as String } catch (_: Throwable) { "?" }
            val f = java.io.File(pa).listFiles()
            val found = if (f == null) "không đọc được" else (f.map { it.name }.filter { n -> marks.any { it.equals(n, true) } }.joinToString(",").ifEmpty { "không thấy file đánh dấu" })
            "${pa.substringAfterLast('/')} ($st): $found"
        }.ifEmpty { "không có" })
    } catch (e: Throwable) { "Không đọc được danh sách ổ (${e.javaClass.simpleName})" }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) { svc = b; tryNo = 0; rec("ĐÃ NỐI ${n?.shortClassName?.substringAfterLast('.')}"); ask() }
        override fun onNullBinding(n: ComponentName?) { rec("${n?.shortClassName?.substringAfterLast('.')}: null") }
        override fun onBindingDied(n: ComponentName?) { rec("${n?.shortClassName?.substringAfterLast('.')}: chết") }
        override fun onServiceDisconnected(n: ComponentName?) { svc = null; opened = false; if (run) Engine.note("App uCarDvr đã dừng.") }
    }

    /**
     * Xin chia hình. Đọc từ mã uCarDvr: phải đăng ký thiết bị trước (lệnh 2: số 0 = camera đầu tiên, kèm binder nhận tin), dịch vụ trả về SỐ HIỆU
     * thiết bị; xin chia hình (lệnh 29) phải dùng số hiệu đó, dùng số 0 thì dịch vụ im lặng bỏ qua. Chưa biết cỡ hình muốn nên thử lần lượt vài cỡ.
     */
    private fun ask() {
        val b = svc ?: return
        if (devId == 0) {
            val d = Parcel.obtain(); val r = Parcel.obtain()
            try {
                d.writeInterfaceToken(IFACE); d.writeInt(0); d.writeStrongBinder(devCb)
                b.transact(2, d, r, 0); r.readException()
                devId = r.readInt()
                rec("số hiệu camera $devId")
            } catch (e: Throwable) { rec("đăng ký camera lỗi ${e.javaClass.simpleName} ${e.message ?: ""}") } finally { d.recycle(); r.recycle() }
            if (devId == 0) { Engine.note("uCarDvr chưa có camera (lần ${++regTry}), thử lại mỗi 2 giây. " + volumes()); return }
        }
        val a = asks[tryNo.coerceAtMost(asks.size - 1)]
        val d = Parcel.obtain(); val r = Parcel.obtain()
        try {
            d.writeInterfaceToken(IFACE); d.writeInt(devId); d.writeInt(a[0]); d.writeInt(a[1]); d.writeStrongBinder(cb)
            b.transact(29, d, r, 0); r.readException()
            Engine.note("Đã nối uCarDvr, camera $devId, xin hình ${a[0]}x${a[1]}…")
            if (reader == null) startSurface()
        } catch (e: Throwable) { Engine.note("uCarDvr từ chối chia hình: ${e.javaClass.simpleName} ${e.message ?: ""}") } finally { d.recycle(); r.recycle() }
    }

    /** Các cách nối thử lần lượt: theo hành động của hãng, rồi từng dịch vụ của gói com.ankai.cardvr (ưu tiên tên có dvr / bind). */
    private val tries = ArrayList<Intent>()
    private var tryIdx = -1
    private var svcList = ""
    private val trail = ArrayList<String>()
    private fun rec(m: String) { synchronized(trail) { trail.add(m); Engine.note("uCarDvr thử: " + trail.joinToString(" · ")) } }

    private fun nextBind(): Boolean {
        if (bound) { try { ctx.unbindService(conn) } catch (_: Throwable) {}; bound = false }
        while (++tryIdx < tries.size) {
            val it = tries[tryIdx]
            val name = "${it.component?.shortClassName?.substringAfterLast('.') ?: "action"}${if (it.action != null && it.component != null) "+action" else ""}"
            var why = "false"
            val ok = try { ctx.bindService(it, conn, Context.BIND_AUTO_CREATE) } catch (e: Throwable) { why = e.javaClass.simpleName + " " + (e.message ?: ""); false }
            if (!ok) rec("bind $name: $why")
            if (ok) { bound = true; rec("cách ${tryIdx + 1}/${tries.size} ${it.component?.shortClassName?.substringAfterLast('.') ?: "action"}${if (it.action != null && it.component != null) "+action" else ""}"); return true }
        }
        return false
    }

    private var lastWake = 0L
    /**
     * uCarDvr chưa được mở từ lúc khởi động xe thì dịch vụ camera của nó không cho nối (bind trả false). Mở app đó lên một lát (SK Driver đang hiện)
     * rồi đưa SK Driver trở lại phía trước; người dùng không phải tự bật uCarDvr.
     */
    private fun wake() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastWake < 45000L) return
        if (Engine.ui == null) return   // SK Driver đang ẩn: Android không cho mở app khác từ nền, đợi lần sau
        lastWake = now
        try {
            val li = ctx.packageManager.getLaunchIntentForPackage(PKG) ?: run { rec("không thấy màn mở của uCarDvr"); return }
            li.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(li)
            rec("đã tự mở uCarDvr để đánh thức")
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    ctx.startActivity(android.content.Intent(ctx, MainActivity::class.java).addFlags(
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
                } catch (e: Throwable) { rec("không đưa SK Driver lại phía trước: ${e.javaClass.simpleName}") }
            }, 3500L)
        } catch (e: Throwable) { rec("không tự mở được uCarDvr: ${e.javaClass.simpleName}") }
    }

    override fun start() {
        run = true
        val pi = try {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(PKG, android.content.pm.PackageManager.GET_SERVICES)
        } catch (_: Throwable) { null }
        if (pi == null) { Engine.note("Máy này không có app uCarDvr (com.ankai.cardvr) của camera tích hợp."); return }
        val sv = pi.services ?: emptyArray()
        svcList = sv.joinToString(", ") { it.name.substringAfterLast('.') + (if (it.exported) "*" else "") }
        // Đọc từ mã uCarDvr: DvrService.onBind chỉ trả binder khi hành động = IDvrService, gói của intent = gói của nó VÀ có extra service_package_name = gói của nó.
        fun ext(i: Intent) = i.setPackage(PKG).putExtra("service_package_name", PKG).putExtra("proxy_package_name", ctx.packageName)
        tries.add(ext(Intent(IFACE)))
        tries.add(ext(Intent(IFACE).setComponent(ComponentName(PKG, "com.ankai.dvr.service.DvrService"))))
        tries.add(Intent(IFACE).setPackage(PKG))
        // tình trạng app uCarDvr (tắt / đang bị dừng) và đánh thức dịch vụ chính của nó trước khi nối
        try {
            val ai = pi.applicationInfo
            if (ai != null) rec("uCarDvr ${if (ai.enabled) "bật" else "BỊ TẮT"}${if ((ai.flags and (1 shl 21)) != 0) ", đang bị dừng" else ""}")
        } catch (_: Throwable) {}
        try { ctx.startService(Intent().setComponent(ComponentName(PKG, "com.ankai.cardvr.service.MainService"))) } catch (e: Throwable) { rec("đánh thức MainService: ${e.javaClass.simpleName}") }
        nextBind() // không thành thì vòng lặp bên dưới thử lại mỗi vài giây, không bỏ cuộc
        worker = Thread({ loop() }, "ankai").also { it.start() }
    }

    override fun stop() {
        run = false
        stopSurface()
        synchronized(mail) { mail.notifyAll() }
        worker?.interrupt()
        svc?.let { b ->
            val d = Parcel.obtain(); val r = Parcel.obtain()
            try { d.writeInterfaceToken(IFACE); d.writeInt(devId); d.writeStrongBinder(cb); b.transact(30, d, r, 0) } catch (_: Throwable) {} finally { d.recycle(); r.recycle() }
        }
        if (bound) try { ctx.unbindService(conn) } catch (_: Throwable) {}
        bound = false; svc = null; devId = 0
        try { pfd?.close() } catch (_: Throwable) {}
        pfd = null
    }

    private fun loop() {
        var buf = ByteArray(0)
        var waited = 0
        var noSvc = 0
        var noDev = 0
        var shown = false
        while (run) {
            var got = false
            synchronized(mail) {
                try { if (!fresh) mail.wait(1000) } catch (_: InterruptedException) { return }
                got = fresh; fresh = false
            }
            if (surfFrames == 0 && reader != null && ++surfWait >= 5) {
                surfWait = 0
                if (surfMode == 0) { surfMode = 1; startSurface() } else { stopSurface(); rec("mặt phẳng không có hình, dùng cách đọc vùng nhớ") }
            }
            if (surfFrames > 0) { Thread.sleep(500); continue }
            if (!got) {
                if (svc != null && devId == 0 && ++noDev >= 2) { noDev = 0; ask(); continue }
                if (svc == null && ++noSvc >= 4) {
                    noSvc = 0
                    if (!nextBind()) { tryIdx = -1; wake() } // hết các cách thì bắt đầu vòng mới; dịch vụ chưa nối được thì tự mở uCarDvr một lát để đánh thức
                }
                // chưa có gì sau 3 giây: xin lại với cỡ hình khác
                if (svc != null && ++waited >= 3 && tryNo < asks.size - 1 && !opened) { waited = 0; tryNo++; ask() }
                else if (svc != null && waited >= 6 && opened) { waited = 0; Engine.note("uCarDvr đã mở chia hình nhưng không gửi khung nào ($info).") }
                continue
            }
            waited = 0
            val p = pfd ?: continue
            val n = size
            if (n <= 20) continue
            val at = SystemClock.elapsedRealtime()
            try {
                if (buf.size != n) buf = ByteArray(n)
                var off = 0
                Os.lseek(p.fileDescriptor, 0, OsConstants.SEEK_SET)
                while (off < n) { val r = Os.read(p.fileDescriptor, buf, off, n - off); if (r <= 0) break; off += r }
                if (off < n) { Engine.note("uCarDvr: chỉ đọc được $off / $n byte từ vùng nhớ."); continue }
            } catch (e: Throwable) { Engine.note("uCarDvr: không đọc được vùng nhớ (${e.javaClass.simpleName}: ${e.message ?: ""}). $info"); continue }
            val bmp = decode(buf, n - 20)
            if (bmp == null) {
                if (!shown) { shown = true; Engine.note("uCarDvr: chưa hiểu định dạng hình ($info, đầu: ${buf.take(20).joinToString("") { "%02x".format(it) }}). Chụp dòng này gửi SK.") }
                continue
            }
            Engine.feed(bmp, at)
        }
    }

    /** Tìm rộng × cao trong 4 số sao cho khớp cỡ dữ liệu, rồi đổi sang Bitmap. Kiểu màu YUV theo Cfg.ankFmt: 0 NV21, 1 NV12, 2 I420. */
    private fun decode(b: ByteArray, len: Int): Bitmap? {
        val n = nums
        for (i in 0 until 4) for (j in 0 until 4) if (i != j) {
            val w = n[i]; val h = n[j]
            if (w < 160 || h < 120 || w < h) continue
            val px = w.toLong() * h
            if (px * 3 / 2 == len.toLong()) return yuv(b, 20, w, h, Engine.cfg.ankFmt)
            if (px * 4 == len.toLong()) return rgba(b, 20, w, h)
        }
        return null
    }

    private fun rgba(b: ByteArray, o: Int, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(b, o, w * h * 4))
        return if (w > 1280) Bitmap.createScaledBitmap(bmp, w / 2, h / 2, true) else bmp
    }

    private fun yuv(b: ByteArray, o: Int, w: Int, h: Int, fmt: Int): Bitmap {
        val step = (w + 959) / 960
        val ow = w / step; val oh = h / step
        val px = IntArray(ow * oh)
        val c0 = o + w * h; val cw = w / 2; val q = cw * (h / 2)
        for (y in 0 until oh) {
            val sy = y * step
            for (x in 0 until ow) {
                val sx = x * step
                val yy = b[o + sy * w + sx].toInt() and 0xFF
                val ci = (sy / 2) * cw + sx / 2
                val u: Int; val v: Int
                when (fmt) {
                    2 -> { u = (b[c0 + ci].toInt() and 0xFF) - 128; v = (b[c0 + q + ci].toInt() and 0xFF) - 128 }
                    1 -> { u = (b[c0 + ci * 2].toInt() and 0xFF) - 128; v = (b[c0 + ci * 2 + 1].toInt() and 0xFF) - 128 }
                    else -> { v = (b[c0 + ci * 2].toInt() and 0xFF) - 128; u = (b[c0 + ci * 2 + 1].toInt() and 0xFF) - 128 }
                }
                val r = (yy + ((359 * v) shr 8)).coerceIn(0, 255)
                val g = (yy - ((88 * u + 183 * v) shr 8)).coerceIn(0, 255)
                val bl = (yy + ((454 * u) shr 8)).coerceIn(0, 255)
                px[y * ow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
            }
        }
        return Bitmap.createBitmap(px, ow, oh, Bitmap.Config.ARGB_8888)
    }
}
