package com.riyadm.tellybari.feature.mobile.more

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppLanguage
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.BufferProfile
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.DecoderMode
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.LineupSetting
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SidebarWidth
import com.riyadm.tellybari.core.model.SortMode
import com.riyadm.tellybari.core.model.StartupBehavior
import com.riyadm.tellybari.core.model.SwipeAction
import com.riyadm.tellybari.core.model.TextSize
import com.riyadm.tellybari.core.model.ThemeMode
import com.riyadm.tellybari.core.model.upDownSwipe
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.appGraph
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.settings.SourceText
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.categoryLabel
import com.riyadm.tellybari.core.ui.text.currentLocale
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.app.MoreRoute
import com.riyadm.tellybari.feature.mobile.common.Choice
import com.riyadm.tellybari.feature.mobile.common.ConfirmDialog
import com.riyadm.tellybari.feature.mobile.common.MobileListItem
import com.riyadm.tellybari.feature.mobile.common.PinDialog
import com.riyadm.tellybari.feature.mobile.common.SearchField
import com.riyadm.tellybari.feature.mobile.common.TellySheet
import com.riyadm.tellybari.feature.mobile.common.latinDigits
import com.riyadm.tellybari.feature.mobile.common.latinQuantityString
import com.riyadm.tellybari.feature.mobile.common.latinString
import com.riyadm.tellybari.feature.mobile.common.sheetListMaxHeight
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp
import com.riyadm.tellybari.feature.mobile.live.aspectHint
import com.riyadm.tellybari.feature.mobile.player.GestureTexts
import com.riyadm.tellybari.feature.mobile.player.isPictureInPictureSupported
import java.text.Collator
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Everything a settings section needs. */
class SettingsContext(
    val vm: SettingsViewModel,
    val settings: AppSettings,
    val padding: EdgesDp,
    val nav: MobileNav,
    val showMessage: (String) -> Unit,
    val backup: BackupController,
    /** Height of the navigation bar under the page. */
    val belowContent: Dp = 0.dp,
) {
    fun update(transform: (AppSettings) -> AppSettings) = vm.update(transform)
}

