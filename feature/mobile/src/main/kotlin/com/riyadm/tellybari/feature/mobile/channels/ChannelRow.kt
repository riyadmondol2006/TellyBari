package com.riyadm.tellybari.feature.mobile.channels

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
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
import com.riyadm.tellybari.feature.mobile.common.simpleModeLarger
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
    showLogo: Boolean = LocalChannelRowLogo.current,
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
    val rowText = channelRowText()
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
        // "Not working right now" must not be cut ("working ri…") in a narrow name column at large text.
        supportingMaxLines = if (textScale() >= 1.6f) 3 else 2,
        dimmed = notWorking,
        headlineStyle = rowText.name,
        supportingStyle = rowText.now,
        minHeight = rowText.minHeight,
        onClick = onClick,
        onLongClick = onLongClick,
        nowPlaying = playing && !notWorking,
        modifier = modifier.then(a11y),
        leading = {
            ChannelNumberBadge(channel.number)
            if (showLogo) ChannelLogo(url = channel.logoUrl, name = channel.name, size = rowText.logo)
        },
        trailing = {
            if (onToggleFavorite != null) FavoriteToggle(channel.isFavorite, onToggleFavorite)
            trailingExtra?.invoke(this)
        },
    )
}

/**
 * Sizes of a channel row. Simple Mode ([simpleModeLarger]) makes the rows one step larger than the theme's Simple Mode
 * size (review 5): the name in the title size instead of the list-row size, what is on now in the body size instead of
 * the caption, a 52 dp logo instead of 44 dp and rows at least 72 dp tall instead of 56.
 */
@Immutable
data class ChannelRowText(val name: TextStyle, val now: TextStyle, val logo: Dp, val minHeight: Dp)

@Composable
fun channelRowText(): ChannelRowText {
    val t = Telly.type
    return if (simpleModeLarger()) {
        ChannelRowText(name = t.title, now = t.body, logo = 52.dp, minHeight = 72.dp)
    } else {
        ChannelRowText(name = t.rowTitle, now = t.caption, logo = LOGO_SIZE, minHeight = 56.dp)
    }
}

/**
 * Whether the channel rows inside [ChannelRowsFitting] show the channel logo. False when, with very large text in
 * a narrow list, the logo would leave the name too little room (names would break inside words: "Dem-o"); the
 * channel number and name stay.
 */
val LocalChannelRowLogo = staticCompositionLocalOf { true }

/**
 * Hosts a list of [ChannelRow]s and decides once, from the list's width, whether their logos fit
 * ([LocalChannelRowLogo]): the name must keep room for a long word ("Documentary") next to the number, the logo,
 * the now-playing bars and [trailing] (the buttons after the name, e.g. the 48 dp favorite star).
 */
@Composable
fun ChannelRowsFitting(trailing: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier) {
        val t = Telly.type
        val s = Telly.spacing
        val rowText = channelRowText()
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val (numberPx, wordPx) = remember(t, rowText, density) {
            measurer.measure(NUMBER_SAMPLE, t.number).size.width to measurer.measure(LONG_WORD_SAMPLE, rowText.name).size.width
        }
        val number = with(density) { numberPx.toDp() }
        val word = with(density) { wordPx.toDp() }
        // List padding, row padding, number, logo, now-playing bars, trailing, and the gaps between them.
        val withLogo = s.xs * 2 + s.lg * 2 + number + rowText.logo + NOW_PLAYING_SIZE + trailing + s.md * 4
        CompositionLocalProvider(LocalChannelRowLogo provides (maxWidth - withLogo >= word)) { content() }
    }
}

/** Width samples (not shown): a long channel number and a long word of a channel name. */
private const val NUMBER_SAMPLE = "9999"
private const val LONG_WORD_SAMPLE = "Documentary"

/** The channel logo in a row. */
private val LOGO_SIZE = 44.dp

/** [com.riyadm.tellybari.core.designsystem.component.NowPlayingIndicator] in a row. */
private val NOW_PLAYING_SIZE = 18.dp

/** Width of the favorite star button after the name. */
val FavoriteToggleWidth = 48.dp

/** 48 dp star toggle: filled amber star = favorite, outline = not. Announced as add/remove. */
@Composable
fun FavoriteToggle(isFavorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (isFavorite) UiR.string.action_remove_favorite else UiR.string.action_add_favorite)
    val state = if (isFavorite) stringResource(com.riyadm.tellybari.core.designsystem.R.string.telly_favorite) else ""
    IconButton(
        onClick = onToggle,
        modifier = modifier
            .size(FavoriteToggleWidth)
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
