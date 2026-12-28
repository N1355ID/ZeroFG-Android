package com.zerofg

import android.content.Context
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.TransformOrigin
import com.zerofg.app.ui.FilledTonalButton
import com.zerofg.app.ui.IconButton
import com.zerofg.app.ui.OutlinedButton
import com.zerofg.app.ui.TextButton
import com.zerofg.app.ui.pressBounce
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.zerofg.app.ui.Choice
import com.zerofg.app.ui.FpsSlider
import com.zerofg.app.ui.MultiplierChoice
import com.zerofg.app.ui.ZeroFgTheme
import kotlin.math.roundToInt

/** A ComposeView outside an Activity needs its own lifecycle. */
private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry
    fun start() { controller.performRestore(null); registry.currentState = Lifecycle.State.RESUMED }
    fun stop() { registry.currentState = Lifecycle.State.DESTROYED }
}

/** Mod-menu style overlay: a round logo button that opens the menu. Drag either to move. */
class OverlayPanel(
    context: Context,
    initial: Config,
    onMove: (Int, Int, View) -> Unit,
    onGenerate: (Boolean) -> Unit,
    onConfig: (Config) -> Unit,
    onResetPosition: (View) -> Unit,
    onVisible: (Boolean) -> Unit,
    onStop: () -> Unit
) {
    var stats by mutableStateOf(tr("Waiting for frames...", "Menunggu frame..."))
    private val history = mutableStateListOf<FpsSample>()
    private var latency by mutableFloatStateOf(0f)
    private var graph by mutableStateOf(Config.prefs(context).getBoolean("panel_graph", true))
    private var showReal by mutableStateOf(Config.prefs(context).getBoolean("graph_real", true).also { OutputMode.fgOnly = !it })
    /** The FPS graph has its own window; it stays empty while the graph is off. */
    val graphView = ComposeView(context)
    fun addSample(real: Float, output: Float, generated: Float, ms: Float) {
        latency = ms
        history.add(FpsSample(real, generated, output))
        if (history.size > 60) history.removeAt(0)
    }
    private val owner = OverlayOwner().apply { start() }
    val view = ComposeView(context)

    init {
        view.setViewTreeLifecycleOwner(owner)
        view.setViewTreeSavedStateRegistryOwner(owner)
        graphView.setViewTreeLifecycleOwner(owner)
        graphView.setViewTreeSavedStateRegistryOwner(owner)
        graphView.setContent {
            if (graph) ZeroFgTheme {
                val prefs = Config.prefs(LocalContext.current)
                FpsGraph(history, latency, showReal, Modifier.pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        if (!prefs.getBoolean("panel_locked", false)) onMove(drag.x.roundToInt(), drag.y.roundToInt(), graphView)
                    }
                })
            }
        }
        view.setContent {
            LaunchedEffect(graph) {
                graphView.visibility = if (graph) android.view.View.VISIBLE else android.view.View.GONE
            }
            val ctx = LocalContext.current
            val prefs = remember { Config.prefs(ctx) }
            var expanded by remember { mutableStateOf(false) }
            var tab by remember { mutableIntStateOf(0) }
            var config by remember { mutableStateOf(initial) }
            var generate by remember { mutableStateOf(true) }
            var visible by remember { mutableStateOf(true) }
            var compact by remember { mutableStateOf(prefs.getBoolean("panel_compact", false)) }
            var locked by remember { mutableStateOf(prefs.getBoolean("panel_locked", false)) }
            var opacity by remember { mutableFloatStateOf(prefs.getFloat("panel_alpha", 0.92f)) }
            val lockedNow by rememberUpdatedState(locked)
            var lowLatency by remember { mutableStateOf(prefs.getBoolean("low_latency", true).also { LowLatency.on = it }) }
            var ultra by remember { mutableStateOf(prefs.getBoolean("ultra_latency", false).also { LowLatency.ultra = it }) }
            fun update(next: Config) { config = next; onConfig(next) }

            val dragToMove = Modifier.pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    if (!lockedNow) onMove(drag.x.roundToInt(), drag.y.roundToInt(), view)
                }
            }

            // The closed bubble fades after a few seconds without a touch, so it does not block the view.
            var touching by remember { mutableStateOf(false) }
            var idle by remember { mutableStateOf(false) }
            LaunchedEffect(touching, expanded) {
                idle = false
                if (!touching && !expanded) { kotlinx.coroutines.delay(3000); idle = true }
            }
            val bubbleAlpha by animateFloatAsState(if (idle) opacity * 0.35f else 1f,
                tween(if (idle) 600 else 100), label = "bubble")
            val watchTouch = Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touching = true
                    // Stay solid until every finger is lifted, also while dragging.
                    do { val event = awaitPointerEvent(PointerEventPass.Initial) } while (event.changes.any { it.pressed })
                    touching = false
                }
            }

            ZeroFgTheme {
                AnimatedContent(
                    expanded,
                    transitionSpec = {
                        val corner = TransformOrigin(0f, 0f)
                        (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.6f, transformOrigin = corner) togetherWith
                            fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.6f, transformOrigin = corner)) using
                            SizeTransform(clip = false)
                    },
                    label = "menu"
                ) { isOpen ->
                    if (!isOpen) LogoButton(Modifier.size(52.dp).alpha(bubbleAlpha).then(watchTouch).pressBounce().then(dragToMove).clip(CircleShape).clickable { expanded = true })
                    else Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = opacity),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Column(Modifier.width(300.dp).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Outside the scrolling area, so close is always reachable.
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().then(dragToMove)) {
                                LogoButton(Modifier.size(32.dp).clip(CircleShape))
                                Text("ZeroFG Android", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                IconButton({ expanded = false }) { Icon(Icons.Filled.Close, tr("Close menu", "Tutup menu")) }
                            }
                            // Leave room for the title bar and the Stop button; the rest scrolls.
                            val maxHeight = (LocalConfiguration.current.screenHeightDp - 160).coerceAtLeast(100)
                            Column(
                                Modifier.width(280.dp).heightIn(max = maxHeight.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                    if (config.showStats) Text(
                                        if (compact) stats.lineSequence().first() else stats,
                                        style = MaterialTheme.typography.labelSmall,
                                        // Fixed line count, so changing numbers never resize the menu.
                                        minLines = if (compact) 1 else 5,
                                        maxLines = if (compact) 1 else 5
                                    )
                                    Choice(listOf(0 to "Frame", 1 to tr("Quality", "Kualitas"), 2 to tr("Latency", "Latensi"), 3 to "Panel"), tab) { tab = it }
                                    when (tab) {
                                        0 -> {
                                            PanelSwitch("Framegen", generate) { generate = it; onGenerate(it) }
                                            PanelSwitch(tr("Show output", "Tampilkan hasil"), visible) { visible = it; onVisible(it) }
                                            PanelLabel(tr("Frame multiplier", "Pengganda frame"))
                                            MultiplierChoice(config.multiplier) {
                                                update(config.copy(multiplier = it))
                                            }
                                            PanelLabel(tr("Source FPS", "FPS sumber"))
                                            FpsSlider(config.fps) { update(config.copy(fps = it)) }
                                            PanelSwitch(tr("Force mid frames", "Paksa sisipan"), config.force) { update(config.copy(force = it)) }
                                            PanelPref(tr("Adaptive framegen", "Framegen adaptif"), "adaptive")
                                            PanelLabel(tr("Frames shown", "Frame yang ditampilkan"))
                                            Choice(listOf(true to tr("Real + FG", "Asli + FG"), false to tr("FG only", "FG saja")), showReal) {
                                                showReal = it; OutputMode.fgOnly = !it; prefs.edit().putBoolean("graph_real", it).apply(); Profiles.snapshot(context)
                                            }
                                        }
                                        1 -> {
                                            PanelPref(tr("Dynamic resolution", "Resolusi dinamis"), "dyn_res")
                                            PanelLabel("Preset")
                                            val presets = config.presets()
                                            Choice(listOf(0 to "Turbo", 1 to tr("Saver", "Hemat"), 2 to tr("Mid", "Sedang"), 3 to tr("Sharp", "Tajam")),
                                                presets.indexOf(config)) { update(presets[it]) }
                                            // Applied on release, because the engine must be rebuilt.
                                            var scale by remember(config.scale) { mutableFloatStateOf(config.scale) }
                                            PanelLabel(tr("Processing resolution", "Resolusi olah") + ": ${(scale * 100).roundToInt()}%")
                                            Slider(
                                                value = scale,
                                                onValueChange = { scale = (it * 20).roundToInt() / 20f },
                                                onValueChangeFinished = { update(config.copy(scale = scale)) },
                                                valueRange = 0.25f..1f, steps = 14
                                            )
                                            Choice(listOf(false to "Zero", true to "ReallyZero"), config.light) {
                                                update(config.copy(light = it))
                                            }
                                            Text(if (config.light) tr("Light model", "Model ringan") else tr("Heavy model", "Model berat"),
                                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                                            PanelSwitch(tr("FSR 1 upscaling", "Upscaler FSR 1"), config.fsr) { update(config.copy(fsr = it)) }
                                            PanelSwitch(tr("Turbo motion", "Turbo gerak"), config.turbo) { update(config.copy(turbo = it)) }
                                            TextButton(onClick = { update(config.copy(light = false, turbo = false)) }) {
                                                Text(tr("Anti-artifact (Zero mode)", "Anti artefak (mode Zero)"))
                                            }
                                        }
                                        2 -> {
                                            PanelSwitch(tr("Low latency", "Latensi rendah"), lowLatency) {
                                                lowLatency = it; LowLatency.on = it; prefs.edit().putBoolean("low_latency", it).apply(); Profiles.snapshot(context)
                                            }
                                            PanelSwitch(tr("Ultra latency (2x, more GPU)", "Latensi ultra (2x, GPU lebih berat)"), ultra) {
                                                ultra = it; LowLatency.ultra = it; prefs.edit().putBoolean("ultra_latency", it).apply(); Profiles.snapshot(context)
                                            }
                                        }
                                        else -> {
                                            PanelSwitch(tr("FPS graph", "Grafik FPS"), graph) {
                                                graph = it; prefs.edit().putBoolean("panel_graph", it).apply(); Profiles.snapshot(context)
                                            }
                                            PanelSwitch(tr("Info text", "Teks informasi"), config.showStats) {
                                                update(config.copy(showStats = it))
                                            }
                                            PanelSwitch(tr("Compact statistics", "Statistik ringkas"), compact) {
                                                compact = it; prefs.edit().putBoolean("panel_compact", it).apply(); Profiles.snapshot(context)
                                            }
                                            PanelSwitch(tr("Lock position", "Kunci posisi"), locked) {
                                                locked = it; prefs.edit().putBoolean("panel_locked", it).apply()
                                            }
                                            PanelLabel(tr("Panel opacity", "Kepekatan panel") + ": ${(opacity * 100).roundToInt()}%")
                                            Slider(
                                                value = opacity,
                                                onValueChange = { opacity = it },
                                                onValueChangeFinished = { prefs.edit().putFloat("panel_alpha", opacity).apply() },
                                                valueRange = 0.4f..1f
                                            )
                                            PanelLabel(tr("Language", "Bahasa"))
                                            Choice(listOf("system" to tr("System", "Sistem"), "en" to "English", "id" to "Indonesia"), Lang.choice) {
                                                Lang.set(ctx, it)
                                            }
                                            OutlinedButton(onClick = { onResetPosition(view) }, modifier = Modifier.fillMaxWidth()) {
                                                Text(tr("Reset position", "Reset posisi"))
                                            }
                                        }
                                    }
                                    TextButton(onClick = {
                                        val info = "ZeroFG Android | ${android.os.Build.MODEL} | Android ${android.os.Build.VERSION.RELEASE}\n" +
                                            "${config.method} ${config.multiplier}x (0=Auto, -1=Max) fps=${config.fps} scale=${config.scale} light=${config.light} turbo=${config.turbo} force=${config.force} framegen=$generate\n" + stats
                                        ctx.getSystemService(android.content.ClipboardManager::class.java)
                                            .setPrimaryClip(android.content.ClipData.newPlainText("ZeroFG Android", info))
                                    }, modifier = Modifier.fillMaxWidth()) { Text(tr("Copy performance info", "Salin info performa")) }
                            }
                            FilledTonalButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Filled.Stop, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Stop")
                            }
                        }
                    }
                }
            }
        }
    }

    fun dispose() { view.disposeComposition(); owner.stop() }
}

