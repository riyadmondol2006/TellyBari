package com.riyadm.tellybari.feature.tv.components

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellySurfaceDefaults
import com.riyadm.tellybari.core.designsystem.component.TellyTvSurface
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.ui.text.latinPluralResource
import com.riyadm.tellybari.feature.tv.R
import com.riyadm.tellybari.feature.tv.input.TvKeys

/**
 * Number entry for remotes with and without number buttons: an on-screen keypad (1-9, delete, 0, OK) plus the
 * remote's own digit keys. Used for the parental PIN ([masked], 4 digits, submits automatically) and for custom
 * channel numbers.
 *
 * @param error shown under the digits; changing [resetKey] clears what was typed (e.g. after a wrong PIN).
 */
@Composable
fun DigitEntryDialog(
    title: String,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
    maxDigits: Int,
    masked: Boolean,
    modifier: Modifier = Modifier,
    message: String? = null,
    error: String? = null,
    resetKey: Any? = Unit,
    initial: String = "",
    autoSubmit: Boolean = masked,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null,
) {
    var digits by remember(resetKey) { mutableStateOf(initial) }
    val firstKey = remember { FocusRequester() }

    fun append(d: Int) {
        if (digits.length >= maxDigits) return
        digits += d.toString()
        if (autoSubmit && digits.length == maxDigits) onSubmit(digits)
    }

    fun submit() {
        if (digits.isNotEmpty()) onSubmit(digits)
    }

    TvDialog(
        title = title,
        message = message,
        onDismiss = onDismiss,
        initialFocus = firstKey,
        maxWidth = 820.dp,
        modifier = modifier.onPreviewKeyEvent { e ->
            val d = TvKeys.digitOf(e.key.nativeKeyCode)
            when {
                d != null && e.type == KeyEventType.KeyDown -> {
                    if (e.nativeKeyEvent.repeatCount == 0) append(d)
                    true
                }
                d != null -> true
                e.key.nativeKeyCode == KeyEvent.KEYCODE_DEL && e.type == KeyEventType.KeyDown -> {
                    digits = digits.dropLast(1)
                    true
                }
                else -> false
            }
        },
    ) {
        // Digits on the left, keypad on the right: a TV screen is wide, and stacked they did not fit its height with
        // larger text or an error line (TV review 4, M3).
        Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xl), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                DigitDisplay(digits = digits, maxDigits = maxDigits, masked = masked)
                if (error != null) {
                    Text(
                        text = error,
                        style = Telly.type.bodyStrong,
                        color = Telly.colors.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
                if (extraActionLabel != null && onExtraAction != null) {
                    TellyButton(
                        text = extraActionLabel,
                        onClick = onExtraAction,
                        style = TellyButtonStyle.Quiet,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
            Keypad(
                firstKey = firstKey,
                onDigit = ::append,
                onDelete = { digits = digits.dropLast(1) },
                onDone = ::submit,
            )
        }
    }
    LaunchedEffect(error) { if (error != null) digits = "" }
}

@Composable
private fun DigitDisplay(digits: String, maxDigits: Int, masked: Boolean) {
    val c = Telly.colors
    val spoken = if (masked) latinPluralResource(R.plurals.tv_pin_digits_entered, maxDigits, digits.length, maxDigits) else digits
    if (masked) {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = spoken },
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md, Alignment.CenterHorizontally),
        ) {
            repeat(maxDigits) { i ->
                Box(
                    Modifier
                        .size(56.dp)
                        .background(c.surfaceRaised, RoundedCornerShape(Telly.radius.md))
                        .border(2.dp, if (i == digits.length) c.focus else c.outline, RoundedCornerShape(Telly.radius.md)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (i < digits.length) Box(Modifier.size(16.dp).background(c.textPrimary, RoundedCornerShape(Telly.radius.pill)))
                }
            }
        }
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .background(c.surfaceRaised, RoundedCornerShape(Telly.radius.md))
                .semantics { contentDescription = spoken },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = digits.ifEmpty { "–" },
                style = Telly.type.channelNumberHero,
                color = if (digits.isEmpty()) c.textTertiary else c.textPrimary,
            )
        }
    }
}

@Composable
private fun Keypad(
    firstKey: FocusRequester,
    onDigit: (Int) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
        for (row in rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                for (d in row) {
                    KeypadKey(
                        label = d.toString(),
                        onClick = { onDigit(d) },
                        modifier = if (d == 1) Modifier.focusRequester(firstKey) else Modifier,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
            KeypadKey(label = null, description = stringResource(R.string.tv_keypad_delete), onClick = onDelete) {
                Icon(TellyIcons.Back, contentDescription = null, modifier = Modifier.size(28.dp))
            }
            KeypadKey(label = "0", onClick = { onDigit(0) })
            KeypadKey(label = null, description = stringResource(com.riyadm.tellybari.core.ui.R.string.action_ok), onClick = onDone) {
                Icon(TellyIcons.Check, contentDescription = null, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun KeypadKey(
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: (@Composable () -> Unit)? = null,
) {
    TellyTvSurface(
        onClick = onClick,
        modifier = modifier,
        variant = TellyFocusVariant.Button,
        shape = RoundedCornerShape(Telly.radius.md),
        colors = TellySurfaceDefaults.secondaryButtonColors(),
    ) {
        Box(
            Modifier
                .size(width = 88.dp, height = 56.dp)
                .widthIn(min = 88.dp)
                .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (label != null) {
                Text(text = label, style = Telly.type.headline, color = LocalContentColor.current)
            } else {
                icon?.invoke()
            }
        }
    }
}
