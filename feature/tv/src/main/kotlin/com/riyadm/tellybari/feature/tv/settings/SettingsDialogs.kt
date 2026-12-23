package com.riyadm.tellybari.feature.tv.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.component.scrollEdgeFade
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.EpgSource
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.settings.SourceText
import com.riyadm.tellybari.core.ui.settings.sourceOrigin
import com.riyadm.tellybari.feature.tv.components.DigitEntryDialog
import com.riyadm.tellybari.feature.tv.components.TvDialog
import com.riyadm.tellybari.feature.tv.components.TvDialogButtons
import com.riyadm.tellybari.feature.tv.components.TvTextField
import com.riyadm.tellybari.feature.tv.components.TvToastState
import com.riyadm.tellybari.feature.tv.R as TvR

enum class PinFlow { SET, UNLOCK, CHANGE, REMOVE }

enum class TextKind { NEW_GROUP, RENAME_GROUP, ADD_PLAYLIST, ADD_EPG }

sealed interface SettingsDialogState {
    /** A playlist link or an account: asks for the kind first. */
    data object AddSource : SettingsDialogState
    data class Pin(val flow: PinFlow) : SettingsDialogState
    data class Text(val kind: TextKind, val groupId: Long? = null, val initial: String = "") : SettingsDialogState
    data object ConfirmDefaults : SettingsDialogState
    data class DeleteGroup(val id: Long, val name: String) : SettingsDialogState
    data class Playlist(val source: PlaylistSource) : SettingsDialogState
    /** [title] as in the list ("epg.example.net (2)"). */
    data class Epg(val source: EpgSource, val title: String) : SettingsDialogState
    data object RestoreList : SettingsDialogState
}

