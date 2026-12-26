package com.zerofg

import android.content.Context
import org.json.JSONObject

/** Per-app profiles: a snapshot of every performance and overlay setting, keyed by package name. */
object Profiles {
    private const val PREFIX = "profile2:"
    private val keys = listOf("fps", "scale", "light", "force", "show_stats", "multiplier", "turbo", "fsr",
        "low_latency", "ultra_latency", "graph_real", "panel_graph", "graph_detached", "panel_compact",
        "dyn_res", "dyn_min", "dyn_max", "adaptive", "adaptive_target")

    fun snapshot(c: Context) {
        val p = Config.prefs(c)
        val game = p.getString("game", "").orEmpty()
        if (game.isEmpty()) return
        val json = JSONObject()
        keys.forEach { key -> p.all[key]?.let { json.put(key, it) } }
        p.edit().putString(PREFIX + game, json.toString()).apply()
    }

    /** Copies the app's profile into the live settings. Without one, the current settings stay. */
    fun apply(c: Context, game: String) {
        val p = Config.prefs(c)
        val json = runCatching { JSONObject(p.getString(PREFIX + game, "")!!) }.getOrNull() ?: return
        val edit = p.edit()
        keys.filter(json::has).forEach { key ->
            when (key) {
                "fps", "multiplier", "adaptive_target" -> edit.putInt(key, json.getInt(key))
                "scale", "dyn_min", "dyn_max" -> edit.putFloat(key, json.getDouble(key).toFloat())
                else -> edit.putBoolean(key, json.getBoolean(key))
            }
        }
        edit.apply()
    }

    fun list(c: Context) = Config.prefs(c).all.keys.filter { it.startsWith(PREFIX) }.map { it.removePrefix(PREFIX) }.sorted()
    fun delete(c: Context, game: String) = Config.prefs(c).edit().remove(PREFIX + game).apply()
}
