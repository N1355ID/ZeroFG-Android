package com.zerofg

import android.app.*
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.input.InputManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.view.*
import com.zerofg.app.NativeZeroFg
import com.zerofg.app.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import rikka.shizuku.Shizuku

class FgService : Service() {
    companion object {
        var running by mutableStateOf(false)
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var engine: Engine? = null
    private val views = mutableListOf<View>()
    private var owm: WindowManager? = null
    private var screenView: View? = null
    private var panel: OverlayPanel? = null
    private var gameVisible = true
    private var shadeOpen = false
    private val hidden = mutableMapOf<View, Int>()
    private lateinit var config: Config
    @Volatile private var capture: ICapture? = null
    private var targetUid = 0
    private var skipCapture = false
    private var sourceSize: Pair<Int, Int>? = null
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { capture = ICapture.Stub.asInterface(binder) }
        override fun onServiceDisconnected(name: ComponentName?) { capture = null }
    }
    private fun captureArgs() = Shizuku.UserServiceArgs(ComponentName(packageName, CaptureService::class.java.name))
        .daemon(false).processNameSuffix("capture").version(3)

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i == null || projection != null || views.isNotEmpty()) return START_NOT_STICKY
        config = Config.load(this)
        Lang.load(this)
        NativeZeroFg.setIndonesian(Lang.indonesian)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("fg", "ZeroFG Android", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "fg").setContentTitle(tr("ZeroFG Android is active", "ZeroFG Android aktif"))
            .setSmallIcon(R.drawable.ic_stat).build()
        if (config.method == CaptureMethod.SHIZUKU) startShizuku(n) else startProjection(i, n)
        return START_NOT_STICKY
    }

    private fun startShizuku(n: Notification) {
        startForeground(1, n)
        targetUid = runCatching { packageManager.getApplicationInfo(config.game, 0).uid }.getOrDefault(0)
        if (targetUid == 0) { stopSelf(); return }
        Driver.apply(this)
        Shizuku.bindUserService(captureArgs(), connection)
        overlay(config.fullscreen)
        running = true
        watchGame()
        watchSystemBars()
    }

    /** Show output only over the game. Without Accessibility the foreground app is unknown. */
    private fun watchGame() {
        if (TouchService.instance == null) return
        gameVisible = false
        refreshOutput()
        TouchService.onPackage = { pkg ->
            // System UI (also vendor control centers) is not an app switch.
            if (pkg != packageName && !pkg.contains("systemui")) { gameVisible = pkg == config.game; refreshOutput() }
        }
    }

    private fun refreshOutput() { screenView?.alpha = if (gameVisible && !shadeOpen) 1f else 0f }

    /** Step aside while notifications or the control center are on screen. */
    private fun watchSystemBars() {
        watchStatusBar()
        watchShade()
        TouchService.instance?.checkWindows()
    }

    /** Cut the status bar strip out of the output while the bar is showing, so it stays visible. */
    private fun watchStatusBar() {
        if (!config.fullscreen || !Config.prefs(this).getBoolean("keep_status_bar", true)) return
        TouchService.onStatusBar = { bottom ->
            // The output window starts at the top of the screen, so screen and view pixels match.
            screenView?.clipBounds = if (bottom > 0) android.graphics.Rect(0, bottom, 100_000, 100_000) else null
        }
    }

    private fun watchShade() {
        if (!Config.prefs(this).getBoolean("hide_on_shade", true)) return
        TouchService.onShade = { showing ->
            shadeOpen = showing
            refreshOutput()
            // GONE, not just transparent, so the panel does not take touches meant for the shade.
            if (showing) {
                for (view in views) if (view !== screenView) {
                    hidden[view] = view.visibility
                    view.visibility = View.GONE
                }
            } else {
                for ((view, visibility) in hidden) view.visibility = visibility
                hidden.clear()
            }
        }
    }

    private fun startProjection(i: Intent, n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)
        @Suppress("DEPRECATION") val data = i.getParcelableExtra<Intent>("data")
        if (data == null) { stopSelf(); return }
        projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(i.getIntExtra("code", 0), data)
        projection!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
            // Hide output when the game is not on screen, so other apps are not covered.
            override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
                gameVisible = isVisible
                refreshOutput()
            }
            override fun onCapturedContentResize(width: Int, height: Int) { resize(width, height) }
        }, main)
        Driver.apply(this)
        skipCapture = SkipCapture.enabled(this)
        overlay(config.fullscreen)
        running = true
        // Android 14+ reports visibility itself; 12-13 fullscreen needs the foreground app.
        if (skipCapture && config.fullscreen && config.game.isNotEmpty()) watchGame()
        watchSystemBars()
    }

    private fun screen(): Pair<Int, Int> = if (Build.VERSION.SDK_INT >= 30)
        wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
    else DisplayMetrics().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(it) }
        .let { it.widthPixels to it.heightPixels }

    private fun params(w: Int, h: Int, extra: Int, type: Int) = WindowManager.LayoutParams(w, h, type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or extra, PixelFormat.TRANSLUCENT)
        .apply { gravity = Gravity.TOP or Gravity.START }

    private fun overlay(full: Boolean) {
        val (sw, sh) = screen()
        // An accessibility overlay may be fully opaque and still pass touches through.
        val acc = if (full) TouchService.instance else null
        val ctx: Context = acc ?: this
        val type = if (acc != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val windows = ctx.getSystemService(WindowManager::class.java)
        owm = windows
        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        // Window: FLAG_SECURE makes it black in captures, preventing a loop.
        // The experimental skip-screenshot mark replaces it and leaves no black box.
        flags = flags or if (full) WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS else if (skipCapture) 0 else WindowManager.LayoutParams.FLAG_SECURE
        val lp = if (full) params(-1, -1, flags, type) else params((sw * 0.4f).toInt(), (sh * 0.4f).toInt(), flags, type)
        if (!full) lp.y = sh / 4
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        // Android 12+ blocks touches if an overlay is too opaque.
        if (Build.VERSION.SDK_INT >= 31 && acc == null) lp.alpha = getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch

        // Request the fastest display mode (120/144 Hz) at the same resolution.
        @Suppress("DEPRECATION") val screenDisplay = wm.defaultDisplay
        val now = screenDisplay.mode
        screenDisplay.supportedModes
            .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?.let { lp.preferredDisplayModeId = it.modeId; lp.preferredRefreshRate = it.refreshRate }

        val output = TextureView(ctx).apply { isOpaque = false }
        output.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                if (engine != null) return
                // Before the first captured frame: without the mark the output would record itself.
                if (skipCapture && !SkipCapture.apply(output)) {
                    android.widget.Toast.makeText(this@FgService, tr("This phone does not support the experimental capture. Turn it off in Settings.",
                        "HP ini tidak mendukung capture eksperimental. Matikan di Pengaturan."), android.widget.Toast.LENGTH_LONG).show()
                    main.post { stopSelf() }
                    return
                }
                val (cw, ch) = workSize(sw, sh, config.scale)
                Upscaler.fsr = config.fsr
                (sourceSize ?: screen()).let { Upscaler.width = it.first; Upscaler.height = it.second }
                engine = Engine(st, cw, ch, { screenDisplay.refreshRate }, getSystemService(PowerManager::class.java), config.light, config.turbo, config.fps, config.multiplier,
                    { s -> main.post {
                        // Battery temperature in 0.1 °C, read from the sticky broadcast.
                        val temp = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                            ?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
                        panel?.stats = if (temp > 0) "$s | " + tr("Battery", "Baterai") + " ${temp / 10}°C" else s
                    } },
                    { input -> main.post {
                        display = projection?.createVirtualDisplay("ZeroFG", cw, ch, resources.displayMetrics.densityDpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, input, null, null)
                    } })
                engine?.onFps = { real, out, made, ms ->
                    val load = engine?.load ?: 0f
                    main.post { panel?.addSample(real, out, made, ms); tune(real, load) }
                }
                engine?.force = config.force
                engine?.multiplier = config.multiplier
                engine?.captureThreads = Config.prefs(this@FgService).getInt("capture_threads", 2)
                if (config.method == CaptureMethod.SHIZUKU) engine?.poll { w, h -> capture?.capture(targetUid, w, h) }
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = false // the Engine owns the Surface
        }
        if (skipCapture) SkipCapture.keep(output)
        windows.addView(output, lp); views += output; screenView = output

        val pp = params(-2, -2, 0, type).apply { y = 80 }
        val gp = params(-2, -2, 0, type).apply { y = 320 }
        val overlayPanel = OverlayPanel(
            ctx, config,
            onMove = { dx, dy, view ->
                val target = if (view === panel?.graphView) gp else pp
                target.x += dx; target.y += dy; windows.updateViewLayout(view, target)
            },
            onGenerate = { engine?.generate = it },
            onConfig = ::applyConfig,
            onResetPosition = { view -> pp.x = 0; pp.y = 80; windows.updateViewLayout(view, pp) },
            onVisible = { output.visibility = if (it) View.VISIBLE else View.INVISIBLE },
            onStop = { stopSelf() }
        )
        panel = overlayPanel
        if (skipCapture) { SkipCapture.keep(overlayPanel.graphView); SkipCapture.keep(overlayPanel.view) }
        // Graph first, so the menu opens above it.
        windows.addView(overlayPanel.graphView, gp); views += overlayPanel.graphView
        windows.addView(overlayPanel.view, pp); views += overlayPanel.view
    }

    private fun rebuild() {
        val (w, h) = sourceSize ?: screen()
        val (cw, ch) = workSize(w, h, scale())
        Upscaler.fsr = config.fsr; Upscaler.width = w; Upscaler.height = h
        engine?.reconfigure(cw, ch, config.light, config.turbo) { s -> attach(cw, ch, s) }
    }

    // Dynamic resolution: 0 means off, so the user's fixed scale applies.
    private var dynamicScale = 0f
    private var lastScaleChange = 0L
    private fun scale() = if (dynamicScale > 0f) dynamicScale else config.scale

    /** Runs once per second while frames are flowing. */
    private fun tune(realFps: Float, load: Float) {
        val p = Config.prefs(this)
        Tuning.sourceFps = if (Tuning.sourceFps == 0f) realFps else Tuning.sourceFps * 0.7f + realFps * 0.3f
        Tuning.target = if (!p.getBoolean("adaptive", false)) 0 else p.getInt("adaptive_target", 0).let { if (it == 0) -1 else it }
        val now = android.os.SystemClock.uptimeMillis()
        if (!p.getBoolean("dyn_res", false)) {
            if (dynamicScale > 0f) { dynamicScale = 0f; rebuild() }
            return
        }
        // A rebuild causes a short hitch, so change at most every 5 seconds.
        if (now - lastScaleChange < 5000) return
        val min = p.getFloat("dyn_min", 0.3f)
        val max = p.getFloat("dyn_max", 0.7f).coerceAtLeast(min)
        val current = scale()
        val next = when {
            load > 0.85f -> current - 0.1f
            load < 0.55f -> current + 0.05f
            else -> current
        }.coerceIn(min, max)
        if (kotlin.math.abs(next - current) > 0.01f) {
            dynamicScale = next; lastScaleChange = now; rebuild()
        }
    }

    /** Apply overlay panel settings without stopping framegen. */
    private fun applyConfig(next: Config) {
        val old = config
        config = next
        next.save(this)
        engine?.force = next.force
        engine?.multiplier = next.multiplier
        engine?.fpsLimit = next.fps
        if (next.scale != old.scale || next.light != old.light || next.turbo != old.turbo || next.fsr != old.fsr ||
            (next.multiplier == UNLIMITED) != (old.multiplier == UNLIMITED)) {
            rebuild()
        }
    }

    private fun attach(w: Int, h: Int, surface: Surface) {
        main.post { display?.resize(w, h, resources.displayMetrics.densityDpi); display?.surface = surface }
    }

    private fun resize(w: Int, h: Int) {
        sourceSize = w to h
        val (cw, ch) = workSize(w, h, scale())
        engine?.resize(cw, ch) { s -> attach(cw, ch, s) }
    }

    override fun onConfigurationChanged(c: Configuration) {
        if (Build.VERSION.SDK_INT < 34 && ::config.isInitialized) screen().let { resize(it.first, it.second) }
    }

    override fun onDestroy() {
        running = false
        display?.release(); engine?.release(); projection?.stop()
        TouchService.onPackage = null
        TouchService.onShade = null
        TouchService.onStatusBar = null
        TouchService.instance?.checkWindows() // forget the last state
        if (targetUid > 0) runCatching { Shizuku.unbindUserService(captureArgs(), connection, true) }
        panel?.dispose(); panel = null
        views.forEach { runCatching { owm?.removeView(it) } }; views.clear()
    }
}
