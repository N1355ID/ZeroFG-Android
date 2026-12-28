package com.zerofg.app.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.setValue
import com.zerofg.Config
import com.zerofg.FgService
import com.zerofg.Lang
import com.zerofg.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

private enum class Category(val icon: ImageVector) {
    FRAMEGEN(Icons.Filled.Bolt), QUALITY(Icons.Filled.Image), FPS(Icons.Filled.Speed),
    OVERLAY(Icons.Filled.Layers), CAPTURE(Icons.Filled.Videocam), APP(Icons.Filled.Palette);

    val title get() = when (this) {
        FRAMEGEN -> tr("Framegen", "Framegen")
        QUALITY -> tr("Image quality", "Kualitas gambar")
        FPS -> tr("FPS and graph", "FPS dan grafik")
        OVERLAY -> tr("Overlay panel", "Panel overlay")
        CAPTURE -> tr("Capture and latency", "Capture dan latensi")
        APP -> tr("App", "Aplikasi")
    }
    val summary get() = when (this) {
        FRAMEGEN -> tr("Multiplier, frame insertion, adaptive", "Pengganda, sisipan frame, adaptif")
        QUALITY -> tr("Preset, resolution, mode, FSR", "Preset, resolusi, mode, FSR")
        FPS -> tr("Source FPS and FPS graph", "FPS sumber dan grafik FPS")
        OVERLAY -> tr("Statistics, position, notifications", "Statistik, posisi, notifikasi")
        CAPTURE -> tr("Shizuku capture and latency", "Capture Shizuku dan latensi")
        APP -> tr("Theme and language", "Tema dan bahasa")
    }
}

