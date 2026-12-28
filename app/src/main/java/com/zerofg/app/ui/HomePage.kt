package com.zerofg.app.ui

import com.zerofg.Config
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zerofg.*
import rikka.shizuku.Shizuku

private fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()

@Composable
fun HomePage(
    config: Config, report: String, update: (Config) -> Unit,
    showProfiles: Boolean, onShowProfiles: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val apps = Apps.list
    LaunchedEffect(Unit) { Apps.load(context) }
    var starting by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val issue = captureIssue(config.method, config.fullscreen, Build.VERSION.SDK_INT, com.zerofg.SkipCapture.enabled(context))

    fun launchGame() {
        if (config.game.isNotEmpty())
            context.packageManager.getLaunchIntentForPackage(config.game)?.let { context.startActivity(it) }
    }
    val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) {
            context.startForegroundService(
                Intent(context, FgService::class.java).putExtra("code", r.resultCode).putExtra("data", data))
            launchGame()
        }
    }

    fun start() {
        when {
            issue != null -> toast(context, issue)
            !Settings.canDrawOverlays(context) && !(config.fullscreen && TouchService.instance != null) ->
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")))
            config.fullscreen && TouchService.instance == null -> {
                toast(context, tr("Enable \"ZeroFG Android fullscreen overlay\" in Accessibility", "Aktifkan \"ZeroFG Android overlay penuh\" di Aksesibilitas"))
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            config.method == CaptureMethod.PROJECTION -> projection.launch(
                context.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
            apps.none { it.second == config.game } -> picking = true
            !Shizuku.pingBinder() -> toast(context, tr("Start Shizuku first", "Jalankan Shizuku dulu"))
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> {
                Shizuku.requestPermission(1)
                toast(context, tr("Allow Shizuku, then press Start again", "Izinkan Shizuku, lalu tekan Mulai lagi"))
            }
            else -> {
                context.startForegroundService(Intent(context, FgService::class.java))
                launchGame()
            }
        }
    }

    LaunchedEffect(starting) {
        if (starting) {
            kotlinx.coroutines.delay(600)
            start()
            kotlinx.coroutines.delay(1200)
            starting = false
        }
    }

    PageList {
        item {
            val ready = "CORE_READY=true" in report
            ElevatedCard(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (FgService.running) tr("Framegen active", "Framegen aktif") else "Frame generation ${if (config.multiplier == 0) "Auto" else if (config.multiplier == UNLIMITED) "Max" else "${config.multiplier}×"}",
                        style = MaterialTheme.typography.headlineSmall)
                    Text(
                        when {
                            report.isEmpty() -> tr("Checking GPU...", "Memeriksa GPU...")
                            ready -> tr("Engine is ready.", "Engine siap digunakan.")
                            else -> tr("Engine is not ready. See the System page.", "Engine belum siap. Lihat halaman Sistem.")
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (FgService.running) FilledTonalButton(
                        onClick = { context.stopService(Intent(context, FgService::class.java)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Stop, null); Spacer(Modifier.width(8.dp)); Text("Stop")
                    } else Button(
                        onClick = { starting = true },
                        enabled = issue == null && !starting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AnimatedContent(starting, label = "start") { busy ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                                else Icon(Icons.Filled.PlayArrow, null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (busy) tr("Starting...", "Memulai...") else tr("Start", "Mulai"))
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionCard(tr("Capture method", "Metode capture")) {
                Choice(listOf(CaptureMethod.SHIZUKU to "Shizuku", CaptureMethod.PROJECTION to "MediaProjection"),
                    config.method) { update(config.copy(method = it)) }
                Text(
                    if (config.method == CaptureMethod.SHIZUKU) tr("Records only the selected game. Requires the Shizuku app.", "Hanya merekam game yang dipilih. Butuh aplikasi Shizuku.")
                    else tr("Built into Android, no extra app. Asks for permission every start.", "Bawaan Android, tanpa aplikasi tambahan. Muncul dialog izin tiap kali mulai."),
                    style = MaterialTheme.typography.bodySmall
                )
                Choice(listOf(true to tr("Fullscreen", "Layar penuh"), false to tr("Window", "Jendela")), config.fullscreen) {
                    update(config.copy(fullscreen = it))
                }
                if (issue != null) Text(issue, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
                // MediaProjection on Android 13 and older only works with the window output.
                if (issue != null && config.method == CaptureMethod.PROJECTION)
                    FilledTonalButton({ update(config.copy(fullscreen = false)) }, Modifier.fillMaxWidth()) {
                        Text(tr("Use Window mode", "Pakai mode Jendela"))
                    }
            }
        }
        item {
            SectionCard(
                "Game",
                if (config.method == CaptureMethod.SHIZUKU) tr("Required for Shizuku.", "Wajib dipilih untuk Shizuku.")
                else tr("Optional: opens automatically after start.", "Opsional: dibuka otomatis setelah mulai.")
            ) {
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    if (apps.any { it.second == config.game }) AppIcon(config.game) else Icon(Icons.Filled.SportsEsports, null)
                    Spacer(Modifier.width(8.dp))
                    Text(apps.firstOrNull { it.second == config.game }?.first ?: tr("Choose game", "Pilih game"), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                if (config.game.isNotEmpty()) Text(config.game, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        item {
            SectionCard(tr("App profiles", "Profil aplikasi"), tr("Separate settings for each game.", "Pengaturan terpisah untuk tiap game.")) {
                FilledTonalButton(onClick = { onShowProfiles(true) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Tune, null); Spacer(Modifier.width(8.dp)); Text(tr("Open profiles", "Buka profil"))
                }
            }
        }
    }

    if (showProfiles) ProfilesPanel(config, update) { onShowProfiles(false) }

    if (picking) {
        var query by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = { picking = false }) { Text(tr("Close", "Tutup")) } },
            title = { Text(tr("Choose game", "Pilih game")) },
            text = {
                Column {
                    OutlinedTextField(query, { query = it }, label = { Text(tr("Search", "Cari")) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(apps.filter { it.first.contains(query, ignoreCase = true) || it.second.contains(query, ignoreCase = true) }) { (label, pkg) ->
                            ListItem(
                                headlineContent = { Text(label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                supportingContent = { Text(pkg, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                leadingContent = { AppIcon(pkg) },
                                colors = ListItemDefaults.colors(containerColor = AlertDialogDefaults.containerColor),
                                modifier = Modifier.clickable { com.zerofg.Profiles.apply(context, pkg); update(Config.load(context).copy(game = pkg)); picking = false }
                            )
                        }
                    }
                }
            }
        )
    }
}