// ---------------------------------------------------------------------------------------------------------------------
// General
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun GeneralSettings(s: SettingsContext) {
    val countries by s.vm.countries.collectAsStateWithLifecycle()
    val languages by s.vm.languages.collectAsStateWithLifecycle()
    val locale = currentLocale()
    val none = stringResource(UiR.string.settings_none)
    val st = s.settings
    var pickChannel by rememberSaveable { mutableStateOf(false) }
    SettingsPage(stringResource(UiR.string.settings_section_general), s.padding, onBack = { s.nav.pop() }) {
        ChoiceRow(
            title = stringResource(UiR.string.settings_app_language),
            choices = listOf(
                Choice(AppLanguage.SYSTEM, stringResource(UiR.string.settings_system_default)),
                Choice(AppLanguage.ENGLISH, stringResource(UiR.string.language_english)),
                Choice(AppLanguage.BENGALI, stringResource(UiR.string.language_bengali)),
            ),
            selected = st.appLanguage,
            onSelect = { v -> s.update { it.copy(appLanguage = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_preferred_country),
            choices = listOf(Choice<String?>(null, none)) + countryChoices(countries, locale),
            selected = st.preferredCountry,
            onSelect = { v -> s.update { it.copy(preferredCountry = v) } },
            searchHint = stringResource(R.string.mobile_search_countries),
        )
        SettingsNote(stringResource(UiR.string.settings_preferred_country_summary))
        ChoiceRow(
            title = stringResource(UiR.string.settings_preferred_language),
            choices = listOf(Choice<String?>(null, none)) + languageChoices(languages, locale),
            selected = st.preferredChannelLanguage,
            onSelect = { v -> s.update { it.copy(preferredChannelLanguage = v) } },
            searchHint = stringResource(R.string.mobile_search_languages),
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_startup),
            choices = listOf(
                Choice(StartupBehavior.RESUME_LAST, stringResource(UiR.string.startup_resume_last)),
                Choice(StartupBehavior.SPECIFIC_CHANNEL, stringResource(UiR.string.startup_specific_channel)),
                Choice(StartupBehavior.FAVORITE_CHANNEL, stringResource(UiR.string.startup_favorite_channel)),
                Choice(StartupBehavior.CHANNEL_LIST, stringResource(UiR.string.startup_channel_list)),
                Choice(StartupBehavior.FAVORITES, stringResource(UiR.string.startup_favorites)),
                Choice(StartupBehavior.HOME, stringResource(UiR.string.startup_home)),
            ),
            selected = st.startupBehavior,
            onSelect = { v -> s.update { it.copy(startupBehavior = v) } },
        )
        if (st.startupBehavior == StartupBehavior.SPECIFIC_CHANNEL || st.startupBehavior == StartupBehavior.FAVORITE_CHANNEL) {
            val graph = LocalContext.current.appGraph
            val name by produceState<String?>(null, st.startupChannelKey) {
                value = st.startupChannelKey?.let { graph.channels.getChannelByKey(it) }?.let { "${it.number}  ${it.name}" }
            }
            ActionRow(
                title = stringResource(UiR.string.settings_startup_channel),
                summary = name ?: stringResource(R.string.mobile_not_chosen),
                onClick = { pickChannel = true },
            )
        }
        ChoiceRow(
            title = stringResource(R.string.mobile_settings_default_lineup),
            choices = listOf(
                Choice(LineupSetting.ALL, stringResource(UiR.string.lineup_all)),
                Choice(LineupSetting.FAVORITES, stringResource(UiR.string.lineup_favorites)),
            ),
            selected = st.defaultLineup,
            onSelect = { v -> s.update { it.copy(defaultLineup = v) } },
        )
    }
    if (pickChannel) {
        StartupChannelPicker(
            favoritesOnly = st.startupBehavior == StartupBehavior.FAVORITE_CHANNEL,
            onPick = { ch -> s.update { it.copy(startupChannelKey = ch.key) } },
            onDismiss = { pickChannel = false },
        )
    }
}

fun countryChoices(countries: List<Facet>, locale: Locale): List<Choice<String?>> {
    val collator = Collator.getInstance(locale)
    return countries
        .map { f ->
            val flag = Labels.flagEmoji(f.id)
            val name = Labels.countryName(f.id, locale)
            Choice<String?>(f.id, (if (flag.isEmpty()) "" else "$flag  ") + name) to name
        }
        .sortedWith { a, b -> collator.compare(a.second, b.second) }
        .map { it.first }
}

fun languageChoices(languages: List<Facet>, locale: Locale): List<Choice<String?>> {
    val collator = Collator.getInstance(locale)
    return languages
        .map { Choice<String?>(it.id, Labels.languageName(it.id, locale)) }
        .sortedWith { a, b -> collator.compare(a.label, b.label) }
}

/** Picks the channel that plays at start: search all channels, or choose among favorites. */
@Composable
private fun StartupChannelPicker(favoritesOnly: Boolean, onPick: (Channel) -> Unit, onDismiss: () -> Unit) {
    val graph = LocalContext.current.appGraph
    var query by rememberSaveable { mutableStateOf("") }
    val favorites by remember { graph.favorites.observeFavorites(FavoriteGroup.DEFAULT_ID) }.collectAsStateWithLifecycle(emptyList())
    val found by produceState(emptyList<Channel>(), query, favoritesOnly) {
        if (favoritesOnly) return@produceState
        delay(150)
        if (query.isBlank()) {
            value = emptyList()
        } else {
            graph.channels.search(query.trim(), limit = 50).collect { value = it }
        }
    }
    val list = if (favoritesOnly) favorites.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) } else found
    TellySheet(onDismiss = onDismiss, title = stringResource(UiR.string.settings_startup_channel)) {
        SearchField(
            value = query,
            onValueChange = { query = it },
            hint = stringResource(UiR.string.search_hint),
            modifier = Modifier.padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
        )
        if (favoritesOnly && favorites.isEmpty()) SettingsNote(stringResource(R.string.mobile_favorites_empty))
        LazyColumn(Modifier.heightIn(max = sheetListMaxHeight())) {
            items(list, key = { it.id }) { ch ->
                MobileListItem(
                    headline = ch.name,
                    supporting = ch.number.toString(),
                    onClick = {
                        onPick(ch)
                        onDismiss()
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Playback
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun PlaybackSettings(s: SettingsContext) {
    val languages by s.vm.languages.collectAsStateWithLifecycle()
    val locale = currentLocale()
    val auto = stringResource(UiR.string.track_auto)
    val st = s.settings
    val res = LocalResources.current
    SettingsPage(stringResource(UiR.string.settings_section_playback), s.padding, onBack = { s.nav.pop() }) {
        ChoiceRow(
            title = stringResource(UiR.string.settings_buffer),
            choices = listOf(
                Choice(BufferProfile.FAST_START, stringResource(UiR.string.buffer_fast_start)),
                Choice(BufferProfile.BALANCED, stringResource(UiR.string.buffer_balanced)),
                Choice(BufferProfile.STABLE, stringResource(UiR.string.buffer_stable)),
            ),
            selected = st.bufferProfile,
            onSelect = { v -> s.update { it.copy(bufferProfile = v) } },
        )
        SettingsNote(stringResource(UiR.string.settings_buffer_restart_note))
        ChoiceRow(
            title = stringResource(UiR.string.settings_timeout),
            choices = listOf(5, 8, 10, 15, 20, 30).map { Choice(it, res.latinString(UiR.string.seconds_value, it)) },
            selected = st.connectTimeoutSeconds,
            onSelect = { v -> s.update { it.copy(connectTimeoutSeconds = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_retries),
            choices = (0..3).map { Choice(it, it.toString()) },
            selected = st.maxAutoRetries,
            onSelect = { v -> s.update { it.copy(maxAutoRetries = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_aspect),
            choices = AspectMode.entries.map { Choice(it, stringResource(Labels.aspectRes(it)), stringResource(aspectHint(it))) },
            selected = st.aspectMode,
            onSelect = { v -> s.update { it.copy(aspectMode = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_audio_language),
            choices = listOf(Choice<String?>(null, auto)) + languageChoices(languages, locale),
            selected = st.preferredAudioLanguage,
            onSelect = { v -> s.update { it.copy(preferredAudioLanguage = v) } },
            searchHint = stringResource(R.string.mobile_search_languages),
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_subtitles),
            checked = st.subtitlesEnabled,
            onChange = { v -> s.update { it.copy(subtitlesEnabled = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_subtitle_language),
            choices = listOf(Choice<String?>(null, auto)) + languageChoices(languages, locale),
            selected = st.preferredSubtitleLanguage,
            onSelect = { v -> s.update { it.copy(preferredSubtitleLanguage = v) } },
            searchHint = stringResource(R.string.mobile_search_languages),
            enabled = st.subtitlesEnabled,
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_decoder),
            choices = listOf(
                Choice(DecoderMode.HARDWARE_PREFERRED, stringResource(UiR.string.decoder_hardware)),
                Choice(DecoderMode.ALLOW_FALLBACK, stringResource(UiR.string.decoder_fallback)),
            ),
            selected = st.decoderMode,
            onSelect = { v -> s.update { it.copy(decoderMode = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_info_duration),
            choices = listOf(3, 5, 8, 10, 15).map { Choice(it, res.latinString(UiR.string.seconds_value, it)) },
            selected = st.infoOverlaySeconds,
            onSelect = { v -> s.update { it.copy(infoOverlaySeconds = v) } },
        )
        // Simple Mode always skips a channel that does not work: shown on and marked instead of a misleading "Off".
        SwitchRow(
            title = stringResource(UiR.string.settings_skip_failed_zapping),
            checked = st.simpleMode || st.skipFailedWhenZapping,
            enabled = !st.simpleMode,
            summary = if (st.simpleMode) {
                stringResource(UiR.string.included_in_simple_mode)
            } else {
                stringResource(GestureTexts.skipFailedSummary(st))
            },
            onChange = { v -> s.update { it.copy(skipFailedWhenZapping = v) } },
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Channels
// ---------------------------------------------------------------------------------------------------------------------

/** "Updating…", "Last update failed…", "Last updated 5 minutes ago" or "Not updated yet". */
fun refreshStatus(resources: Resources, state: RefreshState, lastSuccess: Long?): String = when {
    state is RefreshState.Running -> resources.getString(UiR.string.settings_refresh_running)
    state is RefreshState.Done && state.result is RefreshResult.Failed -> resources.getString(UiR.string.settings_refresh_failed)
    lastSuccess != null -> resources.getString(
        UiR.string.settings_refresh_last,
        latinDigits(DateUtils.getRelativeTimeSpanString(lastSuccess, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)),
    )
    state is RefreshState.Done -> resources.getString(
        UiR.string.settings_refresh_last,
        latinDigits(DateUtils.getRelativeTimeSpanString(state.atMillis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)),
    )
    else -> resources.getString(UiR.string.settings_refresh_never)
}

@Composable
fun ChannelsSettings(s: SettingsContext) {
    val refresh by s.vm.playlistRefresh.collectAsStateWithLifecycle()
    val sources by s.vm.playlistSources.collectAsStateWithLifecycle()
    val hidden by s.vm.hiddenChannels.collectAsStateWithLifecycle()
    val blocked by s.vm.blockedChannels.collectAsStateWithLifecycle()
    val groups by s.vm.favoriteGroups.collectAsStateWithLifecycle()
    val res = LocalResources.current
    val st = s.settings
    SettingsPage(stringResource(UiR.string.settings_section_channels), s.padding, onBack = { s.nav.pop() }) {
        ActionRow(
            title = stringResource(UiR.string.settings_refresh_now),
            summary = refreshStatus(res, refresh, sources.mapNotNull { it.lastSuccessAt }.maxOrNull()),
            icon = TellyIcons.Refresh,
            enabled = refresh !is RefreshState.Running,
            chevron = false,
            onClick = s.vm::refreshPlaylist,
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_refresh_interval),
            choices = listOf(
                Choice(6, res.latinString(UiR.string.refresh_every_hours, 6)),
                Choice(12, res.latinString(UiR.string.refresh_every_hours, 12)),
                Choice(24, res.getString(UiR.string.refresh_daily)),
                Choice(168, res.getString(UiR.string.refresh_weekly)),
            ),
            selected = st.playlistRefreshHours,
            onSelect = { v -> s.update { it.copy(playlistRefreshHours = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_sort),
            choices = listOf(
                Choice(SortMode.NUMBER, stringResource(UiR.string.sort_number)),
                Choice(SortMode.NAME, stringResource(UiR.string.sort_name)),
                Choice(SortMode.PLAYLIST, stringResource(UiR.string.sort_playlist)),
            ),
            selected = st.sortMode,
            onSelect = { v -> s.update { it.copy(sortMode = v) } },
        )
        // Off by default (D42): category chips, Home's "Browse by category" and channel info's categories only when on.
        SwitchRow(
            title = stringResource(UiR.string.settings_show_categories),
            summary = stringResource(UiR.string.settings_show_categories_summary),
            checked = st.showCategories,
            onChange = { v -> s.update { it.copy(showCategories = v) } },
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_hide_unavailable),
            summary = stringResource(UiR.string.settings_hide_unavailable_summary),
            checked = st.hideUnavailableChannels,
            onChange = { v -> s.update { it.copy(hideUnavailableChannels = v) } },
        )
        ActionRow(
            title = stringResource(UiR.string.settings_hidden_channels),
            summary = if (hidden.isEmpty()) {
                stringResource(UiR.string.settings_none_hidden)
            } else {
                res.latinQuantityString(UiR.plurals.channel_count, hidden.size, hidden.size)
            },
            icon = TellyIcons.EyeOff,
            onClick = { s.nav.push(MoreRoute.HIDDEN_CHANNELS) },
        )
        ActionRow(
            title = stringResource(UiR.string.settings_blocked_channels),
            summary = if (blocked.isEmpty()) {
                stringResource(UiR.string.settings_none_blocked)
            } else {
                res.latinQuantityString(UiR.plurals.channel_count, blocked.size, blocked.size)
            },
            icon = TellyIcons.Block,
            onClick = { s.nav.push(MoreRoute.BLOCKED_CHANNELS) },
        )
        ActionRow(
            title = stringResource(UiR.string.settings_favorite_groups),
            summary = groups.joinToString(", ") { it.name },
            icon = TellyIcons.Star,
            onClick = { s.nav.push(MoreRoute.FAVORITE_GROUPS) },
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Appearance
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun AppearanceSettings(s: SettingsContext) {
    val st = s.settings
    SettingsPage(stringResource(UiR.string.settings_section_appearance), s.padding, onBack = { s.nav.pop() }) {
        ChoiceRow(
            title = stringResource(UiR.string.settings_theme),
            choices = listOf(
                Choice(ThemeMode.DARK, stringResource(UiR.string.theme_dark)),
                Choice(ThemeMode.TRUE_BLACK, stringResource(UiR.string.theme_true_black)),
            ),
            selected = st.theme,
            onSelect = { v -> s.update { it.copy(theme = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_text_size),
            choices = listOf(
                Choice(TextSize.DEFAULT, stringResource(UiR.string.text_default)),
                Choice(TextSize.LARGE, stringResource(UiR.string.text_large)),
                Choice(TextSize.EXTRA_LARGE, stringResource(UiR.string.text_extra_large)),
            ),
            selected = st.textSize,
            onSelect = { v -> s.update { it.copy(textSize = v) } },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_sidebar_width),
            choices = listOf(
                Choice(SidebarWidth.COMPACT, stringResource(UiR.string.width_compact)),
                Choice(SidebarWidth.STANDARD, stringResource(UiR.string.width_standard)),
                Choice(SidebarWidth.WIDE, stringResource(UiR.string.width_wide)),
            ),
            selected = st.sidebarWidth,
            onSelect = { v -> s.update { it.copy(sidebarWidth = v) } },
        )
        SettingsNote(stringResource(R.string.mobile_sidebar_width_note))
        ChoiceRow(
            title = stringResource(UiR.string.settings_motion),
            choices = listOf(
                Choice(MotionPreference.SYSTEM, stringResource(UiR.string.motion_system)),
                Choice(MotionPreference.FULL, stringResource(UiR.string.motion_full)),
                Choice(MotionPreference.REDUCED, stringResource(UiR.string.motion_reduced)),
            ),
            selected = st.motion,
            onSelect = { v -> s.update { it.copy(motion = v) } },
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Accessibility
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun AccessibilitySettings(s: SettingsContext) {
    val st = s.settings
    SettingsPage(stringResource(UiR.string.settings_section_easier), s.padding, onBack = { s.nav.pop() }) {
        SwitchRow(
            title = stringResource(UiR.string.settings_simple_mode),
            summary = stringResource(UiR.string.settings_simple_mode_summary_zapping),
            checked = st.simpleMode,
            onChange = { v -> s.update { it.copy(simpleMode = v) } },
        )
        // Simple Mode already includes high contrast, reduced motion and large text: the switches stay visible (so
        // the viewer sees what Simple Mode does), shown on and marked "Included in Simple Mode".
        val simple = st.simpleMode
        val included = if (simple) stringResource(UiR.string.included_in_simple_mode) else null
        SwitchRow(
            title = stringResource(UiR.string.settings_high_contrast),
            checked = simple || st.highContrast,
            enabled = !simple,
            summary = included,
            onChange = { v -> s.update { it.copy(highContrast = v) } },
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_reduced_motion),
            checked = simple || st.motion == MotionPreference.REDUCED,
            enabled = !simple,
            summary = included,
            onChange = { v -> s.update { it.copy(motion = if (v) MotionPreference.REDUCED else MotionPreference.SYSTEM) } },
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_large_text),
            checked = simple || st.textSize != TextSize.DEFAULT,
            enabled = !simple,
            summary = included,
            onChange = { v -> s.update { it.copy(textSize = if (v) TextSize.LARGE else TextSize.DEFAULT) } },
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_longer_overlay),
            checked = st.infoOverlaySeconds >= 10,
            onChange = { v -> s.update { it.copy(infoOverlaySeconds = if (v) 10 else 5) } },
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_confirm_exit),
            checked = st.confirmExit,
            onChange = { v -> s.update { it.copy(confirmExit = v) } },
        )
        if (st.simpleMode) {
            SwitchRow(
                title = stringResource(UiR.string.settings_hide_technical),
                checked = st.hideTechnicalSettings,
                onChange = { v -> s.update { it.copy(hideTechnicalSettings = v) } },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Touch gestures
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun GestureSettings(s: SettingsContext) {
    val st = s.settings
    val context = LocalContext.current
    val pip = remember(context) { isPictureInPictureSupported(context) }
    SettingsPage(stringResource(UiR.string.settings_section_gestures), s.padding, onBack = { s.nav.pop() }) {
        SwitchRow(
            title = stringResource(UiR.string.settings_gestures),
            checked = st.gesturesEnabled,
            onChange = { v -> s.update { it.copy(gesturesEnabled = v) } },
        )
        ChoiceRow(
            title = stringResource(R.string.mobile_swipe_up_down),
            choices = listOf(
                Choice(
                    SwipeAction.CHANGE_CHANNEL,
                    stringResource(R.string.mobile_swipe_change_channel),
                    stringResource(R.string.mobile_swipe_up_down_change_hint),
                ),
                Choice(
                    SwipeAction.LIST_AND_GUIDE,
                    stringResource(R.string.mobile_swipe_list_guide),
                    stringResource(R.string.mobile_swipe_list_guide_hint),
                ),
                Choice(
                    SwipeAction.OFF,
                    stringResource(R.string.mobile_swipe_nothing),
                    stringResource(R.string.mobile_swipe_up_down_nothing_hint),
                ),
            ),
            selected = st.upDownSwipe(),
            onSelect = { v -> s.update { it.copy(swipeUpDown = v) } },
            enabled = st.gesturesEnabled,
        )
        ChoiceRow(
            title = stringResource(R.string.mobile_swipe_left_right),
            choices = listOf(
                Choice(
                    SwipeAction.OFF,
                    stringResource(R.string.mobile_swipe_nothing),
                    stringResource(R.string.mobile_swipe_left_right_nothing_hint),
                ),
                Choice(
                    SwipeAction.CHANGE_CHANNEL,
                    stringResource(R.string.mobile_swipe_change_channel),
                    stringResource(R.string.mobile_swipe_left_right_change_hint),
                ),
            ),
            selected = st.swipeLeftRight,
            onSelect = { v -> s.update { it.copy(swipeLeftRight = v) } },
            enabled = st.gesturesEnabled,
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_brightness_volume),
            summary = stringResource(R.string.mobile_brightness_volume_summary),
            checked = st.brightnessVolumeGestures,
            enabled = st.gesturesEnabled,
            onChange = { v -> s.update { it.copy(brightnessVolumeGestures = v) } },
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_double_tap_favorite),
            checked = st.doubleTapToFavorite,
            enabled = st.gesturesEnabled,
            onChange = { v -> s.update { it.copy(doubleTapToFavorite = v) } },
        )
        SettingsNote(stringResource(R.string.mobile_gestures_note))
        if (pip) {
            SwitchRow(
                title = stringResource(UiR.string.settings_auto_pip),
                checked = st.autoPictureInPicture,
                onChange = { v -> s.update { it.copy(autoPictureInPicture = v) } },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Program guide
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun GuideSettings(s: SettingsContext) {
    val refresh by s.vm.epgRefresh.collectAsStateWithLifecycle()
    val sources by s.vm.epgSources.collectAsStateWithLifecycle()
    val res = LocalResources.current
    val st = s.settings
    val locale = currentLocale()
    val zones = remember(locale) { timeZoneChoices(locale) }
    SettingsPage(stringResource(UiR.string.settings_section_guide), s.padding, onBack = { s.nav.pop() }) {
        SwitchRow(
            title = stringResource(UiR.string.settings_epg_enabled),
            checked = st.epgEnabled,
            onChange = { v -> s.update { it.copy(epgEnabled = v) } },
        )
        ActionRow(
            title = stringResource(UiR.string.settings_epg_refresh_now),
            summary = refreshStatus(res, refresh, sources.mapNotNull { it.lastSuccessAt }.maxOrNull()),
            icon = TellyIcons.Refresh,
            enabled = st.epgEnabled && refresh !is RefreshState.Running,
            chevron = false,
            onClick = s.vm::refreshEpg,
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_refresh_interval),
            choices = listOf(6, 12, 24).map { h ->
                Choice(h, if (h == 24) res.getString(UiR.string.refresh_daily) else res.latinString(UiR.string.refresh_every_hours, h))
            },
            selected = st.epgRefreshHours,
            onSelect = { v -> s.update { it.copy(epgRefreshHours = v) } },
            enabled = st.epgEnabled,
        )
        ActionRow(
            title = stringResource(UiR.string.settings_epg_sources),
            summary = res.latinQuantityString(R.plurals.mobile_source_count, sources.size, sources.size),
            icon = TellyIcons.Guide,
            onClick = { s.nav.push(MoreRoute.EPG_SOURCES) },
        )
        ChoiceRow(
            title = stringResource(UiR.string.settings_timezone),
            choices = listOf(Choice<String?>(null, stringResource(UiR.string.settings_timezone_device))) + zones,
            selected = st.guideTimeZoneId,
            onSelect = { v -> s.update { it.copy(guideTimeZoneId = v) } },
            searchHint = stringResource(R.string.mobile_search_time_zones),
        )
    }
}

fun timeZoneChoices(locale: Locale): List<Choice<String?>> {
    val offset = DateTimeFormatter.ofPattern("xxx", locale)
    val now = java.time.Instant.now()
    return ZoneId.getAvailableZoneIds()
        .filter { it.contains('/') && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }
        .sorted()
        .map { id -> Choice<String?>(id, "${id.replace('_', ' ')}  (GMT${offset.format(ZonedDateTime.ofInstant(now, ZoneId.of(id)))})") }
}

// ---------------------------------------------------------------------------------------------------------------------
// Parental controls
// ---------------------------------------------------------------------------------------------------------------------

private enum class PinFlow { SET, CHANGE, REMOVE, UNLOCK }

@Composable
fun ParentalSettings(s: SettingsContext) {
    val categories by s.vm.categories.collectAsStateWithLifecycle()
    val st = s.settings
    val hasPin = st.parentalPinHash != null
    var flow by rememberSaveable { mutableStateOf<PinFlow?>(null) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var firstPin by remember { mutableStateOf("") }
    var unlocked by rememberSaveable { mutableStateOf(false) }
    var editCategories by rememberSaveable { mutableStateOf(false) }
    val resources = LocalResources.current
    val wrong = stringResource(UiR.string.pin_wrong)
    val mismatch = stringResource(UiR.string.pin_mismatch)
    val locked = st.restrictedCategories
    SettingsPage(stringResource(UiR.string.settings_section_parental), s.padding, onBack = { s.nav.pop() }) {
        SettingsNote(stringResource(R.string.mobile_parental_note))
        if (!hasPin) {
            ActionRow(
                title = stringResource(UiR.string.settings_parental_set_pin),
                icon = TellyIcons.Lock,
                onClick = {
                    flow = PinFlow.SET
                    step = 1
                },
            )
        } else {
            ActionRow(
                title = stringResource(UiR.string.settings_parental_categories),
                summary = locked.joinToString(", ") { Labels.categoryRes(it)?.let(resources::getString) ?: it }.ifEmpty {
                    stringResource(UiR.string.settings_none)
                },
                icon = TellyIcons.Category,
                onClick = {
                    if (unlocked) {
                        editCategories = true
                    } else {
                        flow = PinFlow.UNLOCK
                        step = 0
                    }
                },
            )
            ActionRow(
                title = stringResource(UiR.string.settings_parental_change_pin),
                icon = TellyIcons.Lock,
                onClick = {
                    flow = PinFlow.CHANGE
                    step = 0
                },
            )
            ActionRow(
                title = stringResource(UiR.string.settings_parental_remove_pin),
                icon = TellyIcons.Close,
                onClick = {
                    flow = PinFlow.REMOVE
                    step = 0
                },
            )
        }
    }
    val f = flow
    if (f != null) {
        val close = {
            flow = null
            step = 0
            firstPin = ""
        }
        key(f, step) {
            when (step) {
                0 -> PinDialog(
                    title = stringResource(R.string.mobile_pin_current),
                    onDismiss = close,
                    onSubmit = { pin ->
                        if (!s.vm.verifyParentalPin(pin)) {
                            wrong
                        } else {
                            when (f) {
                                PinFlow.REMOVE -> {
                                    s.vm.clearParentalPin()
                                    unlocked = false
                                    s.showMessage(resources.getString(R.string.mobile_pin_removed))
                                    close()
                                }
                                PinFlow.UNLOCK -> {
                                    unlocked = true
                                    editCategories = true
                                    close()
                                }
                                else -> step = 1
                            }
                            null
                        }
                    },
                )
                1 -> PinDialog(
                    title = stringResource(UiR.string.pin_new),
                    onDismiss = close,
                    onSubmit = { pin ->
                        firstPin = pin
                        step = 2
                        null
                    },
                )
                else -> PinDialog(
                    title = stringResource(UiR.string.pin_confirm),
                    onDismiss = close,
                    onSubmit = { pin ->
                        if (pin != firstPin) {
                            mismatch
                        } else {
                            s.vm.setParentalPin(pin)
                            unlocked = true
                            s.showMessage(resources.getString(R.string.mobile_pin_set_done))
                            close()
                            null
                        }
                    },
                )
            }
        }
    }
    if (editCategories) {
        TellySheet(onDismiss = { editCategories = false }, title = stringResource(UiR.string.settings_parental_categories)) {
            LazyColumn(Modifier.heightIn(max = sheetListMaxHeight())) {
                items(categories, key = { it.id }) { facet ->
                    val checked = facet.id in locked
                    MobileListItem(
                        headline = categoryLabel(facet.id),
                        onClick = {
                            s.update {
                                val set = it.restrictedCategories
                                it.copy(restrictedCategories = if (checked) set - facet.id else set + facet.id)
                            }
                        },
                        leading = {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = Telly.colors.accent,
                                    checkmarkColor = Telly.colors.onAccent,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Advanced
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun AdvancedSettings(s: SettingsContext) {
    val st = s.settings
    val sources by s.vm.playlistSources.collectAsStateWithLifecycle()
    val res = LocalResources.current
    var confirmDefaults by rememberSaveable { mutableStateOf(false) }
    SettingsPage(stringResource(UiR.string.settings_section_advanced), s.padding, onBack = { s.nav.pop() }) {
        ActionRow(
            title = stringResource(UiR.string.settings_playlists),
            summary = stringResource(UiR.string.settings_playlists_summary) + "\n" +
                res.latinQuantityString(R.plurals.mobile_source_count, sources.size, sources.size),
            icon = TellyIcons.Playlist,
            onClick = { s.nav.push(MoreRoute.PLAYLISTS) },
        )
        ActionRow(
            title = stringResource(UiR.string.settings_epg_sources),
            icon = TellyIcons.Guide,
            onClick = { s.nav.push(MoreRoute.EPG_SOURCES) },
        )
        SwitchRow(
            title = stringResource(UiR.string.settings_diagnostics_overlay),
            checked = st.showDiagnosticsOverlay,
            onChange = { v -> s.update { it.copy(showDiagnosticsOverlay = v) } },
        )
        ActionRow(
            title = stringResource(UiR.string.diag_title),
            icon = TellyIcons.Tune,
            onClick = { s.nav.push(MoreRoute.DIAGNOSTICS) },
        )
        SettingsSection(stringResource(R.string.mobile_backup_section))
        ActionRow(
            title = stringResource(UiR.string.settings_backup),
            summary = stringResource(R.string.mobile_backup_summary) + " " + stringResource(UiR.string.settings_backup_private_note),
            icon = TellyIcons.Upload,
            chevron = false,
            onClick = s.backup.backup,
        )
        ActionRow(
            title = stringResource(UiR.string.settings_restore),
            icon = TellyIcons.Download,
            chevron = false,
            onClick = s.backup.restore,
        )
        SettingsSection(stringResource(R.string.mobile_maintenance_section))
        ActionRow(
            title = stringResource(UiR.string.settings_clear_cache),
            icon = TellyIcons.Delete,
            chevron = false,
            onClick = s.vm::clearImageCache,
        )
        ActionRow(
            title = stringResource(UiR.string.settings_restore_defaults),
            icon = TellyIcons.Refresh,
            chevron = false,
            onClick = { confirmDefaults = true },
        )
    }
    if (confirmDefaults) {
        ConfirmDialog(
            title = stringResource(UiR.string.settings_restore_defaults),
            message = stringResource(UiR.string.settings_restore_defaults_confirm),
            confirmLabel = stringResource(UiR.string.action_ok),
            onConfirm = s.vm::restoreDefaults,
            onDismiss = { confirmDefaults = false },
        )
    }
}

/** Sources list label: the built-in source keeps its translated name. */
@Composable
fun playlistName(source: PlaylistSource): String =
    if (source.isBuiltIn || source.id == PlaylistSource.DEFAULT_ID) stringResource(UiR.string.settings_playlist_builtin) else SourceText.name(source)
