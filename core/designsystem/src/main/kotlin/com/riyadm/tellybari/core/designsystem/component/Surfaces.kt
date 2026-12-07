package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceScale
import androidx.tv.material3.Glow
import com.riyadm.tellybari.core.designsystem.theme.Telly
import androidx.tv.material3.Surface as TvSurface

/**
 * Container/content colours of an interactive surface in each state. Precedence: focused > selected > rest.
 * Selection is never shown by colour alone: components also show a check mark or selection bar.
 */
@Immutable
data class TellySurfaceColors(
    val container: Color,
    val content: Color,
    val focusedContainer: Color,
    val focusedContent: Color,
    val selectedContainer: Color,
    val selectedContent: Color,
    val disabledContainer: Color,
    val disabledContent: Color,
) {
    internal fun container(enabled: Boolean, focused: Boolean, selected: Boolean): Color = when {
        focused -> focusedContainer
        !enabled -> disabledContainer
        selected -> selectedContainer
        else -> container
    }

    internal fun content(enabled: Boolean, focused: Boolean, selected: Boolean): Color = when {
        !enabled -> disabledContent
        focused -> focusedContent
        selected -> selectedContent
        else -> content
    }
}

object TellySurfaceDefaults {
    /** Transparent at rest so rows sit directly on panels; lifted when focused. */
    @Composable
    fun rowColors(): TellySurfaceColors {
        val c = Telly.colors
        return TellySurfaceColors(
            container = Color.Transparent,
            content = c.textPrimary,
            focusedContainer = c.surfaceFocused,
            focusedContent = c.onSurfaceFocused,
            selectedContainer = c.selected,
            selectedContent = c.onSelected,
            disabledContainer = Color.Transparent,
            disabledContent = c.textTertiary,
        )
    }

    @Composable
    fun cardColors(): TellySurfaceColors {
        val c = Telly.colors
        return TellySurfaceColors(
            container = c.surfaceRaised,
            content = c.textPrimary,
            focusedContainer = c.surfaceFocused,
            focusedContent = c.onSurfaceFocused,
            selectedContainer = c.selected,
            selectedContent = c.onSelected,
            disabledContainer = c.surface,
            disabledContent = c.textTertiary,
        )
    }

    @Composable
    fun chipColors(): TellySurfaceColors = cardColors()

    @Composable
    fun primaryButtonColors(): TellySurfaceColors {
        val c = Telly.colors
        return TellySurfaceColors(
            container = c.accent,
            content = c.onAccent,
            focusedContainer = c.accentBright,
            focusedContent = c.onAccent,
            selectedContainer = c.accent,
            selectedContent = c.onAccent,
            disabledContainer = c.surfaceRaised,
            disabledContent = c.textTertiary,
        )
    }

    /**
     * A primary button on TV: at rest it looks like any other button (quiet fill, plain text) and only while focused does
     * it take the accent fill — so the focused button is the only one that stands out (review 5 re-check: an outlined or
     * filled accent button at rest still looked chosen next to the focused one).
     */
    @Composable
    fun outlinedPrimaryButtonColors(): TellySurfaceColors {
        val c = Telly.colors
        return primaryButtonColors().copy(container = c.surfaceHigh, content = c.textPrimary, selectedContainer = c.surfaceHigh)
    }

    @Composable
    fun secondaryButtonColors(): TellySurfaceColors {
        val c = Telly.colors
        return TellySurfaceColors(
            container = c.surfaceHigh,
            content = c.textPrimary,
            focusedContainer = c.surfaceFocused,
            focusedContent = c.onSurfaceFocused,
            selectedContainer = c.selected,
            selectedContent = c.onSelected,
            disabledContainer = c.surfaceRaised,
            disabledContent = c.textTertiary,
        )
    }

    @Composable
    fun quietButtonColors(): TellySurfaceColors {
        val c = Telly.colors
        return TellySurfaceColors(
            container = Color.Transparent,
            content = c.accentBright,
            focusedContainer = c.surfaceFocused,
            focusedContent = c.onSurfaceFocused,
            selectedContainer = c.selected,
            selectedContent = c.onSelected,
            disabledContainer = Color.Transparent,
            disabledContent = c.textTertiary,
        )
    }

    @Composable
    fun colors(variant: TellyFocusVariant): TellySurfaceColors = when (variant) {
        TellyFocusVariant.Row -> rowColors()
        TellyFocusVariant.Card -> cardColors()
        TellyFocusVariant.Chip -> chipColors()
        TellyFocusVariant.Button -> secondaryButtonColors()
    }

    @Composable
    fun shape(variant: TellyFocusVariant): Shape {
        val r = Telly.radius
        return when (variant) {
            TellyFocusVariant.Row -> RoundedCornerShape(r.md)
            TellyFocusVariant.Card -> RoundedCornerShape(r.lg)
            TellyFocusVariant.Chip, TellyFocusVariant.Button -> CircleShape
        }
    }
}

