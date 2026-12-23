package com.riyadm.tellybari.feature.mobile.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.ui.ParentalPin
import com.riyadm.tellybari.core.ui.R as UiR

/**
 * @param cancelIsDefault for actions that are hard to undo: the dismiss button (Cancel) is the emphasised, primary
 * one and the confirm button is quiet, so the safe choice is the obvious one.
 */
@Composable
fun TellyAlertDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String? = stringResource(UiR.string.action_cancel),
    confirmEnabled: Boolean = true,
    cancelIsDefault: Boolean = false,
    text: (@Composable () -> Unit)? = null,
) {
    val c = Telly.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surfaceHigh,
        titleContentColor = c.textPrimary,
        textContentColor = c.textSecondary,
        title = { Text(title, style = Telly.type.title) },
        text = text,
        confirmButton = {
            MobileButton(
                text = confirmLabel,
                onClick = onConfirm,
                enabled = confirmEnabled,
                style = if (cancelIsDefault) TellyButtonStyle.Quiet else TellyButtonStyle.Primary,
            )
        },
        dismissButton = dismissLabel?.let { label ->
            {
                MobileButton(
                    text = label,
                    onClick = onDismiss,
                    style = if (cancelIsDefault) TellyButtonStyle.Primary else TellyButtonStyle.Quiet,
                )
            }
        },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = stringResource(UiR.string.action_cancel),
    cancelIsDefault: Boolean = false,
) {
    TellyAlertDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = confirmLabel,
        cancelIsDefault = cancelIsDefault,
        onConfirm = {
            onConfirm()
            onDismiss()
        },
        dismissLabel = dismissLabel,
        text = message?.let { m -> { Text(m, style = Telly.type.body) } },
    )
}

/**
 * One-line text input. [validate] returns an error message for invalid input (shown under the field) or null.
 */
@Composable
fun TextInputDialog(
    title: String,
    label: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
    confirmLabel: String = stringResource(UiR.string.action_save),
    keyboardType: KeyboardType = KeyboardType.Text,
    validate: (String) -> String? = { null },
    secondLabel: String? = null,
    onConfirmTwo: ((String, String) -> Unit)? = null,
    secondKeyboardType: KeyboardType = KeyboardType.Uri,
    validateSecond: (String) -> String? = { null },
) {
    // Links often have a login in them, and Android writes saved screen state to disk: those are kept in memory only.
    var value by if (keyboardType == KeyboardType.Uri) remember { mutableStateOf(initial) } else rememberSaveable { mutableStateOf(initial) }
    var second by if (secondKeyboardType == KeyboardType.Uri) remember { mutableStateOf("") } else rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val submit = {
        val e = if (secondLabel != null) validateSecond(second) ?: validate(value) else validate(value)
        error = e
        if (e == null) {
            if (secondLabel != null && onConfirmTwo != null) onConfirmTwo(value, second) else onConfirm(value)
            onDismiss()
        }
    }
    TellyAlertDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = confirmLabel,
        onConfirm = submit,
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        error = null
                    },
                    label = { Text(label) },
                    singleLine = true,
                    textStyle = Telly.type.body,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = if (secondLabel != null) ImeAction.Next else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    isError = error != null && secondLabel == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
                if (secondLabel != null) {
                    Spacer(Modifier.height(Telly.spacing.sm))
                    OutlinedTextField(
                        value = second,
                        onValueChange = {
                            second = it
                            error = null
                        },
                        label = { Text(secondLabel) },
                        singleLine = true,
                        textStyle = Telly.type.body,
                        keyboardOptions = KeyboardOptions(keyboardType = secondKeyboardType, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        isError = error != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(Telly.spacing.xs))
                    Text(
                        error.orEmpty(),
                        style = Telly.type.caption,
                        color = Telly.colors.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
    )
    LaunchedEffect(focus) { runCatching { focus.requestFocus() } }
}

/** Accepts digits only. */
private val DigitsOnly = InputTransformation {
    if (!asCharSequence().all { it in '0'..'9' }) revertAllChanges()
}

/**
 * Four-digit PIN entry. [onSubmit] returns an error message to show (wrong PIN) or null when accepted; the caller
 * then removes the dialog (or moves to its next step). [onDismiss] = cancelled. Submits once four digits are typed.
 */
@Composable
fun PinDialog(
    title: String,
    onSubmit: (String) -> String?,
    onDismiss: () -> Unit,
    message: String? = null,
) {
    val pin = rememberTextFieldState()
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val currentSubmit by rememberUpdatedState(onSubmit)
    val submit = {
        val value = pin.text.toString()
        if (ParentalPin.isValidPin(value)) {
            val e = currentSubmit(value)
            if (e != null) {
                error = e
                pin.clearText()
            }
        }
    }
    LaunchedEffect(pin) {
        snapshotFlow { pin.text.toString() }.collect { value ->
            if (value.isNotEmpty()) error = null
            if (value.length == 4) submit()
        }
    }
    TellyAlertDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = stringResource(UiR.string.action_ok),
        onConfirm = submit,
        confirmEnabled = ParentalPin.isValidPin(pin.text.toString()),
        text = {
            Column {
                if (message != null) {
                    Text(message, style = Telly.type.body)
                    Spacer(Modifier.height(Telly.spacing.md))
                }
                OutlinedSecureTextField(
                    state = pin,
                    label = { Text(stringResource(UiR.string.pin_enter)) },
                    textStyle = Telly.type.title.copy(textAlign = TextAlign.Center),
                    inputTransformation = DigitsOnly.maxLengthReject(4),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    onKeyboardAction = { submit() },
                    isError = error != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
                if (error != null) {
                    Spacer(Modifier.height(Telly.spacing.xs))
                    Text(
                        error.orEmpty(),
                        style = Telly.type.bodyStrong,
                        color = Telly.colors.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
            }
        },
    )
    LaunchedEffect(focus) { runCatching { focus.requestFocus() } }
}
