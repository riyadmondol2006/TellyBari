package com.riyadm.tellybari.feature.mobile.more

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.model.UpdateState
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.appGraph
import com.riyadm.tellybari.core.ui.settings.AccountFormState
import com.riyadm.tellybari.core.ui.settings.AddAccountState
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.settings.SourceText
import com.riyadm.tellybari.core.ui.settings.sourceOrigin
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.channels.channelCountText
import com.riyadm.tellybari.feature.mobile.common.ConfirmDialog
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.MobileListItem
import com.riyadm.tellybari.feature.mobile.common.PinDialog
import com.riyadm.tellybari.feature.mobile.common.TextInputDialog
import com.riyadm.tellybari.feature.mobile.favorites.FavoriteGroupsEditor
import com.riyadm.tellybari.feature.mobile.favorites.mobileFavoritesViewModel
import com.riyadm.tellybari.feature.mobile.player.diagnosticsLines
import kotlinx.coroutines.launch

@Composable
fun HiddenChannelsPage(s: SettingsContext) {
    val hidden by s.vm.hiddenChannels.collectAsStateWithLifecycle()
    SettingsPage(stringResource(UiR.string.settings_hidden_channels), s.padding, onBack = { s.nav.pop() }) {
        if (hidden.isEmpty()) SettingsNote(stringResource(UiR.string.settings_none_hidden))
        for (ch in hidden) {
            ManagedChannelRow(ch, stringResource(UiR.string.action_unhide_channel), TellyIcons.Eye) { s.vm.setHidden(ch.id, false) }
        }
    }
}

/** Unblocking needs the parental PIN when one is set. */
@Composable
fun BlockedChannelsPage(s: SettingsContext) {
    val blocked by s.vm.blockedChannels.collectAsStateWithLifecycle()
    var pendingUnblock by rememberSaveable { mutableStateOf<Long?>(null) }
    val wrong = stringResource(UiR.string.pin_wrong)
    SettingsPage(stringResource(UiR.string.settings_blocked_channels), s.padding, onBack = { s.nav.pop() }) {
        if (blocked.isEmpty()) SettingsNote(stringResource(UiR.string.settings_none_blocked))
        for (ch in blocked) {
            ManagedChannelRow(ch, stringResource(UiR.string.action_unblock_channel), TellyIcons.Block) {
                if (s.settings.parentalPinHash != null) pendingUnblock = ch.id else s.vm.setBlocked(ch.id, false)
            }
        }
    }
    pendingUnblock?.let { id ->
        PinDialog(
            title = stringResource(UiR.string.pin_enter),
            onDismiss = { pendingUnblock = null },
            onSubmit = { pin ->
                if (s.vm.verifyParentalPin(pin)) {
                    s.vm.setBlocked(id, false)
                    pendingUnblock = null
                    null
                } else {
                    wrong
                }
            },
        )
    }
}

@Composable
private fun ManagedChannelRow(channel: Channel, action: String, icon: ImageVector, onAction: () -> Unit) {
    MobileListItem(
        headline = channel.name,
        onClick = onAction,
        leading = {
            ChannelNumberBadge(channel.number)
            ChannelLogo(url = channel.logoUrl, name = channel.name, size = 40.dp)
        },
        trailing = {
            IconButton(onClick = onAction) { Icon(icon, contentDescription = "$action: ${channel.name}") }
        },
    )
}

@Composable
fun FavoriteGroupsPage(s: SettingsContext) {
    val favVm = mobileFavoritesViewModel()
    SettingsPage(stringResource(UiR.string.settings_favorite_groups), s.padding, onBack = { s.nav.pop() }) {
        FavoriteGroupsEditor(favVm)
    }
}

/**
 * Channel lists: the built-in IPTV-org list and the viewer's own. Each row shows its status (Loading… / N channels /
 * Could not be loaded). Turning off the built-in list and deleting a list both ask first, with Cancel as the
 * emphasised choice. Playlist addresses typed without http(s):// get https:// added. "Add" asks for the kind first; the
 * account form takes the page's place.
 */
