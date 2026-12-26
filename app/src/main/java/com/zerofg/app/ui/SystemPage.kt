package com.zerofg.app.ui

import androidx.compose.runtime.rememberCoroutineScope
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.zerofg.Driver
import com.zerofg.TouchService
import com.zerofg.tr
import com.zerofg.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SystemPage(report: String, checking: Boolean, onProbe: () -> Unit, onSwitchDriver: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    // Re-read permission state after returning from Android Settings.
    var resumes by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumes++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            // Extract on an IO thread so the animation and UI do not stall.
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "driver.zip"
                    Driver.import(context, uri, name)
                }
            }
            importing = false
            result.onSuccess(onSwitchDriver)
                .onFailure { Toast.makeText(context, tr("Import failed: ", "Impor gagal: ") + it.message, Toast.LENGTH_LONG).show() }
        }
    }
    var confirmReset by remember { mutableStateOf(false) }
    fun crashReport(use: (String) -> Unit) {
        scope.launch { use(withContext(Dispatchers.IO) { com.zerofg.CrashLog.report(context) }) }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) crashReport { text ->
            val saved = runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) } }.isSuccess
            Toast.makeText(context, if (saved) tr("Crash log saved", "Log crash disimpan") else tr("Could not save", "Gagal menyimpan"), Toast.LENGTH_SHORT).show()
        }
    }
    val device = remember(resumes) { deviceInfo(context) }
    fun open(action: String, withPackage: Boolean = false) = runCatching {
        context.startActivity(Intent(action).apply {
            if (withPackage) putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        })
    }
    PageList {
        item {
            SectionCard(tr("Device", "Perangkat")) { Text(device, style = MaterialTheme.typography.bodySmall) }
        }
        item {
            SectionCard(tr("Vulkan driver", "Driver Vulkan"), gpuHint(report)) {
                (listOf("") + Driver.list(context)).forEach { name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val current = Driver.selected(context) == name
                        RadioButton(selected = current, onClick = { if (!current) onSwitchDriver(name) })
                        Text(name.ifEmpty { tr("System driver", "Driver sistem") })
                    }
                }
                var skip by remember { mutableStateOf(Config.prefs(context).getBoolean("skip_switch_anim", true)) }
                SwitchRow(tr("Skip switch animation", "Lewati animasi ganti driver"),
                    tr("Fade out as soon as the driver is ready.", "Langsung pudar begitu driver siap."), skip) {
                    skip = it
                    Config.prefs(context).edit().putBoolean("skip_switch_anim", it).apply()
                }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !importing,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(if (importing) tr("Importing...", "Mengimpor...") else tr("Import driver (.zip / .so)", "Impor driver (.zip / .so)"))
                }
            }
        }
        item {
            SectionCard(tr("Diagnostics", "Diagnostik")) {
                Text(report.ifEmpty { tr("Checking...", "Memeriksa...") }, style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(onClick = onProbe, enabled = !checking, modifier = Modifier.fillMaxWidth()) {
                    Text(if (checking) tr("Checking...", "Memeriksa...") else tr("Check again", "Periksa ulang"))
                }
            }
        }
        item {
            SectionCard(tr("Permissions", "Izin")) {
                resumes // triggers a re-read
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (Settings.canDrawOverlays(context)) tr("Display over other apps: on", "Tampil di atas aplikasi: aktif")
                    else tr("Allow display over other apps", "Izinkan tampil di atas aplikasi")) }
                OutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (TouchService.instance != null) tr("Fullscreen overlay: on", "Overlay penuh: aktif")
                    else tr("Enable fullscreen overlay", "Aktifkan overlay penuh")) }
            }
        }
        item {
            SectionCard(tr("Android settings", "Pengaturan Android")) {
                OutlinedButton({ open(Settings.ACTION_DISPLAY_SETTINGS) }, Modifier.fillMaxWidth()) { Text(tr("Screen refresh rate", "Refresh rate layar")) }
                OutlinedButton({ open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }, Modifier.fillMaxWidth()) { Text(tr("Battery optimization", "Optimasi baterai")) }
                OutlinedButton({ open(Settings.ACTION_APP_NOTIFICATION_SETTINGS, true) }, Modifier.fillMaxWidth()) { Text(tr("Notifications", "Notifikasi")) }
            }
        }
        item {
            SectionCard(tr("Crash log", "Log crash"), tr("After a force close, reopen the app and send this log.",
                "Setelah force close, buka lagi aplikasi lalu kirim log ini.")) {
                OutlinedButton({
                    crashReport { text ->
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, text), null))
                    }
                }, Modifier.fillMaxWidth()) { Text(tr("Share crash log", "Bagikan log crash")) }
                OutlinedButton({
                    crashReport { text ->
                        context.getSystemService(android.content.ClipboardManager::class.java)
                            .setPrimaryClip(android.content.ClipData.newPlainText("ZeroFG crash", text))
                    }
                }, Modifier.fillMaxWidth()) { Text(tr("Copy crash log", "Salin log crash")) }
                OutlinedButton({ exporter.launch("zerofg-crash.txt") }, Modifier.fillMaxWidth()) { Text(tr("Export to file", "Ekspor ke file")) }
            }
        }
        item {
            SectionCard(tr("Tools", "Alat")) {
                OutlinedButton({
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("ZeroFG", "$device\n$report"))
                }, Modifier.fillMaxWidth()) { Text(tr("Copy device report", "Salin laporan perangkat")) }
                OutlinedButton({ confirmReset = true }, Modifier.fillMaxWidth()) { Text(tr("Reset all settings", "Reset semua pengaturan")) }
            }
        }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(tr("Reset all settings?", "Reset semua pengaturan?")) },
        confirmButton = { TextButton({
            context.stopService(Intent(context, com.zerofg.FgService::class.java))
            com.zerofg.Config.prefs(context).edit().clear().apply()
            (context as? android.app.Activity)?.recreate()
        }) { Text("Reset") } },
        dismissButton = { TextButton({ confirmReset = false }) { Text(tr("Cancel", "Batal")) } }
    )
}

