package com.zerofg
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.*
import android.view.Surface
import java.util.concurrent.atomic.AtomicReference

object Native {
    init { System.loadLibrary("zfghost") }
    external fun create(surface: Surface, w: Int, h: Int, light: Boolean, turbo: Boolean, unlimited: Boolean,
        fsr: Boolean, outWidth: Int, outHeight: Int): Long
    external fun push(host: Long, buffer: HardwareBuffer, count: Int): Int
    external fun next(host: Long, k: Int, count: Int): Boolean
    external fun showReal(host: Long): Boolean
    external fun destroy(host: Long)
    external fun lastError(): String
}

/** All Vulkan access happens on the single "zfg" thread. */
class Engine(
    out: SurfaceTexture, w: Int, h: Int, private val refresh: () -> Float, private val power: PowerManager, light: Boolean, turbo: Boolean,
    fps: Int,
    initialMultiplier: Int,
    private val stats: (String) -> Unit, ready: (Surface) -> Unit
) {
    @Volatile var generate = true
    @Volatile var fpsLimit = fps
    private var light = light
    private var turbo = turbo
    @Volatile var force = false
    /** Shizuku screenshot workers that take turns; read when polling starts. */
    var captureThreads = 2
    @Volatile var multiplier = initialMultiplier
    // Re-read every second: the screen may switch to 120/144 Hz after the overlay appears.
    @Volatile private var hz = refresh()
    private val thread = HandlerThread("zfg", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val output = Surface(out)
    private var host = 0L
    @Volatile private var size = 0 to 0
    private var reader: ImageReader? = null
    private var src = 0; private var shown = 0; private var last = 0L; private var since = 0L
    private var realPending = false; private var realDue = 0L
    private var count = 0; private var step = 0; private var gapMs = 0L; private var phaseCost = 0f
    private var interval = 0f; private var mids = 0
    private var polling = false
    private val latest = AtomicReference<HardwareBuffer?>()
    @Volatile private var captureMs = 0f
    @Volatile private var released = false
    private var taken = 0L
    private var lastWork = 0f // smoothed average, not a single frame
    var onFps: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> } // (source, output, generated, latency ms), once per second
    private var stamp = 0L; private var latency = 0f
    @Volatile private var latestStamp = 0L
    private fun presented() {
        val ms = (System.nanoTime() - stamp) / 1e6f
        if (ms in 0f..2000f) latency = if (latency == 0f) ms else latency * 0.8f + ms * 0.2f
    }
    private var steady = 0; private var rise = 0
    /** Effective multiplier. Auto drops to 2x when the GPU cannot finish within one game frame. */
    private fun factor() = when {
        multiplier == UNLIMITED -> UNLIMITED
        Tuning.target != 0 && Tuning.sourceFps > 1f -> if (lastWork > 1000f / gameFps()) 2 else
            kotlin.math.ceil((if (Tuning.target < 0) hz else Tuning.target.toFloat()) / Tuning.sourceFps - 0.1f).toInt().coerceIn(2, MAX_MULTIPLIER)
        multiplier != 0 -> multiplier
        lastWork > 1000f / gameFps() -> 2
        else -> autoMultiplier(hz, gameFps())
    }
    /** The chosen source FPS, or the measured one when there is no limit. */
    private fun gameFps() = if (fpsLimit != NO_FPS_LIMIT) fpsLimit
        else if (interval > 0f) (1000f / interval).toInt().coerceAtLeast(1) else 30
    private val real = Runnable { showPending() }

    /** Show the next frame of this pair: mid frames 2.., then the real frame. */
    private fun showPending() {
        if (!realPending) return
        handler.removeCallbacks(real)
        if (host == 0L) { realPending = false; return }
        if (step <= count) {
            val begin = System.nanoTime()
            if (Native.next(host, step, count)) { shown++; mids++ }
            val cost = (System.nanoTime() - begin) / 1e6f
            phaseCost = if (phaseCost == 0f) cost else phaseCost * 0.7f + cost * 0.3f
            val end = SystemClock.uptimeMillis()
            step++
            // The real frame needs no computation; mid frames start early to finish on time.
            realDue = end + if (step <= count) (gapMs - phaseCost.toLong()).coerceAtLeast(0) else gapMs
            handler.postAtTime(real, realDue)
        } else {
            realPending = false
            if (!OutputMode.fgOnly && Native.showReal(host)) { shown++; presented() }
        }
    }

    /** Never drop a real frame: drain the present queue before processing the next one. */
    private fun settle() {
        while (realPending) {
            val wait = realDue - SystemClock.uptimeMillis()
            if (wait > 0) SystemClock.sleep(wait)
            showPending()
        }
    }

    init { handler.post { open(w, h)?.let(ready) } }

    private fun open(w: Int, h: Int): Surface? {
        size = w to h
        host = Native.create(output, w, h, light, turbo, multiplier == UNLIMITED,
            Upscaler.fsr, Upscaler.width, Upscaler.height)
        if (host == 0L) { stats(tr("ZeroFG failed to start: ", "ZeroFG gagal start: ") + Native.lastError()); return null }
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE)
        r.setOnImageAvailableListener({ frame(it) }, handler)
        reader = r
        stats(tr("ZeroFG ready", "ZeroFG siap") + " ${w}x$h")
        return r.surface
    }

    private fun frame(r: ImageReader) {
        settle()
        if (r !== reader) return
        val image = r.acquireLatestImage() ?: return
        // Source FPS limit for MediaProjection; 4 ms tolerance so jitter does not drop frames.
        val now = SystemClock.uptimeMillis()
        val period = 1000 / sourceFps(fpsLimit, hz, factor(), force)
        if (now - taken < period - minOf(4, period / 4)) { image.close(); return }
        taken = now
        if (Build.VERSION.SDK_INT >= 33) image.fence.use { it.awaitForever() }
        image.hardwareBuffer?.use { render(it, image.timestamp) }
        image.close()
    }

    /** Source without MediaProjection. Two workers alternate so slow captures can overlap. */
    fun poll(capture: (Int, Int) -> HardwareBuffer?) {
        handler.post {
            polling = true
            val lock = Any()
            var nextAt = 0L; var storedAt = 0L; var issued = 0L; var delivered = 0L
            val consume = Runnable {
                // Take from the slot first so the next capture runs while the present queue drains.
                settle() // drain first, so the slot can still be refreshed while waiting
                latest.getAndSet(null)?.use { render(it, latestStamp) }
            }
            val worker = Runnable {
                while (!released && (LowLatency.ultra || !Thread.currentThread().name.endsWith("ultra"))) {
                    // A full slot means the GPU is busy. Do not waste it on an unused screenshot.
                    val fresh = synchronized(lock) { SystemClock.uptimeMillis() - storedAt < 1000 / sourceFps(fpsLimit, hz, factor(), force) }
                    if (latest.get() != null && fresh && !LowLatency.ultra) { SystemClock.sleep(2); continue }
                    var at = 0L; var id = 0L
                    synchronized(lock) {
                        at = maxOf(SystemClock.uptimeMillis(), nextAt)
                        nextAt = at + 1000 / sourceFps(fpsLimit, hz, factor(), force)
                        id = ++issued
                    }
                    val wait = at - SystemClock.uptimeMillis()
                    if (wait > 0) SystemClock.sleep(wait)
                    if (released) break
                    val begin = SystemClock.uptimeMillis(); val beginNs = System.nanoTime()
                    try {
                        val buffer = capture(size.first, size.second) ?: continue
                        captureMs = (SystemClock.uptimeMillis() - begin).toFloat()
                        synchronized(lock) {
                            // Discard results that lost the race to a newer capture.
                            if (id < delivered) buffer.close() else {
                                delivered = id; storedAt = SystemClock.uptimeMillis()
                                latestStamp = beginNs
                                val old = latest.getAndSet(buffer)
                                if (old != null) old.close()
                                else if (released || !handler.post(consume)) latest.getAndSet(null)?.close()
                            }
                        }
                    } catch (e: Exception) {
                        stats(tr("Capture failed: ", "Tangkap gagal: ") + (e.cause?.message ?: e.message))
                        SystemClock.sleep(200)
                    }
                }
            }
            repeat(captureThreads.coerceIn(2, 4)) { Thread(worker, "zfg-cap-$it").start() }
            // Third worker only captures while Ultra is on.
            Thread({
                while (!released) if (LowLatency.ultra) worker.run() else SystemClock.sleep(100)
            }, "zfg-cap-ultra").start()
        }
    }

    private fun render(buffer: HardwareBuffer, capturedNs: Long) {
        if (host == 0L) return
        val start = System.nanoTime()
        val gap = if (last == 0L) 0f else (start - last) / 1e6f
        last = start; src++
        interval = if (interval == 0f || gap > 500f || interval > 500f) gap else interval * 0.75f + gap * 0.25f
        val thermal = if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else 0
        val only = OutputMode.fgOnly // needs at least one generated frame per pair, or nothing new would appear
        val max = multiplier == UNLIMITED
        val raw = if (max) { if (generate && thermal < 3 && seqOk(gap)) MAX_MIDS else 0 }
        else if (generate && (shouldInterpolate(gap, hz, thermal, force) || (only && thermal < 3)))
            midCount(interval, hz, factor(), force).coerceAtLeast(if (only) 1 else 0) else 0
        // Anti-stutter: drop immediately, rise only after 8 stable frames.
        rise = if (raw > steady) rise + 1 else 0
        if (raw <= steady || rise >= 8) { steady = raw; rise = 0 }
        // Anti-stutter: never schedule more mid frames than the GPU fits into one source period.
        val budget = period(max) - lastWork
        val fit = if (phaseCost > 0f && (max || !force)) 1 + (budget / phaseCost).toInt().coerceAtLeast(0)
            else if (max) 7 else MAX_MULTIPLIER - 1
        val wanted = minOf(steady, fit, if (LowLatency.ultra) 1 else MAX_MIDS)
        val result = Native.push(host, buffer, wanted)
        if (result < 0) { stats(tr("Render failed. Press Stop, then start again.", "Render gagal. Tekan Stop lalu mulai lagi.")); return }
        shown++
        stamp = capturedNs
        if (result != 1 || OutputMode.fgOnly) presented()
        val work = (System.nanoTime() - start) / 1e6f
        lastWork = if (lastWork == 0f) work else lastWork * 0.8f + work * 0.2f
        if (result == 1) {
            mids++
            count = wanted; step = 2
            // Delay is based on the target period, not the measured one that already includes the delay.
            val target = period(max)
            // At 120/144 Hz a vsync is short; never sleep past the remaining source period.
            val spare = ((target - lastWork - 1f) / count).toLong().coerceAtLeast(0)
            gapMs = if (LowLatency.on || max) 0L else minOf(realDelayMs(minOf(interval, target), lastWork, hz, count + 1), spare)
            realPending = true
            realDue = SystemClock.uptimeMillis() + if (count > 1) (gapMs - phaseCost.toLong()).coerceAtLeast(0) else gapMs
            handler.postAtTime(real, realDue)
        }
        val now = SystemClock.elapsedRealtime()
        if (now - since >= 1000) {
            val t = (now - since) / 1000f
            val grab = if (polling) tr(" | Capture %.0f ms", " | Tangkap %.0f ms").format(captureMs) else ""
            stats(tr("Source %.0f/%s | Output %.0f fps | Mids %.0f\nProcess %.1f ms%s\n%dx%d | Screen %.0f Hz | Heat %d",
                "Sumber %.0f/%s | Output %.0f fps | Sisipan %.0f\nProses %.1f ms%s\n%dx%d | Layar %.0f Hz | Panas %d")
                
                .format(src / t, if (fpsLimit == NO_FPS_LIMIT) "∞" else sourceFps(fpsLimit, hz, factor(), force).toString(), shown / t, mids / t, work, grab, size.first, size.second, hz, thermal))
            onFps(src / t, shown / t, mids / t, latency)
            src = 0; shown = 0; mids = 0; since = now
            hz = refresh()
            phaseCost = 0f // measure again, so a temporary spike does not cap the multiplier for good
        }
    }

    /**
     * Time available for one source frame (ms). Max mode with no source limit uses a fixed 60 FPS budget:
     * the measured interval includes our own work, so filling it would keep growing and slow the source down.
     */
    private fun period(max: Boolean) = when {
        fpsLimit != NO_FPS_LIMIT -> 1000f / sourceFps(fpsLimit, hz, factor(), force)
        max -> 1000f / 60f
        else -> 1000f / gameFps()
    }

    private fun seqOk(gapMs: Float) = gapMs > 0f && gapMs < 500f

    private fun close() {
        handler.removeCallbacks(real)
        realPending = false; last = 0L; interval = 0f; lastWork = 0f; phaseCost = 0f; steady = 0; rise = 0
        latest.getAndSet(null)?.close()
        reader?.close(); reader = null
        if (host != 0L) Native.destroy(host)
        host = 0L
    }

    fun resize(w: Int, h: Int, ready: (Surface) -> Unit) { handler.post { if (size != w to h) { close(); open(w, h)?.let(ready) } } }

    /** Change resolution or engine type while running: the native host is rebuilt. */
    /** Share of one source frame period spent processing; above 1 the GPU cannot keep up. */
    val load: Float get() = lastWork * gameFps() / 1000f

    fun reconfigure(w: Int, h: Int, light: Boolean, turbo: Boolean, ready: (Surface) -> Unit) {
        handler.post { this.light = light; this.turbo = turbo; close(); open(w, h)?.let(ready) }
    }

    fun release() {
        released = true
        handler.post { close(); output.release(); thread.quitSafely() }
    }
}
