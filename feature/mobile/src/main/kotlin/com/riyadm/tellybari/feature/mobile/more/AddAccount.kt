package com.riyadm.tellybari.feature.mobile.more

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.settings.AccountField
import com.riyadm.tellybari.core.ui.settings.AccountFormState
import com.riyadm.tellybari.core.ui.settings.AddAccountState
import com.riyadm.tellybari.core.ui.settings.SourceText
import com.riyadm.tellybari.core.ui.settings.fieldOf
import com.riyadm.tellybari.core.ui.settings.messageOf
import com.riyadm.tellybari.core.ui.settings.openFieldsFor
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.MobileListItem
import com.riyadm.tellybari.feature.mobile.common.TellySheet
import kotlinx.coroutines.flow.drop

/** What kind of source to add, each with one line for someone who only has their provider's message at hand. */
@Composable
fun SourceKindSheet(onChoose: (SourceType) -> Unit, onDismiss: () -> Unit) {
    TellySheet(onDismiss = onDismiss, title = stringResource(UiR.string.add_source_title)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.sm, end = Telly.spacing.sm, bottom = Telly.spacing.lg),
        ) {
            for (type in SourceType.entries) {
                MobileListItem(
                    headline = stringResource(SourceText.kind(type)),
                    supporting = stringResource(SourceText.kindExplained(type)),
                    onClick = { onChoose(type) },
                    leading = { Icon(kindIcon(type), contentDescription = null, modifier = Modifier.size(24.dp)) },
                )
            }
            SettingsNote(stringResource(UiR.string.add_source_hint))
        }
    }
}

private fun kindIcon(type: SourceType) = when (type) {
    SourceType.M3U -> TellyIcons.Link
    SourceType.XTREAM -> TellyIcons.Globe
    SourceType.STALKER -> TellyIcons.Tv
}

/**
 * The form for one account type, as a page: with large text and the keyboard open a dialog has no room for its fields.
 * While the server is asked, the fields are locked and the button gives way to "Checking…" with Cancel.
 */
@Composable
fun AddAccountPage(
    s: SettingsContext,
    type: SourceType,
    form: AccountFormState,
    state: AddAccountState,
    onAdd: () -> Unit,
    onEdited: () -> Unit,
    onStopWaiting: () -> Unit,
    onBack: () -> Unit,
) {
    // Added: the page is about to close; do not unlock the form for a moment.
    val busy = state == AddAccountState.Checking || state == AddAccountState.Added
    val portal = type == SourceType.STALKER
    val error = (state as? AddAccountState.Failed)?.error
    val errorField = error?.let { form.fieldOf(it, type) }
    val errorText = error?.let { stringResource(form.messageOf(it, type)) }
    val errorPlace = remember { BringIntoViewRequester() }
    // Counts attempts: the same mistake twice scrolls back to it twice.
    var attempts by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempts, error) {
        if (error == null) return@LaunchedEffect
        form.openFieldsFor(error, type)
        withFrameNanos { }
        withFrameNanos { }
        errorPlace.bringIntoView()
    }
    val focus = LocalFocusManager.current
    val submit = {
        focus.clearFocus()
        attempts++
        onAdd()
    }
    val back = { if (busy) onStopWaiting() else onBack() }
    BackHandler(onBack = back)

    @Composable
    fun Field(
        field: AccountField?,
        value: String,
        max: Int,
        label: Int,
        keyboard: KeyboardOptions,
        onChange: (String) -> Unit,
    ) {
        val message = errorText?.takeIf { field != null && errorField == field }
        OutlinedTextField(
            value = value,
            onValueChange = {
                onChange(it.take(max))
                onEdited()
            },
            enabled = !busy,
            label = { Text(stringResource(label)) },
            singleLine = true,
            textStyle = Telly.type.body,
            keyboardOptions = keyboard,
            keyboardActions = KeyboardActions(onDone = { submit() }),
            isError = message != null,
            supportingText = message?.let { { FormError(it) } },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (message != null) Modifier.bringIntoViewRequester(errorPlace) else Modifier),
        )
    }

    SettingsPage(
        title = stringResource(if (portal) UiR.string.add_account_title_stalker else UiR.string.add_account_title_xtream),
        padding = s.padding,
        onBack = back,
        belowContent = s.belowContent,
    ) {
        Column(
            Modifier
                .widthIn(max = FORM_WIDTH)
                .padding(horizontal = Telly.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            Text(stringResource(UiR.string.add_account_hint), style = Telly.type.body, color = Telly.colors.textSecondary)
            Field(
                AccountField.ADDRESS, form.address, AccountFormState.MAX_ADDRESS,
                if (portal) UiR.string.add_account_portal else UiR.string.add_account_server,
                KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                { form.address = it },
            )
            if (portal) {
                Field(
                    AccountField.MAC, form.macAddress, AccountFormState.MAX_FIELD, UiR.string.add_account_mac,
                    KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, KeyboardType.Ascii, ImeAction.Next),
                    { form.macAddress = it },
                )
            }
        }
        if (portal) {
            SwitchRow(
                title = stringResource(UiR.string.add_account_portal_login),
                checked = form.portalLogin,
                enabled = !busy,
                onChange = {
                    form.portalLogin = it
                    onEdited()
                },
            )
        }
        Column(
            Modifier
                .widthIn(max = FORM_WIDTH)
                .padding(start = Telly.spacing.lg, end = Telly.spacing.lg, top = if (portal) 0.dp else Telly.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            if (!portal || form.portalLogin) {
                Field(
                    AccountField.USERNAME, form.username, AccountFormState.MAX_FIELD, UiR.string.add_account_username,
                    KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Ascii, ImeAction.Next),
                    { form.username = it },
                )
                val message = errorText?.takeIf { errorField == AccountField.PASSWORD }
                PasswordField(
                    form = form,
                    enabled = !busy,
                    error = message,
                    onEdited = onEdited,
                    modifier = if (message != null) Modifier.bringIntoViewRequester(errorPlace) else Modifier,
                )
            }
            Field(
                null, form.name, AccountFormState.MAX_NAME, UiR.string.settings_playlist_name,
                KeyboardOptions(imeAction = ImeAction.Done),
                { form.name = it },
            )
            if (errorText != null && errorField == null) FormError(errorText, Modifier.bringIntoViewRequester(errorPlace))
            if (busy) {
                Checking(onStopWaiting)
            } else {
                MobileButton(
                    text = stringResource(UiR.string.action_add),
                    onClick = submit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Telly.spacing.sm),
                )
            }
        }
    }
}

