package com.riyadm.tellybari.feature.tv.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.FavoriteMark
import com.riyadm.tellybari.core.designsystem.component.NowPlayingIndicator
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyTvSurface
import com.riyadm.tellybari.core.designsystem.component.contentAwareAccent
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel

/**
 * One channel in a TV list (sidebar, search results, browse lists): number, logo, name, what is on now, favourite
 * star and the now-playing bars. Narrower than [com.riyadm.tellybari.core.designsystem.component.TellyListItem] so it
 * fits a 30 % sidebar. Focus (ring + scale + lift), favourite (star) and playing (bars + "Now playing") never rely on
 * colour alone.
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
) {
    val spacing = Telly.spacing
    TellyTvSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        variant = TellyFocusVariant.Row,
        interactionSource = interactionSource,
    ) {
        val gap = if (dense) spacing.sm else spacing.md
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (compact) 56.dp else 64.dp)
                .padding(horizontal = gap, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            if (dense) DenseNumber(channel.number, emphasized = isPlaying) else ChannelNumberBadge(number = channel.number, emphasized = isPlaying)
            ChannelLogo(url = channel.logoUrl, name = channel.name, size = if (compact || dense) 40.dp else 44.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    style = Telly.type.rowTitle,
                    color = LocalContentColor.current,
                    // In a narrow list a long name may use two lines rather than be cut short.
                    maxLines = if (dense && nowTitle == null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (nowTitle != null) {
                    Text(
                        text = nowTitle,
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

/** Channel number for narrow rows: same tabular style as [ChannelNumberBadge], narrower minimum width. */
@Composable
private fun DenseNumber(number: Int, emphasized: Boolean) {
    val description = stringResource(com.riyadm.tellybari.core.designsystem.R.string.telly_cd_channel_number, number)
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
