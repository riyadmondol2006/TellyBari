package com.riyadm.tellybari.feature.tv.player

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelLogoPlate
import com.riyadm.tellybari.core.designsystem.component.TellyBadge
import com.riyadm.tellybari.core.designsystem.component.TellyBadgeTone
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.component.scrollEdgeFade
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.categoryLabel
import com.riyadm.tellybari.core.ui.text.countryLabel
import com.riyadm.tellybari.core.ui.text.languageLabel
import com.riyadm.tellybari.feature.tv.R as TvR
import com.riyadm.tellybari.feature.tv.components.DigitEntryDialog
import com.riyadm.tellybari.feature.tv.components.TvDialog
import com.riyadm.tellybari.feature.tv.input.TvKeys
import kotlinx.coroutines.android.awaitFrame

class ChannelInfoActions(
    val onToggleFavorite: () -> Unit,
    val onSetInGroup: (groupId: Long, member: Boolean) -> Unit,
    /** Calls back with false when the number is taken by another channel. */
    val onSetNumber: (number: Int?, onResult: (Boolean) -> Unit) -> Unit,
    val onHide: () -> Unit,
    val onBlock: () -> Unit,
)

/**
 * Everything the playlist says about a channel — nothing guessed: unknown values read "Unavailable". Actions:
 * favourite, favourite groups, custom number, hide, block.
 */
@Composable
fun ChannelInfoDialog(
    channel: Channel,
    favoriteGroups: List<FavoriteGroup>,
    memberOf: Set<Long>?,
    onDismiss: () -> Unit,
    actions: ChannelInfoActions,
    /** Settings › Channels › "Channel categories" (D42): the categories line is shown only while it is on. */
    showCategories: Boolean = false,
) {
    val c = Telly.colors
    var sub by remember { mutableStateOf(InfoSub.NONE) }
    // Opens on Close: a stray OK right after opening changes nothing (TV review 5 F: it opened on the favourite toggle).
    val closeButton = remember { FocusRequester() }
    val unavailable = stringResource(TvR.string.tv_unavailable)

    when (sub) {
        InfoSub.GROUPS -> {
            GroupsDialog(favoriteGroups, memberOf.orEmpty(), actions.onSetInGroup, onDone = { sub = InfoSub.NONE })
            return
        }
        InfoSub.NUMBER -> {
            var error by remember { mutableStateOf<String?>(null) }
            var attempt by remember { mutableIntStateOf(0) }
            val taken = stringResource(R.string.settings_custom_number_taken)
            DigitEntryDialog(
                title = stringResource(R.string.settings_custom_number),
                message = channel.name,
                maxDigits = 5,
                masked = false,
                autoSubmit = false,
                error = error,
                resetKey = attempt,
                onSubmit = { digits ->
                    val n = digits.toIntOrNull()
                    if (n == null || n <= 0) return@DigitEntryDialog
                    actions.onSetNumber(n) { ok ->
                        if (ok) {
                            sub = InfoSub.NONE
                        } else {
                            error = taken
                            attempt++
                        }
                    }
                },
                onDismiss = { sub = InfoSub.NONE },
                extraActionLabel = stringResource(R.string.settings_custom_number_reset),
                onExtraAction = { actions.onSetNumber(null) { sub = InfoSub.NONE } },
            )
            return
        }
        InfoSub.NONE -> Unit
    }

    TvDialog(title = channel.name, onDismiss = onDismiss, maxWidth = 820.dp, initialFocus = closeButton) {
        Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xl), verticalAlignment = Alignment.Top) {
            ChannelLogo(url = channel.logoUrl, name = channel.name, size = 112.dp, plate = ChannelLogoPlate.Light)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                InfoRow(stringResource(R.string.info_number), channel.number.toString())
                InfoRow(
                    stringResource(R.string.info_country),
                    channel.countryCode?.let { (Labels.flagEmoji(it) + " " + countryLabel(it)).trim() } ?: unavailable,
                )
                InfoRow(
                    stringResource(R.string.info_languages),
                    channel.languages.map { languageLabel(it) }.joinToString(", ").ifEmpty { unavailable },
                )
                if (showCategories) {
                    InfoRow(
                        stringResource(R.string.info_categories),
                        channel.categories.map { categoryLabel(it) }.joinToString(", ").ifEmpty { unavailable },
                    )
                }
                InfoRow(stringResource(R.string.info_quality), channel.qualityLabel?.takeIf { it.isNotBlank() } ?: unavailable)
                InfoRow(stringResource(R.string.info_sources), channel.streamCount.toString())
                val notes = channel.isGeoBlocked || channel.isNot24x7 || !channel.isInPlaylist || channel.isTemporarilyUnavailable
                if (notes) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm), modifier = Modifier.padding(top = Telly.spacing.xs)) {
                        ChannelNotes(channel)
                        if (!channel.isInPlaylist) TellyBadge(stringResource(R.string.channel_not_in_playlist), icon = TellyIcons.Alert, tone = TellyBadgeTone.Warning)
                        if (channel.isTemporarilyUnavailable) {
                            TellyBadge(stringResource(R.string.channel_temporarily_unavailable), icon = TellyIcons.Warning, tone = TellyBadgeTone.Warning)
                        }
                    }
                }
            }
        }
        // Button rows wrap (large text, Bengali) instead of cutting a label short. Close comes first, in the first row: the
        // dialog opens on it, and it stays near the top when the dialog scrolls (Extra large text).
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            modifier = Modifier.padding(top = Telly.spacing.md),
        ) {
            TellyButton(
                text = stringResource(R.string.action_close),
                onClick = onDismiss,
                style = TellyButtonStyle.Secondary,
                modifier = Modifier.focusRequester(closeButton),
            )
            TellyButton(
                text = stringResource(if (channel.isFavorite) R.string.action_remove_favorite else R.string.action_add_favorite),
                onClick = actions.onToggleFavorite,
                style = TellyButtonStyle.Secondary,
                icon = if (channel.isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
            )
            if (favoriteGroups.size > 1) {
                TellyButton(
                    text = stringResource(TvR.string.tv_favorite_groups_action),
                    onClick = { sub = InfoSub.GROUPS },
                    style = TellyButtonStyle.Secondary,
                    icon = TellyIcons.Playlist,
                )
            }
            TellyButton(
                text = stringResource(R.string.settings_custom_number),
                onClick = { sub = InfoSub.NUMBER },
                style = TellyButtonStyle.Secondary,
                icon = TellyIcons.Dialpad,
            )
        }
        var explained by remember { mutableStateOf<Int?>(null) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md), verticalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
            TellyButton(
                text = stringResource(R.string.action_hide_channel),
                onClick = actions.onHide,
                style = TellyButtonStyle.Secondary,
                icon = TellyIcons.EyeOff,
                modifier = Modifier.onFocusChanged { if (it.isFocused) explained = R.string.hide_channel_summary else if (explained == R.string.hide_channel_summary) explained = null },
            )
            TellyButton(
                text = stringResource(R.string.action_block_channel),
                onClick = actions.onBlock,
                style = TellyButtonStyle.Secondary,
                icon = TellyIcons.Block,
                modifier = Modifier.onFocusChanged { if (it.isFocused) explained = R.string.block_channel_summary else if (explained == R.string.block_channel_summary) explained = null },
            )
        }
        // What Hide / Block do, for the focused one. Space is kept so the dialog does not change size. When the dialog
        // scrolls (Extra large text) the explanation is brought into view with its button, or it stayed cut off below.
        val explanationView = remember { BringIntoViewRequester() }
        LaunchedEffect(explained) {
            if (explained != null) {
                awaitFrame()
                explanationView.bringIntoView()
            }
        }
        Text(
            text = explained?.let { stringResource(it) }.orEmpty(),
            style = Telly.type.caption,
            color = c.textSecondary,
            minLines = 2,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.bringIntoViewRequester(explanationView),
        )
    }
}

