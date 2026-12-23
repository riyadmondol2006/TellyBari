package com.riyadm.tellybari.feature.tv.settings

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.model.AppLanguage
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.BackBehavior
import com.riyadm.tellybari.core.model.BufferProfile
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.DecoderMode
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.LineupSetting
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SidebarWidth
import com.riyadm.tellybari.core.model.SortMode
import com.riyadm.tellybari.core.model.StartupBehavior
import com.riyadm.tellybari.core.model.TextSize
import com.riyadm.tellybari.core.model.ThemeMode
import com.riyadm.tellybari.core.model.UiDensity
import com.riyadm.tellybari.core.model.UpdateState
import com.riyadm.tellybari.core.model.asksBeforeExit
import com.riyadm.tellybari.core.model.effectiveTextSize
import com.riyadm.tellybari.core.model.withConfirmExit
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.appGraph
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.settings.SourceText
import com.riyadm.tellybari.core.ui.watch.AllChannelsReason
import com.riyadm.tellybari.core.ui.watch.Lineups
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.categoryLabel
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.text.countryLabel
import com.riyadm.tellybari.core.ui.text.languageLabel
import com.riyadm.tellybari.core.ui.text.latinPluralResource
import com.riyadm.tellybari.core.ui.text.latinStringResource
import com.riyadm.tellybari.feature.tv.R as TvR
import com.riyadm.tellybari.feature.tv.TvBrowseViewModel
import com.riyadm.tellybari.feature.tv.components.TvTimeFormat
import com.riyadm.tellybari.feature.tv.components.TvToastState
import com.riyadm.tellybari.feature.tv.components.remoteActionLabel
import kotlinx.coroutines.launch

/** Everything a section needs to build its rows. */
class SettingsEnv(
    val vm: SettingsViewModel,
    val browseVm: TvBrowseViewModel,
    val settings: AppSettings,
    val currentChannel: Channel?,
    val backup: BackupController,
    val toast: TvToastState,
    val times: TvTimeFormat,
    val parentalUnlocked: Boolean,
    val openDialog: (SettingsDialogState) -> Unit,
    val onOpenHome: () -> Unit,
    val clearImageCache: () -> Unit,
    /** A different app language was chosen: the activity is about to be recreated. */
    val onLanguageChosen: () -> Unit = {},
    /** The list Up/Down use right now (Settings › General shows it, TV review 4 M2); null where not available. */
    val watchVm: WatchViewModel? = null,
)

/** Simple Mode + "Hide technical settings" hides Advanced and the technical playback rows. */
fun AppSettings.hidesTechnical(): Boolean = simpleMode && hideTechnicalSettings

fun visibleSections(s: AppSettings): List<SettingsSection> =
    SettingsSection.entries.filter { it != SettingsSection.ADVANCED || !s.hidesTechnical() }

@Composable
fun sectionTitle(section: SettingsSection): String = stringResource(
    when (section) {
        SettingsSection.GENERAL -> R.string.settings_section_general
        SettingsSection.PLAYBACK -> R.string.settings_section_playback
        SettingsSection.CHANNELS -> R.string.settings_section_channels
        SettingsSection.APPEARANCE -> R.string.settings_section_appearance
        // A plain name for elderly viewers; "Accessibility" is written under it in the section list.
        SettingsSection.ACCESSIBILITY -> R.string.settings_section_easier
        SettingsSection.REMOTE -> R.string.settings_section_remote
        SettingsSection.GUIDE -> R.string.settings_section_guide
        SettingsSection.PARENTAL -> R.string.settings_section_parental
        SettingsSection.ADVANCED -> R.string.settings_section_advanced
        SettingsSection.ABOUT -> R.string.settings_section_about
    },
)

/** A second line under a section's name in the section list, or null. */
@Composable
fun sectionSummary(section: SettingsSection): String? =
    if (section == SettingsSection.ACCESSIBILITY) stringResource(R.string.settings_section_easier_summary) else null

fun sectionIcon(section: SettingsSection) = when (section) {
    SettingsSection.GENERAL -> TellyIcons.Settings
    SettingsSection.PLAYBACK -> TellyIcons.Play
    SettingsSection.CHANNELS -> TellyIcons.ChannelList
    SettingsSection.APPEARANCE -> TellyIcons.Tv
    SettingsSection.ACCESSIBILITY -> TellyIcons.Accessibility
    SettingsSection.REMOTE -> TellyIcons.Remote
    SettingsSection.GUIDE -> TellyIcons.Guide
    SettingsSection.PARENTAL -> TellyIcons.Lock
    SettingsSection.ADVANCED -> TellyIcons.Tune
    SettingsSection.ABOUT -> TellyIcons.Info
}

@Composable
fun sectionItems(section: SettingsSection, env: SettingsEnv): List<SettingItem> = when (section) {
    SettingsSection.GENERAL -> generalItems(env)
    SettingsSection.PLAYBACK -> playbackItems(env)
    SettingsSection.CHANNELS -> channelItems(env)
    SettingsSection.APPEARANCE -> appearanceItems(env)
    SettingsSection.ACCESSIBILITY -> accessibilityItems(env)
    SettingsSection.REMOTE -> remoteItems(env)
    SettingsSection.GUIDE -> guideItems(env)
    SettingsSection.PARENTAL -> parentalItems(env)
    SettingsSection.ADVANCED -> advancedItems(env)
    SettingsSection.ABOUT -> aboutItems(env)
}

