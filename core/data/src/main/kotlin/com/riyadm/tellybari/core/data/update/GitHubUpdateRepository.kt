package com.riyadm.tellybari.core.data.update

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.model.AppUpdate
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.UpdateFailure
import com.riyadm.tellybari.core.model.UpdateRepository
import com.riyadm.tellybari.core.model.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * In-app updates from GitHub Releases of [repository] ("owner/name").
 *
 * Flow: read `update.json` from the newest release via `github.com/{repo}/releases/latest/download/update.json`
 * (a CDN download, not the REST API, so the 60-requests-per-hour-per-IP API limit — easily hit behind carrier NAT —
 * does not apply; the REST API is only a fallback for releases without a manifest) → download the `.apk` → verify
 * checksum, package name, version and that the APK is
 * signed with the same certificate as this installation → hand it to [PackageInstaller]. Android then shows its own
 * confirmation (it cannot be skipped for a sideloaded app's first self-update).
 *
 * Privacy: one HTTPS request to api.github.com per day (only when the setting is on), plus the download when the user
 * accepts. Nothing about the user is sent besides what any HTTPS request reveals (IP address, generic User-Agent).
 */
class GitHubUpdateRepository(
    context: Context,
    baseClient: OkHttpClient,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val repository: String,
    private val currentVersionCode: Int,
    override val isSupported: Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) : UpdateRepository {

    private val appContext = context.applicationContext
    private val client = baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false) // GitHub → objects.githubusercontent.com is https → https; never downgrade
        .build()
    private val prefs = appContext.getSharedPreferences(UpdateRelaunch.PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    override val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var downloadJob: Job? = null

    override suspend fun check(manual: Boolean) {
        if (!isSupported) return
        if (!manual) {
            if (!settings.awaitLoaded().autoUpdateCheck) return
            if (clock() - prefs.getLong(KEY_LAST_CHECK, 0L) < CHECK_INTERVAL_MS) return
        }
        if (_state.value is UpdateState.Downloading || _state.value is UpdateState.Installing) return
        _state.value = UpdateState.Checking
        val language = settings.awaitLoaded().appLanguage.tag ?: Locale.getDefault().language
        val result = withContext(Dispatchers.IO) { runCatching { fetchLatest(language) } }
        // A failed check (offline, GitHub busy) is retried after a few hours, not silenced for a whole day.
        val stamp = if (result.isSuccess) clock() else clock() - CHECK_INTERVAL_MS + RETRY_AFTER_FAILURE_MS
        prefs.edit().putLong(KEY_LAST_CHECK, stamp).apply()
        _state.value = result.fold(
            onSuccess = { update ->
                when {
                    update == null || update.versionCode <= currentVersionCode -> UpdateState.UpToDate
                    // "Later" hides a version until the next daily check; a manual check always shows it.
                    !manual && prefs.getInt(KEY_DISMISSED_CODE, 0) == update.versionCode &&
                        clock() - prefs.getLong(KEY_DISMISSED_AT, 0L) < CHECK_INTERVAL_MS -> UpdateState.Idle
                    else -> UpdateState.Available(update)
                }
            },
            onFailure = { e ->
                DataLog.w("Update", "update check failed: ${e.javaClass.simpleName}")
                if (manual) UpdateState.Failed(if (e is UnknownHostException) UpdateFailure.NO_NETWORK else UpdateFailure.CHECK_FAILED, null)
                else UpdateState.Idle
            },
        )
    }

    override fun dismiss() {
        val s = _state.value
        val update = (s as? UpdateState.Available)?.update ?: (s as? UpdateState.Failed)?.update
        if (update != null) {
            prefs.edit().putInt(KEY_DISMISSED_CODE, update.versionCode).putLong(KEY_DISMISSED_AT, clock()).apply()
        }
        downloadJob?.cancel()
        permissionWatch?.cancel()
        _state.value = UpdateState.Idle
    }

    override fun downloadAndInstall(update: AppUpdate) {
        if (!isSupported || downloadJob?.isActive == true) return
        permissionWatch?.cancel()
        downloadJob = scope.launch {
            _state.value = UpdateState.Downloading(update, 0f)
            // "Try again" after an interrupted installation reuses the file already downloaded (verified again below).
            val cached = installingApk?.takeIf { it.isFile && installingUpdate?.versionCode == update.versionCode }
            val apk = cached ?: withContext(Dispatchers.IO) {
                runCatching { download(update) }
            }.getOrElse { e ->
                DataLog.w("Update", "download failed: ${e.javaClass.simpleName}")
                _state.value = UpdateState.Failed(
                    if (e is UnknownHostException) UpdateFailure.NO_NETWORK else UpdateFailure.DOWNLOAD_FAILED,
                    update,
                )
                return@launch
            }
            val verified = withContext(Dispatchers.IO) { runCatching { verify(apk, update) }.getOrDefault(false) }
            if (!verified) {
                apk.delete()
                _state.value = UpdateState.Failed(UpdateFailure.VERIFY_FAILED, update)
                return@launch
            }
            _state.value = UpdateState.Installing(update)
            val started = withContext(Dispatchers.IO) { runCatching { install(apk, update) }.getOrDefault(false) }
            if (!started) _state.value = UpdateState.Failed(UpdateFailure.INSTALL_FAILED, update)
        }
    }

    // --- GitHub ------------------------------------------------------------------------------------------------------

    private fun fetchLatest(language: String): AppUpdate? = fetchFromManifest(language) ?: fetchFromApi()

    /** Null when the latest release has no manifest (older releases); throws on network errors. */
    private fun fetchFromManifest(language: String): AppUpdate? {
        val request = Request.Builder()
            .url("https://github.com/$repository/releases/latest/download/update.json")
            .header("User-Agent", "TellyBari-Updater")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body.string()
            if (body.length > MAX_RELEASE_JSON) throw IOException("manifest too large")
            return parseManifest(json.decodeFromString(UpdateManifest.serializer(), body), repository, language)
        }
    }

    private fun fetchFromApi(): AppUpdate? {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repository/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "TellyBari-Updater")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null // no release yet
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body.string()
            if (body.length > MAX_RELEASE_JSON) throw IOException("release data too large")
            val release = json.decodeFromString(GitHubRelease.serializer(), body)
            return parseRelease(release)
        }
    }

    private fun download(update: AppUpdate): File {
        val dir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // keep only the update being downloaded
        val target = File(dir, "TellyBari-${update.versionName}.apk")
        val request = Request.Builder().url(update.apkUrl).header("User-Agent", "TellyBari-Updater").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val total = response.body.contentLength().takeIf { it > 0 } ?: update.apkSizeBytes
            if (total > MAX_APK_BYTES) throw IOException("update too large")
            response.body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var read = 0L
                    var lastReported = 0f
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        read += n
                        if (read > MAX_APK_BYTES) throw IOException("update too large")
                        val progress = if (total > 0) (read.toFloat() / total).coerceIn(0f, 1f) else null
                        if (progress == null || progress - lastReported >= 0.01f) {
                            lastReported = progress ?: lastReported
                            _state.value = UpdateState.Downloading(update, progress)
                        }
                    }
                }
            }
        }
        return target
    }

    /** SHA-256 from the release, same package, newer version, same signing certificate as this installation. */
    private fun verify(apk: File, update: AppUpdate): Boolean {
        val expected = update.sha256?.lowercase()
            ?: client.newCall(Request.Builder().url(update.sha256Url).header("User-Agent", "TellyBari-Updater").build())
                .execute().use { r ->
                    if (!r.isSuccessful) return false
                    r.body.string().trim().split(Regex("\\s+")).firstOrNull()?.lowercase()
                }
            ?: return false
        if (!expected.matches(Regex("[0-9a-f]{64}"))) return false
        if (sha256(apk) != expected) {
            DataLog.w("Update", "checksum mismatch")
            return false
        }
        val pm = appContext.packageManager
        val archive = archiveInfo(pm, apk.path) ?: return false
        if (archive.packageName != appContext.packageName) return false
        @Suppress("DEPRECATION")
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        if (archiveCode <= currentVersionCode) return false
        val installed = signatureDigests(installedInfo(pm))
        val incoming = signatureDigests(archive)
        if (installed.isEmpty() || installed != incoming) {
            DataLog.w("Update", "signing certificate mismatch")
            return false
        }
        return true
    }

    @SuppressLint("RequestInstallPackagesPolicy")
    private fun install(apk: File, update: AppUpdate): Boolean {
        val pm = appContext.packageManager
        // The first update asks the user to allow "Install unknown apps"; Android then aborts this session, and
        // TellyBari resumes the installation by itself once the permission is granted (see resumeAfterPermission).
        awaitingPermission = !pm.canRequestPackageInstalls()
        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(appContext.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) {
                // After the first in-app update TellyBari is the installer of record and later updates can be silent.
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            installingUpdate = update
            installingApk = apk
            currentSessionId = sessionId
            registerStatusReceiver()
            val intent = Intent(ACTION_INSTALL_STATUS).setPackage(appContext.packageName)
            // Mutable is required: the system adds the install status extras. The intent is explicit to our package.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(appContext, sessionId, intent, flags)
            // Android closes TellyBari to replace it; the new version reopens itself (UpdateRelaunch) only while this
            // mark is fresh, so installs from elsewhere (adb, a store, a file manager) never open the app by themselves.
            prefs.edit().putLong(UpdateRelaunch.KEY_RELAUNCH_UNTIL, clock() + UpdateRelaunch.WINDOW_MS).commit()
            session.commit(pending.intentSender)
        }
        return true
    }

    private var receiverRegistered = false

    @Volatile
    private var installingUpdate: AppUpdate? = null

    /** The verified APK of [installingUpdate], kept in the private cache until the app is replaced. */
    @Volatile
    private var installingApk: File? = null

    @Volatile
    private var currentSessionId = -1

    /** True when the current session was committed before TellyBari was allowed to install apps. */
    @Volatile
    private var awaitingPermission = false

    private var permissionWatch: Job? = null

    /**
     * Android aborted the session to ask for "Install unknown apps". Wait (bounded) until the user allows it, then
     * commit the already verified APK again — no second tap on "Update now" and no second download.
     */
    private fun resumeAfterPermission() {
        val update = installingUpdate
        val apk = installingApk
        awaitingPermission = false
        if (update == null || apk == null || !apk.isFile) {
            _state.value = UpdateState.Failed(UpdateFailure.INSTALL_FAILED, update)
            return
        }
        val pm = appContext.packageManager
        if (!pm.canRequestPackageInstalls()) _state.value = UpdateState.Failed(UpdateFailure.PERMISSION_NEEDED, update)
        permissionWatch?.cancel()
        permissionWatch = scope.launch {
            // Also wait until the user is back in TellyBari: the confirmation cannot be launched from the background.
            val granted = withTimeoutOrNull(PERMISSION_WAIT_MS) {
                while (!pm.canRequestPackageInstalls() || !isInForeground()) delay(PERMISSION_POLL_MS)
            } != null
            if (!granted) return@launch // stays PERMISSION_NEEDED; "Try again" restarts with the cached file
            DataLog.i("Update", "install permission granted; resuming installation")
            _state.value = UpdateState.Installing(update)
            val started = withContext(Dispatchers.IO) { runCatching { install(apk, update) }.getOrDefault(false) }
            if (!started) _state.value = UpdateState.Failed(UpdateFailure.INSTALL_FAILED, update)
        }
    }

    private fun registerStatusReceiver() {
        if (receiverRegistered) return
        receiverRegistered = true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // Ignore late or duplicate results of a session that has already been replaced.
                val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, currentSessionId)
                if (session != currentSessionId) return
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_FAILURE_ABORTED && awaitingPermission) {
                    resumeAfterPermission()
                    return
                }
                if (status != PackageInstaller.STATUS_PENDING_USER_ACTION && permissionWatch?.isActive == true) return
                when (status) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION")
                        val confirm = if (Build.VERSION.SDK_INT >= 33) {
                            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                        } else {
                            intent.getParcelableExtra(Intent.EXTRA_INTENT)
                        }
                        if (confirm != null) {
                            runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                .onFailure { _state.value = UpdateState.Failed(UpdateFailure.INSTALL_FAILED, installingUpdate) }
                        }
                    }
                    PackageInstaller.STATUS_SUCCESS -> Unit // the app is replaced and restarted by the system
                    else -> {
                        DataLog.w("Update", "install status ${intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -99)}")
                        _state.value = UpdateState.Failed(UpdateFailure.INSTALL_FAILED, installingUpdate)
                    }
                }
            }
        }
        ContextCompat.registerReceiver(appContext, receiver, IntentFilter(ACTION_INSTALL_STATUS), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    // --- Helpers -----------------------------------------------------------------------------------------------------

    private fun isInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(pm: PackageManager, path: String): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        return pm.getPackageArchiveInfo(path, flags)
    }

    @Suppress("DEPRECATION")
    private fun installedInfo(pm: PackageManager): PackageInfo {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        return pm.getPackageInfo(appContext.packageName, flags)
    }

    @Suppress("DEPRECATION")
    private fun signatureDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else {
            info.signatures
        } ?: return emptySet()
        return signatures.map { sha256(it.toByteArray()) }.toSet()
    }

    companion object {
        private const val KEY_LAST_CHECK = "last_check"
        private const val KEY_DISMISSED_CODE = "dismissed_code"
        private const val KEY_DISMISSED_AT = "dismissed_at"
        private const val ACTION_INSTALL_STATUS = "com.riyadm.tellybari.action.UPDATE_INSTALL_STATUS"
        const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
        const val RETRY_AFTER_FAILURE_MS = 3L * 60 * 60 * 1000
        private const val MAX_RELEASE_JSON = 512 * 1024
        private const val MAX_APK_BYTES = 200L * 1024 * 1024
        private const val PERMISSION_WAIT_MS = 5L * 60 * 1000
        private const val PERMISSION_POLL_MS = 1_000L
        private const val MAX_NOTES_CHARS = 600

        private val json = Json { ignoreUnknownKeys = true }
        private val TAG = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$")

        /** Release → update, or null when it has no usable APK + checksum or the tag is not v<major>.<minor>.<build>. */
        internal fun parseRelease(release: GitHubRelease): AppUpdate? {
            if (release.draft || release.prerelease) return null
            val match = TAG.matchEntire(release.tagName.trim()) ?: return null
            val versionCode = match.groupValues[3].toIntOrNull() ?: return null
            val apk = release.assets.firstOrNull { it.name.endsWith(".apk") && it.url.startsWith("https://") } ?: return null
            val sha = release.assets.firstOrNull { it.name == apk.name + ".sha256" && it.url.startsWith("https://") } ?: return null
            return AppUpdate(
                versionName = release.tagName.trim().removePrefix("v"),
                versionCode = versionCode,
                notes = cleanNotes(release.body.orEmpty()),
                apkUrl = apk.url,
                apkSizeBytes = apk.size,
                sha256Url = sha.url,
                releasePageUrl = release.htmlUrl,
            )
        }

        private val SAFE_FILE = Regex("^[A-Za-z0-9._-]{1,120}\\.apk$")
        private val SHA256 = Regex("^[0-9a-fA-F]{64}$")

        /** Manifest → update, or null when anything is missing or malformed (then nothing is offered). */
        /**
         * [language] picks the viewer-facing notes: Bengali notes when the app speaks Bengali and the release has them,
         * else the English notes. Notes are plain sentences from `Release-note:` commit trailers (empty = no "What's new").
         */
        internal fun parseManifest(m: UpdateManifest, repository: String, language: String = "en"): AppUpdate? {
            val match = TAG.matchEntire("v" + m.versionName.trim()) ?: return null
            val code = match.groupValues[3].toIntOrNull() ?: return null
            if (code != m.versionCode) return null
            if (!SAFE_FILE.matches(m.apk) || !SHA256.matches(m.sha256)) return null
            val tag = "v" + m.versionName.trim()
            val base = "https://github.com/$repository/releases/download/$tag/"
            return AppUpdate(
                versionName = m.versionName.trim(),
                versionCode = code,
                notes = cleanNotes(m.notesBn?.takeIf { language == "bn" && it.isNotBlank() } ?: m.notes.orEmpty()),
                apkUrl = base + m.apk,
                apkSizeBytes = m.apkSizeBytes,
                sha256Url = base + m.apk + ".sha256",
                sha256 = m.sha256.lowercase(),
                releasePageUrl = "https://github.com/$repository/releases/tag/$tag",
            )
        }

        /** Strips Markdown noise so notes read as plain short lines. */
        internal fun cleanNotes(body: String): String = body
            .lineSequence()
            .map { it.trim().removePrefix("#").removePrefix("#").removePrefix("#").trim().removePrefix("- ").removePrefix("* ") }
            .filter { it.isNotBlank() && !it.startsWith("<!--") && !it.startsWith("**Full Changelog") }
            .joinToString("\n")
            .take(MAX_NOTES_CHARS)

        private fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

@Serializable
internal data class GitHubRelease(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
internal data class GitHubAsset(
    val name: String,
    val size: Long = 0,
    @SerialName("browser_download_url") val url: String,
)

/** `update.json`, published by CI with every release (see .github/workflows/release.yml). */
@Serializable
internal data class UpdateManifest(
    val versionName: String,
    val versionCode: Int,
    val apk: String,
    val sha256: String,
    val apkSizeBytes: Long = 0,
    val notes: String? = null,
    @SerialName("notes_bn") val notesBn: String? = null,
)