private enum class InfoSub { NONE, GROUPS, NUMBER }

@Composable
private fun InfoRow(label: String, value: String) {
    val c = Telly.colors
    Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
        Text(text = label, style = Telly.type.body, color = c.textSecondary, modifier = Modifier.width(180.dp))
        Text(text = value, style = Telly.type.bodyStrong, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GroupsDialog(groups: List<FavoriteGroup>, memberOf: Set<Long>, onSet: (Long, Boolean) -> Unit, onDone: () -> Unit) {
    val first = remember { FocusRequester() }
    var members by remember(memberOf) { mutableStateOf(memberOf) }
    val favoritesLabel = stringResource(R.string.filter_favorites)
    TvDialog(title = stringResource(TvR.string.tv_favorite_groups_action), onDismiss = onDone, initialFocus = first) {
        val groupsState = rememberLazyListState()
        LazyColumn(
            state = groupsState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .scrollEdgeFade(groupsState, Telly.colors.surface, Telly.spacing.listEdgeFade),
        ) {
            items(groups.sortedBy { it.position }, key = { it.id }) { g ->
                val member = g.id in members
                TellyListItem(
                    headline = if (g.id == FavoriteGroup.DEFAULT_ID) favoritesLabel else g.name,
                    selected = member,
                    onClick = {
                        members = if (member) members - g.id else members + g.id
                        onSet(g.id, !member)
                    },
                    modifier = if (g.position == groups.minOf { it.position }) Modifier.focusRequester(first) else Modifier,
                )
            }
        }
        TellyButton(text = stringResource(R.string.action_ok), onClick = onDone)
    }
}

/**
 * Exit confirmation (Back behaviour "Ask before exiting"). The buttons are stacked, "Keep watching" on top and focused,
 * and for a moment after the dialog opens the arrows do nothing ([ExitDialogKeyGuard]): Exit is never one stray Right
 * or Down away (TV review 5 M).
 */
@Composable
fun ExitConfirmDialog(onExit: () -> Unit, onStay: () -> Unit) {
    val stay = remember { FocusRequester() }
    val openedAt = remember { SystemClock.uptimeMillis() }
    TvDialog(
        title = stringResource(R.string.exit_confirm_title),
        onDismiss = onStay,
        initialFocus = stay,
        modifier = Modifier.onPreviewKeyEvent { e -> ExitDialogKeyGuard.ignores(e.key.nativeKeyCode, e.nativeKeyEvent.eventTime, openedAt) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Telly.spacing.md), modifier = Modifier.padding(top = Telly.spacing.sm)) {
            TellyButton(
                text = stringResource(R.string.action_stay),
                onClick = onStay,
                style = TellyButtonStyle.Primary,
                icon = TellyIcons.Play,
                modifier = Modifier.focusRequester(stay),
            )
            TellyButton(text = stringResource(R.string.action_exit), onClick = onExit, style = TellyButtonStyle.Secondary)
        }
    }
}

/** The exit dialog ignores the arrows for [GUARD_MS] after it opened: a press meant for the picture never moves to Exit. */
object ExitDialogKeyGuard {
    const val GUARD_MS = 500L

    fun ignores(keyCode: Int, eventTime: Long, openedAt: Long): Boolean =
        keyCode in TvKeys.DPAD && eventTime - openedAt in 0 until GUARD_MS
}
