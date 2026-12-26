package com.zerofg.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.zerofg.app.ui.ZeroFgApp
import com.zerofg.app.ui.ZeroFgTheme
import com.zerofg.app.ui.OnboardingScreen
import com.zerofg.app.ui.TERMS_VERSION
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.zerofg.Lang.load(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        applyImmersiveMode(com.zerofg.Config.prefs(this).getBoolean("fullscreen", true))

        val prefs = com.zerofg.Config.prefs(this)
        setContent {
            // The app (and its GPU probe) only starts after the terms are accepted.
            var accepted by remember { mutableStateOf(prefs.getInt("tos_accepted", 0) >= TERMS_VERSION) }
            if (accepted) ZeroFgApp(onImmersiveChanged = { enabled -> applyImmersiveMode(enabled) })
            else ZeroFgTheme {
                OnboardingScreen(
                    onAccept = { prefs.edit().putInt("tos_accepted", TERMS_VERSION).apply(); accepted = true },
                    onDecline = { finish() }
                )
            }
        }
    }

    private fun applyImmersiveMode(enabled: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
