package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.theme.Telly

enum class TellyButtonStyle {
    /** The one main action of a screen or dialog (e.g. "Try again"). */
    Primary,

    /** Alternative actions (e.g. "Choose another channel"). */
    Secondary,

    /** Low-emphasis actions; text only at rest. */
    Quiet,
}

enum class TellyButtonSize {
    /** 48 dp tall. */
    Regular,

    /** 64 dp on TV / 56 dp on phones, larger text. Use for primary actions in Simple Mode and error panels. */
    Large,
}

/**
 * Pill button for TV and touch. On TV it is a [TellyTvSurface] (ring + scale + lift on focus, OK and long-press);
 * on touch it is a [TellyMobileSurface] (ripple, >= 48 dp target).
 */
@Composable
fun TellyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TellyButtonStyle = TellyButtonStyle.Primary,
    size: TellyButtonSize = if (Telly.simpleMode) TellyButtonSize.Large else TellyButtonSize.Regular,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val tv = Telly.isTv
    val large = size == TellyButtonSize.Large
    val height: Dp = when {
        large && tv -> 64.dp
        large -> 56.dp
        else -> 48.dp
    }
    val textStyle = if (large) Telly.type.title else Telly.type.bodyStrong
    val iconSize = if (large) 28.dp else 22.dp
    // On TV, high contrast draws the focused button near-white: a primary button filled in the accent at rest then also
    // looked selected, so two buttons seemed chosen at once. There an unfocused primary button is outlined instead (TV
    // review 5 L). Touch screens have no focus, so their primary buttons stay filled.
    val outlinedAtRest = tv && style == TellyButtonStyle.Primary && Telly.colors.isHighContrast && enabled
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val colors = when (style) {
        TellyButtonStyle.Primary -> if (outlinedAtRest) TellySurfaceDefaults.outlinedPrimaryButtonColors() else TellySurfaceDefaults.primaryButtonColors()
        TellyButtonStyle.Secondary -> TellySurfaceDefaults.secondaryButtonColors()
        TellyButtonStyle.Quiet -> TellySurfaceDefaults.quietButtonColors()
    }
    val outline = if (outlinedAtRest && !focused) Modifier.border(OUTLINE_WIDTH, Telly.colors.accentBright, CircleShape) else Modifier
    TellySurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        enabled = enabled,
        variant = TellyFocusVariant.Button,
        shape = CircleShape,
        colors = colors,
        interactionSource = source,
    ) {
        // Size the content, not the surface: tv-material's Surface does not pass minimum constraints to content.
        Row(
            modifier = Modifier
                .then(outline)
                .defaultMinSize(minWidth = height * 2)
                .height(height)
                .padding(horizontal = if (large) Telly.spacing.xxl else Telly.spacing.xl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm, Alignment.CenterHorizontally),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize))
            }
            Text(text = text, style = textStyle, color = LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val OUTLINE_WIDTH = 2.dp

/**
 * Circular icon-only button (player controls, toolbars). [contentDescription] is mandatory: icons are never the
 * only carrier of meaning for assistive technology.
 *
 * @param selected for toggles (e.g. subtitles on/off): exposes the state and uses the selected colours.
 */
@Composable
fun TellyIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    enabled: Boolean = true,
    size: Dp = if (Telly.isTv) 56.dp else 48.dp,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    TellySurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        enabled = enabled,
        selected = selected,
        variant = TellyFocusVariant.Button,
        shape = CircleShape,
        colors = TellySurfaceDefaults.secondaryButtonColors(),
        interactionSource = interactionSource,
    ) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(size * 0.45f))
        }
    }
}
