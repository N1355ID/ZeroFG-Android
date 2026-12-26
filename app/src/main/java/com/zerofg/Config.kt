package com.zerofg

import android.content.Context

/** All framegen settings in one place; used by the UI and the service. */
data class Config(
    val method: CaptureMethod,
    val fullscreen: Boolean,
    val game: String,
    val fps: Int,
    val scale: Float,
    val light: Boolean,
    val force: Boolean,
    val showStats: Boolean,
    val multiplier: Int,
    val turbo: Boolean,
    val fsr: Boolean = false
) {
    fun save(c: Context) {
        prefs(c).edit()
            .putString("capture", method.name).putBoolean("overlay_full", fullscreen)
            .putString("game", game).putInt("fps", fps).putFloat("scale", scale)
            .putBoolean("light", light).putBoolean("force", force).putBoolean("show_stats", showStats)
            .putInt("multiplier", multiplier).putBoolean("turbo", turbo).putBoolean("fsr", fsr)
            .apply()
        Profiles.snapshot(c)
    }

    /** Turbo, Saver, Balanced, Sharp. Used by Settings and the overlay panel. */
    fun presets() = listOf(
        copy(fps = 30, scale = 0.3f, light = true, turbo = true),
        copy(fps = 30, scale = 0.35f, light = true, turbo = true),
        copy(fps = 30, scale = 0.5f, light = true, turbo = false),
        copy(fps = 30, scale = 0.7f, light = false, turbo = false)
    )

    companion object {
        fun prefs(c: Context) = c.getSharedPreferences("zero_fg_settings", Context.MODE_PRIVATE)

        fun load(c: Context, sdk: Int = android.os.Build.VERSION.SDK_INT): Config {
            val p = prefs(c)
            val defaultMethod = if (sdk in 31..33) CaptureMethod.SHIZUKU else CaptureMethod.PROJECTION
            return Config(
                method = runCatching { CaptureMethod.valueOf(p.getString("capture", "")!!) }.getOrDefault(defaultMethod),
                fullscreen = p.getBoolean("overlay_full", sdk >= 31),
                game = p.getString("game", "").orEmpty(),
                fps = p.getInt("fps", 30),
                scale = p.getFloat("scale", 0.35f),
                light = p.getBoolean("light", true),
                force = p.getBoolean("force", false),
                showStats = p.getBoolean("show_stats", true),
                // 0 = Auto, -1 = Max
                multiplier = p.getInt("multiplier", 2).let { if (it == 0 || it == UNLIMITED) it else it.coerceIn(2, MAX_MULTIPLIER) },
                turbo = p.getBoolean("turbo", true),
                fsr = p.getBoolean("fsr", false)
            )
        }
    }
}
