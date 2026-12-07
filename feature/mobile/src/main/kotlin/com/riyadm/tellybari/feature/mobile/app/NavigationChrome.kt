package com.riyadm.tellybari.feature.mobile.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.designsystem.theme.TellyTypeScales
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.common.latinStringResource
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp
import com.riyadm.tellybari.feature.mobile.layout.GeometryInput
import com.riyadm.tellybari.feature.mobile.layout.MobileTab
import com.riyadm.tellybari.feature.mobile.player.rememberSecondsUntil
import kotlin.math.max
import kotlin.math.min

val MobileTab.icon: ImageVector
    get() = when (this) {
        MobileTab.LIVE -> TellyIcons.LiveTv
        MobileTab.CHANNELS -> TellyIcons.ChannelList
        MobileTab.FAVORITES -> TellyIcons.Star
        MobileTab.GUIDE -> TellyIcons.Guide
        MobileTab.MORE -> TellyIcons.More
    }

@Composable
fun MobileTab.label(): String = stringResource(
    when (this) {
        MobileTab.LIVE -> UiR.string.nav_live_tv
        MobileTab.CHANNELS -> UiR.string.nav_channels
        MobileTab.FAVORITES -> UiR.string.nav_favorites
        MobileTab.GUIDE -> UiR.string.nav_guide
        MobileTab.MORE -> UiR.string.nav_more
    },
)

/**
 * One navigation destination: icon in a pill (filled with the selected colour when selected), label underneath
 * (bold when selected). Selection = pill shape + weight + colour + selected/tab semantics, never colour alone.
 */
@Composable
private fun NavItem(tab: MobileTab, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, largeLabel: Boolean = false) {
    val c = Telly.colors
    val motion = Telly.motion
    val pill by animateColorAsState(
        targetValue = if (selected) c.selected else Color.Transparent,
        animationSpec = tween(motion.duration(motion.fast)),
        label = "navPill",
    )
    val content = if (selected) c.onSelected else c.textSecondary
    Column(
        modifier = modifier
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = Telly.spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs, Alignment.CenterVertically),
    ) {
        Box(
            Modifier
                .size(width = 64.dp, height = 32.dp)
                .background(pill, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(tab.icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
        }
        val label = tab.label()
        val base = navLabelStyle(largeLabel)
        val style = if (selected) base else base.copy(fontWeight = FontWeight.Medium)
        // One-word labels shrink a little to fit on one line rather than breaking inside the word; two-word
        // labels ("Live TV", Bengali) may use a second line at large text sizes (the bar is sized for it).
        Text(
            label,
            style = style,
            color = if (selected) c.textPrimary else c.textSecondary,
            maxLines = if (label.trim().any { it.isWhitespace() }) 2 else 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.7f, maxFontSize = style.fontSize, stepSize = 0.5.sp),
            // At least 8 dp between the labels of neighbouring items.
            modifier = Modifier.padding(horizontal = Telly.spacing.xs),
        )
    }
}

/**
 * Navigation labels grow with the text size (system font size × the app's text size and Simple Mode) up to
 * [NAV_LABEL_MAX_SCALE] × the default label size, and stay there beyond it. A five-item bar has about 80 dp per item;
 * at that size the longest labels ("Favorites", Bengali) still fit on one line with a clear gap, so neighbouring
 * labels never run into each other. Only these labels are capped: the text of the screens keeps growing.
 */
const val NAV_LABEL_MAX_SCALE = 1.3f

/**
 * The navigation label style at the current text size, capped at [NAV_LABEL_MAX_SCALE] × its default size: the
 * label style in the bottom bar, the (larger) body size in a tablet's rail ([largeLabel]; review 4: the rail labels
 * were the phone bar's 12 sp on a 1280 dp screen, "too small to read").
 */
@Composable
private fun navLabelStyle(largeLabel: Boolean = false): TextStyle {
    val base = if (largeLabel) Telly.type.bodyStrong else Telly.type.label
    val density = LocalDensity.current
    val default = if (largeLabel) TellyTypeScales.Mobile.bodyStrong else TellyTypeScales.Mobile.label
    val maxSize = default.fontSize.value * NAV_LABEL_MAX_SCALE
    // Rendered sizes in dp (Android 14+ scales large text non-linearly, so compare what is actually drawn).
    if (with(density) { base.fontSize.toDp() }.value <= maxSize) return base
    return base.copy(
        fontSize = with(density) { maxSize.dp.toSp() },
        lineHeight = with(density) { (default.lineHeight.value * NAV_LABEL_MAX_SCALE).dp.toSp() },
    )
}