/** A choice row whose options are an enum. */
@Composable
private inline fun <reified E : Enum<E>> enumChoice(
    key: String,
    title: String,
    current: E,
    crossinline label: @Composable (E) -> String,
    summary: String? = null,
    crossinline set: (E) -> Unit,
): SettingItem.Choice {
    val options = enumValues<E>().map { it.name to label(it) }
    return SettingItem.Choice(
        key = key,
        title = title,
        value = label(current),
        options = options,
        selectedId = current.name,
        summary = summary,
        onChoose = { id -> set(enumValues<E>().first { it.name == id }) },
    )
}

@Composable
private fun generalItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val vm = env.vm
    val countries by vm.countries.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    val none = stringResource(R.string.settings_none)
    val favorites by remember { env.browseVm.favoritesIn(FavoriteGroup.DEFAULT_ID) }.collectAsStateWithLifecycle(emptyList())
    val recent by remember { env.browseVm.recent() }.collectAsStateWithLifecycle(emptyList())
    val startupChannel by remember(s.startupChannelKey) { env.browseVm.channelByKey(s.startupChannelKey) }.collectAsStateWithLifecycle(null)

    val countryOptions = listOf("" to none) + countries.filter { it.id.isNotBlank() }.map { it.id to (Labels.flagEmoji(it.id) + " " + countryLabel(it.id)).trim() }
    val languageOptions = listOf("" to none) + languages.filter { it.id.isNotBlank() }.map { it.id to languageLabel(it.id) }
    return buildList {
        add(
            enumChoice("language", stringResource(R.string.settings_app_language), s.appLanguage, {
                when (it) {
                    AppLanguage.SYSTEM -> stringResource(R.string.settings_system_default)
                    AppLanguage.ENGLISH -> stringResource(R.string.language_english)
                    AppLanguage.BENGALI -> stringResource(R.string.language_bengali)
                }
            }) { v ->
                if (v != s.appLanguage) env.onLanguageChosen()
                vm.update { it.copy(appLanguage = v) }
            },
        )
        add(
            SettingItem.Choice(
                key = "country",
                title = stringResource(R.string.settings_preferred_country),
                value = s.preferredCountry?.let { countryLabel(it) } ?: none,
                summary = stringResource(R.string.settings_preferred_country_summary),
                options = countryOptions,
                selectedId = s.preferredCountry.orEmpty(),
                onChoose = { id -> vm.update { it.copy(preferredCountry = id.ifEmpty { null }) } },
            ),
        )
        add(
            SettingItem.Choice(
                key = "channelLanguage",
                title = stringResource(R.string.settings_preferred_language),
                value = s.preferredChannelLanguage?.let { languageLabel(it) } ?: none,
                options = languageOptions,
                selectedId = s.preferredChannelLanguage.orEmpty(),
                onChoose = { id -> vm.update { it.copy(preferredChannelLanguage = id.ifEmpty { null }) } },
            ),
        )
        add(
            enumChoice("startup", stringResource(R.string.settings_startup), s.startupBehavior, {
                stringResource(
                    when (it) {
                        StartupBehavior.RESUME_LAST -> R.string.startup_resume_last
                        StartupBehavior.SPECIFIC_CHANNEL -> R.string.startup_specific_channel
                        StartupBehavior.FAVORITE_CHANNEL -> R.string.startup_favorite_channel
                        StartupBehavior.CHANNEL_LIST -> R.string.startup_channel_list
                        StartupBehavior.FAVORITES -> R.string.startup_favorites
                        StartupBehavior.HOME -> R.string.startup_home
                    },
                )
            }) { v -> vm.update { it.copy(startupBehavior = v) } },
        )
        if (s.startupBehavior == StartupBehavior.SPECIFIC_CHANNEL || s.startupBehavior == StartupBehavior.FAVORITE_CHANNEL) {
            val pool = if (s.startupBehavior == StartupBehavior.FAVORITE_CHANNEL) {
                favorites
            } else {
                (listOfNotNull(env.currentChannel) + favorites + recent).distinctBy { it.key }
            }
            add(
                SettingItem.Choice(
                    key = "startupChannel",
                    title = stringResource(R.string.settings_startup_channel),
                    value = startupChannel?.let { "${it.number}  ${it.name}" } ?: none,
                    options = pool.map { it.key to "${it.number}  ${it.name}" },
                    selectedId = s.startupChannelKey,
                    summary = if (pool.isEmpty()) stringResource(TvR.string.tv_favorites_empty) else null,
                    onChoose = { key -> vm.update { it.copy(startupChannelKey = key) } },
                ),
            )
        }
        add(upDownListItem(env, hasFavorites = favorites.isNotEmpty()))
        add(SettingItem.Action("home", stringResource(TvR.string.tv_open_home), icon = TellyIcons.Home, onClick = env.onOpenHome))
    }
}

/**
 * "Up/Down changes channels in": shows the list Up/Down use right now (the banner's "Showing: …"), not only the saved
 * choice, and says under it which list they start in (TV review 4, M2). Choosing applies now and at start.
 */
