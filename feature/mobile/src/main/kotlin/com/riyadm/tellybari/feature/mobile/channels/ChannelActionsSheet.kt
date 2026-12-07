package com.riyadm.tellybari.feature.mobile.channels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.appGraph
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.MobileListItem
import com.riyadm.tellybari.feature.mobile.common.TellyAlertDialog
import com.riyadm.tellybari.feature.mobile.common.TellySheet
import com.riyadm.tellybari.feature.mobile.common.TextInputDialog
import com.riyadm.tellybari.feature.mobile.common.sheetListMaxHeight
import com.riyadm.tellybari.feature.mobile.favorites.MobileFavoritesViewModel
import com.riyadm.tellybari.feature.mobile.favorites.mobileFavoritesViewModel
import com.riyadm.tellybari.feature.mobile.live.ChannelInfoSheet
import com.riyadm.tellybari.feature.mobile.live.OptionRow

private enum class ActionsPage { MAIN, GROUPS, INFO }

/** Long-press actions for a channel: watch, favorite, groups, custom number, hide, block, info. */
@Composable
fun ChannelActionsSheet(
    channel: Channel,
    vm: WatchViewModel,
    settingsVm: SettingsViewModel,
    onDismiss: () -> Unit,
    showMessage: (String) -> Unit,
) {
    val graph = LocalContext.current.appGraph
    val fresh by remember(channel.id) { graph.channels.observeChannel(channel.id) }.collectAsStateWithLifecycle(channel)
    val ch = fresh ?: channel
    val favVm = mobileFavoritesViewModel()
    var page by rememberSaveable { mutableStateOf(ActionsPage.MAIN) }
    var numberDialog by rememberSaveable { mutableStateOf(false) }
    val resources = LocalResources.current
    val state by vm.state.collectAsStateWithLifecycle()

    when (page) {
        ActionsPage.INFO -> ChannelInfoSheet(ch, vm, onDismiss)
        ActionsPage.GROUPS -> GroupsSheet(ch, favVm, onDismiss)
        ActionsPage.MAIN -> TellySheet(onDismiss = onDismiss, title = null) {
            Column(
                Modifier
                    .heightIn(max = sheetListMaxHeight())
                    .verticalScroll(rememberScrollState())
                    .padding(start = Telly.spacing.sm, end = Telly.spacing.sm, bottom = Telly.spacing.lg),
            ) {
                Row(
                    Modifier.padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
                ) {
                    ChannelLogo(url = ch.logoUrl, name = ch.name, size = 48.dp)
                    Column(Modifier.weight(1f)) {
                        ChannelNumberBadge(ch.number, emphasized = true)
                        Text(ch.name, style = Telly.type.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                OptionRow(TellyIcons.Play, stringResource(UiR.string.action_watch)) {
                    vm.tune(ch)
                    onDismiss()
                }
                OptionRow(
                    if (ch.isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
                    stringResource(if (ch.isFavorite) UiR.string.action_remove_favorite else UiR.string.action_add_favorite),
                ) {
                    vm.toggleFavorite(ch)
                    onDismiss()
                }
                OptionRow(TellyIcons.Plus, stringResource(R.string.mobile_add_to_group)) { page = ActionsPage.GROUPS }
                OptionRow(TellyIcons.Dialpad, stringResource(UiR.string.settings_custom_number), supporting = ch.number.toString()) {
                    numberDialog = true
                }
                val hideHint = stringResource(UiR.string.hide_channel_summary)
                OptionRow(TellyIcons.EyeOff, stringResource(UiR.string.action_hide_channel), supporting = hideHint) {
                    if (state.channel?.id == ch.id) vm.zapNext()
                    settingsVm.setHidden(ch.id, true)
                    showMessage(resources.getString(R.string.mobile_channel_hidden))
                    onDismiss()
                }
                val blockHint = stringResource(UiR.string.block_channel_summary)
                OptionRow(TellyIcons.Block, stringResource(UiR.string.action_block_channel), supporting = blockHint) {
                    if (state.channel?.id == ch.id) vm.zapNext()
                    settingsVm.setBlocked(ch.id, true)
                    showMessage(resources.getString(R.string.mobile_channel_blocked))
                    onDismiss()
                }
                OptionRow(TellyIcons.Info, stringResource(UiR.string.quick_channel_info)) { page = ActionsPage.INFO }
            }
        }
    }
    if (numberDialog) {
        CustomNumberDialog(
            current = ch.number,
            onSave = { n ->
                settingsVm.setCustomNumber(ch.id, n) { ok ->
                    if (ok) showMessage(resources.getString(R.string.mobile_number_saved))
                }
            },
            onDismiss = { numberDialog = false },
        )
    }
}

/** Channel number entry with a "Use automatic number" reset. */
@Composable
fun CustomNumberDialog(current: Int, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(current.toString()) }
    val valid = text.toIntOrNull()?.let { it in 1..99_999 } == true
    TellyAlertDialog(
        title = stringResource(UiR.string.settings_custom_number),
        onDismiss = onDismiss,
        confirmLabel = stringResource(UiR.string.action_save),
        confirmEnabled = valid,
        onConfirm = {
            onSave(text.toInt())
            onDismiss()
        },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it in '0'..'9' }.take(5) },
                    singleLine = true,
                    textStyle = Telly.type.title,
                    label = { Text(stringResource(UiR.string.settings_custom_number)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Telly.spacing.md))
                MobileButton(
                    text = stringResource(UiR.string.settings_custom_number_reset),
                    style = TellyButtonStyle.Secondary,
                    onClick = {
                        onSave(null)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

@Composable
private fun GroupsSheet(channel: Channel, favVm: MobileFavoritesViewModel, onDismiss: () -> Unit) {
    val groups by favVm.groups.collectAsStateWithLifecycle()
    var member by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var newGroup by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(groups, channel.id, channel.isFavorite) { member = favVm.groupsOf(channel.id) }
    TellySheet(onDismiss = onDismiss, title = stringResource(R.string.mobile_add_to_group)) {
        Column(
            Modifier
                .heightIn(max = sheetListMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.sm, end = Telly.spacing.sm, bottom = Telly.spacing.lg),
        ) {
            for (g in groups.sortedBy { it.position }) {
                val checked = g.id in member
                MobileListItem(
                    headline = g.name,
                    onClick = {
                        member = if (checked) member - g.id else member + g.id
                        favVm.setMembership(channel.id, g.id, !checked)
                    },
                    leading = {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = Telly.colors.accent, checkmarkColor = Telly.colors.onAccent),
                        )
                    },
                )
            }
            MobileListItem(
                headline = stringResource(UiR.string.settings_new_group),
                onClick = { newGroup = true },
                leading = { Icon(TellyIcons.Plus, contentDescription = null, modifier = Modifier.size(24.dp)) },
            )
        }
    }
    if (newGroup) {
        TextInputDialog(
            title = stringResource(UiR.string.settings_new_group),
            label = stringResource(UiR.string.settings_group_name),
            onConfirm = { name -> favVm.createGroup(name, thenAddChannel = channel.id) },
            onDismiss = { newGroup = false },
            validate = { if (it.isBlank()) "" else null },
        )
    }
}
