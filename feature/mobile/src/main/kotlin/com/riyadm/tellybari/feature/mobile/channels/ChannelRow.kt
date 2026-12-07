package com.riyadm.tellybari.feature.mobile.channels

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.contentAwareAccent
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.common.MobileListItem
import com.riyadm.tellybari.feature.mobile.common.textScale
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest

/**
 * The id of the channel whose playback just failed (provided by MobileApp from the playback state), so every list
 * can show it as not working without each screen observing playback.
 */
val LocalFailedChannelId = staticCompositionLocalOf<Long?> { null }

/**
 * One channel in a list: number, logo, name, what is on now (when the guide knows), a favorite star and the
 * now-playing bars for the tuned channel. Tap = watch, long-press = channel actions.
 *
 * A channel that is not working (it failed recently, or the tuned channel just failed) is dimmed and labelled
 * "Not working right now" with a warning icon (never colour alone) and never shows the now-playing bars.
 */
@Composable
fun ChannelRow(
    channel: Channel,
    nowProgram: Program?,
    playing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onToggleFavorite: (() -> Unit)? = null,
    showLogo: Boolean = true,
    trailingExtra: (@Composable RowScope.() -> Unit)? = null,
) {
    val notWorking = channel.isTemporarilyUnavailable || LocalFailedChannelId.current == channel.id
    val supporting = when {
        notWorking -> stringResource(UiR.string.channel_not_working_now)
        nowProgram != null -> nowProgram.title
        !channel.isInPlaylist -> stringResource(UiR.string.channel_not_in_playlist)
        else -> null
    }
    val actionsLabel = stringResource(R.string.mobile_channel_actions)
    val a11y = if (onLongClick != null) {
        Modifier.semantics {
            customActions = listOf(CustomAccessibilityAction(actionsLabel) { onLongClick(); true })
        }
    } else {
        Modifier
    }
    MobileListItem(
        headline = channel.name,
        supporting = supporting,
        supportingIcon = if (notWorking) TellyIcons.Warning else null,
        headlineMaxLines = if (textScale() >= 1.6f) 3 else 2,
        supportingMaxLines = 2,
        dimmed = notWorking,
        onClick = onClick,
        onLongClick = onLongClick,
        nowPlaying = playing && !notWorking,
        modifier = modifier.then(a11y),
        leading = {
            ChannelNumberBadge(channel.number)
            if (showLogo) ChannelLogo(url = channel.logoUrl, name = channel.name, size = 44.dp)
        },
        trailing = {
            if (onToggleFavorite != null) FavoriteToggle(channel.isFavorite, onToggleFavorite)
            trailingExtra?.invoke(this)
        },
    )
}

/** 48 dp star toggle: filled amber star = favorite, outline = not. Announced as add/remove. */
@Composable
fun FavoriteToggle(isFavorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (isFavorite) UiR.string.action_remove_favorite else UiR.string.action_add_favorite)
    val state = if (isFavorite) stringResource(com.riyadm.tellybari.core.designsystem.R.string.telly_favorite) else ""
    IconButton(
        onClick = onToggle,
        modifier = modifier
            .size(48.dp)
            .semantics { stateDescription = state },
    ) {
        Icon(
            imageVector = if (isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
            contentDescription = label,
            tint = if (isFavorite) contentAwareAccent(Telly.colors.favorite) else secondaryContentColor(),
            modifier = Modifier.size(24.dp),
        )
    }
}

/** A trailing row of small controls inside a [ChannelRow]. */
@Composable
fun RowControls(content: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, content = content)
}

/**
 * Now-playing programs for the channel rows currently on screen (keys of type Long = channel id). Queries only the
 * visible rows, so 11 000-channel lists stay cheap.
 */
@Composable
fun rememberNowPlaying(vm: WatchViewModel, listState: LazyListState, enabled: Boolean): State<Map<Long, Program>> {
    val visibleIds = remember(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } }
    }
    return produceState(emptyMap(), visibleIds, enabled) {
        if (!enabled) {
            value = emptyMap()
            return@produceState
        }
        visibleIds
            .distinctUntilChanged()
            .debounce(150)
            .flatMapLatest { ids -> vm.nowPlaying(ids) }
            .collect { value = it }
    }
}
