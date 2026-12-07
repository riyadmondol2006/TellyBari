package com.riyadm.tellybari

import android.content.Context
import com.riyadm.tellybari.core.model.BackupRepository
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import com.riyadm.tellybari.core.model.NetworkMonitor
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.ReminderRepository
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.playback.PlaybackController
import com.riyadm.tellybari.core.ui.AppGraph

/** Manual DI root. Real implementations are wired in during integration. */
class AppContainer(@Suppress("unused") private val context: Context) : AppGraph {
    override val channels: ChannelRepository get() = TODO("integration")
    override val playlists: PlaylistRepository get() = TODO("integration")
    override val epg: EpgRepository get() = TODO("integration")
    override val favorites: FavoritesRepository get() = TODO("integration")
    override val history: HistoryRepository get() = TODO("integration")
    override val settings: SettingsRepository get() = TODO("integration")
    override val reminders: ReminderRepository get() = TODO("integration")
    override val backup: BackupRepository get() = TODO("integration")
    override val network: NetworkMonitor get() = TODO("integration")
    override val playback: PlaybackController get() = TODO("integration")
}
