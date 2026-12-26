package com.zerofg

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.util.Date

/**
 * Keeps enough to explain a force close. Java exceptions are caught here; native (driver) crashes cannot be,
 * so they are read after the next start from the system exit reasons and this app's own logcat.
 */
object CrashLog {
    private fun file(c: Context) = File(c.filesDir, "crash.log")

    @Synchronized
    fun note(c: Context, text: String) {
        runCatching {
            val f = file(c)
            if (f.length() > 64_000) f.writeText(f.readText().takeLast(32_000))
            f.appendText("${Date()}  $text\n")
        }
    }

    private fun logcat(vararg args: String) = runCatching {
        ProcessBuilder("logcat", "-d", *args).redirectErrorStream(true).start().inputStream.bufferedReader().use { it.readText() }
    }.getOrElse { "logcat: ${it.message}" }

    /** Call off the UI thread. */
    fun report(c: Context): String = buildString {
        append("ZeroFG | ${Build.MANUFACTURER} ${Build.MODEL} | SDK ${Build.VERSION.SDK_INT} | driver=")
        append(Driver.selected(c).ifEmpty { "system" }).append("\n\n== App log ==\n")
        append(runCatching { file(c).readText().takeLast(12_000) }.getOrDefault("(empty)"))
        if (Build.VERSION.SDK_INT >= 30) {
            append("\n== Exit reasons ==\n")
            c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(c.packageName, 0, 5).forEach {
                val kind = when (it.reason) {
                    ApplicationExitInfo.REASON_CRASH -> "CRASH"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE CRASH"
                    ApplicationExitInfo.REASON_ANR -> "ANR"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW MEMORY"
                    else -> "reason ${it.reason}"
                }
                append("${Date(it.timestamp)}  $kind status=${it.status} ${it.description.orEmpty()}\n")
            }
        }
        append("\n== Crash buffer ==\n").append(logcat("-b", "crash", "-t", "150").takeLast(20_000))
        append("\n== Recent log ==\n").append(logcat("-t", "200").takeLast(16_000))
    }
}

/** Installs the handler before any activity or service starts. */
class ZeroFgApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            CrashLog.note(this, "UNCAUGHT on ${thread.name}\n${error.stackTraceToString()}")
            next?.uncaughtException(thread, error)
        }
    }
}
