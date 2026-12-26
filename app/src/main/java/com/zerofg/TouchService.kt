package com.zerofg

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/** Only owns the full overlay. Reads no screen content or input. */
class TouchService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return false }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.let { onPackage?.invoke(it.toString()) }
    }
    override fun onInterrupt() {}
    companion object { @Volatile var instance: TouchService? = null
        @Volatile var onPackage: ((String) -> Unit)? = null
    }
}
