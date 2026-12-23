package com.riyadm.tellybari.feature.tv.settings

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.settings.AccountField
import com.riyadm.tellybari.core.ui.settings.AccountFormState
import com.riyadm.tellybari.core.ui.settings.AddAccountState
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.settings.SourceText
import com.riyadm.tellybari.core.ui.settings.fieldOf
import com.riyadm.tellybari.core.ui.settings.messageOf
import com.riyadm.tellybari.core.ui.settings.openFieldsFor
import com.riyadm.tellybari.feature.tv.components.TvDialog
import com.riyadm.tellybari.feature.tv.components.TvDialogButtons
import com.riyadm.tellybari.feature.tv.components.TvErrorText
import com.riyadm.tellybari.feature.tv.components.TvTextField
import com.riyadm.tellybari.feature.tv.components.TvToastState
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import kotlinx.coroutines.android.awaitFrame

/**
 * Adding a channel source: the kind first, then only the fields that kind needs. Back goes one step back (what was typed
 * stays until the dialog closes), Cancel closes it.
 */
@Composable
internal fun AddSourceDialog(vm: SettingsViewModel, toast: TvToastState, onDismiss: () -> Unit) {
    val form = remember { AccountFormState() }
    var kind by remember { mutableStateOf<SourceType?>(null) }
    var lastKind by remember { mutableStateOf(SourceType.M3U) }
    val state by vm.addAccountState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    DisposableEffect(vm) {
        vm.resetAddAccount()
        // However the dialog goes away, nothing keeps waiting for a server and no old result greets the next account.
        onDispose { vm.resetAddAccount() }
    }
    LaunchedEffect(state) {
        if (state != AddAccountState.Added) return@LaunchedEffect
        toast.show(resources.getString(R.string.add_account_added))
        onDismiss()
    }
    when (val chosen = kind) {
        null -> SourceKindDialog(
            initial = lastKind,
            onChoose = {
                kind = it
                lastKind = it
            },
            onDismiss = onDismiss,
        )
        SourceType.M3U -> TextEntryDialog(SettingsDialogState.Text(TextKind.ADD_PLAYLIST), vm, onDone = onDismiss, onBack = { kind = null })
        else -> AccountFormDialog(
            type = chosen,
            form = form,
            state = state,
            onAdd = { form.toAccount(chosen)?.let(vm::addAccount) },
            onEdited = { if (vm.addAccountState.value is AddAccountState.Failed) vm.resetAddAccount() },
            onStopWaiting = vm::resetAddAccount,
            onBack = {
                vm.resetAddAccount()
                kind = null
            },
            onCancel = onDismiss,
        )
    }
}

@Composable
internal fun SourceKindDialog(initial: SourceType, onChoose: (SourceType) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    TvDialog(
        title = stringResource(R.string.add_source_title),
        message = stringResource(R.string.add_source_hint),
        onDismiss = onDismiss,
        initialFocus = first,
        maxWidth = FORM_WIDTH,
    ) {
        // Room for the focus ring of the first row under the hint.
        Column(Modifier.padding(top = Telly.spacing.sm), verticalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
            for (type in SourceType.entries) {
                TellyListItem(
                    headline = stringResource(SourceText.kind(type)),
                    headlineMaxLines = 2,
                    supporting = stringResource(SourceText.kindExplained(type)),
                    supportingMaxLines = 3,
                    onClick = { onChoose(type) },
                    leading = { Icon(kindIcon(type), contentDescription = null, modifier = Modifier.size(26.dp)) },
                    trailing = { Icon(TellyIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(22.dp)) },
                    modifier = if (type == initial) Modifier.focusRequester(first) else Modifier,
                )
            }
        }
    }
}

internal fun kindIcon(type: SourceType) = when (type) {
    SourceType.M3U -> TellyIcons.Link
    SourceType.XTREAM -> TellyIcons.Globe
    SourceType.STALKER -> TellyIcons.Tv
}