@Composable
private fun upDownListItem(env: SettingsEnv, hasFavorites: Boolean): SettingItem.Choice {
    val s = env.settings
    val myFavorites = ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)
    val watchVm = env.watchVm
    val watch = watchVm?.state?.collectAsStateWithLifecycle()?.value
    val lineup = watchVm?.lineup?.collectAsStateWithLifecycle()?.value.orEmpty()
    val groups = watchVm?.favoriteGroups?.collectAsStateWithLifecycle()?.value.orEmpty()
    val saved = if (s.defaultLineup == LineupSetting.FAVORITES) myFavorites else ChannelFilter.All
    // While the list cannot be used (D31) Up/Down go through all channels: say that, and why.
    val inUse = when {
        watch == null -> saved
        watch.zapsThroughAllChannels -> ChannelFilter.All
        else -> watch.lineupFilter
    }
    val groupName = (inUse as? ChannelFilter.Favorites)?.let { f ->
        groups.firstOrNull { it.id == f.groupId && it.id != FavoriteGroup.DEFAULT_ID }?.name
    }
    val reason = if (watch?.zapsThroughAllChannels == true) {
        val favoritesList = watch.lineupFilter is ChannelFilter.Favorites
        stringResource(
            when (Lineups.allChannelsReason(lineup)) {
                AllChannelsReason.TOO_FEW -> if (favoritesList) R.string.zap_all_too_few_favorites else R.string.zap_all_too_few_in_list
                AllChannelsReason.NONE_WORKING -> if (favoritesList) R.string.zap_all_favorites_not_playing else R.string.zap_all_list_not_playing
            },
        )
    } else {
        null
    }
    val startsWithFavorites = Lineups.startsWithFavorites(s.defaultLineup, s.simpleMode, s.startupBehavior, hasFavorites)
    val atStart = stringResource(TvR.string.tv_lineup_at_start, stringResource(if (startsWithFavorites) R.string.filter_favorites else R.string.filter_all_channels))
    return SettingItem.Choice(
        key = "lineup",
        title = stringResource(R.string.settings_default_lineup),
        value = filterLabel(inUse, groupName),
        options = listOf(
            LineupSetting.ALL.name to stringResource(R.string.lineup_all),
            LineupSetting.FAVORITES.name to stringResource(R.string.lineup_favorites),
        ),
        selectedId = when (inUse) {
            ChannelFilter.All -> LineupSetting.ALL.name
            myFavorites -> LineupSetting.FAVORITES.name
            else -> null
        },
        summary = listOfNotNull(reason, atStart).joinToString("\n"),
        onChoose = { id ->
            val v = LineupSetting.valueOf(id)
            env.vm.update { it.copy(defaultLineup = v) }
            watchVm?.setLineupFilter(if (v == LineupSetting.FAVORITES) myFavorites else ChannelFilter.All)
        },
    )
}

@Composable
private fun playbackItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val vm = env.vm
    val languages by vm.languages.collectAsStateWithLifecycle()
    val auto = stringResource(R.string.settings_system_default)
    val languageOptions = listOf("" to auto) + languages.filter { it.id.isNotBlank() }.map { it.id to languageLabel(it.id) }
    val technical = !s.hidesTechnical()
    return buildList {
        if (technical) {
            add(
                enumChoice("buffer", stringResource(R.string.settings_buffer), s.bufferProfile, {
                    stringResource(
                        when (it) {
                            BufferProfile.FAST_START -> R.string.buffer_fast_start
                            BufferProfile.BALANCED -> R.string.buffer_balanced
                            BufferProfile.STABLE -> R.string.buffer_stable
                        },
                    )
                }, summary = stringResource(R.string.settings_buffer_restart_note)) { v -> vm.update { it.copy(bufferProfile = v) } },
            )
            val timeouts = listOf(5, 10, 15, 20, 30)
            add(
                SettingItem.Choice(
                    key = "timeout",
                    title = stringResource(R.string.settings_timeout),
                    value = latinStringResource(R.string.seconds_value, s.connectTimeoutSeconds),
                    options = (timeouts + s.connectTimeoutSeconds).distinct().sorted().map { it.toString() to latinStringResource(R.string.seconds_value, it) },
                    selectedId = s.connectTimeoutSeconds.toString(),
                    onChoose = { id -> vm.update { it.copy(connectTimeoutSeconds = id.toInt()) } },
                ),
            )
            add(
                SettingItem.Choice(
                    key = "retries",
                    title = stringResource(R.string.settings_retries),
                    value = s.maxAutoRetries.toString(),
                    options = (0..3).map { it.toString() to it.toString() },
                    selectedId = s.maxAutoRetries.toString(),
                    onChoose = { id -> vm.update { it.copy(maxAutoRetries = id.toInt()) } },
                ),
            )
        }
        add(enumChoice("aspect", stringResource(R.string.settings_aspect), s.aspectMode, { stringResource(Labels.aspectRes(it)) }) { v -> vm.update { it.copy(aspectMode = v) } })
        add(
            SettingItem.Choice(
                key = "audioLanguage",
                title = stringResource(R.string.settings_audio_language),
                value = s.preferredAudioLanguage?.let { languageLabel(it) } ?: auto,
                options = languageOptions,
                selectedId = s.preferredAudioLanguage.orEmpty(),
                onChoose = { id -> vm.update { it.copy(preferredAudioLanguage = id.ifEmpty { null }) } },
            ),
        )
        add(SettingItem.Toggle("subtitles", stringResource(R.string.settings_subtitles), s.subtitlesEnabled) { on -> vm.update { it.copy(subtitlesEnabled = on) } })
        add(
            SettingItem.Choice(
                key = "subtitleLanguage",
                title = stringResource(R.string.settings_subtitle_language),
                value = s.preferredSubtitleLanguage?.let { languageLabel(it) } ?: auto,
                options = languageOptions,
                selectedId = s.preferredSubtitleLanguage.orEmpty(),
                onChoose = { id -> vm.update { it.copy(preferredSubtitleLanguage = id.ifEmpty { null }) } },
            ),
        )
        if (technical) {
            add(
                enumChoice("decoder", stringResource(R.string.settings_decoder), s.decoderMode, {
                    stringResource(if (it == DecoderMode.HARDWARE_PREFERRED) R.string.decoder_hardware else R.string.decoder_fallback)
                }) { v -> vm.update { it.copy(decoderMode = v) } },
            )
        }
        // Simple Mode always skips a channel that does not work: say so instead of a misleading "Off".
        add(
            SettingItem.Toggle(
                "skipFailed",
                stringResource(R.string.settings_skip_failed_zapping),
                s.skipFailedWhenZapping || s.simpleMode,
                summary = stringResource(TvR.string.tv_skip_failed_summary),
                includedBy = if (s.simpleMode) stringResource(R.string.included_in_simple_mode) else null,
                // Read in full, also with "Included in Simple Mode" in front (TV review 4, L7).
                summaryLines = LONG_SUMMARY_LINES,
                onToggle = changeUnlessSimpleMode(env) { on -> vm.update { it.copy(skipFailedWhenZapping = on) } },
            ),
        )
        val durations = listOf(3, 5, 8, 10, 15)
        add(
            SettingItem.Choice(
                key = "infoDuration",
                title = stringResource(R.string.settings_info_duration),
                value = latinStringResource(R.string.seconds_value, s.infoOverlaySeconds),
                options = (durations + s.infoOverlaySeconds).distinct().sorted().map { it.toString() to latinStringResource(R.string.seconds_value, it) },
                selectedId = s.infoOverlaySeconds.toString(),
                onChoose = { id -> vm.update { it.copy(infoOverlaySeconds = id.toInt()) } },
            ),
        )
    }
}

