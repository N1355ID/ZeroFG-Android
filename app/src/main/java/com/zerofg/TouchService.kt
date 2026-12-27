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
 * notifications and the control center. Never reads the text or views inside a window.
 */
class TouchService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var shadeOpen = false
    private val recheck = Runnable { checkShade() }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; handler.removeCallbacks(recheck); return false }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            event.packageName?.let { onPackage?.invoke(it.toString()) }
        checkShade()
    }
    override fun onInterrupt() {}

    /** A system window at the top that is taller than a status bar: shade, control center or heads-up. */
    fun checkShade() {
        handler.removeCallbacks(recheck)
        val listener = onShade ?: run { shadeOpen = false; return }
        val metrics = resources.displayMetrics
        val limit = (64 * metrics.density).toInt()
        val open = runCatching {
            windows.any {
                if (it.type != AccessibilityWindowInfo.TYPE_SYSTEM) false else {
                    val r = Rect()
                    it.getBoundsInScreen(r)
                    r.top <= limit / 2 && r.height() > limit && r.width() > metrics.widthPixels * 0.3f
                }
            }
        }.getOrDefault(false)
        if (open != shadeOpen) { shadeOpen = open; listener(open) }
        // Look again while open, in case the closing event is missed.
        if (open) handler.postDelayed(recheck, 500)
    }

    companion object {
        @Volatile var instance: TouchService? = null
        @Volatile var onPackage: ((String) -> Unit)? = null
        @Volatile var onShade: ((Boolean) -> Unit)? = null
    }
}
