package com.zerofg.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zerofg.Lang
import com.zerofg.app.R
import com.zerofg.tr

/** Bump when the terms change, so users are asked to accept them again. */
const val TERMS_VERSION = 1

private const val PAGES = 4

/** First-launch introduction. The last page holds the terms; the app starts only after [onAccept]. */
@Composable
fun OnboardingScreen(onAccept: () -> Unit, onDecline: () -> Unit) {
    val context = LocalContext.current
    var page by rememberSaveable { mutableIntStateOf(0) }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var licenses by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = page > 0) { page-- }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp)) {
            AnimatedContent(page, Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "onboarding") { current ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                ) {
                    when (current) {
                        0 -> {
                            Icon(painterResource(R.drawable.ic_android_head), null, Modifier.size(96.dp),
                                tint = MaterialTheme.colorScheme.primary)
                            Title(tr("Welcome to ZeroFG Android", "Selamat datang di ZeroFG Android"))
                            Body(tr("A frame generation overlay that makes Android games look smoother.",
                                "Overlay frame generation agar game Android terlihat lebih mulus."))
                            Choice(listOf("system" to tr("System", "Sistem"), "en" to "English", "id" to "Indonesia"), Lang.choice) {
                                Lang.set(context, it)
                            }
                        }
                        1 -> {
                            Title(tr("How to use", "Cara pakai"))
                            Body(tr("1. Grant the permissions on the System page.\n\n2. Pick a capture method: Shizuku (Android 12-13) or MediaProjection.\n\n3. Choose your game, then press Start.",
                                "1. Berikan izin di halaman Sistem.\n\n2. Pilih metode capture: Shizuku (Android 12-13) atau MediaProjection.\n\n3. Pilih game, lalu tekan Mulai."), TextAlign.Start)
                        }
                        2 -> {
                            Title(tr("Before you start", "Sebelum mulai"))
                            Body(tr("• Frame generation adds some latency and uses more GPU.\n\n• Your phone may get warmer and drain the battery faster.\n\n• Start with 2x and a low processing resolution.",
                                "• Frame generation menambah sedikit latensi dan memakai GPU lebih banyak.\n\n• HP bisa lebih panas dan baterai lebih boros.\n\n• Mulai dari 2x dan resolusi olah rendah."), TextAlign.Start)
                        }
                        else -> {
                            Title(tr("Terms of Service", "Ketentuan Layanan"))
                            Body(tr(TERMS_EN, TERMS_ID), TextAlign.Start)
                            TextButton(onClick = { licenses = true }) { Text(tr("Read the full licenses", "Baca lisensi lengkap")) }
                            Row(
                                Modifier.fillMaxWidth().toggleable(value = agreed, role = Role.Checkbox, onValueChange = { agreed = it })
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(agreed, null, Modifier.padding(end = 12.dp))
                                Text(tr("I have read and accept the terms and licenses.", "Saya sudah membaca dan menyetujui ketentuan dan lisensi."))
                            }
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(PAGES) {
                    Box(Modifier.size(8.dp).background(
                        if (it == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (page == 0) Spacer(Modifier.width(1.dp))
                else TextButton(onClick = { page-- }) { Text(tr("Back", "Kembali")) }
                if (page < PAGES - 1) Button(onClick = { page++ }) { Text(tr("Next", "Lanjut")) }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDecline) { Text(tr("Decline", "Tolak")) }
                    Button(onClick = onAccept, enabled = agreed) { Text(tr("Agree", "Setuju")) }
                }
            }
        }
    }
    if (licenses) LicenseDialog { licenses = false }
}

@Composable
private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)

@Composable
private fun Body(text: String, align: TextAlign = TextAlign.Center) =
    Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, textAlign = align)

private val TERMS_EN = """
1. ZeroFG Android is an unofficial project based on ZeroFG by ZeroFGLabs.

2. The app captures the game screen to generate frames. This happens on your device; the app has no internet permission.

3. Overlays and screen capture may break the rules of some games, especially online games. Any account penalty is your own risk.

4. Imported GPU drivers can cause crashes. Only use drivers from sources you trust.

5. The app is provided "as is", without warranty. As far as the law allows, the developer is not liable for damage or data loss from its use.

6. Third-party components remain under their own licenses.
""".trimIndent()

private val TERMS_ID = """
1. ZeroFG Android adalah proyek tidak resmi berbasis ZeroFG dari ZeroFGLabs.

2. Aplikasi menangkap layar game untuk membuat frame. Prosesnya di perangkatmu; aplikasi tidak punya izin internet.

3. Overlay dan tangkapan layar bisa melanggar aturan sebagian game, terutama game online. Risiko hukuman akun ditanggung sendiri.

4. Driver GPU impor bisa menyebabkan crash. Pakai hanya driver dari sumber tepercaya.

5. Aplikasi disediakan "apa adanya", tanpa jaminan. Sejauh diizinkan hukum, pengembang tidak bertanggung jawab atas kerusakan atau kehilangan data akibat pemakaiannya.

6. Komponen pihak ketiga tetap memakai lisensinya masing-masing.
""".trimIndent()