@Composable
fun refreshSummary(state: RefreshState, lastSuccessAt: Long?, times: TvTimeFormat): String = when (state) {
    is RefreshState.Running -> stringResource(R.string.settings_refresh_running) +
        (state.progress?.let { " ${(it * 100).toInt()}%" } ?: "")
    is RefreshState.Done -> when (state.result) {
        is RefreshResult.Failed -> stringResource(R.string.settings_refresh_failed)
        else -> stringResource(R.string.settings_refresh_last, times.date(state.atMillis) + " " + times.time(state.atMillis))
    }
    RefreshState.Idle -> lastSuccessAt?.let { stringResource(R.string.settings_refresh_last, times.date(it) + " " + times.time(it)) }
        ?: stringResource(R.string.settings_refresh_never)
}

@Composable
private fun channelItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val vm = env.vm
    val refresh by vm.playlistRefresh.collectAsStateWithLifecycle()
    val sources by vm.playlistSources.collectAsStateWithLifecycle()
    val hidden by vm.hiddenChannels.collectAsStateWithLifecycle()
    val blocked by vm.blockedChannels.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val lastSuccess = sources.mapNotNull { it.lastSuccessAt }.maxOrNull()
    return listOf(
        SettingItem.Action(
            key = "refresh",
            title = stringResource(R.string.settings_refresh_now),
            summary = refreshSummary(refresh, lastSuccess, env.times),
            icon = TellyIcons.Refresh,
            enabled = refresh !is RefreshState.Running,
            onClick = vm::refreshPlaylist,
        ),
        refreshIntervalChoice("refreshInterval", s.playlistRefreshHours, listOf(6, 12, 24, 168)) { h -> vm.update { it.copy(playlistRefreshHours = h) } },
        enumChoice("sort", stringResource(R.string.settings_sort), s.sortMode, {
            stringResource(
                when (it) {
                    SortMode.NUMBER -> R.string.sort_number
                    SortMode.NAME -> R.string.sort_name
                    SortMode.PLAYLIST -> R.string.sort_playlist
                },
            )
        }) { v -> vm.update { it.copy(sortMode = v) } },
        // Off by default (D42): category lists appear in the channel list, Home and channel info only when on.
        SettingItem.Toggle(
            "showCategories",
            stringResource(R.string.settings_show_categories),
            s.showCategories,
            summary = stringResource(R.string.settings_show_categories_summary),
        ) { on -> vm.update { it.copy(showCategories = on) } },
        SettingItem.Toggle(
            "hideUnavailable",
            stringResource(R.string.settings_hide_unavailable),
            s.hideUnavailableChannels,
            summary = stringResource(R.string.settings_hide_unavailable_summary),
        ) { on -> vm.update { it.copy(hideUnavailableChannels = on) } },
        SettingItem.Link(
            "hidden",
            stringResource(R.string.settings_hidden_channels),
            SettingsPage.HiddenChannels,
            summary = latinPluralResource(R.plurals.channel_count, hidden.size, hidden.size) + " · " + stringResource(R.string.hide_channel_summary),
            icon = TellyIcons.EyeOff,
        ),
        SettingItem.Link(
            "blocked",
            stringResource(R.string.settings_blocked_channels),
            SettingsPage.BlockedChannels,
            summary = latinPluralResource(R.plurals.channel_count, blocked.size, blocked.size) + " · " + stringResource(R.string.block_channel_summary),
            icon = TellyIcons.Block,
        ),
        SettingItem.Link(
            "groups",
            stringResource(R.string.settings_favorite_groups),
            SettingsPage.FavoriteGroups,
            summary = groups.size.toString(),
            icon = TellyIcons.Star,
        ),
    )
}

