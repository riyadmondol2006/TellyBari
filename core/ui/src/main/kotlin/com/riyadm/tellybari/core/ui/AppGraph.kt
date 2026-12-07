package com.riyadm.tellybari.core.ui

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

/**
 * Manual dependency graph (lightweight alternative to Hilt — see DECISIONS.md). Implemented by :app's
 * Application; ViewModels obtain it via [Context.appGraph].
 */
interface AppGraph {
    val channels: ChannelRepository
    val playlists: PlaylistRepository
    val epg: EpgRepository
    val favorites: FavoritesRepository
    val history: HistoryRepository
    val settings: SettingsRepository
    val reminders: ReminderRepository
    val backup: BackupRepository
    val network: NetworkMonitor
    val playback: PlaybackController

    /** Clears cached channel logos (memory + disk). */
    suspend fun clearImageCache() {}
}

interface AppGraphOwner {
    val graph: AppGraph
}

val Context.appGraph: AppGraph
    get() = (applicationContext as AppGraphOwner).graph
