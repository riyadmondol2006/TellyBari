package com.riyadm.tellybari.core.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.SwipeAction
import com.riyadm.tellybari.core.parsing.Countries
import com.riyadm.tellybari.core.parsing.Languages
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** JSON used for settings and backups: tolerant of unknown keys and unknown enum values (fall back to defaults). */
internal val SettingsJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
    explicitNulls = false
}

/** DataStore serializer for [AppSettings]. Unreadable content raises [CorruptionException] -> defaults. */
internal object AppSettingsSerializer : Serializer<AppSettings> {
    override val defaultValue: AppSettings = AppSettings()

    override suspend fun readFrom(input: InputStream): AppSettings {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return defaultValue
        if (bytes.size > MAX_BYTES) throw CorruptionException("settings file too large")
        return try {
            SettingsSanitizer.sanitize(SettingsJson.decodeFromString(AppSettings.serializer(), bytes.decodeToString()))
        } catch (e: SerializationException) {
            throw CorruptionException("unreadable settings", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("unreadable settings", e)
        }
    }

    override suspend fun writeTo(t: AppSettings, output: OutputStream) {
        output.write(SettingsJson.encodeToString(AppSettings.serializer(), t).encodeToByteArray())
    }

    private const val MAX_BYTES = 256 * 1024
}

/** Clamps values that would break the app if they came from a corrupt file or a hand-edited backup. */
object SettingsSanitizer {
    fun sanitize(s: AppSettings): AppSettings = s.copy(
        preferredCountry = Countries.normalize(s.preferredCountry),
        preferredChannelLanguage = Languages.normalizeCode(s.preferredChannelLanguage),
        connectTimeoutSeconds = s.connectTimeoutSeconds.coerceIn(3, 60),
        maxAutoRetries = s.maxAutoRetries.coerceIn(0, 5),
        infoOverlaySeconds = s.infoOverlaySeconds.coerceIn(1, 30),
        playlistRefreshHours = s.playlistRefreshHours.coerceIn(MIN_REFRESH_HOURS, MAX_REFRESH_HOURS),
        epgRefreshHours = s.epgRefreshHours.coerceIn(MIN_REFRESH_HOURS, MAX_REFRESH_HOURS),
        guideTimeZoneId = s.guideTimeZoneId?.takeIf { id -> runCatching { java.time.ZoneId.of(id) }.isSuccess },
        startupChannelKey = s.startupChannelKey?.takeIf { it.isNotBlank() && it.length <= 512 },
        parentalPinHash = s.parentalPinHash?.takeIf { it.isNotBlank() && it.length <= 512 },
        restrictedCategories = s.restrictedCategories.filter { it.isNotBlank() && it.length <= 64 }.take(64).toSet(),
        // Left/right only changes channels: the list and the guide are offered for up/down only.
        swipeLeftRight = s.swipeLeftRight.takeIf { it != SwipeAction.LIST_AND_GUIDE } ?: SwipeAction.OFF,
    )

    const val MIN_REFRESH_HOURS = 6
    const val MAX_REFRESH_HOURS = 168
}

class DefaultSettingsRepository internal constructor(
    private val store: DataStore<AppSettings>,
    scope: CoroutineScope,
) : SettingsRepository {

    constructor(file: File, scope: CoroutineScope) : this(create(file, scope), scope)

    private val state = MutableStateFlow(AppSettings())
    private val loaded = CompletableDeferred<Unit>()

    init {
        scope.launch {
            store.data
                .map { SettingsSanitizer.sanitize(it) }
                .catch { e ->
                    DataLog.w("Settings", "settings unreadable, using defaults", e)
                    emit(AppSettings())
                }
                .collect {
                    // Publish the value before signalling "loaded", so settings.value is current after awaitLoaded().
                    state.value = it
                    loaded.complete(Unit)
                }
        }
    }

    override val settings: StateFlow<AppSettings> = state.asStateFlow()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        // Publish the written value at once, so reads right after a write are never stale.
        state.value = store.updateData { current -> SettingsSanitizer.sanitize(transform(current)) }
    }

    /** Resets everything except parental controls: a reset must not be a way around the PIN lock. */
    override suspend fun resetToDefaults() {
        state.value = store.updateData { current ->
            AppSettings(parentalPinHash = current.parentalPinHash, restrictedCategories = current.restrictedCategories)
        }
    }

    /** Reads the persisted value (waits for the first read, unlike [settings]). */
    suspend fun current(): AppSettings = SettingsSanitizer.sanitize(store.data.first())

    override suspend fun awaitLoaded(): AppSettings {
        loaded.await()
        return state.value
    }

    private companion object {
        fun create(file: File, scope: CoroutineScope): DataStore<AppSettings> = DataStoreFactory.create(
            serializer = AppSettingsSerializer,
            corruptionHandler = ReplaceFileCorruptionHandler { e ->
                DataLog.w("Settings", "settings file corrupt, replaced with defaults", e)
                AppSettings()
            },
            scope = scope,
            produceFile = { file },
        )
    }
}
