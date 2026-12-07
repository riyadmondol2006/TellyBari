package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.R
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * Title of a group of content ("Favorites", "News", "Playback"). Marked as a heading for accessibility.
 *
 * @param trailing optional actions/values aligned to the end (e.g. a channel count or a "See all" button).
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = Telly.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Telly.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = if (Telly.isTv) Telly.type.headline else Telly.type.title,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (supporting != null) {
                Text(text = supporting, style = Telly.type.caption, color = c.textSecondary, maxLines = 2)
            }
        }
        trailing?.invoke(this)
    }
}

/**
 * Brand loading indicator: a rotating accent arc around a small play symbol. Under reduced motion the arc is
 * static and the [label] is always shown, so the state is still clear. Announced as "Loading" (or [label]).
 */
@Composable
fun TellyLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = if (Telly.isTv) 56.dp else 44.dp,
    label: String? = null,
) {
    val c = Telly.colors
    val motion = Telly.motion
    val description = label ?: stringResource(R.string.telly_loading)
    val rotation: State<Float> = if (motion.reduced) {
        remember { mutableFloatStateOf(-90f) }
    } else {
        rememberInfiniteTransition(label = "tellyLoading").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(motion.ambient, easing = LinearEasing), RepeatMode.Restart),
            label = "tellyLoadingRotation",
        )
    }
    val track = c.outline
    val arc = c.accentBright
    val play = c.textPrimary
    Column(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = this.size.minDimension * 0.09f
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(track, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
            rotate(rotation.value) {
                drawArc(
                    color = arc,
                    startAngle = 0f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            // Play symbol, optically centred (centroid on the centre).
            val h = this.size.height * 0.30f
            val w = h * 0.866f
            val cx = center.x
            val cy = center.y
            val path = Path().apply {
                moveTo(cx - w / 3f, cy - h / 2f)
                lineTo(cx + 2f * w / 3f, cy)
                lineTo(cx - w / 3f, cy + h / 2f)
                close()
            }
            drawPath(path, play)
        }
        if (label != null || motion.reduced) {
            Text(text = description, style = Telly.type.body, color = c.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

/**
 * Full error state: icon, plain-language title and message, a large primary action and an optional secondary one.
 *
 * Write messages for non-technical viewers ("This channel is not broadcasting right now"), put technical details
 * in [details]. On TV the primary action requests focus when the panel appears, so the remote always has a target.
 */
@Composable
fun ErrorPanel(
    title: String,
    message: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = TellyIcons.Warning,
    iconTint: Color = Telly.colors.warning,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    details: String? = null,
    requestInitialFocus: Boolean = Telly.isTv,
) {
    val c = Telly.colors
    val tv = Telly.isTv
    val primaryFocus = remember { FocusRequester() }
    Column(
        modifier = modifier
            .widthIn(max = if (tv) 640.dp else 480.dp)
            .padding(Telly.spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(if (tv) 88.dp else 72.dp)
                .background(c.surfaceRaised, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(if (tv) 44.dp else 36.dp))
        }
        Spacer(Modifier.height(Telly.spacing.xl))
        Text(
            text = title,
            style = if (tv) Telly.type.display else Telly.type.headline,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(Telly.spacing.md))
        Text(text = message, style = Telly.type.body, color = c.textSecondary, textAlign = TextAlign.Center)
        if (details != null) {
            Spacer(Modifier.height(Telly.spacing.sm))
            Text(text = details, style = Telly.type.caption, color = c.textTertiary, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(Telly.spacing.xxl))
        val primary: @Composable (Modifier) -> Unit = { m ->
            TellyButton(
                text = primaryActionLabel,
                onClick = onPrimaryAction,
                style = TellyButtonStyle.Primary,
                size = TellyButtonSize.Large,
                modifier = m.focusRequester(primaryFocus),
            )
        }
        val secondary: (@Composable (Modifier) -> Unit)? = if (secondaryActionLabel != null && onSecondaryAction != null) {
            { m ->
                TellyButton(
                    text = secondaryActionLabel,
                    onClick = onSecondaryAction,
                    style = TellyButtonStyle.Secondary,
                    size = TellyButtonSize.Large,
                    modifier = m,
                )
            }
        } else {
            null
        }
        if (tv) {
            // Side by side: Left/Right moves between the two actions, primary first.
            Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
                primary(Modifier)
                secondary?.invoke(Modifier)
            }
        } else {
            // Stacked full-width buttons are easier to hit on phones.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                primary(Modifier.fillMaxWidth())
                secondary?.invoke(Modifier.fillMaxWidth())
            }
        }
    }
    if (requestInitialFocus) {
        LaunchedEffect(primaryFocus) {
            // The button may not be attached yet on the very first frame of an enter transition.
            runCatching { primaryFocus.requestFocus() }
        }
    }
}
