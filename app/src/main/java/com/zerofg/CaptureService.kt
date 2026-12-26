package com.zerofg

import android.hardware.HardwareBuffer
import android.os.IBinder
import kotlin.system.exitProcess

/** Runs as shell via Shizuku. Captures ONLY the game uid layers (hidden API, Android 12-13). */
class CaptureService : ICapture.Stub() {
    private val surface = Class.forName("android.view.SurfaceControl")
    private val argsClass = Class.forName("android.view.SurfaceControl\$DisplayCaptureArgs")
    private val builderClass = Class.forName("android.view.SurfaceControl\$DisplayCaptureArgs\$Builder")

    // Reflection and arguments are prepared once; only captureDisplay runs per frame.
    private val tokenMethod = surface.getMethod("getInternalDisplayToken")
    private val captureMethod = surface.getMethod("captureDisplay", argsClass)
    private val setUid = builderClass.getMethod("setUid", Long::class.javaPrimitiveType)
    private val setSize = builderClass.getMethod("setSize", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
    private val build = builderClass.getMethod("build")
    private var key = Triple(0, 0, 0)
    private var args: Any? = null

    @Synchronized private fun args(uid: Int, w: Int, h: Int): Any {
        args?.let { if (key == Triple(uid, w, h)) return it }
        val builder = builderClass.getConstructor(IBinder::class.java).newInstance(tokenMethod.invoke(null) as IBinder)
        setUid.invoke(builder, uid.toLong())
        setSize.invoke(builder, w, h)
        return build.invoke(builder)!!.also { key = Triple(uid, w, h); args = it }
    }

    override fun capture(uid: Int, w: Int, h: Int): HardwareBuffer? {
        val shot = captureMethod.invoke(null, args(uid, w, h))
        // Failed (e.g. screen changed): rebuild the arguments on the next attempt.
        if (shot == null) { args = null; return null }
        return shot.javaClass.getMethod("getHardwareBuffer").invoke(shot) as HardwareBuffer
    }

    override fun destroy() { exitProcess(0) }
}
