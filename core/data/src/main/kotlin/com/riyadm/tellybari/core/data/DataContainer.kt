package com.riyadm.tellybari.core.data

import android.content.Context
import android.util.Xml
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import com.riyadm.tellybari.core.data.account.AccountSourceClient
import com.riyadm.tellybari.core.data.account.AccountStreamResolver
import com.riyadm.tellybari.core.data.account.stalker.StalkerClient
import com.riyadm.tellybari.core.data.account.xtream.XtreamClient
import com.riyadm.tellybari.core.data.backup.DefaultBackupRepository
import com.riyadm.tellybari.core.data.channels.DefaultChannelRepository
import com.riyadm.tellybari.core.data.channels.DefaultStreamHealthReporter
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.epg.DefaultEpgRepository
import com.riyadm.tellybari.core.data.net.AndroidNetworkMonitor
import com.riyadm.tellybari.core.data.net.HttpClients
import com.riyadm.tellybari.core.data.net.MetadataDownloader
import com.riyadm.tellybari.core.data.playlist.CuratedCategories
import com.riyadm.tellybari.core.data.playlist.DefaultPlaylistRepository
import com.riyadm.tellybari.core.data.playlist.LanguageEnricher
import com.riyadm.tellybari.core.data.reminders.DefaultReminderRepository
import com.riyadm.tellybari.core.data.reminders.ReminderNotifier
import com.riyadm.tellybari.core.data.settings.DefaultSettingsRepository
import com.riyadm.tellybari.core.data.user.DefaultFavoritesRepository
import com.riyadm.tellybari.core.data.user.DefaultHistoryRepository
import com.riyadm.tellybari.core.data.work.BackgroundScheduler
import com.riyadm.tellybari.core.data.work.TellyBariWorkerFactory
import com.riyadm.tellybari.core.data.work.WorkManagerScheduler
import com.riyadm.tellybari.core.model.BackupRepository
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import com.riyadm.tellybari.core.model.NetworkMonitor
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.ReminderRepository
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.StreamHealthReporter
import com.riyadm.tellybari.core.model.StreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File

/**
 * The data layer's object graph (manual DI). Create exactly one per process, in the Application.
 *
 * [appScope] must outlive every screen and use a SupervisorJob (e.g. `CoroutineScope(SupervisorJob() +
 * Dispatchers.Default)`): background refreshes run in it so they finish even if the screen that started them closes.
 *
 * WorkManager: the app initialises WorkManager on demand and must pass [workerFactory] in its
 * `Configuration.Builder().setWorkerFactory(...)`, otherwise background refresh and reminder workers cannot be built.
 *
 * Everything is lazy; nothing touches disk or network until first used.
 */
class DataContainer(context: Context, private val appScope: CoroutineScope) {
    private val appContext: Context = context.applicationContext
    private val clock: Clock = Clock.SYSTEM
    private val dispatchers = DataDispatchers()

    val database: TellyBariDatabase by lazy { TellyBariDatabase.build(appContext) }

    /** The one shared HTTP client. Playback may derive from it with `newBuilder()` to share pools. */
    val okHttpClient: OkHttpClient by lazy { HttpClients.create() }

    val networkMonitor: NetworkMonitor by lazy { AndroidNetworkMonitor(appContext) }

    private val downloader: MetadataDownloader by lazy {
        MetadataDownloader(okHttpClient, dispatchers.io) { networkMonitor.isOnline.value }
    }

    private val scheduler: BackgroundScheduler by lazy { WorkManagerScheduler { WorkManager.getInstance(appContext) } }

    private val settingsImpl: DefaultSettingsRepository by lazy {
        DefaultSettingsRepository(
            File(File(appContext.filesDir, "datastore"), "settings.json"),
            CoroutineScope(appScope.coroutineContext + dispatchers.io),
        )
    }
    val settingsRepository: SettingsRepository get() = settingsImpl

    /** One client per account type that can be added. */
    private val accountClients: List<AccountSourceClient> by lazy {
        listOf(
            XtreamClient(downloader, clock),
            StalkerClient(okHttpClient, dispatchers.io) { networkMonitor.isOnline.value },
        )
    }

