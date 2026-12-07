package com.riyadm.tellybari.feature.tv.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellySurfaceDefaults
import com.riyadm.tellybari.core.designsystem.component.TellyTvSurface
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import kotlinx.coroutines.android.awaitFrame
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
    val textState = rememberTextFieldState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    // Two-way sync. Typing reports changes; only a value that differs from what this field last reported (cleared or
    // trimmed by the owner) is written back — an echo of an older keystroke must never overwrite newer typing.
    val lastReported = remember { mutableStateOf(value) }
    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }.drop(1).collect {
            lastReported.value = it
            currentOnValueChange(it)
        }
    }
    LaunchedEffect(value) {
        if (value != lastReported.value && textState.text.toString() != value) {
            lastReported.value = value
            textState.setTextAndPlaceCursorAtEnd(value)
        }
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

    // Room between the label and the field for the focused field's ring, so the ring never runs over the label.
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Telly.focus.outset + Telly.spacing.xxs)) {
        Text(text = label, style = labelStyle, color = c.textSecondary)
        if (!editing) {
            TellyTvSurface(
                onClick = { editing = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(outer)
                    .then(if (downTarget != null) Modifier.focusProperties { down = downTarget } else Modifier),
                variant = TellyFocusVariant.Row,
                shape = shape,
                colors = TellySurfaceDefaults.cardColors(),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = height)
                        .border(1.dp, c.outlineStrong, shape)
                        .padding(horizontal = Telly.spacing.lg)
                        .semantics { contentDescription = label + ": " + value.ifEmpty { placeholder.orEmpty() } },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
                ) {
                    val shownPrefix = prefix?.takeIf { showPrefix(value) }.orEmpty()
                    Text(
                        text = if (value.isEmpty() && shownPrefix.isEmpty()) placeholder.orEmpty() else shownPrefix + value,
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
                BasicTextField(
                    state = textState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = textStyle.copy(color = c.onSurfaceFocused),
                    // The caret in the typed text's own colour: the focus colour vanished on the light field of high contrast.
                    cursorBrush = SolidColor(c.onSurfaceFocused),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction, autoCorrectEnabled = false),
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
                    onKeyboardAction = {
                        // Submit after the field has handed focus back, so onSubmit may move focus elsewhere.
                        pendingSubmit = true
                        editing = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        // While typing, screen readers still hear what the field is for (TV review 5 J).
                        .semantics { contentDescription = label }
                        .focusRequester(inner)
                        .onFocusChanged { if (wasEditing && !it.hasFocus) editing = false },
                )
            }
        }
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

private const val FOCUS_ATTEMPTS = 8