@Composable
private fun refreshIntervalChoice(key: String, current: Int, choices: List<Int>, set: (Int) -> Unit): SettingItem.Choice {
    @Composable
    fun label(h: Int) = when (h) {
        24 -> stringResource(R.string.refresh_daily)
        168 -> stringResource(R.string.refresh_weekly)
        else -> latinStringResource(R.string.refresh_every_hours, h)
    }
    val all = (choices + current).distinct().sorted()
    return SettingItem.Choice(
        key = key,
        title = stringResource(R.string.settings_refresh_interval),
        value = label(current),
        options = all.map { it.toString() to label(it) },
        selectedId = current.toString(),
        onChoose = { set(it.toInt()) },
    )
}

@Composable
private fun appearanceItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val vm = env.vm
    return listOf(
        enumChoice("theme", stringResource(R.string.settings_theme), s.theme, {
            stringResource(if (it == ThemeMode.DARK) R.string.theme_dark else R.string.theme_true_black)
        }) { v -> vm.update { it.copy(theme = v) } },
        textSizeChoice(env),
        enumChoice("sidebarWidth", stringResource(R.string.settings_sidebar_width), s.sidebarWidth, {
            stringResource(
                when (it) {
                    SidebarWidth.COMPACT -> R.string.width_compact
                    SidebarWidth.STANDARD -> R.string.width_standard
                    SidebarWidth.WIDE -> R.string.width_wide
                },
            )
        }) { v -> vm.update { it.copy(sidebarWidth = v) } },
        enumChoice("motion", stringResource(R.string.settings_motion), s.motion, {
            stringResource(
                when (it) {
                    MotionPreference.SYSTEM -> R.string.motion_system
                    MotionPreference.FULL -> R.string.motion_full
                    MotionPreference.REDUCED -> R.string.motion_reduced
                },
            )
        }) { v -> vm.update { it.copy(motion = v) } },
        enumChoice("density", stringResource(R.string.settings_density), s.density, {
            stringResource(if (it == UiDensity.COMFORTABLE) R.string.density_comfortable else R.string.density_compact)
        }) { v -> vm.update { it.copy(density = v) } },
    )
}

@Composable
private fun accessibilityItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val vm = env.vm
    return buildList {
        add(
            SettingItem.Toggle("simple", stringResource(R.string.settings_simple_mode), s.simpleMode, summary = stringResource(R.string.settings_simple_mode_summary_zapping), summaryLines = SIMPLE_MODE_SUMMARY_LINES) { on ->
                vm.update { it.copy(simpleMode = on) }
            },
        )
        // Simple Mode already gives high contrast, reduced motion and larger text: say so instead of a misleading "Off".
        val included = if (s.simpleMode) stringResource(R.string.included_in_simple_mode) else null
        add(
            SettingItem.Toggle(
                "contrast",
                stringResource(R.string.settings_high_contrast),
                s.highContrast || s.simpleMode,
                includedBy = included,
                onToggle = changeUnlessSimpleMode(env) { on -> vm.update { it.copy(highContrast = on) } },
            ),
        )
        add(
            SettingItem.Toggle(
                "reduceMotion",
                stringResource(R.string.settings_reduced_motion),
                s.motion == MotionPreference.REDUCED || s.simpleMode,
                includedBy = included,
                onToggle = changeUnlessSimpleMode(env) { on ->
                    vm.update { it.copy(motion = if (on) MotionPreference.REDUCED else MotionPreference.SYSTEM) }
                },
            ),
        )
        add(textSizeChoice(env))
        add(
            SettingItem.Toggle("longerInfo", stringResource(R.string.settings_longer_overlay), s.infoOverlaySeconds >= LONG_INFO_SECONDS) { on ->
                vm.update { it.copy(infoOverlaySeconds = if (on) LONG_INFO_SECONDS else AppSettings().infoOverlaySeconds) }
            },
        )
        // On by default on TV; the viewer's own choice is kept (AppSettings.withConfirmExit).
        add(
            SettingItem.Toggle("confirmExit", stringResource(R.string.settings_confirm_exit), s.asksBeforeExit(isTv = true)) { on ->
                vm.update { it.withConfirmExit(on) }
            },
        )
        if (s.simpleMode) {
            add(
                SettingItem.Toggle("hideTechnical", stringResource(R.string.settings_hide_technical), s.hideTechnicalSettings) { on ->
                    vm.update { it.copy(hideTechnicalSettings = on) }
                },
            )
        }
    }
}

private const val LONG_INFO_SECONDS = 10

/**
 * A switch Simple Mode already turns on ("On · Included in Simple Mode"): OK says how to change it instead of doing
 * nothing (TV review 5, L2). Outside Simple Mode it is an ordinary switch.
 */
@Composable
private fun changeUnlessSimpleMode(env: SettingsEnv, change: (Boolean) -> Unit): (Boolean) -> Unit {
    val explain = stringResource(TvR.string.tv_included_turn_off_simple_mode)
    val simple = env.settings.simpleMode
    return { on -> if (simple) env.toast.show(explain) else change(on) }
}

