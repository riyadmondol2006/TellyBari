package com.riyadm.tellybari.feature.mobile.more

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.settings.SettingsEvent
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.feature.mobile.R
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "TellyBari/MobileBackup"

/** A backup larger than this cannot be ours (favorites + settings are a few KB); refuse to read it. */
const val MAX_BACKUP_BYTES = 5 * 1024 * 1024

@Stable
class BackupController(val backup: () -> Unit, val restore: () -> Unit)

/**
 * Backup / restore through the Storage Access Framework (the user picks the file; no storage permission).
 * Also the single collector of SettingsViewModel events (messages, BackupReady).
 */
@Composable
fun rememberBackupController(settingsVm: SettingsViewModel, showMessage: (String) -> Unit): BackupController {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var pendingUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            pendingUri = uri
            settingsVm.exportBackup()
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) { readLimited(context, uri) }
                if (text == null) showMessage(resources.getString(R.string.mobile_restore_read_failed)) else settingsVm.importBackup(text)
            }
        }
    }
    LaunchedEffect(settingsVm) {
        settingsVm.events.collect { e ->
            when (e) {
                is SettingsEvent.Message -> showMessage(resources.getString(e.text))
                is SettingsEvent.BackupReady -> {
                    val uri = pendingUri
                    pendingUri = null
                    if (uri != null) {
                        val ok = withContext(Dispatchers.IO) { write(context, uri, e.json) }
                        showMessage(
                            if (ok) {
                                resources.getString(UiR.string.settings_backup_done) + ". " +
                                    resources.getString(UiR.string.settings_backup_private_note)
                            } else {
                                resources.getString(R.string.mobile_backup_failed)
                            },
                        )
                    }
                }
            }
        }
    }
    return remember(create, open) {
        BackupController(
            backup = { create.launch("tellybari-backup-${LocalDate.now()}.json") },
            restore = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        )
    }
}

private fun readLimited(context: Context, uri: Uri): String? = try {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_BACKUP_BYTES) return null
            out.write(buffer, 0, n)
        }
        out.toString(Charsets.UTF_8.name())
    }
} catch (e: Exception) {
    Log.w(TAG, "Reading the backup failed: ${e.javaClass.simpleName}")
    null
}

private fun write(context: Context, uri: Uri, json: String): Boolean = try {
    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) } != null
} catch (e: Exception) {
    Log.w(TAG, "Writing the backup failed: ${e.javaClass.simpleName}")
    false
}