/** Dots until the eye is pressed. Always on a password keyboard, which must not learn what is typed. */
@Composable
private fun PasswordField(form: AccountFormState, enabled: Boolean, error: String?, onEdited: () -> Unit, modifier: Modifier) {
    // Not rememberTextFieldState: that one writes the text into the saved instance state.
    val text = remember(form) { TextFieldState(form.password) }
    val edited by rememberUpdatedState(onEdited)
    LaunchedEffect(text) {
        snapshotFlow { text.text.toString() }.drop(1).collect {
            form.password = it
            edited()
        }
    }
    val visible = form.passwordVisible
    OutlinedSecureTextField(
        state = text,
        enabled = enabled,
        label = { Text(stringResource(UiR.string.add_account_password)) },
        textStyle = Telly.type.body,
        inputTransformation = InputTransformation.maxLengthReject(AccountFormState.MAX_FIELD),
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        trailingIcon = {
            IconButton(onClick = { form.passwordVisible = !visible }) {
                Icon(
                    if (visible) TellyIcons.EyeOff else TellyIcons.Eye,
                    contentDescription = stringResource(if (visible) UiR.string.add_account_hide_password else UiR.string.add_account_show_password),
                )
            }
        },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Password, ImeAction.Next),
        isError = error != null,
        supportingText = error?.let { { FormError(it) } },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun Checking(onStop: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Telly.spacing.sm)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
    ) {
        TellyLoadingIndicator(label = stringResource(UiR.string.add_account_checking))
        Text(
            stringResource(UiR.string.add_account_checking_detail),
            style = Telly.type.caption,
            color = Telly.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
    MobileButton(
        text = stringResource(UiR.string.action_cancel),
        onClick = onStop,
        style = TellyButtonStyle.Secondary,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A warning sign and the text: never by colour alone. Read out when it appears. */
@Composable
private fun FormError(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
    ) {
        // Level with the first line, also with large text.
        val lineHeight = with(LocalDensity.current) { Telly.type.bodyStrong.lineHeight.toDp() }
        Icon(
            TellyIcons.Warning,
            contentDescription = null,
            tint = Telly.colors.error,
            modifier = Modifier
                .padding(top = (lineHeight - 20.dp).coerceAtLeast(0.dp) / 2)
                .size(20.dp),
        )
        Text(text, style = Telly.type.bodyStrong, color = Telly.colors.error)
    }
}

/** Fields stay this narrow on a tablet. */
private val FORM_WIDTH = 560.dp
