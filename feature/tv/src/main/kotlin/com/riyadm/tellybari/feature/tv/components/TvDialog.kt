package com.riyadm.tellybari.feature.tv.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.fullScrim
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * A modal TV dialog over whatever is behind it (usually live video): strong scrim, panel horizontally centred with its
 * top at one fixed height for every dialog (so titles never jump between dialogs, or when a dialog grows an error
 * line), focus kept inside, Back dismisses. Initial focus goes to [initialFocus] when given, otherwise to the first
 * focusable child.
 */
@Composable
fun TvDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    maxWidth: Dp = 600.dp,
    initialFocus: FocusRequester? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Telly.colors
    val group = remember { FocusRequester() }
    BackHandler(onBack = onDismiss)
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .fullScrim(c.scrimStrong)
            .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .padding(top = maxHeight * DIALOG_TOP_FRACTION)
                .semantics { paneTitle = title }
                .widthIn(max = maxWidth)
                // `surface` (not surfaceHigh) so secondary buttons, which use surfaceHigh, stay visible on the panel.
                .background(c.surface, RoundedCornerShape(Telly.radius.xl))
                .border(1.dp, c.outlineStrong, RoundedCornerShape(Telly.radius.xl))
                .padding(Telly.spacing.xl)
                .focusRequester(group)
                .containFocus(),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Text(
                text = title,
                style = Telly.type.headline,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            if (message != null) {
                Text(text = message, style = Telly.type.body, color = c.textSecondary)
            }
            content()
        }
    }
    FocusOnShow(initialFocus ?: group)
}

/** Share of the safe area above every dialog's top edge. */
private const val DIALOG_TOP_FRACTION = 0.08f

/** Primary + optional secondary action, side by side (Left/Right moves between them). */
@Composable
fun TvDialogButtons(
    primaryLabel: String,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    primaryFocus: FocusRequester? = null,
    secondaryFocus: FocusRequester? = null,
) {
    Row(
        modifier.padding(top = Telly.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
    ) {
        TellyButton(
            text = primaryLabel,
            onClick = onPrimary,
            style = TellyButtonStyle.Primary,
            modifier = if (primaryFocus != null) Modifier.focusRequester(primaryFocus) else Modifier,
        )
        if (secondaryLabel != null && onSecondary != null) {
            TellyButton(
                text = secondaryLabel,
                onClick = onSecondary,
                style = TellyButtonStyle.Secondary,
                modifier = if (secondaryFocus != null) Modifier.focusRequester(secondaryFocus) else Modifier,
            )
        }
    }
}