@Composable
fun PlaylistsPage(s: SettingsContext) {
    val sources by s.vm.playlistSources.collectAsStateWithLifecycle()
    val refresh by s.vm.playlistRefresh.collectAsStateWithLifecycle()
    var choosingKind by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf<SourceType?>(null) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    var turningOff by rememberSaveable { mutableStateOf<Long?>(null) }
    val resources = LocalResources.current
    val invalid = stringResource(UiR.string.settings_invalid_url)
    val addState by s.vm.addAccountState.collectAsStateWithLifecycle()
    // Survives a rotation, and all but the password also Android closing the app in the background.
    var form by rememberSaveable(stateSaver = AccountFormState.Saver) { mutableStateOf(AccountFormState()) }
    adding?.takeIf { it != SourceType.M3U }?.let { type ->
        LaunchedEffect(addState) {
            if (addState != AddAccountState.Added) return@LaunchedEffect
            s.vm.resetAddAccount()
            form = AccountFormState()
            adding = null
            s.showMessage(resources.getString(UiR.string.add_account_added))
        }
        AddAccountPage(
            s = s,
            type = type,
            form = form,
            state = addState,
            onAdd = { form.toAccount(type)?.let(s.vm::addAccount) },
            onEdited = { if (s.vm.addAccountState.value is AddAccountState.Failed) s.vm.resetAddAccount() },
            onStopWaiting = s.vm::resetAddAccount,
            onBack = {
                s.vm.resetAddAccount()
                adding = null
            },
        )
        return
    }
    SettingsPage(stringResource(UiR.string.settings_playlists), s.padding, onBack = { s.nav.pop() }) {
        SettingsNote(stringResource(UiR.string.settings_playlists_summary))
        for (src in sources) {
            val builtIn = src.isBuiltIn || src.id == PlaylistSource.DEFAULT_ID
            val st = Sources.status(src, refresh is RefreshState.Running)
            val status = when (st) {
                Sources.Status.Loading -> stringResource(UiR.string.source_status_loading)
                Sources.Status.Failed -> stringResource(SourceText.failure(src) ?: UiR.string.source_status_failed)
                is Sources.Status.Channels -> channelCountText(resources, st.count)
            }
            // After a failed update the channels of the last good one are still there.
            val kept = if (st == Sources.Status.Failed && src.channelCount > 0) channelCountText(resources, src.channelCount) else null
            SourceRow(
                title = playlistName(src),
                origin = listOfNotNull(sourceOrigin(src), kept).joinToString("\n"),
                detail = status,
                failed = st == Sources.Status.Failed,
                enabled = src.enabled,
                onToggle = { on -> if (builtIn && !on) turningOff = src.id else s.vm.setPlaylistEnabled(src.id, on) },
                onRemove = if (builtIn) null else { { removing = src.id } },
            )
        }
        MobileButton(
            text = stringResource(UiR.string.settings_add_source),
            icon = TellyIcons.Plus,
            style = TellyButtonStyle.Secondary,
            onClick = { choosingKind = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(Telly.spacing.lg),
        )
        SettingsNote(stringResource(R.string.mobile_playlists_note))
    }
    if (choosingKind) {
        SourceKindSheet(
            onChoose = {
                choosingKind = false
                adding = it
            },
            onDismiss = { choosingKind = false },
        )
    }
    if (adding == SourceType.M3U) {
        TextInputDialog(
            title = stringResource(UiR.string.settings_add_playlist),
            label = stringResource(UiR.string.settings_playlist_name),
            secondLabel = stringResource(UiR.string.settings_playlist_url),
            confirmLabel = stringResource(R.string.mobile_add),
            onConfirm = { },
            onConfirmTwo = { name, url ->
                s.vm.addPlaylist(name, Sources.normalizeUrl(url)) { err -> if (err != null) s.showMessage(resources.getString(err)) }
            },
            validateSecond = { if (SettingsViewModel.isHttpUrl(Sources.normalizeUrl(it))) null else invalid },
            onDismiss = { adding = null },
        )
    }
    turningOff?.let { id ->
        ConfirmDialog(
            title = stringResource(UiR.string.settings_playlist_builtin),
            message = stringResource(UiR.string.confirm_turn_off_builtin),
            confirmLabel = stringResource(R.string.mobile_turn_off),
            cancelIsDefault = true,
            onConfirm = { s.vm.setPlaylistEnabled(id, false) },
            onDismiss = { turningOff = null },
        )
    }
    removing?.let { id ->
        val account = sources.firstOrNull { it.id == id && it.type != SourceType.M3U }
        ConfirmDialog(
            title = account?.let { playlistName(it) } ?: stringResource(UiR.string.confirm_delete_source),
            message = stringResource(if (account != null) UiR.string.confirm_delete_account else R.string.mobile_delete_source_detail),
            confirmLabel = stringResource(UiR.string.action_delete),
            cancelIsDefault = true,
            onConfirm = { s.vm.removePlaylist(id) },
            onDismiss = { removing = null },
        )
    }
}

@Composable
fun EpgSourcesPage(s: SettingsContext) {
    val sources by s.vm.epgSources.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    val resources = LocalResources.current
    val invalid = stringResource(UiR.string.settings_invalid_url)
    val fromPlaylist = stringResource(UiR.string.settings_epg_source_playlist)
    SettingsPage(stringResource(UiR.string.settings_epg_sources), s.padding, onBack = { s.nav.pop() }) {
        if (sources.isEmpty()) SettingsNote(stringResource(R.string.mobile_no_guide_sources))
        val titles = SourceText.guideTitles(sources)
        for (src in sources) {
            SourceRow(
                title = titles.getValue(src.id),
                origin = null,
                detail = if (src.fromPlaylist) fromPlaylist else null,
                enabled = src.enabled,
                onToggle = { s.vm.setEpgSourceEnabled(src.id, it) },
                onRemove = { removing = src.id },
            )
        }
        MobileButton(
            text = stringResource(UiR.string.settings_add_epg),
            icon = TellyIcons.Plus,
            style = TellyButtonStyle.Secondary,
            onClick = { adding = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(Telly.spacing.lg),
        )
    }
    if (adding) {
        TextInputDialog(
            title = stringResource(UiR.string.settings_add_epg),
            label = stringResource(UiR.string.settings_playlist_url),
            keyboardType = KeyboardType.Uri,
            confirmLabel = stringResource(R.string.mobile_add),
            validate = { if (SettingsViewModel.isHttpUrl(Sources.normalizeUrl(it))) null else invalid },
            onConfirm = { url ->
                s.vm.addEpgSource(Sources.normalizeUrl(url)) { err -> if (err != null) s.showMessage(resources.getString(err)) }
            },
            onDismiss = { adding = false },
        )
    }
    removing?.let { id ->
        ConfirmDialog(
            title = stringResource(UiR.string.confirm_delete_source),
            message = stringResource(R.string.mobile_delete_source_detail),
            confirmLabel = stringResource(UiR.string.action_delete),
            cancelIsDefault = true,
            onConfirm = { s.vm.removeEpgSource(id) },
            onDismiss = { removing = null },
        )
    }
}

@Composable
private fun SourceRow(
    title: String,
    origin: String?,
    detail: String?,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onRemove: (() -> Unit)?,
    failed: Boolean = false,
) {
    val on = stringResource(UiR.string.settings_on)
    val off = stringResource(UiR.string.settings_off)
    MobileListItem(
        headline = title,
        supporting = origin,
        meta = detail,
        metaIcon = if (failed) TellyIcons.Warning else null,
        onClick = { onToggle(!enabled) },
        modifier = Modifier.semantics { stateDescription = if (enabled) on else off },
        trailing = {
            if (onRemove != null) {
                IconButton(onClick = onRemove) {
                    Icon(TellyIcons.Delete, contentDescription = stringResource(UiR.string.action_delete) + ": " + title)
                }
            }
            Switch(
                checked = enabled,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Telly.colors.onAccent,
                    checkedTrackColor = Telly.colors.accent,
                    uncheckedThumbColor = Telly.colors.textSecondary,
                    uncheckedTrackColor = Telly.colors.surfaceHigh,
                    uncheckedBorderColor = Telly.colors.outlineStrong,
                ),
            )
        },
    )
}

@Composable
fun DiagnosticsPage(s: SettingsContext, vm: WatchViewModel) {
    val d by vm.diagnostics.collectAsStateWithLifecycle()
    SettingsPage(stringResource(UiR.string.diag_title), s.padding, onBack = { s.nav.pop() }) {
        Column(Modifier.padding(horizontal = Telly.spacing.lg), verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
            for ((label, value) in diagnosticsLines(d)) {
                Column {
                    Text(label, style = Telly.type.caption, color = Telly.colors.textSecondary)
                    Text(value, style = Telly.type.bodyStrong, color = Telly.colors.textPrimary)
                }
            }
            Text(
                stringResource(UiR.string.diag_log),
                style = Telly.type.title,
                color = Telly.colors.textPrimary,
                modifier = Modifier.padding(top = Telly.spacing.md),
            )
            if (d.log.isEmpty()) Text(stringResource(UiR.string.diag_none), style = Telly.type.body, color = Telly.colors.textSecondary)
            for (line in d.log.asReversed()) {
                Text(line, style = Telly.type.caption, color = Telly.colors.textSecondary)
            }
        }
    }
}

@Composable
fun AboutPage(s: SettingsContext) {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName
        }.getOrNull()
    }
    val c = Telly.colors
    SettingsPage(stringResource(UiR.string.settings_section_about), s.padding, onBack = { s.nav.pop() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(Telly.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            TellyBariLockup(height = 48.dp)
            Text(stringResource(UiR.string.app_tagline), style = Telly.type.title, color = c.accentBright)
            if (version != null) Text(stringResource(UiR.string.about_version, version), style = Telly.type.body, color = c.textSecondary)
            Text(stringResource(UiR.string.about_developer), style = Telly.type.body, color = c.textSecondary)
        }
        UpdateRows(s)
        AboutBlock(stringResource(UiR.string.about_project), stringResource(UiR.string.about_license))
        AboutBlock(null, stringResource(UiR.string.about_iptv_org))
        AboutBlock(stringResource(UiR.string.about_privacy_title), stringResource(UiR.string.about_privacy))
        ActionRow(
            title = stringResource(UiR.string.about_third_party),
            icon = TellyIcons.Info,
            onClick = { s.nav.push(com.riyadm.tellybari.feature.mobile.app.MoreRoute.LICENSES) },
        )
    }
}

