package com.riyadm.tellybari

import android.content.Context
import coil3.SingletonImageLoader
import com.riyadm.tellybari.core.data.DataContainer
import com.riyadm.tellybari.core.model.BackupRepository
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import com.riyadm.tellybari.core.model.NetworkMonitor
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.ReminderRepository
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.playback.ExoPlaybackController
import com.riyadm.tellybari.core.playback.PlaybackController
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.watch.toPlaybackConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext

/**
 * Manual DI root (see DECISIONS.md D2). Everything here is an app-lifetime singleton, created lazily on first use.
 */
class AppContainer(private val context: Context) : AppGraph {

    /** Lives as long as the process. Main-immediate so playback calls stay on the main thread. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val data: DataContainer by lazy { DataContainer(context.applicationContext, appScope) }

    override val channels: ChannelRepository get() = data.channelRepository
    override val playlists: PlaylistRepository get() = data.playlistRepository
    override val epg: EpgRepository get() = data.epgRepository
    override val favorites: FavoritesRepository get() = data.favoritesRepository
    override val history: HistoryRepository get() = data.historyRepository
    override val settings: SettingsRepository get() = data.settingsRepository
    override val reminders: ReminderRepository get() = data.reminderRepository
    override val backup: BackupRepository get() = data.backupRepository
    override val network: NetworkMonitor get() = data.networkMonitor

    override val playback: PlaybackController by lazy {
        ExoPlaybackController(
            context = context.applicationContext,
            okHttpClient = data.okHttpClient,
            healthReporter = data.streamHealthReporter,
            scope = appScope,
            config = data.settingsRepository.settings.value.toPlaybackConfig(),
        )
    }

    override suspend fun clearImageCache() {
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        withContext(Dispatchers.IO) { loader.diskCache?.clear() }
    }
}