private fun deviceInfo(c: android.content.Context): String {
    val memory = android.app.ActivityManager.MemoryInfo()
    c.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(memory)
    val battery = c.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val temp = (battery?.getIntExtra("temperature", 0) ?: 0) / 10f
    @Suppress("DEPRECATION")
    val display = c.getSystemService(android.view.WindowManager::class.java).defaultDisplay
    val rates = display.supportedModes.map { it.refreshRate.toInt() }.distinct().sorted().joinToString("/")
    val shizuku = runCatching { rikka.shizuku.Shizuku.pingBinder() }.getOrDefault(false)
    return "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" +
        "Android ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})\n" +
        tr("Screen", "Layar") + ": $rates Hz\n" +
        "RAM: %.1f / %.1f GB %s\n".format(memory.availMem / 1e9, memory.totalMem / 1e9, tr("free", "kosong")) +
        tr("Battery", "Baterai") + ": %.1f °C\n".format(temp) +
        "Shizuku: " + if (shizuku) tr("running", "aktif") else tr("not running", "tidak aktif")
}

/** Driver suggestion for the detected GPU. Community drivers vary, so the system driver is the baseline. */
private fun gpuHint(report: String): String {
    val gpu = report.lineSequence().firstOrNull { it.startsWith("GPU:") }.orEmpty().removePrefix("GPU:").trim()
    fun number(pattern: String) = Regex(pattern).find(gpu)?.groupValues?.get(1)?.toIntOrNull()
    val adreno = number("Adreno.*?(\\d{3})")
    val mali = number("Mali-G(\\d+)")
    val advice = when {
        gpu.isEmpty() -> tr("Run the check to detect the GPU.", "Jalankan pemeriksaan untuk mendeteksi GPU.")
        adreno != null && adreno >= 800 -> tr("Try the system driver first. Alternative: a Turnip build that lists Adreno 8xx.",
            "Coba driver sistem dulu. Alternatif: build Turnip yang mencantumkan Adreno 8xx.")
        adreno != null -> tr("Suitable: Turnip (Mesa) for Adreno $adreno, or the system driver.",
            "Cocok: Turnip (Mesa) untuk Adreno $adreno, atau driver sistem.")
        mali != null && mali in listOf(310, 510, 610, 710) -> tr("Suitable: system driver; PanVK kbase (-adrenotools zip) is worth trying.",
            "Cocok: driver sistem; PanVK kbase (zip -adrenotools) layak dicoba.")
        mali != null -> tr("Suitable: system driver. PanVK kbase for Mali-G$mali is experimental and may crash.",
            "Cocok: driver sistem. PanVK kbase untuk Mali-G$mali masih eksperimental dan bisa crash.")
        "Mali-T" in gpu -> tr("Mali T series: system driver only.", "Mali seri T: hanya driver sistem.")
        else -> tr("Use the system driver; no compatible custom driver is known.",
            "Pakai driver sistem; belum ada driver kustom yang cocok.")
    }
    return if (gpu.isEmpty()) advice else "$gpu\n$advice"
}