@Composable
fun SettingsDialogHost(
    dialog: SettingsDialogState,
    vm: SettingsViewModel,
    backup: BackupController,
    toast: TvToastState,
    onUnlocked: () -> Unit,
    onGroupDeleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (dialog) {
        SettingsDialogState.AddSource -> AddSourceDialog(vm, toast, onDismiss)
        is SettingsDialogState.Pin -> PinFlowDialog(dialog.flow, vm, toast, onUnlocked, onDismiss)
        is SettingsDialogState.Text -> TextEntryDialog(dialog, vm, onDismiss)
        SettingsDialogState.ConfirmDefaults -> ConfirmDialog(
            title = stringResource(R.string.settings_restore_defaults),
            message = stringResource(R.string.settings_restore_defaults_confirm),
            confirmLabel = stringResource(R.string.settings_restore_defaults),
            onConfirm = {
                vm.restoreDefaults()
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        is SettingsDialogState.DeleteGroup -> ConfirmDialog(
            title = dialog.name,
            message = stringResource(TvR.string.tv_delete_group_confirm),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                vm.deleteFavoriteGroup(dialog.id)
                onDismiss()
                onGroupDeleted()
            },
            onDismiss = onDismiss,
        )
        is SettingsDialogState.Playlist -> SourceDialog(
            title = playlistLabel(dialog.source),
            message = listOfNotNull(
                sourceOrigin(dialog.source),
                SourceText.failure(dialog.source)?.let { stringResource(it) },
            ).joinToString("\n"),
            confirmDelete = stringResource(
                if (dialog.source.type == SourceType.M3U) R.string.confirm_delete_source else R.string.confirm_delete_account,
            ),
            enabled = dialog.source.enabled,
            removable = !dialog.source.isBuiltIn,
            // Turning the built-in list off empties the channel list: ask first (Cancel focused).
            confirmTurnOff = if (dialog.source.isBuiltIn) stringResource(R.string.confirm_turn_off_builtin) else null,
            onToggle = {
                vm.setPlaylistEnabled(dialog.source.id, !dialog.source.enabled)
                onDismiss()
            },
            onRemove = {
                vm.removePlaylist(dialog.source.id)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        is SettingsDialogState.Epg -> SourceDialog(
            title = if (dialog.source.fromPlaylist) stringResource(R.string.settings_epg_source_playlist) else stringResource(R.string.settings_epg_sources),
            // Host only: the guide address of an account has its login in it.
            message = dialog.title,
            confirmDelete = stringResource(R.string.confirm_delete_source),
            enabled = dialog.source.enabled,
            removable = true,
            confirmTurnOff = null,
            onToggle = {
                vm.setEpgSourceEnabled(dialog.source.id, !dialog.source.enabled)
                onDismiss()
            },
            onRemove = {
                vm.removeEpgSource(dialog.source.id)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        SettingsDialogState.RestoreList -> RestoreListDialog(backup, onDismiss)
    }
}

/** Set / verify / change / remove the 4-digit parental PIN with the on-screen keypad (remote digits work too). */
@Composable
private fun PinFlowDialog(flow: PinFlow, vm: SettingsViewModel, toast: TvToastState, onUnlocked: () -> Unit, onDone: () -> Unit) {
    val resources = LocalResources.current
    var step by remember { mutableStateOf(if (flow == PinFlow.SET) PinStep.NEW else PinStep.VERIFY) }
    var first by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val wrong = stringResource(R.string.pin_wrong)
    val mismatch = stringResource(R.string.pin_mismatch)
    DigitEntryDialog(
        title = stringResource(
            when (step) {
                PinStep.VERIFY -> R.string.pin_enter
                PinStep.NEW -> R.string.pin_new
                PinStep.CONFIRM -> R.string.pin_confirm
            },
        ),
        // There is no way around a forgotten PIN (no account, no backdoor): say so where the PIN is set and asked for.
        message = stringResource(TvR.string.tv_pin_purpose) + "\n" + stringResource(TvR.string.tv_pin_forgotten),
        maxDigits = 4,
        masked = true,
        error = error,
        resetKey = step to attempt,
        onDismiss = onDone,
        onSubmit = { pin ->
            when (step) {
                PinStep.VERIFY -> if (!vm.verifyParentalPin(pin)) {
                    error = wrong
                    attempt++
                } else {
                    error = null
                    when (flow) {
                        PinFlow.UNLOCK -> {
                            onUnlocked()
                            onDone()
                        }
                        PinFlow.REMOVE -> {
                            vm.clearParentalPin()
                            toast.show(resources.getString(TvR.string.tv_pin_removed))
                            onDone()
                        }
                        else -> step = PinStep.NEW
                    }
                }
                PinStep.NEW -> {
                    first = pin
                    error = null
                    step = PinStep.CONFIRM
                }
                PinStep.CONFIRM -> if (pin != first) {
                    error = mismatch
                    first = ""
                    step = PinStep.NEW
                    attempt++
                } else {
                    vm.setParentalPin(pin)
                    onUnlocked()
                    toast.show(resources.getString(TvR.string.tv_pin_set))
                    onDone()
                }
            }
        },
    )
}

private enum class PinStep { VERIFY, NEW, CONFIRM }

@Composable
internal fun TextEntryDialog(state: SettingsDialogState.Text, vm: SettingsViewModel, onDone: () -> Unit, onBack: () -> Unit = onDone) {
    var name by remember { mutableStateOf(state.initial) }
    // Only what the viewer types; "https://" is shown in front of it by the field and added on Save when missing.
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    val title = stringResource(
        when (state.kind) {
            TextKind.NEW_GROUP -> R.string.settings_new_group
            TextKind.RENAME_GROUP -> R.string.action_rename
            TextKind.ADD_PLAYLIST -> R.string.settings_add_playlist
            TextKind.ADD_EPG -> R.string.settings_add_epg
        },
    )
    val firstField = remember { FocusRequester() }
    val saveButton = remember { FocusRequester() }
    fun save() {
        val address = completeUrl(url)
        when (state.kind) {
            TextKind.NEW_GROUP -> if (name.isNotBlank()) {
                vm.createFavoriteGroup(name)
                onDone()
            }
            TextKind.RENAME_GROUP -> if (name.isNotBlank() && state.groupId != null) {
                vm.renameFavoriteGroup(state.groupId, name)
                onDone()
            }
            TextKind.ADD_PLAYLIST -> vm.addPlaylist(name, address) { err -> if (err == null) onDone() else error = err }
            TextKind.ADD_EPG -> vm.addEpgSource(address) { err -> if (err == null) onDone() else error = err }
        }
    }
    TvDialog(title = title, onDismiss = onBack, initialFocus = firstField, maxWidth = 720.dp) {
        val wantsName = state.kind != TextKind.ADD_EPG
        val wantsUrl = state.kind == TextKind.ADD_PLAYLIST || state.kind == TextKind.ADD_EPG
        if (wantsName) {
            TvTextField(
                value = name,
                onValueChange = { name = it },
                maxLength = MAX_NAME,
                label = stringResource(if (state.kind == TextKind.ADD_PLAYLIST) R.string.settings_playlist_name else R.string.settings_group_name),
                focusRequester = firstField,
                imeAction = if (wantsUrl) ImeAction.Next else ImeAction.Done,
            )
        }
        if (wantsUrl) {
            TvTextField(
                value = url,
                onValueChange = {
                    // Never rewritten while typing (that races the keyboard); cleaned up on Save.
                    url = it
                    error = null
                },
                maxLength = MAX_URL,
                // Many links have a user name and password in them.
                inMemoryOnly = true,
                label = stringResource(R.string.settings_playlist_url),
                keyboardType = KeyboardType.Uri,
                prefix = URL_PREFIX,
                showPrefix = { typed -> SCHEMES.none { s -> typed.trimStart().startsWith(s, ignoreCase = true) } },
                focusRequester = if (wantsName) null else firstField,
                // Down from the address goes straight to Save.
                downTarget = saveButton,
            )
        }
        error?.let { Text(text = stringResource(it), style = Telly.type.bodyStrong, color = Telly.colors.error) }
        TvDialogButtons(
            primaryLabel = stringResource(R.string.action_save),
            onPrimary = ::save,
            secondaryLabel = stringResource(R.string.action_cancel),
            onSecondary = onDone,
            primaryFocus = saveButton,
        )
    }
}

private const val MAX_NAME = 60
private const val MAX_URL = 2048
private const val URL_PREFIX = "https://"

/** "https://https://x" or "https://http://x" (a scheme typed twice) keeps only the last one. */
internal fun withoutRepeatedScheme(raw: String): String {
    var u = raw.trimStart()
    while (true) {
        val first = SCHEMES.firstOrNull { u.startsWith(it, ignoreCase = true) } ?: return u
        val rest = u.substring(first.length)
        if (SCHEMES.none { rest.startsWith(it, ignoreCase = true) }) return u
        u = rest
    }
}

/** What Save sends: trimmed, and an address typed without a scheme ("example.com/list.m3u") is taken as https://. */
internal fun completeUrl(raw: String): String {
    val u = withoutRepeatedScheme(raw).trim()
    return when {
        u.isEmpty() || SCHEMES.any { u.equals(it, ignoreCase = true) } -> ""
        "://" in u -> u
        else -> URL_PREFIX + u.removePrefix("//")
    }
}

private val SCHEMES = listOf("https://", "http://")

@Composable
fun ConfirmDialog(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val cancel = remember { FocusRequester() }
    TvDialog(title = title, message = message, onDismiss = onDismiss, initialFocus = cancel) {
        TvDialogButtons(
            primaryLabel = stringResource(R.string.action_cancel),
            onPrimary = onDismiss,
            secondaryLabel = confirmLabel,
            onSecondary = onConfirm,
            primaryFocus = cancel,
        )
    }
}

/** A channel list or guide source: turn it on/off or delete it. Turning the built-in list off and deleting ask first. */
@Composable
private fun SourceDialog(
    title: String,
    message: String,
    confirmDelete: String,
    enabled: Boolean,
    removable: Boolean,
    confirmTurnOff: String?,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirming by remember { mutableStateOf<SourceConfirm?>(null) }
    when (confirming) {
        SourceConfirm.TURN_OFF -> ConfirmDialog(
            title = title,
            message = confirmTurnOff.orEmpty(),
            confirmLabel = stringResource(TvR.string.tv_turn_off),
            onConfirm = onToggle,
            onDismiss = { confirming = null },
        )
        SourceConfirm.DELETE -> ConfirmDialog(
            title = title,
            message = confirmDelete,
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = onRemove,
            onDismiss = { confirming = null },
        )
        null -> TvDialog(title = title, message = message, onDismiss = onDismiss, maxWidth = 760.dp) {
            TvDialogButtons(
                primaryLabel = stringResource(if (enabled) TvR.string.tv_turn_off else TvR.string.tv_turn_on),
                onPrimary = { if (enabled && confirmTurnOff != null) confirming = SourceConfirm.TURN_OFF else onToggle() },
                secondaryLabel = if (removable) stringResource(R.string.action_delete) else null,
                onSecondary = if (removable) ({ confirming = SourceConfirm.DELETE }) else null,
            )
        }
    }
}

private enum class SourceConfirm { TURN_OFF, DELETE }

@Composable
private fun RestoreListDialog(backup: BackupController, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    TvDialog(
        title = stringResource(R.string.settings_restore),
        message = stringResource(TvR.string.tv_restore_from_downloads),
        onDismiss = onDismiss,
        initialFocus = first,
        maxWidth = 720.dp,
    ) {
        val backupsState = rememberLazyListState()
        LazyColumn(
            state = backupsState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .scrollEdgeFade(backupsState, Telly.colors.surface, Telly.spacing.listEdgeFade),
        ) {
            itemsIndexed(backup.downloadsBackups, key = { _, b -> b.uri.toString() }) { i, b ->
                TellyListItem(
                    headline = b.name,
                    onClick = {
                        backup.restoreFrom(b.uri)
                        onDismiss()
                    },
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                )
            }
        }
    }
}
