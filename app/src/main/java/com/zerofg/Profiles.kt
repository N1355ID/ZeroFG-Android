package com.zerofg

import android.content.Context
import org.json.JSONObject

/** Per-app profiles: a snapshot of every performance and overlay setting, keyed by package name. */
object Profiles {
    private const val PREFIX = "profile2:"
    private val keys = listOf("fps", "scale", "light", "force", "show_stats", "multiplier", "turbo", "fsr",
        "low_latency", "ultra_latency", "graph_real", "panel_graph", "graph_detached", "panel_compact",
        "dyn_res", "dyn_min", "dyn_max", "adaptive", "adaptive_target", "capture_threads")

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
                "fps", "multiplier", "adaptive_target", "capture_threads" -> edit.putInt(key, json.getInt(key))
                "scale", "dyn_min", "dyn_max" -> edit.putFloat(key, json.getDouble(key).toFloat())
                else -> edit.putBoolean(key, json.getBoolean(key))
            }
        }
        edit.apply()
    }

    /** Puts one app's profile back to the default settings. */
    fun reset(c: Context, game: String) {
        val json = JSONObject()
            .put("fps", 30).put("scale", 0.35).put("light", true).put("force", false).put("show_stats", true)
            .put("multiplier", 2).put("turbo", true).put("fsr", false).put("low_latency", true)
            .put("ultra_latency", false).put("graph_real", true).put("panel_graph", true)
            .put("graph_detached", false).put("panel_compact", false).put("dyn_res", false)
            .put("dyn_min", 0.3).put("dyn_max", 0.7).put("adaptive", false).put("adaptive_target", 0).put("capture_threads", 2)
        Config.prefs(c).edit().putString(PREFIX + game, json.toString()).apply()
    }

    fun list(c: Context) = Config.prefs(c).all.keys.filter { it.startsWith(PREFIX) }.map { it.removePrefix(PREFIX) }.sorted()
    fun delete(c: Context, game: String) = Config.prefs(c).edit().remove(PREFIX + game).apply()
}
