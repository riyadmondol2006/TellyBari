package com.riyadm.tellybari.feature.tv.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellySurfaceDefaults
import com.riyadm.tellybari.core.designsystem.component.TellyTvSurface
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.ui.R
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop

/**
 * A text field that behaves well with a remote. At rest it is an ordinary focusable row showing the value, so D-pad
 * navigation passes over it without popping up the keyboard. OK opens the system keyboard (IME); the keyboard's
 * Done/Search key, Back, or moving away ends editing and returns focus to the row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    onSubmit: () -> Unit = {},
    focusRequester: FocusRequester? = null,
    startEditing: Boolean = false,
    /** Where D-pad Down goes from the field (e.g. a dialog's Save button), instead of the nearest thing below. */
    downTarget: FocusRequester? = null,
    /**
     * Fixed text shown in front of the value, at rest and while typing (e.g. "https://"). It is not part of the value,
     * so typing can never duplicate or delete it; [showPrefix] hides it when the value brings its own.
     */
    prefix: String? = null,
    showPrefix: (String) -> Boolean = { true },
    /** The system keyboard opened (true) or closed (false), e.g. to make room for results above it. */
    onEditingChanged: (Boolean) -> Unit = {},
    /** The typed text (Search uses a larger style than its result rows, TV review 4 L10). */
    textStyle: TextStyle = Telly.type.body,
    /** The label above the field. */
    labelStyle: TextStyle = Telly.type.caption,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Unspecified,
    /** A password: typed on a password keyboard (which learns nothing from it), never written to the saved screen state. */
    secret: Boolean = false,
    /** Shows a [secret] value as text instead of dots. */
    revealed: Boolean = false,
    /** Never written to the saved screen state, which Android keeps on disk: logins, and links that may have one in them. */
    inMemoryOnly: Boolean = secret,
    /** Longer input is not taken. Cutting it in [onValueChange] alone would leave the rest visible in the field. */
    maxLength: Int = MAX_LENGTH,
    /** What to correct, shown under the field and scrolled into view together with it. */
    error: String? = null,
) {
    val c = Telly.colors
    val outer = focusRequester ?: remember { FocusRequester() }
    val inner = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var editing by remember { mutableStateOf(startEditing) }
    var wasEditing by remember { mutableStateOf(false) }
    var pendingSubmit by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Telly.radius.md)
    val height = 64.dp
    val textState = if (inMemoryOnly) remember { TextFieldState(value) } else rememberTextFieldState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    // Two-way sync. Typing reports changes; only a value that did not come from typing (cleared or trimmed by the owner) is
    // written back — an echo of an older keystroke must never overwrite newer typing.
    val echoes = remember { TypedEchoes() }
    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }.drop(1).collect {
            echoes.typed(it)
            currentOnValueChange(it)
        }
    }
    LaunchedEffect(value) {
        if (echoes.isNew(value, shown = textState.text.toString())) textState.setTextAndPlaceCursorAtEnd(value)
        delay(TYPING_SETTLED_MS)
        if (textState.text.toString() == value) echoes.settled()
    }

    BackHandler(enabled = editing) { editing = false }

    // Back on the system keyboard closes only the keyboard (the IME takes that press): editing then ends too, so focus is
    // back on the field, visibly, and the next Back leaves the screen (TV review 5, L1: it took three presses).
    val imeVisible = WindowInsets.isImeVisible
    var imeShown by remember { mutableStateOf(false) }
    LaunchedEffect(editing, imeVisible) {
        when {
            !editing -> imeShown = false
            imeVisible -> imeShown = true
            imeShown -> editing = false
        }
    }

    val wholeField = remember { BringIntoViewRequester() }
    var rowFocused by remember { mutableStateOf(false) }
    LaunchedEffect(rowFocused, error) {
        if (rowFocused && error != null) wholeField.bringIntoView()
    }
    // Typing: the whole field moves into what the keyboard leaves of the dialog, not just the line with the caret.
    LaunchedEffect(editing, imeVisible) {
        if (!editing) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        wholeField.bringIntoView()
    }
    // Room between the label and the field for the focused field's ring, so the ring never runs over the label.
    Column(modifier.fillMaxWidth().bringIntoViewRequester(wholeField), verticalArrangement = Arrangement.spacedBy(Telly.focus.outset + Telly.spacing.xxs)) {
        Text(text = label, style = labelStyle, color = c.textSecondary)
        if (!editing) {
            TellyTvSurface(
                onClick = { editing = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(outer)
                    .onFocusChanged { rowFocused = it.isFocused }
                    .then(if (downTarget != null) Modifier.focusProperties { down = downTarget } else Modifier),
                variant = TellyFocusVariant.Row,
                shape = shape,
                colors = TellySurfaceDefaults.cardColors(),
            ) {
                val dots = secret && !revealed && value.isNotEmpty()
                val spokenValue = if (dots) stringResource(R.string.add_account_password_hidden) else value.ifEmpty { placeholder.orEmpty() }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = height)
                        .border(if (error != null) 2.dp else 1.dp, if (error != null) c.error else c.outlineStrong, shape)
                        .padding(horizontal = Telly.spacing.lg)
                        .semantics { contentDescription = "$label: $spokenValue" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
                ) {
                    val shownPrefix = prefix?.takeIf { showPrefix(value) }.orEmpty()
                    Text(
                        text = when {
                            value.isEmpty() && shownPrefix.isEmpty() -> placeholder.orEmpty()
                            dots -> PASSWORD_DOT.repeat(value.length)
                            else -> shownPrefix + value
                        },
                        style = textStyle,
                        color = if (value.isEmpty()) secondaryContentColor() else LocalContentColor.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(TellyIcons.Edit, contentDescription = null, modifier = Modifier.size(24.dp))
                }
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = height)
                    .background(c.surfaceFocused, shape)
                    .border(Telly.focus.ringWidth, c.focus, shape)
                    .padding(horizontal = Telly.spacing.lg),
                contentAlignment = Alignment.CenterStart,
            ) {
                // The caret in the typed text's own colour: the focus colour vanished on the light field of high contrast.
                val caret = SolidColor(c.onSurfaceFocused)
                val typedStyle = textStyle.copy(color = c.onSurfaceFocused)
                val keyboardOptions = KeyboardOptions(
                    capitalization = capitalization,
                    keyboardType = if (secret) KeyboardType.Password else keyboardType,
                    imeAction = imeAction,
                    autoCorrectEnabled = false,
                )
                val onKeyboardAction = KeyboardActionHandler {
                    // Submit after the field has handed focus back, so onSubmit may move focus elsewhere.
                    pendingSubmit = true
                    editing = false
                }
                val fieldModifier = Modifier
                    .fillMaxWidth()
                    // While typing, screen readers still hear what the field is for (TV review 5 J).
                    .semantics { contentDescription = label }
                    .focusRequester(inner)
                    .onFocusChanged { if (wasEditing && !it.hasFocus) editing = false }
                if (secret) {
                    BasicSecureTextField(
                        state = textState,
                        inputTransformation = InputTransformation.maxLengthTrim(maxLength),
                        textStyle = typedStyle,
                        cursorBrush = caret,
                        keyboardOptions = keyboardOptions,
                        onKeyboardAction = onKeyboardAction,
                        // Hidden, the last typed character still shows for a moment (when the device allows it).
                        textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                        modifier = fieldModifier,
                    )
                } else {
                    BasicTextField(
                        state = textState,
                        inputTransformation = InputTransformation.maxLengthTrim(maxLength),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = typedStyle,
                        cursorBrush = caret,
                        keyboardOptions = keyboardOptions,
                        onKeyboardAction = onKeyboardAction,
                        decorator = if (prefix == null) {
                            null
                        } else {
                            TextFieldDecorator { inner ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (showPrefix(textState.text.toString())) {
                                        Text(text = prefix, style = textStyle, color = c.onSurfaceFocused.copy(alpha = 0.72f))
                                    }
                                    Box(Modifier.weight(1f)) { inner() }
                                }
                            }
                        },
                        modifier = fieldModifier,
                    )
                }
            }
        }
        if (error != null) TvErrorText(error, Modifier.padding(top = Telly.spacing.xs))
    }

    val currentOnEditingChanged by rememberUpdatedState(onEditingChanged)
    LaunchedEffect(editing) {
        currentOnEditingChanged(editing)
        if (editing) {
            awaitFrame()
            inner.tryRequestFocus()
            wasEditing = true
            keyboard?.show()
        } else if (wasEditing) {
            wasEditing = false
            keyboard?.hide()
            // The field row comes back in place of the text field (and the screen may relayout around it): retry for a few
            // frames, so focus is visibly on the field again — never nowhere (TV review 5, L1).
            for (attempt in 0 until FOCUS_ATTEMPTS) {
                awaitFrame()
                if (outer.tryRequestFocus()) break
            }
            if (pendingSubmit) {
                pendingSubmit = false
                awaitFrame()
                onSubmit()
            }
        }
    }
}

/** What went wrong in a form: a warning sign and the text (never by colour alone), read out when it appears. */
@Composable
fun TvErrorText(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        Icon(TellyIcons.Warning, contentDescription = null, tint = Telly.colors.error, modifier = Modifier.size(24.dp))
        Text(text = text, style = Telly.type.bodyStrong, color = Telly.colors.error)
    }
}

private const val PASSWORD_DOT = "\u2022"
private const val FOCUS_ATTEMPTS = 8

/** Longer than the owner of a text field takes to hand a keystroke back, also on a slow TV. */
private const val TYPING_SETTLED_MS = 2_000L

/** For fields whose owner sets no limit of its own; the length of the longest address the app accepts. */
private const val MAX_LENGTH = 4_096
