package com.zerofg

import android.content.Context
import com.zerofg.app.NativeZeroFg
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** App language: "system", "en", or "id". Compose state, so the UI updates at once. */
object Lang {
    var choice by mutableStateOf("system")
        private set

    val indonesian: Boolean
        get() = when (choice) {
            "id" -> true
            "en" -> false
            // Java uses the legacy code "in" for Indonesian on some Android versions.
            else -> Locale.getDefault().language.let { it == "in" || it == "id" }
        }

    fun load(c: Context) { choice = Config.prefs(c).getString("language", "system") ?: "system" }

    fun set(c: Context, value: String) {
        choice = value
        Config.prefs(c).edit().putString("language", value).apply()
        NativeZeroFg.setIndonesian(indonesian)
    }
}

fun tr(en: String, id: String) = if (Lang.indonesian) id else en