/**
 * Text size: Normal / Large / Extra large (TV review 4, M3), the same row in "Easier to see and use" and Appearance.
 * It shows the size in use; in Simple Mode, which uses at least Large, Normal is not offered (it would change nothing)
 * and a line says so.
 */
@Composable
private fun textSizeChoice(env: SettingsEnv): SettingItem.Choice {
    val s = env.settings
    @Composable
    fun label(t: TextSize) = stringResource(
        when (t) {
            TextSize.DEFAULT -> R.string.text_default
            TextSize.LARGE -> R.string.text_large
            TextSize.EXTRA_LARGE -> R.string.text_extra_large
        },
    )
    val inUse = s.effectiveTextSize()
    return SettingItem.Choice(
        key = "textSize",
        title = stringResource(R.string.settings_text_size),
        value = label(inUse),
        options = TextSizeChoice.options(s.simpleMode).map { it.name to label(it) },
        selectedId = inUse.name,
        summary = if (s.simpleMode) stringResource(TvR.string.tv_text_size_simple_minimum) else null,
        onChoose = { id -> env.vm.update { it.copy(textSize = TextSize.valueOf(id)) } },
    )
}

/** The text sizes TV offers (TV review 4, M3). */
object TextSizeChoice {
    /** Normal, Large, Extra large; in Simple Mode only Large and Extra large (Simple Mode uses at least Large). */
    fun options(simpleMode: Boolean): List<TextSize> =
        if (simpleMode) TextSize.entries.filter { it.scale >= TextSize.LARGE.scale } else TextSize.entries
}

@Composable
private fun remoteItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val vm = env.vm
    return listOf(
        SettingItem.Toggle(
            "invert",
            stringResource(R.string.settings_invert_channel_keys),
            s.invertChannelKeys,
            summary = stringResource(R.string.settings_invert_channel_keys_summary),
        ) { on -> vm.update { it.copy(invertChannelKeys = on) } },
        SettingItem.Toggle("numeric", stringResource(R.string.settings_numeric_entry), s.numericEntryEnabled) { on -> vm.update { it.copy(numericEntryEnabled = on) } },
        enumChoice("left", stringResource(R.string.settings_left_button), s.dpadLeftAction, { remoteActionLabel(it) }) { v -> vm.update { it.copy(dpadLeftAction = v) } },
        enumChoice("right", stringResource(R.string.settings_right_button), s.dpadRightAction, { remoteActionLabel(it) }) { v -> vm.update { it.copy(dpadRightAction = v) } },
        enumChoice("menu", stringResource(R.string.settings_menu_button), s.menuAction, { remoteActionLabel(it) }) { v -> vm.update { it.copy(menuAction = v) } },
        enumChoice("longOk", stringResource(R.string.settings_long_ok), s.longPressOkAction, { remoteActionLabel(it) }) { v -> vm.update { it.copy(longPressOkAction = v) } },
        enumChoice("back", stringResource(R.string.settings_back_button), s.backBehavior, {
            stringResource(
                when (it) {
                    BackBehavior.PRESS_TWICE_TO_EXIT -> R.string.back_press_twice
                    BackBehavior.CONFIRM_DIALOG -> R.string.back_confirm
                    BackBehavior.EXIT_IMMEDIATELY -> R.string.back_exit
                },
            )
        }) { v -> vm.update { it.copy(backBehavior = v) } },
    )
}

/** A short, real list of zones (all valid java.time ids); the device zone is the default. */
val CommonTimeZones = listOf(
    "UTC", "Asia/Dhaka", "Asia/Kolkata", "Asia/Karachi", "Asia/Kathmandu", "Asia/Dubai", "Asia/Riyadh", "Asia/Singapore",
    "Asia/Kuala_Lumpur", "Asia/Tokyo", "Asia/Shanghai", "Australia/Sydney", "Europe/London", "Europe/Paris", "Europe/Berlin",
    "Europe/Madrid", "Europe/Rome", "Europe/Istanbul", "Europe/Moscow", "Africa/Cairo", "Africa/Lagos", "Africa/Johannesburg",
    "America/New_York", "America/Chicago", "America/Denver", "America/Los_Angeles", "America/Toronto", "America/Mexico_City",
    "America/Sao_Paulo", "America/Argentina/Buenos_Aires",
)

@Composable
private fun guideItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val vm = env.vm
    val refresh by vm.epgRefresh.collectAsStateWithLifecycle()
    val sources by vm.epgSources.collectAsStateWithLifecycle()
    val deviceZone = stringResource(R.string.settings_timezone_device)
    val lastSuccess = sources.mapNotNull { it.lastSuccessAt }.maxOrNull()
    val zones = (CommonTimeZones + listOfNotNull(s.guideTimeZoneId)).distinct()
    return buildList {
        add(SettingItem.Toggle("epg", stringResource(R.string.settings_epg_enabled), s.epgEnabled) { on -> vm.update { it.copy(epgEnabled = on) } })
        if (s.epgEnabled) {
            add(
                SettingItem.Action(
                    key = "epgRefresh",
                    title = stringResource(R.string.settings_epg_refresh_now),
                    summary = refreshSummary(refresh, lastSuccess, env.times),
                    icon = TellyIcons.Refresh,
                    enabled = refresh !is RefreshState.Running,
                    onClick = vm::refreshEpg,
                ),
            )
            add(refreshIntervalChoice("epgInterval", s.epgRefreshHours, listOf(6, 12, 24)) { h -> vm.update { it.copy(epgRefreshHours = h) } })
            add(
                SettingItem.Link(
                    "epgSources",
                    stringResource(R.string.settings_epg_sources),
                    SettingsPage.EpgSources,
                    summary = sources.size.toString(),
                    icon = TellyIcons.Link,
                ),
            )
        }
        add(
            SettingItem.Choice(
                key = "timezone",
                title = stringResource(R.string.settings_timezone),
                value = s.guideTimeZoneId ?: deviceZone,
                options = listOf("" to deviceZone) + zones.map { it to it.replace('_', ' ') },
                selectedId = s.guideTimeZoneId.orEmpty(),
                onChoose = { id -> vm.update { it.copy(guideTimeZoneId = id.ifEmpty { null }) } },
            ),
        )
    }
}