@Composable
fun SettingsPage(
    config: Config, update: (Config) -> Unit,
    themeMode: String = "", onThemeMode: (String) -> Unit = {},
    dynamic: Boolean = false, onDynamic: (Boolean) -> Unit = {},
    immersive: Boolean = false, onImmersive: (Boolean) -> Unit = {},
    /** Only the settings stored in an app profile, for the profile pop-up. */
    profileOnly: Boolean = false
) {
    val context = LocalContext.current
    var opened by rememberSaveable { mutableStateOf<Category?>(null) }

    // One category's settings. The profile pop-up lists several of these in a single page.
    fun LazyListScope.settings(category: Category) {
        when (category) {
            Category.FRAMEGEN -> {
                item {
                    SectionCard(tr("Frame multiplier", "Pengganda frame"), tr("Auto follows the screen refresh rate. Higher multipliers are heavier on the GPU. Max generates as many frames as the GPU can; the screen still shows at most its refresh rate.",
                        "Auto mengikuti refresh layar. Makin tinggi pengganda, makin berat untuk GPU. Max membuat frame sebanyak yang GPU sanggup; layar tetap hanya menampilkan sebatas refresh rate-nya.")) {
                        MultiplierChoice(config.multiplier) { update(config.copy(multiplier = it)) }
                    }
                }
                item {
                    SectionCard(tr("Frame insertion", "Penyisipan frame")) {
                        SwitchRow(tr("Force mid frames", "Paksa sisipan"), tr("Insert on every frame. Runs hotter.", "Sisipkan di setiap frame. Lebih panas."), config.force) {
                            update(config.copy(force = it))
                        }
                    }
                }
                item { AdaptiveCard() }
            }
            Category.QUALITY -> {
                item {
                    SectionCard("Preset") {
                        val presets = config.presets()
                        Choice(listOf(0 to "Turbo", 1 to tr("Saver", "Hemat"), 2 to tr("Balanced", "Sedang"), 3 to tr("Sharp", "Tajam")), presets.indexOf(config)) {
                            update(presets[it])
                        }
                    }
                }
                item {
                    SectionCard(tr("Processing resolution", "Resolusi olah") + ": ${(config.scale * 100).roundToInt()}%",
                        tr("Lower is lighter. Minimum 240 px.", "Makin rendah makin ringan. Minimal 240 px.")) {
                        Slider(
                            value = config.scale,
                            onValueChange = { update(config.copy(scale = (it * 20).roundToInt() / 20f)) },
                            valueRange = 0.25f..1f,
                            steps = 14
                        )
                    }
                }
                item {
                    SectionCard("Mode") {
                        Choice(listOf(false to "Zero", true to "ReallyZero"), config.light) { update(config.copy(light = it)) }
                        Text(if (config.light) tr("Light model. Suits most phones.", "Model ringan. Cocok untuk kebanyakan HP.")
                            else tr("Heavy model. Better picture, 3-5x more GPU work.", "Model berat. Gambar lebih bagus, beban GPU 3-5x."),
                            style = MaterialTheme.typography.bodySmall)
                        SwitchRow(tr("Turbo motion", "Turbo gerak"), tr("Motion search at quarter resolution (ReallyZero). Faster, slightly more halo.",
                            "Cari gerakan di seperempat resolusi (ReallyZero). Lebih cepat, halo sedikit lebih banyak."), config.turbo) {
                            update(config.copy(turbo = it))
                        }
                        OutlinedButton({ update(config.copy(light = false, turbo = false)) }) { Text(tr("Anti-artifact (Zero mode)", "Anti artefak (mode Zero)")) }
                    }
                }
                item {
                    SectionCard(tr("FSR 1 upscaler", "Upscaler FSR 1"), tr("Sharper upscaling to full screen with AMD FSR 1 (EASU + RCAS). Uses more GPU.",
                        "Upscale layar penuh lebih tajam dengan AMD FSR 1 (EASU + RCAS). Lebih berat untuk GPU.")) {
                        SwitchRow(tr("Enabled", "Aktif"), tr("Scale with FSR 1.", "Upscale dengan FSR 1."), config.fsr) { update(config.copy(fsr = it)) }
                    }
                }
                item { DynamicResCard() }
            }
            Category.FPS -> {
                item {
                    SectionCard(tr("Source FPS", "FPS sumber"), tr("Match your game's FPS. For 120 output pick 60 (2x). ∞ takes every captured frame.",
                        "Samakan dengan FPS game. Output 120: pilih 60 (2x). ∞ mengambil semua frame yang tertangkap.")) {
                        FpsSlider(config.fps) { update(config.copy(fps = it)) }
                    }
                }
                item {
                    SectionCard(tr("FPS graph", "Grafik FPS")) {
                        PrefSwitch(tr("Show graph", "Tampilkan grafik"), tr("Real FPS, framegen FPS, and latency.", "FPS asli, FPS framegen, dan latensi."), "panel_graph", true)
                        PrefSwitch(tr("Real + FG", "Asli + FG"), tr("Off: only generated frames on screen and graph.", "Mati: layar dan grafik hanya frame framegen."), "graph_real", true)
                    }
                }
            }
            Category.OVERLAY -> item {
                SectionCard(tr("Overlay panel", "Panel overlay")) {
                    SwitchRow(tr("Overlay statistics", "Statistik di overlay"), tr("FPS, processing time, and temperature.", "FPS, waktu proses, dan suhu."), config.showStats) {
                        update(config.copy(showStats = it))
                    }
                    PrefSwitch(tr("Compact statistics", "Statistik ringkas"), tr("One line of info.", "Info satu baris."), "panel_compact", false)
                    if (!profileOnly) {
                        PrefSwitch(tr("Lock position", "Kunci posisi"), tr("Panel cannot be dragged.", "Panel tidak bisa digeser."), "panel_locked", false)
                        PrefSwitch(tr("Show notifications", "Tampilkan notifikasi"), tr("Hide the overlay while notifications or the control center are open. Applies on next start.",
                            "Sembunyikan overlay saat notifikasi atau control center terbuka. Berlaku saat Mulai berikutnya."), "hide_on_shade", true)
                        PrefSwitch(tr("Keep status bar", "Bar atas tetap tampil"), tr("Fullscreen mode: do not cover the status bar while it is showing. Applies on next start.",
                            "Mode layar penuh: bar atas tidak ditutupi saat sedang tampil. Berlaku saat Mulai berikutnya."), "keep_status_bar", true)
                        OpacitySlider()
                    }
                }
            }
            Category.CAPTURE -> {
                item {
                    SectionCard(tr("Latency", "Latensi")) {
                        PrefSwitch(tr("Low latency", "Latensi rendah"), tr("Show frames as soon as possible.", "Tampilkan frame secepatnya."), "low_latency", true)
                        PrefSwitch(tr("Ultra latency", "Latensi ultra"), tr("2x at most, extra Shizuku capture. Uses more GPU.", "Maksimal 2x, capture Shizuku ekstra. GPU lebih berat."), "ultra_latency", false)
                    }
                }
                item { CaptureThreadsCard() }
                if (!profileOnly) item { ExperimentalCard() }
            }
            Category.APP -> {
                item {
                    SectionCard(tr("Theme", "Tema")) {
                        // The stored value stays the same; only the label is translated.
                        Choice(listOf("Sistem" to tr("System", "Sistem"), "Terang" to tr("Light", "Terang"), "Gelap" to tr("Dark", "Gelap")), themeMode, onThemeMode)
                        SwitchRow(tr("Dynamic colors", "Warna dinamis"), tr("Follow the wallpaper (Android 12+).", "Ikuti wallpaper (Android 12+)."), dynamic, onDynamic)
                        SwitchRow(tr("Immersive mode", "Mode imersif"), tr("Hide system bars inside the app.", "Sembunyikan bilah sistem di aplikasi."), immersive, onImmersive)
                    }
                }
                item {
                    val languageContext = LocalContext.current
                    SectionCard(tr("Language", "Bahasa")) {
                        Choice(listOf("system" to tr("System", "Sistem"), "en" to "English", "id" to "Indonesia"), Lang.choice) {
                            Lang.set(languageContext, it)
                        }
                    }
                }
            }
        }
    }

    PageList {
        if (!profileOnly && config.game.isNotEmpty()) item {
            Text(tr("These settings are saved for ", "Pengaturan ini tersimpan untuk ") + remember(config.game) { appName(context, config.game) },
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        }
        if (FgService.running) item {
            Text(tr("Stop, then Start again to apply performance settings (or change them in the overlay panel).",
                "Stop lalu Mulai lagi agar pengaturan performa berlaku (atau ubah lewat panel overlay)."),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        }
        if (profileOnly) Category.entries.filter { it != Category.APP }.forEach { category ->
            item { Text(category.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary) }
            settings(category)
        } else items(Category.entries) { category ->
            ElevatedCard({ opened = category }, Modifier.fillMaxWidth().pressBounce()) {
                ListItem(
                    headlineContent = { Text(category.title) },
                    supportingContent = { Text(category.summary) },
                    leadingContent = { Icon(category.icon, null, tint = MaterialTheme.colorScheme.primary) },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }

    opened?.let { category ->
        PanelDialog(onClose = { opened = null }, sideways = true) { close ->
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Kembali")) }
                        Text(category.title, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
                    }
                    PageList { settings(category) }
                }
            }
        }
    }
}

@Composable
private fun CaptureThreadsCard() {
    val context = LocalContext.current
    var threads by remember { mutableStateOf(Config.prefs(context).getInt("capture_threads", 2)) }
    SectionCard(tr("Shizuku capture threads", "Thread capture Shizuku"), tr("More threads can capture more frames when each capture is slow, at the cost of GPU and battery. Applies on next start.",
        "Lebih banyak thread bisa menangkap lebih banyak frame saat tiap capture lambat, tapi lebih boros GPU dan baterai. Berlaku saat Mulai berikutnya.")) {
        Choice(listOf(2 to "2", 3 to "3", 4 to "4"), threads) {
            threads = it
            Config.prefs(context).edit().putInt("capture_threads", it).apply()
            com.zerofg.Profiles.snapshot(context)
        }
    }
}

@Composable
private fun ExperimentalCard() {
    val context = LocalContext.current
    SectionCard(tr("Experimental", "Eksperimental"), tr("Android 12-13 only. Hides the overlay from MediaProjection, so fullscreen works and window mode has no black box. Uses hidden Android APIs and may fail on some ROMs. If the picture freezes, press Stop and turn this off. Screenshots will not show the overlay either. Applies on next start.",
        "Khusus Android 12-13. Menyembunyikan overlay dari MediaProjection, jadi layar penuh bisa dipakai dan mode jendela tanpa kotak hitam. Memakai API tersembunyi Android dan bisa gagal di sebagian ROM. Kalau gambar macet, tekan Stop lalu matikan ini. Screenshot juga tidak akan menampilkan overlay. Berlaku saat Mulai berikutnya.")) {
        if (com.zerofg.SkipCapture.available()) PrefSwitch(tr("Hide overlay from capture", "Sembunyikan overlay dari capture"),
            tr("For MediaProjection.", "Untuk MediaProjection."), com.zerofg.SkipCapture.KEY, false)
        else Text(tr("Not available on this Android version.", "Tidak tersedia di versi Android ini."), style = MaterialTheme.typography.bodySmall)
    }
}

/** Full-screen panel with a small draggable scrollbar on the right edge. */
@Composable
fun LicenseDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val file = tr("licenses.txt", "licenses_id.txt")
    val text = remember(file) { context.assets.open(file).bufferedReader().use { it.readText() } }
    val scroll = rememberScrollState()
    PanelDialog(onClose = onClose) { close ->
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("About & Licenses", "Tentang & Lisensi"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = close) { Text(tr("Close", "Tutup")) }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val density = LocalDensity.current
                    val track = constraints.maxHeight.toFloat()
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 16.dp)) {
                        Text(text, style = MaterialTheme.typography.bodySmall)
                    }
                    // maxValue is unknown before the first layout.
                    val max = scroll.maxValue
                    if (max in 1 until Int.MAX_VALUE) {
                        val minThumb = with(density) { 40.dp.toPx() }
                        val thumb = maxOf(track * track / (track + max), minThumb).coerceAtMost(track)
                        val travel = track - thumb
                        // The touch area is wider than the visible line.
                        Box(
                            Modifier.align(Alignment.TopEnd)
                                .offset { IntOffset(0, (scroll.value.toFloat() / max * travel).roundToInt()) }
                                .width(16.dp)
                                .height(with(density) { thumb.toDp() })
                                .draggable(
                                    rememberDraggableState { delta -> if (travel > 0f) scroll.dispatchRawDelta(delta * max / travel) },
                                    Orientation.Vertical
                                ),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Box(Modifier.width(4.dp).fillMaxHeight()
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), CircleShape))
                        }
                    }
                }
            }
        }
    }
}

