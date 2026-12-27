package com.zerofg.app.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
fun ProfilesPanel(config: Config, update: (Config) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var profiles by remember { mutableStateOf(Profiles.list(context)) }
    var editing by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var query by remember { mutableStateOf("") }
    // The profile shown in the settings pop-up, and the game to restore when it closes.
    var settingsFor by rememberSaveable { mutableStateOf<String?>(null) }
    var previousGame by rememberSaveable { mutableStateOf("") }
    val shown = profiles.filter { query.isBlank() || appName(context, it).contains(query.trim(), ignoreCase = true) || it.contains(query.trim(), ignoreCase = true) }

    fun stopEditing() { editing = false; checked = emptySet() }
    fun select(pkg: String) {
        Profiles.apply(context, pkg)
        update(Config.load(context).copy(game = pkg))
    }
    // The settings edit the live values, so the profile is selected while the pop-up is open.
    fun openSettings(pkg: String) {
        previousGame = config.game
        select(pkg)
        settingsFor = pkg
    }
    fun closeSettings() {
        settingsFor = null
        if (previousGame == config.game) return
        if (previousGame.isEmpty()) update(config.copy(game = "")) else select(previousGame)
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

    // Back leaves edit mode first, then clears the search, then closes the panel.
    fun back(close: () -> Unit) {
        when {
            editing -> stopEditing()
            query.isNotEmpty() -> query = ""
            else -> close()
        }
    }

    PanelDialog(onClose = onClose, onBack = { back(it) }) { close ->
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ back(close) }) {
                        if (editing) Icon(Icons.Filled.Close, tr("Cancel", "Batal"))
                        else Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Kembali"))
                    }
                    Text(if (editing) "${checked.size} " + tr("selected", "dipilih") else tr("App profiles", "Profil aplikasi"),
                        Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
                    // With a search active, "select all" means all the matches.
                    val allShown = shown.isNotEmpty() && checked.containsAll(shown)
                    if (editing) TextButton({ checked = if (allShown) checked - shown.toSet() else checked + shown }) {
                        Text(if (allShown) tr("Clear all", "Batal semua") else tr("Select all", "Pilih semua"))
                    } else if (profiles.isNotEmpty()) IconButton({ editing = true }) { Icon(Icons.Filled.Edit, tr("Edit", "Ubah")) }
                }

                if (profiles.isNotEmpty()) OutlinedTextField(
                    query, { query = it },
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    placeholder = { Text(tr("Search app", "Cari aplikasi")) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, tr("Clear", "Bersihkan")) }
                    },
                    singleLine = true
                )

                if (profiles.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(tr("No profiles yet. Choose a game on Home to create one.",
                        "Belum ada profil. Pilih game di Beranda untuk membuatnya."))
                } else if (shown.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(tr("No matching app.", "Aplikasi tidak ditemukan."))
                } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, key = { it }) { pkg ->
                        val name = remember(pkg) { appName(context, pkg) }
                        val active = pkg == config.game
                        fun toggle() { checked = if (pkg in checked) checked - pkg else checked + pkg }
                        Card(
                            Modifier.fillMaxWidth().pressBounce().clickable { if (editing) toggle() else select(pkg) },
                            colors = CardDefaults.cardColors(containerColor = animateColorAsState(
                                if (if (editing) pkg in checked else active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant, label = "selected").value)
                        ) {
                            Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                if (editing) Checkbox(pkg in checked, { toggle() })
                                AppIcon(pkg)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    if (active) Text(tr("In use", "Dipakai"), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary)
                                }
                                if (!editing) {
                                    AnimatedVisibility(active, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                                        Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton({ openSettings(pkg) }) { Icon(Icons.Filled.Settings, tr("Settings", "Pengaturan")) }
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

                if (editing && profiles.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        settingsFor?.let { pkg ->
            PanelDialog(onClose = { closeSettings() }) { closePopup ->
                Surface(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
                    Column {
                        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(pkg)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(remember(pkg) { appName(context, pkg) }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                            IconButton({ closePopup() }) { Icon(Icons.Filled.Close, tr("Close", "Tutup")) }
                        }
                        // Wait until the profile is loaded, so the controls start with its values.
                        if (config.game == pkg) SettingsPage(config, update, profileOnly = true)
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