/**
 * How many lines the bottom-bar labels need in items [itemWidth] wide: 2 only when a two-word label ("Live TV",
 * Bengali) does not fit on one line at its full (capped) size; one-word labels shrink a little instead ([NavItem]).
 * The bar used to keep room for a second line at every large text size, about 20 dp that every tab lost at 2.0.
 */
@Composable
fun navLabelLines(itemWidth: Dp): Int {
    val style = navLabelStyle()
    val labels = MobileTab.entries.map { it.label() }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val maxPx = with(density) { (itemWidth - Telly.spacing.xs * 2).roundToPx() }.coerceAtLeast(1)
    return remember(labels, style, maxPx, density) {
        val wraps = labels.any { label ->
            label.trim().any { it.isWhitespace() } &&
                measurer.measure(label, style, constraints = Constraints(maxWidth = maxPx)).lineCount > 1
        }
        if (wraps) 2 else 1
    }
}

/**
 * Width (dp) of the navigation rail: every label fits on one line at the rail's label size ([largeLabels] on tablets)
 * when that takes at most [RAIL_MAX_WIDTH]; otherwise the longest word fits and two-word labels use a second line.
 * Never narrower than [GeometryInput.DEFAULT_RAIL_WIDTH].
 */
@Composable
fun navRailWidthDp(largeLabels: Boolean): Float {
    val style = navLabelStyle(largeLabels)
    val labels = MobileTab.entries.map { it.label().trim() }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val inset = (Telly.spacing.xs + Telly.spacing.sm).value * 2
    return remember(labels, style, density, inset) {
        fun width(text: String) = with(density) { measurer.measure(text, style).size.width.toDp().value }
        val whole = labels.maxOf { width(it) } + inset
        val words = labels.flatMap { it.split(' ') }.maxOf { width(it) } + inset
        max(GeometryInput.DEFAULT_RAIL_WIDTH, if (whole <= RAIL_MAX_WIDTH) whole else words)
    }
}

/** The rail grows for its labels up to this width (dp); beyond it two-word labels wrap. */
private const val RAIL_MAX_WIDTH = 160f

/** Height in dp of one line of a navigation label (capped like [navLabelStyle]); used to size the bottom bar. */
fun navLabelLineHeightDp(density: Density, label: TextStyle): Float =
    min(with(density) { label.lineHeight.toDp() }.value, TellyTypeScales.Mobile.label.lineHeight.value * NAV_LABEL_MAX_SCALE)