/** "Check for updates" + the daily automatic check switch (only for builds that can update themselves). */
@Composable
private fun UpdateRows(s: SettingsContext) {
    val updates = LocalContext.current.appGraph.updates
    if (!updates.isSupported) return
    val state by updates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var manual by remember { mutableStateOf(false) }
    val upToDate = stringResource(UiR.string.update_up_to_date)
    val failed = stringResource(UiR.string.update_failed_network)
    LaunchedEffect(state, manual) {
        if (!manual) return@LaunchedEffect
        when (val st = state) {
            UpdateState.UpToDate -> { s.showMessage(upToDate); manual = false }
            is UpdateState.Failed -> if (st.update == null) { s.showMessage(failed); manual = false }
            is UpdateState.Available -> manual = false // the update popup takes over
            else -> Unit
        }
    }
    ActionRow(
        title = stringResource(UiR.string.settings_check_updates),
        summary = if (state is UpdateState.Checking) stringResource(UiR.string.update_checking) else null,
        icon = TellyIcons.Download,
        enabled = state !is UpdateState.Checking && state !is UpdateState.Downloading,
        onClick = {
            manual = true
            scope.launch { updates.check(manual = true) }
        },
    )
    SwitchRow(
        title = stringResource(UiR.string.settings_auto_update),
        summary = stringResource(UiR.string.settings_auto_update_summary),
        checked = s.settings.autoUpdateCheck,
        onChange = { on -> s.update { it.copy(autoUpdateCheck = on) } },
    )
}