/** The fields of one account type; while the server is asked, only "Checking…" and Cancel. */
@Composable
internal fun AccountFormDialog(
    type: SourceType,
    form: AccountFormState,
    state: AddAccountState,
    onAdd: () -> Unit,
    onEdited: () -> Unit,
    onStopWaiting: () -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit,
) {
    val title = stringResource(if (type == SourceType.STALKER) R.string.add_account_title_stalker else R.string.add_account_title_xtream)
    // The viewer stopped waiting: back to Add, where they were, not to the first field.
    var stopped by remember { mutableStateOf(false) }
    // Added: the dialog is about to close; do not flash the form.
    if (state == AddAccountState.Checking || state == AddAccountState.Added) {
        CheckingDialog(title) {
            stopped = true
            onStopWaiting()
        }
        return
    }
    val address = remember { FocusRequester() }
    val mac = remember { FocusRequester() }
    val username = remember { FocusRequester() }
    val password = remember { FocusRequester() }
    val name = remember { FocusRequester() }
    val add = remember { FocusRequester() }
    val error = (state as? AddAccountState.Failed)?.error
    val errorField = error?.let { form.fieldOf(it, type) }
    val errorText = error?.let { stringResource(form.messageOf(it, type)) }
    // Where an error takes the viewer: the field to correct, or Add to try again.
    val errorFocus = when (errorField) {
        AccountField.ADDRESS -> address
        AccountField.MAC -> mac
        AccountField.USERNAME -> username
        AccountField.PASSWORD -> password
        null -> add
    }
    val initialFocus = remember {
        when {
            error != null -> errorFocus
            stopped -> add
            else -> address
        }
    }
    // Counts presses of Add: pressing it again with the same mistake leads back to the field again.
    var attempts by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempts, error) {
        if (error == null) return@LaunchedEffect
        form.openFieldsFor(error, type)
        repeat(FOCUS_ATTEMPTS) {
            awaitFrame()
            if (errorFocus.tryRequestFocus()) return@LaunchedEffect
        }
    }
    TvDialog(title = title, message = stringResource(R.string.add_account_hint), onDismiss = onBack, initialFocus = initialFocus, maxWidth = FORM_WIDTH) {
        val portal = type == SourceType.STALKER
        TvTextField(
            value = form.address,
            onValueChange = {
                form.address = it
                onEdited()
            },
            label = stringResource(if (portal) R.string.add_account_portal else R.string.add_account_server),
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
            onSubmit = { (if (portal) mac else username).tryRequestFocus() },
            focusRequester = address,
            maxLength = AccountFormState.MAX_ADDRESS,
            inMemoryOnly = true,
            error = errorText.takeIf { errorField == AccountField.ADDRESS },
        )
        if (portal) {
            TvTextField(
                value = form.macAddress,
                onValueChange = {
                    form.macAddress = it
                    onEdited()
                },
                label = stringResource(R.string.add_account_mac),
                keyboardType = KeyboardType.Ascii,
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Next,
                onSubmit = { (if (form.portalLogin) username else name).tryRequestFocus() },
                focusRequester = mac,
                maxLength = AccountFormState.MAX_FIELD,
                inMemoryOnly = true,
                error = errorText.takeIf { errorField == AccountField.MAC },
            )
            SwitchItem(stringResource(R.string.add_account_portal_login), form.portalLogin) {
                form.portalLogin = it
                onEdited()
            }
        }
        if (!portal || form.portalLogin) {
            TvTextField(
                value = form.username,
                onValueChange = {
                    form.username = it
                    onEdited()
                },
                label = stringResource(R.string.add_account_username),
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
                onSubmit = { password.tryRequestFocus() },
                focusRequester = username,
                maxLength = AccountFormState.MAX_FIELD,
                inMemoryOnly = true,
                error = errorText.takeIf { errorField == AccountField.USERNAME },
            )
            TvTextField(
                value = form.password,
                onValueChange = {
                    form.password = it
                    onEdited()
                },
                label = stringResource(R.string.add_account_password),
                secret = true,
                revealed = form.passwordVisible,
                imeAction = ImeAction.Next,
                onSubmit = { name.tryRequestFocus() },
                focusRequester = password,
                maxLength = AccountFormState.MAX_FIELD,
                error = errorText.takeIf { errorField == AccountField.PASSWORD },
            )
            SwitchItem(stringResource(R.string.add_account_show_password), form.passwordVisible) { form.passwordVisible = it }
        }
        TvTextField(
            value = form.name,
            onValueChange = { form.name = it },
            maxLength = AccountFormState.MAX_NAME,
            label = stringResource(R.string.settings_playlist_name),
            onSubmit = { add.tryRequestFocus() },
            focusRequester = name,
            // The nearest button below the middle of the field is Cancel.
            downTarget = add,
        )
        if (errorField == null && errorText != null) TvErrorText(errorText)
        TvDialogButtons(
            primaryLabel = stringResource(R.string.action_add),
            onPrimary = {
                attempts++
                stopped = false
                onAdd()
            },
            secondaryLabel = stringResource(R.string.action_cancel),
            onSecondary = onCancel,
            primaryFocus = add,
        )
    }
}

@Composable
private fun SwitchItem(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    TellyListItem(headline = label, headlineMaxLines = 3, onClick = { onChange(!on) }, trailing = { OnOffPill(on) })
}

@Composable
private fun CheckingDialog(title: String, onStop: () -> Unit) {
    val cancel = remember { FocusRequester() }
    val openedAt = remember { SystemClock.uptimeMillis() }
    TvDialog(
        title = title,
        onDismiss = onStop,
        initialFocus = cancel,
        maxWidth = FORM_WIDTH,
        modifier = Modifier.onPreviewKeyEvent { e -> CheckingKeyGuard.ignores(e.key.nativeKeyCode, e.nativeKeyEvent.eventTime, openedAt) },
    ) {
        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            TellyLoadingIndicator(label = stringResource(R.string.add_account_checking))
        }
        Text(stringResource(R.string.add_account_checking_detail), style = Telly.type.body, color = Telly.colors.textSecondary)
        TvDialogButtons(primaryLabel = stringResource(R.string.action_cancel), onPrimary = onStop, primaryFocus = cancel)
    }
}

/** A second OK right after the one on Add (many people press twice) must not hit Cancel, which has just taken its place. */
internal object CheckingKeyGuard {
    const val GUARD_MS = 700L

    fun ignores(keyCode: Int, eventTime: Long, openedAt: Long): Boolean =
        keyCode in OK_KEYS && eventTime - openedAt in 0 until GUARD_MS

    private val OK_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)
}

private val FORM_WIDTH = 720.dp
private const val FOCUS_ATTEMPTS = 8
