package com.zerofg

import android.content.Context
import android.os.Build
import android.view.SurfaceControl
import android.view.View
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Experimental (Android 12-13): marks an overlay window "skip screenshot", so it stays on the
 * screen but is left out of MediaProjection. Uses hidden Android APIs; a ROM may ignore it.
 */
object SkipCapture {
    const val KEY = "skip_capture"

    fun available(sdk: Int = Build.VERSION.SDK_INT) = sdk in 31..33
    fun enabled(c: Context) = available() && Config.prefs(c).getBoolean(KEY, false)

    private val transaction by lazy { SurfaceControl.Transaction() }
    private val methods by lazy {
        HiddenApiBypass.addHiddenApiExemptions("Landroid/view/")
        val root = View::class.java.getMethod("getViewRootImpl")
        val surface = Class.forName("android.view.ViewRootImpl").getMethod("getSurfaceControl")
        val skip = SurfaceControl.Transaction::class.java
            .getMethod("setSkipScreenshot", SurfaceControl::class.java, Boolean::class.javaPrimitiveType)
        Triple(root, surface, skip)
    }

    /** False when the window has no surface yet or the ROM does not offer the API. */
    fun apply(view: View): Boolean = runCatching {
        val (root, surface, skip) = methods
        val control = surface.invoke(root.invoke(view)) as SurfaceControl
        check(control.isValid)
        skip.invoke(transaction, control, true)
        transaction.apply()
    }.isSuccess

    /** Android may recreate a window's surface, so the mark is renewed before every draw. */
    fun keep(view: View) {
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener { apply(v); true }
            }
            override fun onViewDetachedFromWindow(v: View) {}
        })
    }
}
