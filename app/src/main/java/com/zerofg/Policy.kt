package com.zerofg

enum class CaptureMethod { SHIZUKU, PROJECTION }

/** null = supported, otherwise the reason shown to the user. */
fun captureIssue(method: CaptureMethod, fullscreen: Boolean, sdk: Int, skipCapture: Boolean = false): String? = when {
    method == CaptureMethod.SHIZUKU && sdk !in 31..33 -> tr("Shizuku capture only works on Android 12-13.", "Shizuku Capture hanya untuk Android 12-13.")
    method == CaptureMethod.PROJECTION && fullscreen && sdk < 34 && !(skipCapture && sdk >= 31) ->
        tr("Fullscreen MediaProjection needs Android 14+ because the overlay gets recorded too. Choose Window, use Shizuku, or try the experimental option in Settings.",
            "MediaProjection layar penuh butuh Android 14+ karena overlay ikut terekam. Pilih Jendela, pakai Shizuku, atau coba opsi eksperimental di Pengaturan.")
    else -> null
}
/** Normal: interpolate only if the screen has a free slot. Force: every frame. Heat >= SEVERE (3) always stops. */
fun shouldInterpolate(intervalMs: Float, refreshHz: Float, thermal: Int, force: Boolean = false) =
    thermal < 3 && (force || (intervalMs < 500f && intervalMs > 1500f / refreshHz))

const val MAX_MULTIPLIER = 16
/** Multiplier value for "Max": as many mid frames as the GPU can finish. */
const val UNLIMITED = -1
/** Safety ceiling for Max mode. */
const val MAX_MIDS = 63
/** Source FPS value for "no limit". */
const val NO_FPS_LIMIT = 0

/** Mid frames per pair: limited by the multiplier and the screen slots in one interval. */
fun midCount(intervalMs: Float, refreshHz: Float, multiplier: Int, force: Boolean = false): Int {
    if (force) return multiplier - 1
    val slots = kotlin.math.floor(intervalMs * refreshHz / 1000f + 0.5f).toInt()
    return minOf(multiplier, maxOf(slots, 2)) - 1
}

/** Auto: fill the screen refresh from the game FPS, e.g. 30 fps at 120 Hz = 4x. */
fun autoMultiplier(refreshHz: Float, gameFps: Int) = kotlin.math.round(refreshHz / gameFps).toInt().coerceIn(2, MAX_MULTIPLIER)

/**
 * Capture rate: the chosen limit, never above the screen refresh except in Max mode.
 * The multiplier limits capture only when mid frames are forced.
 */
fun sourceFps(limit: Int, refreshHz: Float, multiplier: Int, force: Boolean = false): Int {
    val wanted = if (limit == NO_FPS_LIMIT) 1000 else limit
    if (multiplier == UNLIMITED) return wanted
    return minOf(wanted, kotlin.math.round(refreshHz / if (force) multiplier else 1).toInt()).coerceAtLeast(1)
}

/**
 * Delay between presented frames (ms) for x[n]. Idle GPU: interval / n (even).
 * Busy GPU: one vsync slot, so source FPS does not drop.
 */
fun realDelayMs(intervalMs: Float, workMs: Float, refreshHz: Float, n: Int = 2): Long {
    val vsync = 1000f / refreshHz
    val delay = minOf(intervalMs / n, maxOf(vsync, (intervalMs - workMs) / (n - 1)))
    return kotlin.math.ceil(delay.coerceIn(vsync, 250f)).toLong()
}

/** Processing size. Short side at least 240 px (or the screen size if smaller). */
fun workSize(w: Int, h: Int, scale: Float): Pair<Int, Int> {
    val short = minOf(w, h).coerceAtLeast(1)
    val s = (maxOf(short * scale, 240f) / short).coerceAtMost(1f)
    fun even(v: Int) = kotlin.math.round(v * s).toInt().coerceAtLeast(64) and 1.inv()
    return even(w) to even(h)
}