/** Phone portrait navigation. */
@Composable
fun MobileBottomBar(selected: MobileTab, onSelect: (MobileTab) -> Unit, padding: EdgesDp, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Telly.colors.surface)
            .padding(start = padding.left.dp, end = padding.right.dp, bottom = padding.bottom.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (tab in MobileTab.entries) {
            NavItem(tab, tab == selected, { onSelect(tab) }, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Tablet / landscape navigation; [largeLabels] on tablets (see [navLabelStyle]). */
@Composable
fun MobileRail(
    selected: MobileTab,
    onSelect: (MobileTab) -> Unit,
    padding: EdgesDp,
    modifier: Modifier = Modifier,
    largeLabels: Boolean = false,
) {
    Column(
        modifier = modifier
            .background(Telly.colors.surface)
            .padding(start = padding.left.dp, top = padding.top.dp, bottom = padding.bottom.dp)
            .verticalScroll(rememberScrollState())
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs, Alignment.CenterVertically),
    ) {
        for (tab in MobileTab.entries) {
            NavItem(tab, tab == selected, { onSelect(tab) }, Modifier.fillMaxWidth().heightIn(min = 64.dp), largeLabel = largeLabels)
        }
    }
}

/**
 * How many lines the mini player gives the channel ("1  Demo News 24"): one when it fits on one line; otherwise two,
 * and the line under it (programme, "Paused", "Connecting…") is left out, so the channel stays identifiable (review 5:
 * "Demo New…" over "Cartoon Ti…" at system font size 2.0 on a small phone). A failed channel keeps its one line of
 * status ("Not working right now", the skip countdown): that is what the viewer must know there.
 */
fun miniBarNameLines(nameFitsOneLine: Boolean, channelFailed: Boolean): Int = if (nameFitsOneLine || channelFailed) 1 else 2

/**
 * Height in dp of the mini player bar for the text as drawn: two lines (the channel over its status, or a channel
 * name on two lines) plus padding. A two-line name is taller than name + status by the difference of the two line
 * heights, so the bar is sized for the taller one: 72 dp either way at the default text size, about 5 dp more at
 * system font size 2.0 (not a list row).
 */
fun miniBarHeightDp(rowTitleLine: Float, captionLine: Float): Float =
    maxOf(MINI_BAR_MIN_HEIGHT, MINI_BAR_PADDING + rowTitleLine + maxOf(captionLine, rowTitleLine))

private const val MINI_BAR_MIN_HEIGHT = 72f
private const val MINI_BAR_PADDING = 28f

/**
 * Mini player above the navigation on every tab except Live TV. The video thumbnail is the real player surface,
 * placed by MobileApp over the first [thumbEnd] of this bar. Tap = back to Live TV. A channel name that does not fit on
 * one line gets two ([miniBarNameLines]).
 */
@Composable
fun MiniPlayerBar(
    channel: Channel?,
    nowTitle: String?,
    playback: PlaybackState,
    thumbEnd: Dp,
    bottomInset: Dp,
    onOpen: () -> Unit,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
    autoSkipAt: Long? = null,
) {
    val c = Telly.colors
    val openLabel = stringResource(R.string.mobile_open_live_tv)
    val skipSeconds = rememberSecondsUntil(autoSkipAt)
    val paused = (playback as? PlaybackState.Playing)?.isPaused == true
    val failed = playback is PlaybackState.Failed
    val status = when (playback) {
        is PlaybackState.Connecting -> stringResource(UiR.string.playback_connecting)
        is PlaybackState.Buffering -> stringResource(UiR.string.playback_buffering)
        is PlaybackState.Failed -> if (skipSeconds != null) {
            latinStringResource(UiR.string.auto_skip_countdown, skipSeconds.coerceAtLeast(1))
        } else {
            stringResource(UiR.string.channel_not_working_now)
        }
        is PlaybackState.Playing -> if (paused) stringResource(UiR.string.playback_paused) else nowTitle
        PlaybackState.Idle -> nowTitle
    }
    Column(modifier.background(c.surfaceRaised)) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(c.outline),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen)
                .padding(bottom = bottomInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(thumbEnd + Telly.spacing.md))
            BoxWithConstraints(Modifier.weight(1f)) {
                val name = channel?.let { "${it.number}  ${it.name}" }.orEmpty()
                val nameStyle = Telly.type.rowTitle
                val measurer = rememberTextMeasurer()
                val maxPx = constraints.maxWidth.coerceAtLeast(1)
                val fits = remember(name, nameStyle, maxPx) {
                    !measurer.measure(name, nameStyle, maxLines = 1, constraints = Constraints(maxWidth = maxPx)).hasVisualOverflow
                }
                val nameLines = miniBarNameLines(fits, failed)
                Column {
                    Text(
                        text = name,
                        style = nameStyle,
                        color = c.textPrimary,
                        maxLines = nameLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (status != null && nameLines == 1) {
                        Text(
                            text = status,
                            style = Telly.type.caption,
                            color = secondaryContentColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (playback is PlaybackState.Playing) {
                IconButton(onClick = onTogglePause) {
                    Icon(
                        imageVector = if (paused) TellyIcons.Play else TellyIcons.Pause,
                        contentDescription = stringResource(if (paused) UiR.string.action_play else UiR.string.action_pause),
                    )
                }
            }
            IconButton(onClick = onOpen, modifier = Modifier.padding(end = Telly.spacing.xs)) {
                Icon(TellyIcons.ChevronUp, contentDescription = openLabel)
            }
        }
    }
}