    /** For the player: links of accounts that are only valid for a short time. */
    val streamResolver: StreamResolver by lazy { AccountStreamResolver(database, accountClients) }

    private val playlistImpl: DefaultPlaylistRepository by lazy {
        DefaultPlaylistRepository(
            db = database,
            downloader = downloader,
            settings = settingsImpl,
            scheduler = scheduler,
            clock = clock,
            appScope = appScope,
            languageEnricher = LanguageEnricher(database, downloader, clock),
            curatedCategories = CuratedCategories.fromAssets(appContext, dispatchers.io),
            accountClients = accountClients,
            onPlaylistsUpdated = {
                if (settingsImpl.settings.value.epgEnabled) {
                    // Let the first channel start playing before parsing a large guide.
                    delay(EPG_AFTER_PLAYLIST_DELAY_MILLIS)
                    epgImpl.refresh()
                }
            },
        )
    }
    val playlistRepository: PlaylistRepository get() = playlistImpl

    private val epgImpl: DefaultEpgRepository by lazy {
        DefaultEpgRepository(
            db = database,
            downloader = downloader,
            settings = settingsImpl,
            scheduler = scheduler,
            clock = clock,
            appScope = appScope,
            xmlParserFactory = { Xml.newPullParser() },
        )
    }
    val epgRepository: EpgRepository get() = epgImpl

    val channelRepository: ChannelRepository by lazy { DefaultChannelRepository(database, settingsImpl, clock) }

    val favoritesRepository: FavoritesRepository by lazy { DefaultFavoritesRepository(database, clock) }

    val historyRepository: HistoryRepository by lazy { DefaultHistoryRepository(database, clock) }

    val reminderRepository: ReminderRepository by lazy { DefaultReminderRepository(database, scheduler, clock) }

    val backupRepository: BackupRepository by lazy {
        DefaultBackupRepository(database, settingsImpl, clock, accountClients) { appScope.launch { playlistImpl.refreshAdded() } }
    }

    val streamHealthReporter: StreamHealthReporter by lazy { DefaultStreamHealthReporter(database, clock) }

    private val reminderNotifier: ReminderNotifier by lazy { ReminderNotifier(appContext) }

    val workerFactory: WorkerFactory by lazy {
        TellyBariWorkerFactory(
            playlists = { playlistRepository },
            epg = { epgRepository },
            db = { database },
            notifier = { reminderNotifier },
        )
    }

    /**
     * Call once from Application.onCreate (after WorkManager can be initialised). Schedules periodic work, re-schedules
     * it when the intervals change, and refreshes the playlist / guide in the background when they are stale
     * (on first launch: immediately).
     */
    fun onAppStart() {
        appScope.launch(dispatchers.io) {
            runCatching { settingsImpl.current() }
            runCatching {
                playlistImpl.schedulePeriodicRefresh()
                epgImpl.schedulePeriodicRefresh()
            }.onFailure { DataLog.w("Data", "could not schedule background work", it) }
            // Background refreshes must never compete with the first channel starting: with a cache, wait a little;
            // on first launch the UI drives the playlist download itself and this call joins/skips it.
            if (playlistImpl.isStale()) {
                if (channelRepository.count() > 0) delay(STARTUP_REFRESH_DELAY_MILLIS)
                playlistImpl.refresh()
            }
            if (epgImpl.isStale()) {
                delay(EPG_AFTER_PLAYLIST_DELAY_MILLIS)
                epgImpl.refresh()
            }
        }
        appScope.launch(dispatchers.io) {
            settingsImpl.settings
                .map { Triple(it.playlistRefreshHours, it.epgRefreshHours, it.epgEnabled) }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    runCatching {
                        playlistImpl.schedulePeriodicRefresh()
                        epgImpl.schedulePeriodicRefresh()
                    }
                }
        }
    }

    private companion object {
        const val EPG_AFTER_PLAYLIST_DELAY_MILLIS = 20_000L
        const val STARTUP_REFRESH_DELAY_MILLIS = 10_000L
    }
}
