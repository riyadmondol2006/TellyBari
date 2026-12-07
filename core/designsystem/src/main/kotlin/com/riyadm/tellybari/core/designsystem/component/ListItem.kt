package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * A list row for TV and touch: channel lists, settings, pickers.
 *
 * State cues, all distinguishable without colour:
 * - **Focused** (TV/keyboard): outer ring + scale + lifted surface.
 * - **Selected** ([selected] = true): leading selection bar + trailing check mark + selected container.
 * - **Now playing** ([nowPlaying]): animated equaliser bars (static under reduced motion), announced as
 *   "Now playing".
 *
 * @param leading e.g. [ChannelNumberBadge] and/or [ChannelLogo].
 * @param trailing e.g. [FavoriteMark], [LiveBadge], a value text or a chevron.
 * @param selected null for rows that are not selectable.
 */
@Composable
fun TellyListItem(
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
    interactionSource: MutableInteractionSource? = null,
    /** Lines the supporting text may use before it is cut (settings summaries wrap instead of being truncated). */
    supportingMaxLines: Int = 1,
    /** Lines the headline may use; above 1 a long headline wraps instead of scrolling when focused. */
    headlineMaxLines: Int = 1,
) {
    val tv = Telly.isTv
    val spacing = Telly.spacing
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // A long name on the focused TV row must still be readable: scroll it (or wrap it under reduced motion).
    val revealHeadline = tv && focused
    val reduced = Telly.motion.reduced
    val scrollHeadline = revealHeadline && !reduced && headlineMaxLines == 1
    TellySurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        selected = selected,
        variant = TellyFocusVariant.Row,
        interactionSource = source,
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (tv) 64.dp else 56.dp)
                    .padding(start = spacing.lg, end = spacing.lg, top = spacing.sm, bottom = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (tv) spacing.lg else spacing.md),
            ) {
                leading?.invoke(this)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = headline,
                        style = Telly.type.rowTitle,
                        color = LocalContentColor.current,
                        maxLines = maxOf(headlineMaxLines, if (revealHeadline && reduced) 3 else 1),
                        overflow = if (scrollHeadline) TextOverflow.Clip else TextOverflow.Ellipsis,
                        modifier = if (scrollHeadline) {
                            Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 900)
                        } else {
                            Modifier
                        },
                    )
                    if (supporting != null) {
                        Text(
                            text = supporting,
                            style = Telly.type.caption,
                            color = secondaryContentColor(),
                            maxLines = supportingMaxLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (nowPlaying) {
                    NowPlayingIndicator(color = contentAwareAccent(Telly.colors.accentBright))
                }
                trailing?.invoke(this)
                if (selected == true) {
                    // Decorative: the row already exposes `selected` to accessibility services.
                    Icon(
                        imageVector = TellyIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(if (tv) 24.dp else 22.dp),
                    )
                }
            }
            if (selected == true) {
                SelectionBar(Modifier.align(Alignment.CenterStart))
            }
        }
    }
}

/** Short vertical pill at the leading edge of a selected row. */
@Composable
private fun SelectionBar(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(start = 5.dp)
            .width(4.dp)
            .height(if (Telly.isTv) 28.dp else 24.dp)
            .background(contentAwareAccent(Telly.colors.accentBright), CircleShape),
    )
}

/**
 * A focusable card (tiles in grids/rails). Larger focus scale than rows. Content colour is provided through
 * [LocalContentColor].
 */
@Composable
fun TellyCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean? = null,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    TellySurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        enabled = enabled,
        selected = selected,
        variant = TellyFocusVariant.Card,
        interactionSource = interactionSource,
    ) {
        Column(content = content)
    }
}

/** Secondary text colour that follows the current surface (also correct on inverted high-contrast focus). */
@Composable
@ReadOnlyComposable
fun secondaryContentColor(): Color = LocalContentColor.current.copy(alpha = 0.74f)

/**
 * [accent] normally; the current content colour when the surface behind is light (e.g. a focused row in high
 * contrast mode, where accents would disappear against the near-white surface).
 */
@Composable
@ReadOnlyComposable
fun contentAwareAccent(accent: Color): Color {
    val content = LocalContentColor.current
    return if (content.luminance() < 0.4f) content else accent
}
