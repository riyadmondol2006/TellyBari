package com.riyadm.tellybari.feature.mobile.common

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyadm.tellybari.core.designsystem.component.NowPlayingIndicator
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyMobileSurface
import com.riyadm.tellybari.core.designsystem.component.TellySurfaceDefaults
import com.riyadm.tellybari.core.designsystem.component.contentAwareAccent
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * Effective text scale of the phone UI: the system font scale times the app's own text size (Large / Extra large,
 * Simple Mode). 1.0 = default. Layouts use it to grow fixed-size areas (rows, tiles, columns) with the text.
 */
@Composable
fun textScale(): Float = LocalDensity.current.fontScale * (Telly.type.body.fontSize.value / BODY_SP)

/** The phone body size at the default text size (Type.kt, mobile scale). */
private const val BODY_SP = 15f

/** True when text is large enough that dense layouts (the guide grid) should switch to simpler ones. */
@Composable
fun isLargeText(): Boolean = textScale() >= 1.3f

/**
 * Phone button with the [com.riyadm.tellybari.core.designsystem.component.TellyButton] look, but it grows with the
 * text: minimum height instead of a fixed one and up to two lines, so large system fonts never clip the label.
 * [trailingIcon] puts the icon after the text (e.g. "Next ▶").
 */
@Composable
fun MobileButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TellyButtonStyle = TellyButtonStyle.Primary,
    size: TellyButtonSize = if (Telly.simpleMode) TellyButtonSize.Large else TellyButtonSize.Regular,
    icon: ImageVector? = null,
    trailingIcon: Boolean = false,
    enabled: Boolean = true,
    contentDescription: String? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val large = size == TellyButtonSize.Large
    val minHeight: Dp = if (large) 56.dp else 48.dp
    val textStyle = mobileButtonTextStyle(large)
    val iconSize = mobileButtonIconSize(large)
    val colors = when (style) {
        TellyButtonStyle.Primary -> TellySurfaceDefaults.primaryButtonColors()
        TellyButtonStyle.Secondary -> TellySurfaceDefaults.secondaryButtonColors()
        TellyButtonStyle.Quiet -> TellySurfaceDefaults.quietButtonColors()
    }
    val a11y = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    TellyMobileSurface(
        onClick = onClick,
        modifier = modifier.then(a11y),
        enabled = enabled,
        variant = TellyFocusVariant.Button,
        shape = if (textScale() >= 1.3f) androidx.compose.foundation.shape.RoundedCornerShape(Telly.radius.xl) else CircleShape,
        colors = colors,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minWidth = minHeight * 2, minHeight = minHeight)
                .padding(horizontal = mobileButtonPadding(large), vertical = Telly.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm, Alignment.CenterHorizontally),
        ) {
            if (icon != null && !trailingIcon) Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize))
            // A one-word label stays on one line and shrinks a little rather than breaking inside the word
            // ("Previo-us"); longer labels wrap onto a second line.
            val oneWord = text.trim().none { it.isWhitespace() }
            Text(
                text = text,
                style = textStyle,
                color = LocalContentColor.current,
                maxLines = if (oneWord) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = textStyle.fontSize * MIN_AUTO_SIZE,
                    maxFontSize = textStyle.fontSize,
                    stepSize = 1.sp,
                ),
                modifier = Modifier.weight(1f, fill = false),
            )
            if (icon != null && trailingIcon) Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize))
        }
    }
}

@Composable
private fun mobileButtonTextStyle(large: Boolean): TextStyle = if (large) Telly.type.title else Telly.type.bodyStrong

private fun mobileButtonIconSize(large: Boolean): Dp = if (large) 28.dp else 22.dp

@Composable
private fun mobileButtonPadding(large: Boolean): Dp = when {
    textScale() >= 1.3f -> Telly.spacing.md
    large -> Telly.spacing.xl
    else -> Telly.spacing.lg
}

/**
 * True when the one-word label [text] fits on one line in a [MobileButton] [width] wide at the smallest size the
 * button may shrink it to, with or without an icon. Lets callers choose a layout (side by side, without icons,
 * stacked) instead of cutting a word.
 */
@Composable
fun mobileButtonLabelFits(text: String, width: Dp, size: TellyButtonSize, withIcon: Boolean): Boolean {
    val large = size == TellyButtonSize.Large
    val style = mobileButtonTextStyle(large)
    val reserved = mobileButtonPadding(large) * 2 + if (withIcon) mobileButtonIconSize(large) + Telly.spacing.sm else 0.dp
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textWidth = remember(text, style, density) {
        measurer.measure(text, style.copy(fontSize = style.fontSize * MIN_AUTO_SIZE), maxLines = 1, softWrap = false).size.width
    }
    return with(density) { textWidth.toDp() } <= width - reserved
}

