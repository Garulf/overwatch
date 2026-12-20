package com.garulf.overwatch.settings.ui

import android.text.format.Formatter
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.garulf.overwatch.OverwatchApp
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Cleanup(val label: String, val bytes: Long, val perform: suspend () -> Boolean)

@Composable
internal fun StorageManager() {
    val context = LocalContext.current
    val app = (context.applicationContext as? OverwatchApp)?.container ?: return
    var expanded by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Cleanup?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    SectionHeader("Storage")
    SettingRow("Manage storage", status ?: "Artwork, update downloads and backup files") { expanded = !expanded }
    if (!expanded) return
    val entries by produceState<List<Cleanup>?>(null, refresh) {
        value = withContext(Dispatchers.IO) {
            val images = app.imageLoader.diskCache
            val builds = File(context.cacheDir, "update/builds")
            val backups = app.backupManager.listBackups()
            buildList {
                add(Cleanup("Artwork cache", images?.size ?: 0) {
                    app.imageLoader.memoryCache?.clear()
                    images?.clear()
                    true
                })
                add(Cleanup("Downloaded updates", builds.walkTopDown().filter { it.isFile }.sumOf { it.length() }) {
                    app.updates.clearDownloads()
                })
                for (file in backups) {
                    if (file.name.startsWith("overwatch-backup-") || file.name.startsWith("overwatch-before-import-")) {
                        add(Cleanup(file.name, file.size) { app.backupManager.removeBackup(file) })
                    }
                }
            }
        }
    }
    val free by produceState<Long?>(null, refresh) { value = withContext(Dispatchers.IO) { context.filesDir.usableSpace } }
    InfoRow("Available on this TV", value = free?.let { Formatter.formatFileSize(context, it) } ?: "Checking…")
    entries?.let { files ->
        InfoRow("Backups", value = Formatter.formatFileSize(context, files.drop(2).sumOf { it.bytes }))
        for (entry in files) {
            SettingRow(entry.label, value = Formatter.formatFileSize(context, entry.bytes)) {
                if (!busy) selected = entry
            }
        }
    }
    selected?.let { entry ->
        ConfirmDialog(
            "Delete from this TV?", "Remove ${entry.label}? Deleted backups cannot be recovered.", "Delete",
            onConfirm = {
                selected = null
                busy = true
                scope.launch {
                    try {
                        status = if (withContext(Dispatchers.IO) { entry.perform() }) "Cleanup finished."
                            else "File changed or an update is in progress. Try again later."
                    } catch (_: IOException) {
                        status = "Couldn’t remove the selected files."
                    } finally {
                        busy = false
                        refresh++
                    }
                }
            },
            onCancel = { selected = null },
        )
    }
}
