package com.zerofg.app.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.zerofg.Lang
import com.zerofg.tr

private val requirementsEn = """
• Android 10 or newer, 64-bit (arm64-v8a)
• GPU with Vulkan 1.3 (see System > Diagnostics)
• "Display over other apps" permission
• Shizuku capture: Android 12-13 with the Shizuku app running and allowed
• MediaProjection window mode: Android 10+
• MediaProjection fullscreen: Android 14+ (12-13 experimental) and the accessibility overlay
• Recommended: stable game FPS, free GPU headroom, high refresh rate screen
""".trimIndent()

private val requirementsId = """
• Android 10 atau lebih baru, 64-bit (arm64-v8a)
• GPU dengan Vulkan 1.3 (cek di Sistem > Diagnostik)
• Izin "Tampil di atas aplikasi lain"
• Capture Shizuku: Android 12-13 dengan aplikasi Shizuku aktif dan diizinkan
• MediaProjection mode jendela: Android 10+
• MediaProjection layar penuh: Android 14+ (12-13 eksperimental) dan overlay aksesibilitas
• Disarankan: FPS game stabil, GPU masih longgar, layar refresh rate tinggi
""".trimIndent()

@Composable
fun AboutPage() {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    var indonesian by remember { mutableStateOf(Lang.indonesian) }
    var licenses by remember { mutableStateOf(false) }
    PageList {
        item {
            SectionCard("ZeroFG Android", tr("Version ", "Versi ") + version) {
                Text(tr("Frame generation overlay for Android games. Unofficial project based on ZeroFG by ZeroFGLabs.",
                    "Overlay frame generation untuk game Android. Proyek tidak resmi berbasis ZeroFG dari ZeroFGLabs."))
                Text(tr("Made by N1355 in collaboration with AI (Claude by Anthropic).",
                    "Dibuat oleh N1355 bekerja sama dengan AI (Claude buatan Anthropic)."), style = MaterialTheme.typography.titleSmall)
            }
        }
        item {
            SectionCard(tr("Requirements", "Syarat menjalankan")) {
                Choice(listOf(true to "Indonesia", false to "English"), indonesian) { indonesian = it }
                Text(if (indonesian) requirementsId else requirementsEn, style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            SectionCard(tr("Licenses", "Lisensi"), "ZeroFG (github.com/ZeroFGLabs/ZeroFG), Apache-2.0") {
                Text(tr("The Android robot is modified from work created and shared by Google and used according to the Creative Commons 3.0 Attribution License.",
                    "Robot Android dimodifikasi dari karya yang dibuat dan dibagikan oleh Google, dipakai sesuai lisensi Creative Commons Attribution 3.0."),
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { licenses = true }) { Text(tr("View licenses", "Lihat lisensi")) }
            }
        }
    }
    if (licenses) LicenseDialog { licenses = false }
}
