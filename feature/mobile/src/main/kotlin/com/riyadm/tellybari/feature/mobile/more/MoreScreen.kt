package com.riyadm.tellybari.feature.mobile.more

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.app.MoreRoute
import com.riyadm.tellybari.feature.mobile.home.HomeContent
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp

/**
 * More tab: Home (browse), every settings section and About. Two levels deep at most (section → list page).
 * In Simple Mode with "Hide technical settings" on, Playback and Advanced are hidden.
 */
@Composable
fun MoreScreen(
    vm: WatchViewModel,
    settingsVm: SettingsViewModel,
    padding: EdgesDp,
    nav: MobileNav,
    backup: BackupController,
    showMessage: (String) -> Unit,
    belowContent: Dp = 0.dp,
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val holder = rememberSaveableStateHolder()
    val route = nav.moreRoute
    val ctx = SettingsContext(settingsVm, settings, padding, nav, showMessage, backup, belowContent)
    holder.SaveableStateProvider(route?.name ?: "ROOT") {
        when (route) {
            null -> MoreRoot(ctx)
            MoreRoute.HOME -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(start = padding.left.dp, top = padding.top.dp, end = padding.right.dp),
            ) {
                PageTitle(stringResource(UiR.string.home_title)) { nav.pop() }
                HomeContent(
                    vm = vm,
                    nav = nav,
                    contentPadding = PaddingValues(bottom = padding.bottom.dp + Telly.spacing.lg),
                    showWelcome = false,
                )
            }
            MoreRoute.GENERAL -> GeneralSettings(ctx)
            MoreRoute.PLAYBACK -> PlaybackSettings(ctx)
            MoreRoute.CHANNELS -> ChannelsSettings(ctx)
            MoreRoute.APPEARANCE -> AppearanceSettings(ctx)
            MoreRoute.ACCESSIBILITY -> AccessibilitySettings(ctx)
            MoreRoute.GESTURES -> GestureSettings(ctx)
            MoreRoute.GUIDE -> GuideSettings(ctx)
            MoreRoute.PARENTAL -> ParentalSettings(ctx)
            MoreRoute.ADVANCED -> AdvancedSettings(ctx)
            MoreRoute.ABOUT -> AboutPage(ctx)
            MoreRoute.HIDDEN_CHANNELS -> HiddenChannelsPage(ctx)
            MoreRoute.BLOCKED_CHANNELS -> BlockedChannelsPage(ctx)
            MoreRoute.FAVORITE_GROUPS -> FavoriteGroupsPage(ctx)
            MoreRoute.PLAYLISTS -> PlaylistsPage(ctx)
            MoreRoute.EPG_SOURCES -> EpgSourcesPage(ctx)
            MoreRoute.DIAGNOSTICS -> DiagnosticsPage(ctx, vm)
            MoreRoute.LICENSES -> LicensesPage(ctx)
        }
    }
}

@Composable
private fun MoreRoot(s: SettingsContext) {
    val st = s.settings
    val hideTechnical = st.simpleMode && st.hideTechnicalSettings
    Column(
        Modifier
            .fillMaxSize()
            .padding(start = s.padding.left.dp, top = s.padding.top.dp, end = s.padding.right.dp)
            .verticalScroll(rememberScrollState())
            .padding(start = Telly.spacing.xs, end = Telly.spacing.xs, bottom = s.padding.bottom.dp + Telly.spacing.lg),
    ) {
        TellyBariLockup(
            height = 36.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.lg),
        )
        // Simple Mode first, so it can be found without knowing which settings section it is in.
        SwitchRow(
            title = stringResource(UiR.string.simple_mode_quick_toggle),
            summary = stringResource(if (st.simpleMode) UiR.string.simple_mode_quick_on else UiR.string.simple_mode_quick_off),
            checked = st.simpleMode,
            onChange = { v -> s.update { it.copy(simpleMode = v) } },
            leading = { Icon(TellyIcons.Accessibility, contentDescription = null, modifier = Modifier.size(24.dp)) },
        )
        ActionRow(
            stringResource(UiR.string.home_title),
            icon = TellyIcons.Home,
            summary = stringResource(R.string.mobile_home_summary),
            onClick = { s.nav.push(MoreRoute.HOME) },
        )
        SettingsSection(stringResource(UiR.string.settings_title))
        val section: @Composable (Int, ImageVector, MoreRoute) -> Unit = { label, icon, route ->
            ActionRow(stringResource(label), icon = icon, onClick = { s.nav.push(route) })
        }
        section(UiR.string.settings_section_general, TellyIcons.Settings, MoreRoute.GENERAL)
        if (!hideTechnical) section(UiR.string.settings_section_playback, TellyIcons.Play, MoreRoute.PLAYBACK)
        section(UiR.string.settings_section_channels, TellyIcons.ChannelList, MoreRoute.CHANNELS)
        section(UiR.string.settings_section_appearance, TellyIcons.Tv, MoreRoute.APPEARANCE)
        // Plain name for viewers ("Easier to see and use"), the technical word underneath for those who look for it.
        ActionRow(
            stringResource(UiR.string.settings_section_easier),
            summary = stringResource(UiR.string.settings_section_easier_summary),
            icon = TellyIcons.Accessibility,
            onClick = { s.nav.push(MoreRoute.ACCESSIBILITY) },
        )
        section(UiR.string.settings_section_gestures, TellyIcons.Tune, MoreRoute.GESTURES)
        section(UiR.string.settings_section_guide, TellyIcons.Guide, MoreRoute.GUIDE)
        section(UiR.string.settings_section_parental, TellyIcons.Lock, MoreRoute.PARENTAL)
        if (!hideTechnical) {
            section(UiR.string.settings_section_advanced, TellyIcons.Settings, MoreRoute.ADVANCED)
        } else {
            SettingsNote(stringResource(R.string.mobile_technical_hidden))
        }
        ActionRow(stringResource(UiR.string.settings_section_about), icon = TellyIcons.Info, onClick = { s.nav.push(MoreRoute.ABOUT) })
    }
}
