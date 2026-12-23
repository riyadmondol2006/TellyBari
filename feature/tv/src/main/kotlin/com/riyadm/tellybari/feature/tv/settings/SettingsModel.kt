package com.riyadm.tellybari.feature.tv.settings

import androidx.compose.ui.graphics.vector.ImageVector

/** Sections in the left pane, in display order. Accessibility (Simple Mode) comes right after General. */
enum class SettingsSection { GENERAL, ACCESSIBILITY, PLAYBACK, CHANNELS, APPEARANCE, REMOTE, GUIDE, PARENTAL, ADVANCED, ABOUT }

/** One row in the right pane. Every row does something real; nothing is shown that the app cannot do. */
sealed interface SettingItem {
    val key: String
    val title: String

    data class Toggle(
        override val key: String,
        override val title: String,
        val checked: Boolean,
        val summary: String? = null,
        /**
         * Set when another setting already turns this on (e.g. "Included in Simple Mode"): the row shows On and this
         * text; [onToggle] then explains how to change it ("Turn off Simple Mode to change this") instead of changing it.
         */
        val includedBy: String? = null,
        /** Lines the summary may use when it must be read in full (default: the screen's summary lines). */
        val summaryLines: Int? = null,
        val onToggle: (Boolean) -> Unit,
    ) : SettingItem

    /** Opens a picker page. [options] are (id, label); [selectedId] is marked. */
    data class Choice(
        override val key: String,
        override val title: String,
        val value: String,
        val options: List<Pair<String, String>>,
        val selectedId: String?,
        val summary: String? = null,
        val onChoose: (String) -> Unit,
    ) : SettingItem

    data class Action(
        override val key: String,
        override val title: String,
        val summary: String? = null,
        /** Lines the summary may use when it must be read in full (default: the screen's summary lines). */
        val summaryLines: Int? = null,
        val icon: ImageVector? = null,
        val enabled: Boolean = true,
        val onClick: () -> Unit,
    ) : SettingItem

    /** Opens a sub-page. */
    data class Link(
        override val key: String,
        override val title: String,
        val page: SettingsPage,
        val summary: String? = null,
        val icon: ImageVector? = null,
    ) : SettingItem

    /** Read-only text (About, notes). Focusable so long pages can be scrolled with the D-pad. */
    data class Info(
        override val key: String,
        override val title: String,
        val text: String? = null,
    ) : SettingItem
}

/** Pages shown in the right pane. Sub-pages stack; Back pops one. */
sealed interface SettingsPage {
    data class Section(val section: SettingsSection) : SettingsPage
    data class Choice(val section: SettingsSection, val itemKey: String) : SettingsPage
    data object HiddenChannels : SettingsPage
    data object BlockedChannels : SettingsPage
    data object FavoriteGroups : SettingsPage
    data class FavoriteGroup(val id: Long) : SettingsPage
    data class ReorderGroup(val id: Long) : SettingsPage
    data object Playlists : SettingsPage
    data object EpgSources : SettingsPage
    data object LockedCategories : SettingsPage
    data object Libraries : SettingsPage

    /** Technical details of what is playing (moved here from Options). */
    data object PlaybackDetails : SettingsPage
}