@Composable
private fun parentalItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val hasPin = s.parentalPinHash != null
    return when {
        !hasPin -> listOf(
            SettingItem.Action(
                "setPin",
                stringResource(R.string.settings_parental_set_pin),
                summary = stringResource(TvR.string.tv_set_pin_summary),
                icon = TellyIcons.Lock,
            ) {
                env.openDialog(SettingsDialogState.Pin(PinFlow.SET))
            },
        )
        !env.parentalUnlocked -> listOf(
            SettingItem.Action("unlock", stringResource(R.string.pin_enter), summary = stringResource(TvR.string.tv_pin_purpose), icon = TellyIcons.Lock) {
                env.openDialog(SettingsDialogState.Pin(PinFlow.UNLOCK))
            },
        )
        else -> listOf(
            SettingItem.Link(
                "categories",
                stringResource(R.string.settings_parental_categories),
                SettingsPage.LockedCategories,
                summary = s.restrictedCategories.size.takeIf { it > 0 }?.toString() ?: stringResource(TvR.string.tv_locked_none),
                icon = TellyIcons.Category,
            ),
            SettingItem.Action("changePin", stringResource(R.string.settings_parental_change_pin), icon = TellyIcons.Dialpad) {
                env.openDialog(SettingsDialogState.Pin(PinFlow.CHANGE))
            },
            SettingItem.Action("removePin", stringResource(R.string.settings_parental_remove_pin), icon = TellyIcons.Close) {
                env.openDialog(SettingsDialogState.Pin(PinFlow.REMOVE))
            },
        )
    }
}

@Composable
private fun advancedItems(env: SettingsEnv): List<SettingItem> {
    val s = env.settings
    val vm = env.vm
    val playlists by vm.playlistSources.collectAsStateWithLifecycle()
    val epg by vm.epgSources.collectAsStateWithLifecycle()
    val backup = env.backup
    return buildList {
        add(
            SettingItem.Link(
                "playlists",
                stringResource(R.string.settings_playlists),
                SettingsPage.Playlists,
                summary = stringResource(R.string.settings_playlists_summary) + " · " + playlists.size,
                icon = TellyIcons.Playlist,
            ),
        )
        add(SettingItem.Link("epgSources", stringResource(R.string.settings_epg_sources), SettingsPage.EpgSources, summary = epg.size.toString(), icon = TellyIcons.Guide))
        // Playback details (moved here from Options) and, separately, whether to keep them on screen.
        add(SettingItem.Link("playbackDetails", stringResource(R.string.quick_diagnostics), SettingsPage.PlaybackDetails, icon = TellyIcons.Tune))
        add(
            SettingItem.Toggle("diagnostics", stringResource(R.string.settings_diagnostics_overlay), s.showDiagnosticsOverlay) { on ->
                vm.update { it.copy(showDiagnosticsOverlay = on) }
            },
        )
        if (backup.canBackup) {
            add(
                SettingItem.Action(
                    "backup",
                    stringResource(R.string.settings_backup),
                    // After a backup, where it went stays written on the row (not only in a toast).
                    summary = listOfNotNull(
                        backup.lastSavedTo?.let { stringResource(TvR.string.tv_backup_saved_to, it) }
                            ?: if (backup.hasPicker) null else stringResource(TvR.string.tv_backup_to_downloads),
                        stringResource(R.string.settings_backup_private_note),
                    ).joinToString("\n"),
                    icon = TellyIcons.Download,
                    onClick = backup::startBackup,
                ),
            )
        }
        if (backup.hasPicker) {
            add(SettingItem.Action("restore", stringResource(R.string.settings_restore), icon = TellyIcons.Upload, onClick = backup::startRestoreWithPicker))
        } else if (backup.downloadsBackups.isNotEmpty()) {
            add(
                SettingItem.Action(
                    "restore",
                    stringResource(R.string.settings_restore),
                    summary = stringResource(TvR.string.tv_restore_from_downloads),
                    icon = TellyIcons.Upload,
                ) { env.openDialog(SettingsDialogState.RestoreList) },
            )
        }
        add(SettingItem.Action("clearCache", stringResource(R.string.settings_clear_cache), icon = TellyIcons.Delete, onClick = env.clearImageCache))
        add(SettingItem.Action("defaults", stringResource(R.string.settings_restore_defaults), icon = TellyIcons.Refresh) { env.openDialog(SettingsDialogState.ConfirmDefaults) })
    }
}