/**
 * The TV focus primitive: an `androidx.tv.material3` clickable Surface (D-pad focus, OK click, OK long-press,
 * accessibility semantics) dressed with the Telly focus treatment — outer ring with a dark gap, token-driven scale
 * and a lifted container colour. tv-material's own scale/border/glow are disabled because they ignore
 * [Telly.motion] (reduced motion).
 *
 * Disabled surfaces stay focusable so D-pad focus never disappears; they show the ring but do not scale or click.
 *
 * Size the **content**, not the surface (as tv-material's own Button does): tv-material's Surface does not pass
 * minimum constraints on to its content, so a `size()` on the surface leaves the content wrap-sized at the start.
 *
 * @param selected null for plain actions; true/false for selectable items (exposed to accessibility services).
 */
@Composable
fun TellyTvSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean? = null,
    variant: TellyFocusVariant = TellyFocusVariant.Row,
    shape: Shape = TellySurfaceDefaults.shape(variant),
    colors: TellySurfaceColors = TellySurfaceDefaults.colors(variant),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    // Focus is read from the focus system itself as well as from the interactions: a surface that takes focus in the very
    // frame it appears (a text field's row coming back after the keyboard closed) emits its focus interaction before
    // anything collects it, and was then focused without a ring (TV review 5, L1).
    var hasFocus by remember { mutableStateOf(false) }
    val interactionFocused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val indication = rememberTellyFocusIndication(
        focused = hasFocus || interactionFocused,
        variant = variant,
        enabled = enabled,
        scaleOnFocus = true,
        pressed = pressed,
    )
    val isSelected = selected == true
    val motion = Telly.motion
    val container by animateColorAsState(
        targetValue = colors.container(enabled, indication.focused, isSelected),
        animationSpec = tween(motion.duration(motion.fast)),
        label = "tellyTvSurfaceContainer",
    )
    val contentColor = colors.content(enabled, indication.focused, isSelected)
    val semanticsModifier = if (selected != null) Modifier.semantics { this.selected = selected } else Modifier
    TvSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.onFocusChanged { hasFocus = it.isFocused }.tellyFocusIndicator(indication, shape).then(semanticsModifier),
        enabled = enabled,
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            contentColor = contentColor,
            focusedContainerColor = container,
            focusedContentColor = contentColor,
            pressedContainerColor = container,
            pressedContentColor = contentColor,
            disabledContainerColor = container,
            disabledContentColor = contentColor,
        ),
        scale = ClickableSurfaceScale.None,
        border = ClickableSurfaceDefaults.border(border = Border.None),
        glow = ClickableSurfaceDefaults.glow(glow = Glow.None),
        interactionSource = interactions,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

/**
 * The touch counterpart of [TellyTvSurface]: Material 3 ripple, click + long-press (with haptics), and the same
 * colours. Keyboard/D-pad focus (Chromebooks, phones with keyboards) shows the Telly ring without scaling.
 * Callers are responsible for a 48 dp minimum size (row/button components already enforce it).
 */
@Composable
fun TellyMobileSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean? = null,
    variant: TellyFocusVariant = TellyFocusVariant.Row,
    shape: Shape = TellySurfaceDefaults.shape(variant),
    colors: TellySurfaceColors = TellySurfaceDefaults.colors(variant),
    interactionSource: MutableInteractionSource? = null,
    role: Role = Role.Button,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val indication = rememberTellyFocusIndication(interactions, variant, enabled, scaleOnFocus = false)
    val isSelected = selected == true
    val container = colors.container(enabled, indication.focused, isSelected)
    val contentColor = colors.content(enabled, indication.focused, isSelected)
    val semanticsModifier = if (selected != null) Modifier.semantics { this.selected = selected } else Modifier
    Box(
        modifier = modifier
            .tellyFocusIndicator(indication, shape)
            .then(semanticsModifier)
            .clip(shape)
            .background(container, shape)
            .combinedClickable(
                interactionSource = interactions,
                indication = ripple(color = contentColor),
                enabled = enabled,
                role = role,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

/** [TellyTvSurface] on TV, [TellyMobileSurface] elsewhere. */
@Composable
fun TellySurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean? = null,
    variant: TellyFocusVariant = TellyFocusVariant.Row,
    shape: Shape = TellySurfaceDefaults.shape(variant),
    colors: TellySurfaceColors = TellySurfaceDefaults.colors(variant),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    if (Telly.isTv) {
        TellyTvSurface(onClick, modifier, onLongClick, enabled, selected, variant, shape, colors, interactionSource, content)
    } else {
        TellyMobileSurface(
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            enabled = enabled,
            selected = selected,
            variant = variant,
            shape = shape,
            colors = colors,
            interactionSource = interactionSource,
            content = content,
        )
    }
}
