package com.riyadm.tellybari.feature.tv.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.fullScrim
import com.riyadm.tellybari.core.designsystem.component.scrollEdgeFade
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * A modal TV dialog over whatever is behind it (usually live video): strong scrim, panel horizontally centred with its
 * top at one fixed height for every dialog (so titles never jump between dialogs, or when a dialog grows an error
 * line), focus kept inside, Back dismisses. Initial focus goes to [initialFocus] when given, otherwise to the first
 * focusable child.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    // Extra large text (and Bengali) can make a dialog taller than the screen: it then scrolls (focus brings the focused
    // button into view) and its lower edge fades, instead of the last buttons being cut off (TV review 4, M3).
    val scroll = rememberScrollState()
    val fadePx = with(LocalDensity.current) { Telly.spacing.listEdgeFade.toPx() }
    val keepClearOfFade = remember(fadePx) { EdgeMarginBringIntoViewSpec(fadePx) }
    BackHandler(onBack = onDismiss)
    CompositionLocalProvider(LocalBringIntoViewSpec provides keepClearOfFade) {
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .fullScrim(c.scrimStrong)
            .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical),
        contentAlignment = Alignment.TopCenter,
    ) {
        // The dialog ends above the on-screen keyboard (and scrolls), so the field being typed in is never under it.
        val keyboard = with(LocalDensity.current) {
            TvKeyboard.heightPx(
                visible = WindowInsets.isImeVisible,
                insetPx = WindowInsets.ime.getBottom(this),
                windowPx = LocalWindowInfo.current.containerSize.height,
            ).toDp()
        }
        Column(
            modifier = Modifier
                .padding(top = maxHeight * DIALOG_TOP_FRACTION, bottom = (keyboard - Telly.spacing.tvSafeVertical).coerceAtLeast(0.dp))
                .semantics { paneTitle = title }
                .widthIn(max = maxWidth)
                // `surface` (not surfaceHigh) so secondary buttons, which use surfaceHigh, stay visible on the panel.
                .background(c.surface, RoundedCornerShape(Telly.radius.xl))
                .border(1.dp, c.outlineStrong, RoundedCornerShape(Telly.radius.xl))
                .scrollEdgeFade(scroll, c.surface, Telly.spacing.listEdgeFade)
                .verticalScroll(scroll)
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
    }
    FocusOnShow(initialFocus ?: group)
}

/**
 * Brings a focused item into view with [marginPx] to spare at both edges, so it never sits under a faded edge while the
 * content can still scroll that way (at the very start or end there is no fade, and nothing more to scroll).
 */
internal class EdgeMarginBringIntoViewSpec(private val marginPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val margin = marginPx.coerceAtMost((containerSize - size).coerceAtLeast(0f) / 2f)
        val start = margin
        val end = containerSize - margin
        return when {
            offset < start -> offset - start
            offset + size > end -> offset + size - end
            else -> 0f
        }
    }
}

/** The room the system's on-screen keyboard takes from the bottom of the screen. */
internal object TvKeyboard {
    /** What Google TV's keyboard covers, with a little to spare. */
    const val USUAL_SHARE = 0.46f

    /**
     * [insetPx] is what the keyboard says. TV keyboards may float: visible, but 0 px high for the app under them (seen
     * with Google's on Android TV, for the same field one time and not the next). Then their usual height counts.
     */
    fun heightPx(visible: Boolean, insetPx: Int, windowPx: Int): Int =
        if (!visible) 0 else maxOf(insetPx, (windowPx * USUAL_SHARE).toInt())
}

/** Share of the safe area above every dialog's top edge. */
private const val DIALOG_TOP_FRACTION = 0.08f

/** Primary + optional secondary action, side by side (Left/Right moves between them); one under the other when too wide. */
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
    FlowRow(
        modifier.padding(top = Telly.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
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
