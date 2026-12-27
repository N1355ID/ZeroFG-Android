package com.zerofg.app.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zerofg.Config
import com.zerofg.Profiles
import com.zerofg.tr

/** The installed app's name, or the package name if it was uninstalled. */
fun appName(c: Context, pkg: String): String = runCatching {
    c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

private class Confirm(val title: String, val message: String, val action: String, val onYes: () -> Unit)

/** Full-screen list of per-app profiles. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesPanel(config: Config, update: (Config) -> Unit, onSettings: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var profiles by remember { mutableStateOf(Profiles.list(context)) }
    var editing by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    fun stopEditing() { editing = false; checked = emptySet() }
    fun select(pkg: String) {
        Profiles.apply(context, pkg)
        update(Config.load(context).copy(game = pkg))
    }
    fun delete(targets: Set<String>) {
        // Unselect first, otherwise the next save would create the profile again.
        if (config.game in targets) update(config.copy(game = ""))
        targets.forEach { Profiles.delete(context, it) }
        profiles = Profiles.list(context)
        stopEditing()
    }
    fun reset(targets: Set<String>) {
        targets.forEach { Profiles.reset(context, it) }
        if (config.game in targets) select(config.game)
        stopEditing()
    }

    Dialog(onDismissRequest = { if (editing) stopEditing() else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ if (editing) stopEditing() else onClose() }) {
                        if (editing) Icon(Icons.Filled.Close, tr("Cancel", "Batal"))
                        else Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Kembali"))
                    }
                    Text(if (editing) "${checked.size} " + tr("selected", "dipilih") else tr("App profiles", "Profil aplikasi"),
                        Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
                    if (editing) TextButton({ checked = if (checked.size == profiles.size) emptySet() else profiles.toSet() }) {
                        Text(if (checked.size == profiles.size) tr("Clear all", "Batal semua") else tr("Select all", "Pilih semua"))
                    } else if (profiles.isNotEmpty()) IconButton({ editing = true }) { Icon(Icons.Filled.Edit, tr("Edit", "Ubah")) }
                }

                if (profiles.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(tr("No profiles yet. Choose a game on Home to create one.",
                        "Belum ada profil. Pilih game di Beranda untuk membuatnya."))
                } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(profiles, key = { it }) { pkg ->
                        val name = remember(pkg) { appName(context, pkg) }
                        val active = pkg == config.game
                        fun toggle() { checked = if (pkg in checked) checked - pkg else checked + pkg }
                        Card(
                            Modifier.fillMaxWidth().clickable { if (editing) toggle() else select(pkg) },
                            colors = CardDefaults.cardColors(containerColor =
                                if (if (editing) pkg in checked else active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (editing) Checkbox(pkg in checked, { toggle() })
                                AppIcon(pkg)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(name, style = MaterialTheme.typography.bodyLarge)
                                    if (active) Text(tr("In use", "Dipakai"), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary)
                                }
                                if (!editing) {
                                    if (active) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                    IconButton({ select(pkg); onSettings() }) { Icon(Icons.Filled.Settings, tr("Settings", "Pengaturan")) }
                                    IconButton({
                                        confirm = Confirm(tr("Delete profile?", "Hapus profil?"),
                                            tr("The profile for $name will be deleted.", "Profil $name akan dihapus."),
                                            tr("Delete", "Hapus")) { delete(setOf(pkg)) }
                                    }) { Icon(Icons.Filled.Delete, tr("Delete", "Hapus"), tint = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }

                if (profiles.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (editing) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({
                            val targets = checked
                            confirm = Confirm(tr("Reset selected?", "Reset yang dipilih?"),
                                tr("Settings of ${targets.size} profile(s) return to default.", "Pengaturan ${targets.size} profil kembali ke bawaan."),
                                "Reset") { reset(targets) }
                        }, Modifier.weight(1f), enabled = checked.isNotEmpty()) { Text("Reset") }
                        Button({
                            val targets = checked
                            confirm = Confirm(tr("Delete selected?", "Hapus yang dipilih?"),
                                tr("${targets.size} profile(s) will be deleted.", "${targets.size} profil akan dihapus."),
                                tr("Delete", "Hapus")) { delete(targets) }
                        }, Modifier.weight(1f), enabled = checked.isNotEmpty()) { Text(tr("Delete", "Hapus")) }
                    }
                    OutlinedButton({
                        confirm = Confirm(tr("Delete all profiles?", "Hapus semua profil?"),
                            tr("All ${profiles.size} profile(s) will be deleted. This cannot be undone.",
                                "Semua ${profiles.size} profil akan dihapus dan tidak bisa dikembalikan."),
                            tr("Delete all", "Hapus semua")) { delete(profiles.toSet()) }
                    }, Modifier.fillMaxWidth()) {
                        Text(tr("Delete all", "Hapus semua"), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        confirm?.let { c ->
            AlertDialog(
                onDismissRequest = { confirm = null },
                icon = { Icon(Icons.Filled.Delete, null) },
                title = { Text(c.title) },
                text = { Text(c.message) },
                confirmButton = { TextButton({ confirm = null; c.onYes() }) { Text(c.action) } },
                dismissButton = { TextButton({ confirm = null }) { Text(tr("Cancel", "Batal")) } }
            )
        }
    }
}
