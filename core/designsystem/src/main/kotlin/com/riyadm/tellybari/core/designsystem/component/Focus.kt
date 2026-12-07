package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * Which focus treatment an element gets. Every variant gets the same ring; they differ in how much they scale
 * (see [com.riyadm.tellybari.core.designsystem.theme.TellyFocus]).
 */
enum class TellyFocusVariant {
    /** Wide list rows (channel list, settings): subtle scale. */
    Row,

    /** Cards and tiles: larger scale. */
    Card,

    /** Filter chips (card scale: chips are wide, so the small-control scale would crowd neighbours). */
    Chip,

    /** Buttons and icon buttons. */
    Button,
}

/**
 * Animated focus visuals of one element: scale, ring visibility and ring style. Create with
 * [rememberTellyFocusIndication] and apply with [tellyFocusIndicator]. Animated values are read in the layer/draw
 * phase only, so focus animations never recompose the element.
 */
@Stable
class TellyFocusIndication internal constructor(
    /** True while the element has focus (D-pad / keyboard). */
    val focused: Boolean,
    private val scaleState: State<Float>,
    private val ringState: State<Float>,
    internal val ringColor: Color,
    internal val gapColor: Color,
    internal val ringWidth: Dp,
    internal val ringGap: Dp,
) {
    internal val scale: Float get() = scaleState.value
    internal val ringAlpha: Float get() = ringState.value
}

/**
 * Focus visuals for an element whose focus/press state is reported through [interactionSource].
 *
 * @param scaleOnFocus TV scales focused items; touch devices only show the ring (keyboard / D-pad users).
 * @param enabled disabled items stay focusable on TV (focus is never lost) and show the ring, but do not scale.
 */
@Composable
fun rememberTellyFocusIndication(
    interactionSource: InteractionSource,
    variant: TellyFocusVariant,
    enabled: Boolean = true,
    scaleOnFocus: Boolean = Telly.isTv,
): TellyFocusIndication {
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    return rememberTellyFocusIndication(focused = focused, variant = variant, enabled = enabled, scaleOnFocus = scaleOnFocus, pressed = pressed)
}

/**
 * Focus visuals driven by a plain [focused] flag, for an element that draws focus for something else (e.g. the guide's
 * cursor cell inside one focusable grid). Unlike emitting interactions into a source, the ring is right on the very
 * first frame the element appears focused.
 */
@Composable
fun rememberTellyFocusIndication(
    focused: Boolean,
    variant: TellyFocusVariant,
    enabled: Boolean = true,
    scaleOnFocus: Boolean = Telly.isTv,
    pressed: Boolean = false,
): TellyFocusIndication {
    val tokens = Telly.focus
    val motion = Telly.motion
    val colors = Telly.colors
    val focusedScale = when {
        !scaleOnFocus || !enabled -> 1f
        variant == TellyFocusVariant.Row -> tokens.scale
        variant == TellyFocusVariant.Card || variant == TellyFocusVariant.Chip -> tokens.scaleLarge
        else -> tokens.scaleSmall
    }
    // Pressing OK pushes the element back towards its resting size: visible confirmation of the press.
    val targetScale = when {
        !focused -> 1f
        pressed -> 1f + (focusedScale - 1f) * 0.4f
        else -> focusedScale
    }
    val scale = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(motion.duration(motion.fast), easing = motion.standard),
        label = "tellyFocusScale",
    )
    val ring = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(motion.duration(motion.fast), easing = motion.standard),
        label = "tellyFocusRing",
    )
    return TellyFocusIndication(
        focused = focused,
        scaleState = scale,
        ringState = ring,
        ringColor = colors.focus,
        gapColor = colors.focusInner,
        ringWidth = tokens.ringWidth,
        ringGap = tokens.ringGap,
    )
}

/**
 * Draws the Telly focus treatment for [indication]: an outer ring separated from the element by a dark gap (so it
 * reads over any background, including bright video), scaling together with the element, and raised z-order so a
 * focused item is drawn above its neighbours.
 *
 * Apply it as the outermost modifier of the focusable element (before clipping/background). The ring is drawn
 * outside the element's bounds: give scrolling containers [com.riyadm.tellybari.core.designsystem.theme.TellySpacing
 * .listFocusPadding] so it is not clipped.
 */
fun Modifier.tellyFocusIndicator(indication: TellyFocusIndication, shape: Shape): Modifier =
    this
        .zIndex(if (indication.focused) 1f else 0f)
        .graphicsLayer {
            val s = indication.scale
            scaleX = s
            scaleY = s
        }
        .drawWithCache {
            val ringPx = indication.ringWidth.toPx()
            val gapPx = indication.ringGap.toPx()
            val ringOutline = shape.expandedOutline(size, layoutDirection, this, gapPx + ringPx / 2f)
            val gapOutline = shape.expandedOutline(size, layoutDirection, this, gapPx / 2f)
            val ringStroke = Stroke(width = ringPx)
            val gapStroke = Stroke(width = gapPx)
            onDrawBehind {
                val alpha = indication.ringAlpha
                if (alpha > 0f) {
                    drawOutline(gapOutline, indication.gapColor, alpha = alpha, style = gapStroke)
                    drawOutline(ringOutline, indication.ringColor, alpha = alpha, style = ringStroke)
                }
            }
        }

/**
 * Outline of this shape grown by [by] px on every side. Rounded corners grow by the same amount, so the ring stays
 * concentric with the element.
 */
internal fun Shape.expandedOutline(size: Size, layoutDirection: LayoutDirection, density: Density, by: Float): Outline {
    val rect = Rect(-by, -by, size.width + by, size.height + by)
    if (this is RoundedCornerShape) {
        val ltr = layoutDirection == LayoutDirection.Ltr
        val start = topStart.toPx(size, density)
        val end = topEnd.toPx(size, density)
        val bottomEndPx = bottomEnd.toPx(size, density)
        val bottomStartPx = bottomStart.toPx(size, density)
        val tl = (if (ltr) start else end) + by
        val tr = (if (ltr) end else start) + by
        val br = (if (ltr) bottomEndPx else bottomStartPx) + by
        val bl = (if (ltr) bottomStartPx else bottomEndPx) + by
        return Outline.Rounded(
            RoundRect(
                rect = rect,
                topLeft = CornerRadius(tl),
                topRight = CornerRadius(tr),
                bottomRight = CornerRadius(br),
                bottomLeft = CornerRadius(bl),
            ),
        )
    }
    return when (val o = createOutline(Size(size.width + 2 * by, size.height + 2 * by), layoutDirection, density)) {
        is Outline.Rectangle -> Outline.Rectangle(o.rect.translate(-by, -by))
        is Outline.Rounded -> Outline.Rounded(o.roundRect.translate(Offset(-by, -by)))
        is Outline.Generic -> Outline.Generic(Path().apply { addPath(o.path, Offset(-by, -by)) })
    }
}