/** The app's launcher icon cut to a circle. */
@Composable
private fun LogoButton(modifier: Modifier) {
    val context = LocalContext.current
    val logo = remember {
        val size = 192
        val icon = context.packageManager.getApplicationIcon(context.packageName)
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        if (icon is android.graphics.drawable.AdaptiveIconDrawable) {
            // Adaptive layers are larger than the visible area: draw them past the edges.
            val bleed = size / 4
            listOfNotNull(icon.background, icon.foreground).forEach {
                it.setBounds(-bleed, -bleed, size + bleed, size + bleed); it.draw(canvas)
            }
        } else {
            icon.setBounds(0, 0, size, size); icon.draw(canvas)
        }
        bitmap.asImageBitmap()
    }
    Image(logo, tr("ZeroFG Android menu", "Menu ZeroFG Android"), modifier)
}

@Composable
private fun PanelLabel(text: String) = Text(text, style = MaterialTheme.typography.labelMedium)

@Composable
private fun PanelSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressBounce()
            .toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Panel switch stored directly in preferences; the service reads it once per second. */
@Composable
private fun PanelPref(label: String, key: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var checked by remember { mutableStateOf(Config.prefs(context).getBoolean(key, false)) }
    PanelSwitch(label, checked) {
        checked = it; Config.prefs(context).edit().putBoolean(key, it).apply(); Profiles.snapshot(context)
    }
}
