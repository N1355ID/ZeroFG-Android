package com.zerofg.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.zerofg.Config
import com.zerofg.Driver
import com.zerofg.Lang
import com.zerofg.tr
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Page(val en: String, val id: String, val icon: ImageVector) {
    HOME("Home", "Beranda", Icons.Filled.Home),
    SETTINGS("Settings", "Pengaturan", Icons.Filled.Tune),
    SYSTEM("System", "Sistem", Icons.Filled.PhoneAndroid),
    ABOUT("About", "Tentang", Icons.Filled.Info)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZeroFgApp(onImmersiveChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Config.prefs(context) }
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    var config by remember { mutableStateOf(Config.load(context)) }
    var themeMode by remember { mutableStateOf(prefs.getString("theme_mode", "Sistem") ?: "Sistem") }
    var dynamic by remember { mutableStateOf(prefs.getBoolean("dynamic_colors", true)) }
    var immersive by remember { mutableStateOf(prefs.getBoolean("fullscreen", true)) }
    var report by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Saveable: screen rotation does not replay the splash.
    var switchedFrom by rememberSaveable { mutableStateOf(Driver.takeSwitch(context)) }
    var splash by rememberSaveable { mutableStateOf(switchedFrom == null) }

    fun probe() {
        scope.launch {
            checking = true
            report = withContext(Dispatchers.IO) {
                runCatching { Driver.probe(context) }
                    .getOrElse { tr("Check failed: ", "Pemeriksaan gagal: ") + "${it.message}\nCORE_READY=false" }
            }
            checking = false
        }
    }
    // The report is rebuilt when the language changes.
    LaunchedEffect(Lang.indonesian) { probe() }
    // The overlay panel can change settings; re-read them when returning to the app.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) config = Config.load(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    fun update(next: Config) { config = next; next.save(context) }

    ZeroFgTheme(themeMode, dynamic) {
        Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = { TopAppBar(title = { Text("ZeroFG Android") }) },
            bottomBar = {
                NavigationBar {
                    Page.entries.forEach {
                        NavigationBarItem(
                            selected = page == it,
                            onClick = { page = it },
                            icon = { Icon(it.icon, null) },
                            label = { Text(tr(it.en, it.id)) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (page) {
                    Page.HOME -> HomePage(config, report, ::update) { page = Page.SETTINGS }
                    Page.SETTINGS -> SettingsPage(
                        config, ::update,
                        themeMode, { themeMode = it; prefs.edit().putString("theme_mode", it).apply() },
                        dynamic, { dynamic = it; prefs.edit().putBoolean("dynamic_colors", it).apply() },
                        immersive, {
                            immersive = it
                            prefs.edit().putBoolean("fullscreen", it).apply()
                            onImmersiveChanged(it)
                        }
                    )
                    Page.SYSTEM -> SystemPage(report, checking, ::probe) { Driver.select(context, it) }
                    Page.ABOUT -> AboutPage()
                }
            }
        }
        switchedFrom?.let { from ->
            val result = if (checking || report.isEmpty()) null else "CORE_READY=true" in report
            DriverSwitchScreen(from, Driver.selected(context), result) { switchedFrom = null }
        }
        if (splash) SplashScreen(Driver.selected(context)) { splash = false }
        }
    }
}
