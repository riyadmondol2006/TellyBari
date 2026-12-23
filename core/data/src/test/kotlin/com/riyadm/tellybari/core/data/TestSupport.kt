package com.riyadm.tellybari.core.data

import android.content.Context
import android.util.Xml
import androidx.test.core.app.ApplicationProvider
import com.riyadm.tellybari.core.data.account.AccountSourceClient
import com.riyadm.tellybari.core.data.account.AccountStreamResolver
import com.riyadm.tellybari.core.data.channels.DefaultChannelRepository
import com.riyadm.tellybari.core.data.channels.DefaultStreamHealthReporter
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.epg.DefaultEpgRepository
import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.data.net.HttpClients
import com.riyadm.tellybari.core.data.net.MetadataDownloader
import com.riyadm.tellybari.core.data.playlist.CuratedCategories
import com.riyadm.tellybari.core.data.playlist.DefaultPlaylistRepository
import com.riyadm.tellybari.core.data.playlist.LanguageEnricher
import com.riyadm.tellybari.core.data.playlist.PlaylistConfig
import com.riyadm.tellybari.core.data.user.DefaultFavoritesRepository
import com.riyadm.tellybari.core.data.user.DefaultHistoryRepository
import com.riyadm.tellybari.core.data.work.BackgroundScheduler
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.time.Instant
import java.util.zip.GZIPOutputStream

class FakeClock(var now: Long) : Clock {
    override fun nowMillis(): Long = now

    fun advance(millis: Long) {
        now += millis
    }
}

class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
    private val state = MutableStateFlow(initial)
    override val settings: StateFlow<AppSettings> = state

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        state.value = transform(state.value)
    }

    override suspend fun resetToDefaults() {
        state.value = AppSettings()
    }
}

class FakeScheduler : BackgroundScheduler {
    val calls = mutableListOf<String>()
    override fun schedulePlaylistRefresh(intervalHours: Int) {
        calls += "playlist:$intervalHours"
    }

    override fun scheduleEpgRefresh(intervalHours: Int, enabled: Boolean) {
        calls += "epg:$intervalHours:$enabled"
    }

    override fun scheduleReminder(programId: Long, delayMillis: Long) {
        calls += "reminder:$programId:$delayMillis"
    }

    override fun cancelReminder(programId: Long) {
        calls += "cancel:$programId"
    }
}

/** One playlist entry for [m3u]. */
data class E(
    val tvgId: String?,
    val name: String,
    val url: String,
    val group: String = "General",
    val extra: String = "",
)

fun m3u(entries: List<E>, epgUrl: String? = null): String = buildString {
    append("#EXTM3U")
    if (epgUrl != null) append(" x-tvg-url=\"").append(epgUrl).append('"')
    append("\r\n")
    for (e in entries) {
        append("#EXTINF:-1")
        if (e.tvgId != null) append(" tvg-id=\"").append(e.tvgId).append('"')
        append(" tvg-logo=\"https://logo.example/").append(e.name.hashCode()).append(".png\"")
        append(" group-title=\"").append(e.group).append('"')
        if (e.extra.isNotEmpty()) append(' ').append(e.extra)
        append(',').append(e.name).append("\r\n")
        append(e.url).append("\r\n")
    }
}

fun gzip(bytes: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    GZIPOutputStream(out).use { it.write(bytes) }
    return out.toByteArray()
}

fun ok(body: String, etag: String? = null): MockResponse = MockResponse.Builder().code(200).body(body).apply {
    if (etag != null) addHeader("ETag", etag)
}.build()

fun okBytes(body: ByteArray, etag: String? = null): MockResponse = MockResponse.Builder().code(200).body(Buffer().write(body)).apply {
    if (etag != null) addHeader("ETag", etag)
}.build()

/** Polls [condition] (max ~10 s) for work that repositories start in their own scope. */
suspend fun awaitCondition(condition: suspend () -> Boolean) {
    repeat(200) {
        if (condition()) return
        kotlinx.coroutines.delay(50)
    }
    throw AssertionError("condition not met in time")
}

fun status(code: Int): MockResponse = MockResponse.Builder().code(code).build()

/** Everything a repository test needs, wired against an in-memory database and a [MockWebServer]. */
class TestEnv(
    startMillis: Long = Instant.parse("2026-12-06T01:00:00Z").toEpochMilli(),
    playlistConfig: PlaylistConfig = PlaylistConfig(),
    withLanguages: Boolean = false,
    curatedCategories: CuratedCategories = CuratedCategories.foldOnly(),
    /** Reuse another environment's database (an app upgrade over existing data). */
    existingDb: TellyBariDatabase? = null,
    /** Builds the account clients once the downloader exists. */
    accountClients: (MetadataDownloader) -> List<AccountSourceClient> = { emptyList() },
) : Closeable {
    val context: Context = ApplicationProvider.getApplicationContext()
    val clock = FakeClock(startMillis)
    val db: TellyBariDatabase = existingDb ?: TellyBariDatabase.inMemory(context)
    val settings = FakeSettingsRepository()
    val scheduler = FakeScheduler()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val server = MockWebServer().apply { start() }
    var online = true
    val downloader = MetadataDownloader(HttpClients.create(), Dispatchers.IO) { online }
    val languageEnricher = if (withLanguages) LanguageEnricher(db, downloader, clock, url = server.url("/index.language.m3u").toString()) else null
    private val accounts = accountClients(downloader)
    val streamResolver = AccountStreamResolver(db, accounts)
    val playlists = DefaultPlaylistRepository(
        db = db,
        downloader = downloader,
        settings = settings,
        scheduler = scheduler,
        clock = clock,
        appScope = scope,
        config = playlistConfig,
        // Tests call the enricher directly; an automatic run would race for queued mock responses.
        languageEnricher = null,
        deviceCountry = { numberingCountry },
        curatedCategories = curatedCategories,
        accountClients = accounts,
    )
    val channels = DefaultChannelRepository(db, settings, clock, deviceCountry = { deviceCountry })
    var deviceCountry: String? = "US"

    /** Region used to number local channels first on import; null keeps pure playlist order. */
    var numberingCountry: String? = null
    val favorites = DefaultFavoritesRepository(db, clock)
    val history = DefaultHistoryRepository(db, clock)
    val health = DefaultStreamHealthReporter(db, clock)
    val epg = DefaultEpgRepository(
        db = db,
        downloader = downloader,
        settings = settings,
        scheduler = scheduler,
        clock = clock,
        appScope = scope,
        xmlParserFactory = { Xml.newPullParser() },
    )

    init {
        runBlocking { pointBuiltInAt("/index.m3u") }
    }

    suspend fun pointBuiltInAt(path: String) {
        val dao = db.sourceDao()
        val builtIn = dao.playlist(PlaylistSource.DEFAULT_ID)!!
        dao.updatePlaylist(builtIn.copy(url = server.url(path).toString()))
    }

    fun url(path: String): String = server.url(path).toString()

    override fun close() {
        scope.cancel()
        server.close()
        db.close()
    }

    companion object {
        val DEFAULT_DOWNLOAD = DownloadLimits(maxBytes = 40L * 1024 * 1024)
    }
}
