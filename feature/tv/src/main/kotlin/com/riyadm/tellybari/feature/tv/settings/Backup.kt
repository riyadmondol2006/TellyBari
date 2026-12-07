package com.riyadm.tellybari.feature.tv.settings

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.feature.tv.R
import com.riyadm.tellybari.feature.tv.components.TvToastState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A backup file this app saved in Downloads earlier (only the app's own files are visible without permissions). */
data class DownloadsBackup(val name: String, val uri: Uri)

/**
 * Backup and restore that work on TVs without a document picker.
 *
 * - When a document picker exists (ACTION_CREATE_DOCUMENT / ACTION_OPEN_DOCUMENT resolve), it is used.
 * - Otherwise, on Android 10+, backups go to the public Downloads folder through MediaStore (no permission needed)
 *   and the viewer is told the file name. Restore then lists the backups this app saved there.
 * - If neither works (Android 8/9 without a picker), the controls are hidden; see KNOWN_ISSUES.md.
 */
@Stable
class BackupController internal constructor(
    private val context: Context,
    private val vm: SettingsViewModel,
    private val toast: TvToastState,
    private val scope: CoroutineScope,
) {
    internal var createLauncher: ManagedActivityResultLauncher<String, Uri?>? = null
    internal var openLauncher: ManagedActivityResultLauncher<Array<String>, Uri?>? = null
    private var pendingTarget: Uri? = null
    private var pendingToDownloads = false

    /**
     * A real document picker, not Android TV's framework stub ("com.android.tv.frameworkpackagestubs"), which claims
     * these intents only to show "You don't have an app that can do this".
     */
    val hasPicker: Boolean by lazy {
        val create = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(MIME)
        val open = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        hasRealHandler(create) && hasRealHandler(open)
    }

    private fun hasRealHandler(intent: Intent): Boolean = runCatching {
        context.packageManager.queryIntentActivities(intent, 0).any { info ->
            val pkg = info.activityInfo?.packageName.orEmpty()
            pkg.isNotEmpty() && STUB_PACKAGES.none { pkg.startsWith(it) }
        }
    }.getOrDefault(false)

    private val canUseDownloads: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    val canBackup: Boolean get() = hasPicker || canUseDownloads

    /** Backups found in Downloads (only used without a picker). */
    var downloadsBackups by mutableStateOf<List<DownloadsBackup>>(emptyList())
        private set

    val canRestore: Boolean get() = hasPicker || downloadsBackups.isNotEmpty()

    /** Where the last backup of this session was saved ("Download/TellyBari-backup-….json"), shown on the backup row. */
    var lastSavedTo by mutableStateOf<String?>(null)
        private set

    fun startBackup() {
        val name = "TellyBari-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date()) + ".json"
        if (hasPicker) {
            runCatching { createLauncher?.launch(name) }.onFailure { exportToDownloadsOrFail() }
        } else {
            exportToDownloadsOrFail()
        }
    }

    private fun exportToDownloadsOrFail() {
        if (!canUseDownloads) {
            toast.show(context.getString(R.string.tv_backup_failed))
            return
        }
        pendingTarget = null
        pendingToDownloads = true
        vm.exportBackup()
    }

    internal fun onDocumentCreated(uri: Uri?) {
        if (uri == null) return
        pendingTarget = uri
        pendingToDownloads = false
        vm.exportBackup()
    }

    /** Called with the JSON from [SettingsViewModel.exportBackup]. */
    fun write(json: String) {
        val target = pendingTarget
        val toDownloads = pendingToDownloads
        pendingTarget = null
        pendingToDownloads = false
        if (target == null && !toDownloads) return
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (target != null) {
                        context.contentResolver.openOutputStream(target, "wt")!!.use { it.write(json.toByteArray()) }
                        displayName(target)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        writeToDownloads(json)
                    } else {
                        error("Downloads needs Android 10")
                    }
                }
            }
            result.fold(
                onSuccess = { savedName ->
                    lastSavedTo = savedName
                    toast.show(
                        (
                            if (savedName != null) context.getString(R.string.tv_backup_saved_to, savedName)
                            else context.getString(com.riyadm.tellybari.core.ui.R.string.settings_backup_done)
                        ) + "\n" + context.getString(com.riyadm.tellybari.core.ui.R.string.settings_backup_private_note),
                        9_000,
                    )
                    if (savedName != null) refreshDownloadsBackups()
                },
                onFailure = {
                    Log.w(TAG, "Backup could not be written: ${it.javaClass.simpleName}")
                    toast.show(context.getString(R.string.tv_backup_failed))
                },
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeToDownloads(json: String): String {
        val name = "TellyBari-backup-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) + ".json"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("insert failed")
        resolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return Environment.DIRECTORY_DOWNLOADS + "/" + name
    }

    /** The file name the document picker gave the backup, or null when the provider does not say. */
    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun startRestoreWithPicker() {
        runCatching { openLauncher?.launch(arrayOf(MIME, "text/plain", "application/octet-stream")) }
            .onFailure { toast.show(context.getString(R.string.tv_restore_read_failed)) }
    }

    fun restoreFrom(uri: Uri) {
        scope.launch {
            val json = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        val bytes = input.readNBytesCompat(MAX_BACKUP_BYTES + 1)
                        require(bytes.size <= MAX_BACKUP_BYTES) { "too large" }
                        String(bytes)
                    }
                }.getOrNull()
            }
            if (json == null) toast.show(context.getString(R.string.tv_restore_read_failed)) else vm.importBackup(json)
        }
    }

    /** Lists backups this app saved in Downloads (Android 10+, no permission: only own files are returned). */
    fun refreshDownloadsBackups() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || hasPicker) return
        scope.launch {
            downloadsBackups = withContext(Dispatchers.IO) {
                runCatching {
                    val out = mutableListOf<DownloadsBackup>()
                    context.contentResolver.query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
                        "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
                        arrayOf("TellyBari-backup-%"),
                        "${MediaStore.Downloads.DATE_MODIFIED} DESC",
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val id = c.getLong(0)
                            out += DownloadsBackup(c.getString(1), Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString()))
                        }
                    }
                    out.take(20)
                }.getOrDefault(emptyList())
            }
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        private const val TAG = "TellyBari/Backup"
        private const val MIME = "application/json"
        private const val MAX_BACKUP_BYTES = 5 * 1024 * 1024
        private val STUB_PACKAGES = listOf("com.android.tv.frameworkpackagestubs", "com.google.android.tv.frameworkpackagestubs")
    }
}

@Composable
fun rememberBackupController(vm: SettingsViewModel, toast: TvToastState): BackupController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { BackupController(context.applicationContext, vm, toast, scope) }
    controller.createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        controller.onDocumentCreated(it)
    }
    controller.openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(controller::restoreFrom)
    }
    return controller
}
