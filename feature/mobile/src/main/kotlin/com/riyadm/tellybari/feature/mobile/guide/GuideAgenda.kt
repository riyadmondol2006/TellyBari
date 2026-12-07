package com.riyadm.tellybari.feature.mobile.guide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.TellyBadge
import com.riyadm.tellybari.core.designsystem.component.TellyFilterChip
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.component.TellyMobileSurface
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.appGraph
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.common.Choice
import com.riyadm.tellybari.feature.mobile.common.ChoiceSheet
import com.riyadm.tellybari.feature.mobile.common.KeepItemVisible
import com.riyadm.tellybari.feature.mobile.common.TimeFormatter
import com.riyadm.tellybari.feature.mobile.common.simpleModeLarger
import com.riyadm.tellybari.feature.mobile.player.rememberNow
import java.time.ZoneId

/** Grid / Agenda switch in the guide header: two chips, the current one checked (never colour alone). */
@Composable
fun GuideLayoutToggle(layout: GuideLayout, onLayout: (GuideLayout) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs)) {
        TellyFilterChip(
            label = stringResource(R.string.mobile_guide_view_grid),
            selected = layout == GuideLayout.GRID,
            leadingIcon = TellyIcons.Guide,
            onClick = { onLayout(GuideLayout.GRID) },
        )
        TellyFilterChip(
            label = stringResource(R.string.mobile_guide_view_agenda),
            selected = layout == GuideLayout.AGENDA,
            leadingIcon = TellyIcons.ChannelList,
            onClick = { onLayout(GuideLayout.AGENDA) },
        )
    }
}

/**
 * Agenda: one channel's programs for one day, top to bottom. Titles wrap, every row shows its start and end time,
 * on-air / ended state as text, a reminder bell, and a visible "Details" action (the whole row opens the details
 * sheet, where Watch and Remind me are). Previous / next channel buttons and a channel picker choose the channel;
 * it starts on the playing channel. Reads the guide directly for the whole day (one channel only, so it is cheap).
 * Opens at the programme on air, with the list starting at a whole row.
 *
 * [header] (the guide's title, layout, day and filter rows) is given when it should scroll with the programmes
 * instead of staying on screen (large text in a short window: a fixed header would leave the list only a sliver).
 * The channel row then scrolls too.
 */
@Composable
fun GuideAgenda(
    channels: List<Channel>,
    selectedChannelId: Long?,
    playingChannelId: Long?,
    day: Int,
    zone: ZoneId,
    reminders: Set<Long>,
    fmt: TimeFormatter,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onSelectChannel: (Channel) -> Unit,
    onDetails: (Program, Channel) -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    val channel = channels.firstOrNull { it.id == selectedChannelId }
        ?: channels.firstOrNull { it.id == playingChannelId }
        ?: channels.firstOrNull()
        ?: return
    val index = channels.indexOf(channel)
    val graph = LocalContext.current.appGraph
    val now = rememberNow(30_000L)
    val (from, to) = remember(day, zone, now / (60 * 60_000L)) { GuideMath.dayBounds(day, System.currentTimeMillis(), zone) }
    val programs by produceState<List<Program>?>(null, channel.id, from, to) {
        value = null
        graph.epg.observePrograms(listOf(channel.id), from, to).collect { map ->
            value = map[channel.id].orEmpty().sortedBy { it.startMillis }
        }
    }
    var picker by rememberSaveable { mutableStateOf(false) }

    val channelHeader = @Composable {
        AgendaChannelHeader(
            channel = channel,
            playing = channel.id == playingChannelId,
            hasPrevious = index > 0,
            hasNext = index < channels.lastIndex,
            onPrevious = { channels.getOrNull(index - 1)?.let(onSelectChannel) },
            onNext = { channels.getOrNull(index + 1)?.let(onSelectChannel) },
            onPick = { picker = true },
        )
    }
    Column(Modifier.fillMaxSize()) {
        if (header == null) channelHeader()
        val list = programs
        val status: (@Composable () -> Unit)? = when {
            list == null -> ({ TellyLoadingIndicator(modifier = Modifier.padding(Telly.spacing.xl)) })
            list.isEmpty() -> ({
                Text(
                    stringResource(R.string.mobile_guide_no_programs_day),
                    style = Telly.type.body,
                    color = Telly.colors.textSecondary,
                    modifier = Modifier.padding(Telly.spacing.xl),
                )
            })
            else -> null
        }
        if (status != null) {
            if (header != null) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    header()
                    channelHeader()
                    status()
                }
            } else {
                status()
            }
        } else if (list != null) {
            // Rows before the first programme when the headers scroll with the list.
            val lead = if (header != null) 2 else 0
            val listState = rememberLazyListState()
            KeepItemVisible(listState, trigger = Triple(channel.id, day, list.size), snap = true) {
                GuideMath.agendaFocusIndex(list, System.currentTimeMillis()).takeIf { it >= 0 }?.plus(lead)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Telly.spacing.xs, end = Telly.spacing.xs, bottom = bottomPadding),
            ) {
                if (header != null) {
                    item(key = "guide-header", contentType = "guide-header") { header() }
                    item(key = "channel-header", contentType = "channel-header") { channelHeader() }
                }
                itemsIndexed(list, key = { _, p -> p.id }) { _, p ->
                    AgendaRow(
                        program = p,
                        now = now,
                        reminder = p.id in reminders,
                        fmt = fmt,
                        onClick = { onDetails(p, channel) },
                    )
                }
            }
        }
    }
    if (picker) {
        val choices = remember(channels) { channels.map { Choice(it.id, "${it.number}  ${it.name}") } }
        ChoiceSheet(
            title = stringResource(R.string.mobile_guide_choose_channel),
            choices = choices,
            selected = channel.id,
            onSelect = { id -> channels.firstOrNull { it.id == id }?.let(onSelectChannel) },
            onDismiss = { picker = false },
            searchHint = if (channels.size > 12) stringResource(UiR.string.search_hint) else null,
        )
    }
}