@Composable
private fun aboutItems(env: SettingsEnv): List<SettingItem> {
    val context = LocalContext.current
    val version = remember { appVersion(context) }
    return listOf(
        SettingItem.Info("version", stringResource(R.string.app_name), stringResource(R.string.about_version, version) + "\n" + stringResource(R.string.app_tagline)),
    ) + updateItems(env) + listOf(
        SettingItem.Info("developer", stringResource(R.string.about_developer)),
        SettingItem.Info("license", stringResource(TvR.string.tv_about_license_title), stringResource(R.string.about_license)),
        SettingItem.Info("iptvorg", stringResource(TvR.string.tv_about_channels_title), stringResource(R.string.about_iptv_org)),
        SettingItem.Info("privacy", stringResource(R.string.about_privacy_title), stringResource(R.string.about_privacy)),
        SettingItem.Link("libraries", stringResource(R.string.about_third_party), SettingsPage.Libraries, icon = TellyIcons.Info),
    )
}

/** "Check for updates" + the daily automatic check (only for builds that can update themselves). */
@Composable
private fun updateItems(env: SettingsEnv): List<SettingItem> {
    val updates = LocalContext.current.appGraph.updates
    if (!updates.isSupported) return emptyList()
    val state by updates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var manual by remember { mutableStateOf(false) }
    // When this screen's own check found TellyBari up to date (wall-clock millis); kept while Settings is open.
    var checkedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var manualFailed by rememberSaveable { mutableStateOf(false) }
    val upToDate = stringResource(R.string.update_up_to_date)
    val failed = stringResource(R.string.update_failed_network)
    LaunchedEffect(state, manual) {
        if (!manual) return@LaunchedEffect
        when (val st = state) {
            UpdateState.UpToDate -> {
                env.toast.show(upToDate)
                checkedAt = System.currentTimeMillis()
                manualFailed = false
                manual = false
            }
            is UpdateState.Failed -> if (st.update == null) {
                env.toast.show(failed)
                manualFailed = true
                manual = false
            }
            is UpdateState.Available -> manual = false // the update popup takes over
            else -> Unit
        }
    }
    val busy = state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Installing
    return listOf(
        SettingItem.Action(
            key = "checkUpdates",
            title = stringResource(R.string.settings_check_updates),
            // The result stays written under the row (the toast is gone after a few seconds).
            summary = when (updateCheckResult(state, checkedAt != null, manualFailed)) {
                UpdateCheckResult.CHECKING -> stringResource(R.string.update_checking)
                UpdateCheckResult.UP_TO_DATE_CHECKED_HERE -> stringResource(R.string.update_result_up_to_date_at, env.times.time(checkedAt ?: 0L))
                UpdateCheckResult.UP_TO_DATE -> stringResource(R.string.update_result_up_to_date)
                UpdateCheckResult.FAILED -> stringResource(R.string.update_result_failed)
                UpdateCheckResult.NONE -> null
            },
            icon = TellyIcons.Download,
            enabled = !busy,
        ) {
            manual = true
            scope.launch { updates.check(manual = true) }
        },
        SettingItem.Toggle(
            key = "autoUpdate",
            title = stringResource(R.string.settings_auto_update),
            checked = env.settings.autoUpdateCheck,
            summary = stringResource(R.string.settings_auto_update_summary),
            onToggle = { on -> env.vm.update { it.copy(autoUpdateCheck = on) } },
        ),
    )
}

/** What the "Check for updates" row says under its title. */
enum class UpdateCheckResult { NONE, CHECKING, UP_TO_DATE, UP_TO_DATE_CHECKED_HERE, FAILED }

/**
 * [checkedHere]: a check started from this row found TellyBari up to date (its time is shown). [failedHere]: such a
 * check could not reach GitHub. An available update shows nothing here: the update popup takes over.
 */
fun updateCheckResult(state: UpdateState, checkedHere: Boolean, failedHere: Boolean): UpdateCheckResult = when (state) {
    UpdateState.Checking -> UpdateCheckResult.CHECKING
    UpdateState.UpToDate -> if (checkedHere) UpdateCheckResult.UP_TO_DATE_CHECKED_HERE else UpdateCheckResult.UP_TO_DATE
    is UpdateState.Failed -> if (failedHere && state.update == null) UpdateCheckResult.FAILED else UpdateCheckResult.NONE
    else -> UpdateCheckResult.NONE
}

private fun appVersion(context: Context): String = runCatching {
    val info = if (Build.VERSION.SDK_INT >= 33) {
        context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0)
    }
    info.versionName
}.getOrNull() ?: "?"

/** Open-source libraries TellyBari ships (all Apache License 2.0). */
val ThirdPartyLibraries = listOf(
    "AndroidX (Core, Activity, Lifecycle, Navigation, Room, DataStore, WorkManager, Splash Screen, TV Provider, Profile Installer)",
    "Jetpack Compose and Compose for TV (tv-material)",
    "AndroidX Media3 (ExoPlayer, HLS, DASH, session, Compose UI)",
    "OkHttp",
    "Coil",
    "Kotlin standard library, kotlinx.coroutines, kotlinx.serialization",
)

/** Label for a playlist source (the built-in one is translated). */
@Composable
fun playlistLabel(p: PlaylistSource): String = if (p.isBuiltIn) stringResource(R.string.settings_playlist_builtin) else SourceText.name(p)

/** Category label helper re-exported for settings pages. */
@Composable
fun settingsCategoryLabel(id: String): String = categoryLabel(id)

/** What Simple Mode does is read in full (it explains how channel changes behave), also in its larger type. */
private const val SIMPLE_MODE_SUMMARY_LINES = 5
private const val LONG_SUMMARY_LINES = 4
