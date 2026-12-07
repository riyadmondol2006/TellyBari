package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.R
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/** "● LIVE" on the live colour. The dot + word carry the meaning; the red is supplementary. */
@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    val c = Telly.colors
    val description = stringResource(R.string.telly_cd_live)
    val tv = Telly.isTv
    Row(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = description }
            .background(c.live, RoundedCornerShape(Telly.radius.xs))
            .padding(horizontal = if (tv) Telly.spacing.sm else 6.dp, vertical = Telly.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (tv) 6.dp else Telly.spacing.xs),
    ) {
        Box(Modifier.size(if (tv) 7.dp else 6.dp).background(c.onLive, CircleShape))
        Text(
            text = stringResource(R.string.telly_badge_live),
            style = Telly.type.label,
            color = c.onLive,
            maxLines = 1,
        )
    }
}

/**
 * Declared stream quality, e.g. "1080p" or "HD". Show it only when the playlist actually declares one —
 * never infer it.
 */
@Composable
fun QualityBadge(label: String, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.telly_cd_quality, label)
    val ink = secondaryContentColor()
    Text(
        text = label,
        style = Telly.type.label,
        color = ink,
        maxLines = 1,
        modifier = modifier
            .clearAndSetSemantics { contentDescription = description }
            .border(1.dp, ink.copy(alpha = ink.alpha * 0.6f), RoundedCornerShape(Telly.radius.xs))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

enum class TellyBadgeTone { Neutral, Accent, Warning }

/**
 * Small informational badge with optional icon, e.g. "Geo-blocked" or "Not 24/7". The text is mandatory, so the
 * tone colour is never the only signal.
 */
@Composable
fun TellyBadge(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tone: TellyBadgeTone = TellyBadgeTone.Neutral,
) {
    val c = Telly.colors
    val (container, content) = when (tone) {
        TellyBadgeTone.Neutral -> c.surfaceHigh to c.textSecondary
        TellyBadgeTone.Accent -> c.selected to c.onSelected
        TellyBadgeTone.Warning -> c.surfaceHigh to c.warning
    }
    Row(
        modifier = modifier
            .background(container, RoundedCornerShape(Telly.radius.xs))
            .padding(horizontal = 6.dp, vertical = Telly.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(if (Telly.isTv) 16.dp else 14.dp))
        }
        Text(text = text, style = Telly.type.label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Filled star in the favourite colour, announced as "Favorite". Shape (star) + label carry the meaning. */
@Composable
fun FavoriteMark(modifier: Modifier = Modifier, size: Dp = if (Telly.isTv) 24.dp else 20.dp) {
    Icon(
        imageVector = TellyIcons.Star,
        contentDescription = stringResource(R.string.telly_favorite),
        tint = contentAwareAccent(Telly.colors.favorite),
        modifier = modifier.size(size),
    )
}

/**
 * Three equaliser bars marking the channel that is playing right now. Animated (one [Telly.motion] ambient cycle)
 * unless reduced motion is on, in which case the bars are static. Announced as "Now playing".
 *
 * On TV the bars step about six times a second instead of animating at display rate: a smooth loop redraws the whole
 * window every frame (measured: 519 frames in 10 s with no key pressed, docs/performance.md), which is expensive for
 * the weak GPUs of cheap TV boxes, and the stepped motion reads the same from the sofa.
 */
@Composable
fun NowPlayingIndicator(
    modifier: Modifier = Modifier,
    color: Color = contentAwareAccent(Telly.colors.accentBright),
    size: Dp = if (Telly.isTv) 22.dp else 18.dp,
) {
    val motion = Telly.motion
    val description = stringResource(R.string.telly_now_playing)
    val phase: State<Float> = if (motion.reduced) {
        remember { mutableFloatStateOf(-1f) }
    } else if (Telly.isTv) {
        steppedPhase(motion.ambient)
    } else {
        rememberInfiniteTransition(label = "nowPlaying").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(motion.ambient, easing = LinearEasing), RepeatMode.Restart),
            label = "nowPlayingPhase",
        )
    }
    Canvas(modifier.size(size).clearAndSetSemantics { contentDescription = description }) {
        val bars = 3
        val gap = this.size.width * 0.14f
        val barW = (this.size.width - gap * (bars - 1)) / bars
        val p = phase.value
        for (i in 0 until bars) {
            val fraction = if (p < 0f) {
                StaticBarHeights[i]
            } else {
                0.28f + 0.72f * abs(sin((p + BarPhaseOffsets[i]) * PI.toFloat()))
            }
            val h = this.size.height * fraction
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barW + gap), this.size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
    }
}

/** A 0..1 phase that advances in [TV_STEP_MILLIS] steps; only the step changes cause a redraw. */
@Composable
private fun steppedPhase(periodMillis: Int): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(periodMillis) {
        val steps = (periodMillis / TV_STEP_MILLIS).toInt().coerceAtLeast(1)
        var step = 0
        while (true) {
            // Honours the infinite-animation policy (tests, accessibility) exactly like rememberInfiniteTransition.
            withInfiniteAnimationFrameNanos { }
            phase.floatValue = step.toFloat() / steps
            step = (step + 1) % steps
            delay(TV_STEP_MILLIS)
        }
    }
    return phase
}

private const val TV_STEP_MILLIS = 166L

private val StaticBarHeights = floatArrayOf(0.55f, 1f, 0.75f)
private val BarPhaseOffsets = floatArrayOf(0f, 0.35f, 0.7f)

/**
 * Channel number in tabular digits, with a minimum width so numbers line up in lists. Digits are always Latin so
 * they match the remote's number keys. Announced as "Channel N".
 */
@Composable
fun ChannelNumberBadge(number: Int, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    val description = stringResource(R.string.telly_cd_channel_number, number)
    Text(
        text = number.toString(),
        style = Telly.type.number,
        color = if (emphasized) LocalContentColor.current else secondaryContentColor(),
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
            .clearAndSetSemantics { contentDescription = description }
            .widthIn(min = if (Telly.isTv) 48.dp else 36.dp),
    )
}

/**
 * Progress of the current program (0..1). Track + fill with rounded ends; announced as "N percent watched".
 * Only show it when real guide data exists.
 */
@Composable
fun ProgramProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = contentAwareAccent(Telly.colors.accent),
    trackColor: Color = LocalContentColor.current.copy(alpha = 0.22f),
    height: Dp = if (Telly.isTv) 6.dp else 4.dp,
) {
    val value = progress.coerceIn(0f, 1f)
    val percent = (value * 100).roundToInt()
    val description = pluralStringResource(R.plurals.telly_cd_program_progress, percent, percent)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .clearAndSetSemantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
            },
    ) {
        val r = CornerRadius(this.size.height / 2f)
        drawRoundRect(color = trackColor, cornerRadius = r)
        if (value > 0f) {
            val w = (this.size.width * value).coerceAtLeast(this.size.height)
            drawRoundRect(color = color, size = Size(w, this.size.height), cornerRadius = r)
        }
    }
}
