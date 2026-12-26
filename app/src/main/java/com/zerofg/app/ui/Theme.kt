package com.zerofg.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.zerofg.Config

/** One Material You theme for the app and the overlay. */
@Composable
fun ZeroFgTheme(
    mode: String? = null,
    dynamic: Boolean? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val prefs = Config.prefs(context)
    val dark = when (mode ?: prefs.getString("theme_mode", "Sistem")) {
        "Terang" -> false
        "Gelap" -> true
        else -> isSystemInDarkTheme()
    }
    val useDynamic = (dynamic ?: prefs.getBoolean("dynamic_colors", true)) && Build.VERSION.SDK_INT >= 31
    val colors = when {
        useDynamic && dark -> dynamicDarkColorScheme(context)
        useDynamic -> dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}
