package com.riyadm.tellybari.feature.tv.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.FavoriteMark
import com.riyadm.tellybari.core.designsystem.component.NowPlayingIndicator
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyTvSurface
import com.riyadm.tellybari.core.designsystem.component.contentAwareAccent
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.ui.text.latinStringResource

/**
 * One channel in a TV list (sidebar, search results, browse lists): number, logo, name, what is on now, favourite
 * star and the now-playing bars. Narrower than [com.riyadm.tellybari.core.designsystem.component.TellyListItem] so it
 * fits a 30 % sidebar. Focus (ring + scale + lift), favourite (star) and playing (bars + "Now playing") never rely on
 * colour alone.
 *
 * [notWorking] dims the row and writes "Not working right now" with a warning icon (never colour alone).
 * [uniformHeight] gives every row the height of a two-line row, so a list never jumps between row sizes. A name that
 * does not fit on one line takes two (in dense rows the "now playing" line then gives way: the name matters more);
 * only a name too long even for two lines is shortened, and it scrolls (marquee) while focused.
 */
@Composable
fun TvChannelRow(
    channel: Channel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    nowTitle: String? = null,
    isPlaying: Boolean = false,
    compact: Boolean = false,
    dense: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    trailing: (@Composable () -> Unit)? = null,
    notWorking: Boolean = false,
    uniformHeight: Boolean = false,
    /** A list's common width for the number, so names line up whatever the number's length (Search results). */
    numberWidth: Dp? = null,
) {
    val spacing = Telly.spacing
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val reduced = Telly.motion.reduced
    val density = LocalDensity.current
    // Tall enough for a two-line name or a name plus one caption line, whichever is taller (Simple Mode, large text).
    val twoLineHeight = with(density) {
        maxOf(Telly.type.rowTitle.lineHeight.toDp() * 2, Telly.type.rowTitle.lineHeight.toDp() + Telly.type.caption.lineHeight.toDp())
    } + spacing.xs * 2 + 4.dp
    val minHeight = if (compact) 56.dp else 64.dp
    TellyTvSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        variant = TellyFocusVariant.Row,
        interactionSource = source,
    ) {
        val gap = if (dense) spacing.sm else spacing.md
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (uniformHeight) Modifier.height(maxOf(minHeight, twoLineHeight)) else Modifier.heightIn(min = minHeight))
                .padding(horizontal = gap, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            val dim = if (notWorking && !focused) Modifier.alpha(NOT_WORKING_ALPHA) else Modifier
            val numberModifier = if (numberWidth != null) Modifier.widthIn(min = numberWidth) else Modifier
            if (dense) {
                DenseNumber(channel.number, emphasized = isPlaying)
            } else {
                ChannelNumberBadge(number = channel.number, emphasized = isPlaying, modifier = numberModifier)
            }
            ChannelLogo(url = channel.logoUrl, name = channel.name, size = if (compact || dense) 40.dp else 44.dp, modifier = dim)
            Column(Modifier.weight(1f)) {
                // A name that does not fit on one line gets a second one (in a dense row, instead of what is on now;
                // "Not working right now" always stays). Simple Mode's larger type made "NBC Sports N…" common.
                var nameOverflows by remember(channel.name) { mutableStateOf(false) }
                val nowLine = nowTitle?.takeUnless { dense && nameOverflows }
                val secondLine = notWorking || nowLine != null
                val nameLines = when {
                    dense -> if (secondLine) 1 else 2 // fixed-height rows: two lines of text in all
                    else -> if (nameOverflows) 2 else 1 // rows that may grow
                }
                val scroll = focused && !reduced && nameLines == 1
                Text(
                    text = channel.name,
                    style = Telly.type.rowTitle,
                    color = LocalContentColor.current,
                    maxLines = nameLines,
                    overflow = if (scroll) TextOverflow.Clip else TextOverflow.Ellipsis,
                    softWrap = !scroll,
                    onTextLayout = { if (nameLines == 1 && it.hasVisualOverflow) nameOverflows = true },
                    modifier = dim.then(if (scroll) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 900) else Modifier),
                )
                if (notWorking) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Icon(TellyIcons.Warning, contentDescription = null, tint = LocalContentColor.current, modifier = Modifier.size(16.dp))
                        Text(
                            text = stringResource(com.riyadm.tellybari.core.ui.R.string.channel_not_working_now),
                            style = Telly.type.caption,
                            color = secondaryContentColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (nowLine != null) {
                    Text(
                        text = nowLine,
                        style = Telly.type.caption,
                        color = secondaryContentColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (channel.isFavorite) FavoriteMark()
            if (isPlaying) NowPlayingIndicator(color = contentAwareAccent(Telly.colors.accentBright), size = if (dense) 18.dp else 22.dp)
            trailing?.invoke()
        }
    }
}

private const val NOT_WORKING_ALPHA = 0.55f

/** Channel number for narrow rows: same tabular style as [ChannelNumberBadge], narrower minimum width. */
@Composable
private fun DenseNumber(number: Int, emphasized: Boolean) {
    val description = latinStringResource(com.riyadm.tellybari.core.designsystem.R.string.telly_cd_channel_number, number)
    Text(
        text = number.toString(),
        style = Telly.type.number,
        color = if (emphasized) LocalContentColor.current else secondaryContentColor(),
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier
            .clearAndSetSemantics { contentDescription = description }
            .widthIn(min = 40.dp),
    )
}
