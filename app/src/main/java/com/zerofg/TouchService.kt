package com.zerofg

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Owns the full overlay and watches window positions, so the overlay can step aside for
 * the status bar,
 * notifications and the control center. Never reads the text or views inside a window.
 */
class TouchService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var shadeOpen = false
    private var barBottom = 0
    private val recheck = Runnable { checkWindows() }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; handler.removeCallbacks(recheck); return false }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            event.packageName?.let { onPackage?.invoke(it.toString()) }
        checkWindows()
    }
    override fun onInterrupt() {}

    /**
     * Looks at system windows that start at the top of the screen. A short, full-width one is the
     * status bar; a taller one is the shade, the control center or a heads-up notification.
     */
    fun checkWindows() {
        handler.removeCallbacks(recheck)
        val shade = onShade
        val bar = onStatusBar
        if (shade == null) shadeOpen = false
        if (bar == null) barBottom = 0
        if (shade == null && bar == null) return
        val metrics = resources.displayMetrics
        val limit = (64 * metrics.density).toInt()
        var open = false
        var bottom = 0
        runCatching {
            for (window in windows) {
                if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM) continue
                val r = Rect()
                window.getBoundsInScreen(r)
                if (r.top > limit / 2) continue
                if (r.height() > limit) {
                    if (r.width() > metrics.widthPixels * 0.3f) open = true
                } else if (r.width() > metrics.widthPixels * 0.9f) bottom = maxOf(bottom, r.bottom)
            }
        }
        if (shade != null && open != shadeOpen) { shadeOpen = open; shade(open) }
        if (bar != null && bottom != barBottom) { barBottom = bottom; bar(bottom) }
        // Look again while something is showing, in case the closing event is missed.
        if (open || bottom > 0) handler.postDelayed(recheck, 500)
    }

    companion object {
        @Volatile var instance: TouchService? = null
        @Volatile var onPackage: ((String) -> Unit)? = null
        @Volatile var onShade: ((Boolean) -> Unit)? = null
        /** Bottom edge of the visible status bar in pixels, 0 while it is hidden. */
        @Volatile var onStatusBar: ((Int) -> Unit)? = null
    }
}