@Composable
private fun AboutBlock(title: String?, text: String) {
    Column(Modifier.padding(horizontal = Telly.spacing.xl, vertical = Telly.spacing.sm)) {
        if (title != null) Text(title, style = Telly.type.title, color = Telly.colors.textPrimary)
        Text(text, style = Telly.type.body, color = Telly.colors.textSecondary)
    }
}

/** Open-source libraries the app ships (names are proper nouns; licences per the libraries' own notices). */
private val Libraries = listOf(
    "AndroidX (Activity, Core, Lifecycle, Navigation, Room, DataStore, WorkManager, Splash screen)" to "Apache License 2.0",
    "Jetpack Compose, Material 3, Compose for TV" to "Apache License 2.0",
    "AndroidX Media3 (ExoPlayer, session, UI Compose)" to "Apache License 2.0",
    "Kotlin standard library, kotlinx.coroutines, kotlinx.serialization" to "Apache License 2.0",
    "OkHttp" to "Apache License 2.0",
    "Coil" to "Apache License 2.0",
)

@Composable
fun LicensesPage(s: SettingsContext) {
    SettingsPage(stringResource(UiR.string.about_third_party), s.padding, onBack = { s.nav.pop() }) {
        for ((name, license) in Libraries) {
            AboutBlock(name, license)
        }
        SettingsNote(stringResource(R.string.mobile_licenses_note))
    }
}