/**
 * Phone list row with the [com.riyadm.tellybari.core.designsystem.component.TellyListItem] look (selection bar +
 * check, now-playing bars), but its text wraps: headline up to [headlineMaxLines], supporting text up to
 * [supportingMaxLines] lines, so settings explanations and long channel names are never cut to one line.
 * [headlineStyle], [supportingStyle] and [minHeight] are larger for channel rows in Simple Mode.
 *
 * @param dimmed shows the row content at reduced emphasis (a failed channel); the caller adds a text label too.
 */
@Composable
fun MobileListItem(
    headline: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    selected: Boolean? = null,
    nowPlaying: Boolean = false,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    headlineMaxLines: Int = 2,
    // Large text wraps explanations onto more lines ("Needs the PIN…" must not be cut).
    supportingMaxLines: Int = if (textScale() >= 1.3f) 6 else 3,
    dimmed: Boolean = false,
    supportingIcon: ImageVector? = null,
    meta: String? = null,
    metaIcon: ImageVector? = null,
    headlineStyle: TextStyle = Telly.type.rowTitle,
    supportingStyle: TextStyle = Telly.type.caption,
    minHeight: Dp = 56.dp,
) {
    val spacing = Telly.spacing
    TellyMobileSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        selected = selected,
        variant = TellyFocusVariant.Row,
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .padding(start = spacing.lg, end = spacing.lg, top = spacing.sm, bottom = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                if (leading != null) {
                    Row(
                        Modifier.alpha(if (dimmed) DIMMED_ALPHA else 1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        content = leading,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = headline,
                        style = headlineStyle,
                        color = if (dimmed) secondaryContentColor() else LocalContentColor.current,
                        maxLines = headlineMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (supporting != null) {
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            if (supportingIcon != null) {
                                // Next to the first line, also when the label wraps.
                                val lineHeight = with(LocalDensity.current) { supportingStyle.lineHeight.toDp() }
                                Icon(
                                    supportingIcon,
                                    contentDescription = null,
                                    tint = secondaryContentColor(),
                                    modifier = Modifier
                                        .padding(top = (lineHeight - 16.dp).coerceAtLeast(0.dp) / 2)
                                        .size(16.dp),
                                )
                            }
                            Text(
                                text = supporting,
                                style = supportingStyle,
                                color = secondaryContentColor(),
                                maxLines = supportingMaxLines,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (meta != null) {
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            if (metaIcon != null) {
                                val lineHeight = with(LocalDensity.current) { Telly.type.caption.lineHeight.toDp() }
                                Icon(
                                    metaIcon,
                                    contentDescription = null,
                                    tint = LocalContentColor.current,
                                    modifier = Modifier
                                        .padding(top = (lineHeight - 16.dp).coerceAtLeast(0.dp) / 2)
                                        .size(16.dp),
                                )
                            }
                            Text(text = meta, style = Telly.type.caption, color = LocalContentColor.current)
                        }
                    }
                }
                if (nowPlaying) NowPlayingIndicator(color = contentAwareAccent(Telly.colors.accentBright))
                trailing?.invoke(this)
                if (selected == true) {
                    // Decorative: the row already exposes `selected` to accessibility services.
                    Icon(TellyIcons.Check, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            if (selected == true) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 5.dp)
                        .width(4.dp)
                        .height(24.dp)
                        .background(contentAwareAccent(Telly.colors.accentBright), CircleShape),
                )
            }
        }
    }
}

/**
 * Full error state for phones: icon, plain-language title and message, a large primary action and an optional
 * secondary one, stacked full width. Same look as the design system's ErrorPanel, but the buttons grow with the
 * text (large system fonts never clip their labels).
 */
@Composable
fun MobileErrorPanel(
    title: String,
    message: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = TellyIcons.Warning,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    val c = Telly.colors
    Column(
        modifier = modifier
            .widthIn(max = 480.dp)
            .padding(Telly.spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
    ) {
        Box(
            Modifier
                .size(72.dp)
                .background(c.surfaceRaised, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.warning, modifier = Modifier.size(36.dp))
        }
        Text(
            text = title,
            style = Telly.type.headline,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(text = message, style = Telly.type.body, color = c.textSecondary, textAlign = TextAlign.Center)
        MobileButton(
            text = primaryActionLabel,
            onClick = onPrimaryAction,
            size = TellyButtonSize.Large,
            modifier = Modifier
                .padding(top = Telly.spacing.md)
                .fillMaxWidth(),
        )
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            MobileButton(
                text = secondaryActionLabel,
                onClick = onSecondaryAction,
                style = TellyButtonStyle.Secondary,
                size = TellyButtonSize.Large,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Labels never shrink below this share of their size to fit (they wrap or ellipsize instead). */
private const val MIN_AUTO_SIZE = 0.7f

/** Alpha for a dimmed (not working right now) channel's logo and number. Always paired with a text label. */
const val DIMMED_ALPHA = 0.55f