@Composable
private fun AgendaChannelHeader(
    channel: Channel,
    playing: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Telly.spacing.xs, vertical = Telly.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrevious, enabled = hasPrevious, modifier = Modifier.size(56.dp)) {
            Icon(
                TellyIcons.ChevronLeft,
                contentDescription = stringResource(UiR.string.action_previous_channel),
                modifier = Modifier.size(32.dp),
            )
        }
        TellyMobileSurface(
            onClick = onPick,
            variant = TellyFocusVariant.Card,
            selected = if (playing) true else null,
            modifier = Modifier.weight(1f),
        ) {
            Row(
                Modifier
                    .heightIn(min = 56.dp)
                    .padding(horizontal = Telly.spacing.md, vertical = Telly.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
            ) {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    ChannelNumberBadge(channel.number, emphasized = true)
                    Text(
                        channel.name,
                        style = if (simpleModeLarger()) Telly.type.title else Telly.type.rowTitle,
                        color = LocalContentColor.current,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                Icon(
                    TellyIcons.ChevronDown,
                    contentDescription = stringResource(R.string.mobile_guide_choose_channel),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        IconButton(onClick = onNext, enabled = hasNext, modifier = Modifier.size(56.dp)) {
            Icon(
                TellyIcons.ChevronRight,
                contentDescription = stringResource(UiR.string.action_next_channel),
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

/** One program: time range, LIVE / Ended / reminder, wrapping title and subtitle, and a visible "Details" action. */
@Composable
private fun AgendaRow(program: Program, now: Long, reminder: Boolean, fmt: TimeFormatter, onClick: () -> Unit) {
    val c = Telly.colors
    val live = program.isLiveAt(now)
    val past = program.endMillis <= now
    val details = stringResource(R.string.mobile_guide_details)
    // Simple Mode: one step larger (review 5) — the title in the title size, the subtitle in the body size.
    val larger = simpleModeLarger()
    TellyMobileSurface(
        onClick = onClick,
        variant = TellyFocusVariant.Row,
        selected = if (live) true else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(start = Telly.spacing.lg, end = Telly.spacing.sm, top = Telly.spacing.sm, bottom = Telly.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs),
                ) {
                    Text(
                        stringResource(UiR.string.program_time_range, fmt.time(program.startMillis), fmt.time(program.endMillis)),
                        style = Telly.type.bodyStrong,
                        color = if (past) secondaryContentColor() else LocalContentColor.current,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    if (live) LiveBadge(Modifier.align(Alignment.CenterVertically))
                    if (past) {
                        TellyBadge(
                            text = stringResource(R.string.mobile_guide_ended),
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                    if (reminder) {
                        Row(
                            Modifier.align(Alignment.CenterVertically),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xxs),
                        ) {
                            Icon(TellyIcons.Bell, contentDescription = null, tint = c.accentBright, modifier = Modifier.size(18.dp))
                            Text(stringResource(UiR.string.reminder_set), style = Telly.type.caption, color = c.accentBright)
                        }
                    }
                }
                Text(
                    program.title,
                    style = if (larger) Telly.type.title else Telly.type.rowTitle,
                    color = if (past) secondaryContentColor() else LocalContentColor.current,
                )
                program.subtitle?.let {
                    Text(
                        it,
                        style = if (larger) Telly.type.body else Telly.type.caption,
                        color = secondaryContentColor(),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Visible action (the whole row opens the details sheet).
            Column(
                Modifier.padding(start = Telly.spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(TellyIcons.Info, contentDescription = null, tint = c.accentBright, modifier = Modifier.size(24.dp))
                Text(details, style = Telly.type.label, color = c.accentBright, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}