/** A switch bound directly to a preference shared with the overlay panel. */
@Composable
private fun PrefSwitch(title: String, detail: String, key: String, default: Boolean) {
    val context = LocalContext.current
    var checked by remember { mutableStateOf(Config.prefs(context).getBoolean(key, default)) }
    // Re-read after a profile was applied.
    val stored = Config.prefs(context).getBoolean(key, default)
    LaunchedEffect(stored) { checked = stored }
    SwitchRow(title, detail, checked) {
        checked = it
        Config.prefs(context).edit().putBoolean(key, it).apply()
        com.zerofg.Profiles.snapshot(context)
    }
}

@Composable
private fun OpacitySlider() {
    val context = LocalContext.current
    var opacity by remember { mutableStateOf(Config.prefs(context).getFloat("panel_alpha", 0.92f)) }
    Text(tr("Panel opacity", "Kepekatan panel") + ": ${(opacity * 100).roundToInt()}%")
    Slider(opacity, { opacity = it }, valueRange = 0.4f..1f,
        onValueChangeFinished = { Config.prefs(context).edit().putFloat("panel_alpha", opacity).apply() })
}

@Composable
private fun AdaptiveCard() {
    val context = LocalContext.current
    var target by remember { mutableStateOf(Config.prefs(context).getInt("adaptive_target", 0)) }
    SectionCard(tr("Adaptive framegen", "Framegen adaptif"), tr("Changes the multiplier (2x-16x) with the real FPS to reach the target. Overrides the multiplier above.",
        "Pengganda (2x-16x) berubah mengikuti FPS asli demi mencapai target. Menggantikan pengganda di atas.")) {
        PrefSwitch(tr("Enabled", "Aktif"), tr("Ultra latency still limits it to 2x.", "Latensi ultra tetap membatasi ke 2x."), "adaptive", false)
        Choice(listOf(0 to tr("Screen", "Layar"), 60 to "60", 90 to "90", 120 to "120", 144 to "144"), target) {
            target = it; Config.prefs(context).edit().putInt("adaptive_target", it).apply(); com.zerofg.Profiles.snapshot(context)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DynamicResCard() {
    val context = LocalContext.current
    val p = Config.prefs(context)
    var range by remember { mutableStateOf(p.getFloat("dyn_min", 0.3f)..p.getFloat("dyn_max", 0.7f)) }
    fun percent(v: Float) = (v * 100).roundToInt()
    SectionCard(tr("Dynamic resolution", "Resolusi dinamis"), tr("Lowers resolution when the GPU is busy and raises it when there is headroom. Each change causes a brief hitch.",
        "Resolusi turun saat GPU sibuk dan naik saat longgar. Tiap perubahan menimbulkan jeda singkat.")) {
        PrefSwitch(tr("Enabled", "Aktif"), tr("Replaces the fixed resolution while running.", "Menggantikan resolusi tetap saat berjalan."), "dyn_res", false)
        Text("Min ${percent(range.start)}%  •  Max ${percent(range.endInclusive)}%")
        RangeSlider(range, { range = it }, valueRange = 0.25f..1f, steps = 14, onValueChangeFinished = {
            p.edit().putFloat("dyn_min", range.start).putFloat("dyn_max", range.endInclusive).apply()
            com.zerofg.Profiles.snapshot(context)
        })
    }
}
