package com.zerofg

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.zerofg.app.NativeZeroFg
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

/** Imported Vulkan drivers. An empty name means the system driver. */
object Driver {
    private fun prefs(c: Context) = c.getSharedPreferences("zfg_driver", Context.MODE_PRIVATE)
    private fun root(c: Context) = File(c.filesDir, "drivers")
    fun list(c: Context) = root(c).listFiles()?.filter { library(it) != null }?.map { it.name }?.sorted().orEmpty()
    fun selected(c: Context) = prefs(c).getString("selected", "").orEmpty()

    /** Previous driver name if the app just restarted for a driver switch, else null. Reading clears it. */
    fun takeSwitch(c: Context): String? = prefs(c).getString("switched_from", null)
        ?.also { prefs(c).edit().remove("switched_from").commit() }

    private fun library(dir: File): String? {
        val meta = runCatching { JSONObject(File(dir, "meta.json").readText()).getString("libraryName") }.getOrNull()
        if (meta != null && File(dir, meta).isFile) return meta
        return dir.listFiles()?.firstOrNull { it.name.endsWith(".so") && "vulkan" in it.name }?.name
    }

    /** Accepts an AdrenoTools-style ZIP (meta.json + .so) or a single .so file. */
    fun import(c: Context, uri: Uri, displayName: String): String {
        val name = displayName.removeSuffix(".zip").removeSuffix(".so").replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.').ifEmpty { "driver" }
        val dir = File(root(c), name).apply { deleteRecursively(); mkdirs() }
        try {
            c.contentResolver.openInputStream(uri)!!.buffered().use { input ->
                input.mark(4)
                val zip = input.read() == 'P'.code && input.read() == 'K'.code
                input.reset()
                if (zip) ZipInputStream(input).use { z ->
                    generateSequence { z.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
                        // File name only, so a ZIP cannot write outside the folder.
                        File(dir, File(entry.name).name).outputStream().use { z.copyTo(it) }
                    }
                } else File(dir, "vulkan.imported.so").outputStream().use { input.copyTo(it) }
            }
            requireNotNull(library(dir)) { tr("No Vulkan library (.so) found in this file", "Tidak ada library Vulkan (.so) di file ini") }
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
        return name
    }

    fun select(c: Context, name: String) {
        CrashLog.note(c, "driver switch -> ${name.ifEmpty { "system" }}")
        // The new process reads "switched_from" and shows the swap animation while loading.
        prefs(c).edit().putString("switched_from", selected(c)).putString("selected", name).putBoolean("pending", false).commit()
        // A driver can only be loaded once per process, so restart the app.
        c.stopService(Intent(c, FgService::class.java))
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        Runtime.getRuntime().exit(0)
    }

    fun apply(c: Context): Boolean {
        val dir = File(root(c), selected(c))
        val lib = if (selected(c).isEmpty()) "" else library(dir).orEmpty()
        return NativeZeroFg.setDriver(c.applicationInfo.nativeLibraryDir, dir.absolutePath + "/", lib)
    }

    /** If an imported driver crashes the app, the next launch falls back to the system driver. */
    @Synchronized
    fun probe(c: Context): String {
        var note = ""
        if (prefs(c).getBoolean("pending", false) && selected(c).isNotEmpty()) {
            note = tr("Imported driver crashed, reverted to the system driver.\n", "Driver impor crash, kembali ke driver sistem.\n")
            prefs(c).edit().putString("selected", "").commit()
        }
        prefs(c).edit().putBoolean("pending", true).commit()
        CrashLog.note(c, "probe start, driver=${selected(c).ifEmpty { "system" }}")
        NativeZeroFg.setIndonesian(Lang.indonesian)
        val report = if (apply(c)) NativeZeroFg.probe() else tr("Failed to load driver", "Driver gagal dimuat") + "\nCORE_READY=false\n"
        prefs(c).edit().putBoolean("pending", false).commit()
        CrashLog.note(c, "probe done")
        return note + report
    }
}
