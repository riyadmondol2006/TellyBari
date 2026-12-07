package com.riyadm.tellybari.feature.mobile.favorites

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyFilterChip
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.channels.ChannelRow
import com.riyadm.tellybari.feature.mobile.channels.ChannelRowsFitting
import com.riyadm.tellybari.feature.mobile.channels.FavoriteToggleWidth
import com.riyadm.tellybari.feature.mobile.channels.LocalChannelRowLogo
import com.riyadm.tellybari.feature.mobile.channels.rememberNowPlaying
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.TellySheet
import com.riyadm.tellybari.feature.mobile.common.fadeHorizontalEdges
import com.riyadm.tellybari.feature.mobile.common.latinString
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp
import kotlinx.coroutines.delay

/**
 * Favorites tab: favorite groups as chips, the selected group in the user's order. Reorder by pressing and holding
 * the drag handle, or with Move up / Move down (visible in "Edit order" and as accessibility actions on every row).
 */
@Composable
fun FavoritesScreen(vm: WatchViewModel, padding: EdgesDp, nav: MobileNav, showMessage: (String) -> Unit) {
    val favVm = mobileFavoritesViewModel()
    val groups by favVm.groups.collectAsStateWithLifecycle()
    val selectedId by favVm.selectedGroupId.collectAsStateWithLifecycle()
    val channels by favVm.channels.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val nowPlaying by rememberNowPlaying(vm, listState, settings.epgEnabled)
    var editMode by rememberSaveable { mutableStateOf(false) }
    var manageGroups by rememberSaveable { mutableStateOf(false) }
    var announcement by remember { mutableStateOf("") }
    val resources = LocalResources.current
    val edgePx = with(LocalDensity.current) { 48.dp.toPx() }
    val motion = Telly.motion
    val c = Telly.colors
    val group = groups.firstOrNull { it.id == selectedId }
    val filter = ChannelFilter.Favorites(selectedId)

    // --- drag state ---
    var order by remember { mutableStateOf(channels) }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(channels) { if (draggingId == null) order = channels }
    val currentOrder by rememberUpdatedState(order)

    fun stepDrag() {
        val id = draggingId ?: return
        val index = currentOrder.indexOfFirst { it.id == id }
        if (index < 0) return
        val visible = listState.layoutInfo.visibleItemsInfo
        // Right after a swap the layout still shows the old order: wait for it, or the item would swap back.
        val self = visible.firstOrNull { it.key == id } ?: return
        if (self.index != index) return
        val tops = visible.associate { it.index to it.offset }
        val sizes = visible.associate { it.index to it.size }
        val target = Reorder.dragTarget(index, dragOffset, tops, sizes)
        if (target != index) {
            val neighbourSize = sizes[target] ?: 0
            order = Reorder.move(currentOrder, index, target)
            dragOffset -= (target - index) * neighbourSize
        }
    }

    fun endDrag() {
        if (draggingId != null) {
            val ids = order.map { it.id }
            if (ids != channels.map { it.id }) favVm.setOrder(ids)
        }
        draggingId = null
        dragOffset = 0f
    }

    // Auto-scroll while dragging near the top/bottom of the list.
    LaunchedEffect(draggingId) {
        while (draggingId != null) {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == draggingId }
            if (item != null) {
                val top = item.offset + dragOffset
                val bottom = top + item.size
                val step = when {
                    bottom > info.viewportEndOffset - edgePx -> 12f
                    top < info.viewportStartOffset + edgePx -> -12f
                    else -> 0f
                }
                if (step != 0f) {
                    val consumed = listState.scrollBy(step)
                    dragOffset += consumed
                    stepDrag()
                }
            }
            delay(16)
        }
    }

    val moveTo: (Int, Int) -> Unit = { from, to ->
        if (to in channels.indices && from in channels.indices) {
            favVm.move(from, to)
            announcement = resources.latinString(R.string.mobile_moved_to, to + 1)
        }
    }
    val remove: (Channel) -> Unit = { ch ->
        favVm.removeFromSelected(ch.id)
        showMessage(
            if (selectedId == FavoriteGroup.DEFAULT_ID) resources.getString(UiR.string.favorite_removed)
            else resources.getString(R.string.mobile_removed_from_group, group?.name.orEmpty()),
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(start = padding.left.dp, top = padding.top.dp, end = padding.right.dp),
    ) {
        // Title and actions on one line when they fit; with large text on a narrow phone the actions move to a
        // second line instead of squeezing the title ("Favorit-es").
        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(start = Telly.spacing.lg, end = Telly.spacing.sm, top = Telly.spacing.md),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(UiR.string.nav_favorites),
                style = Telly.type.headline,
                color = c.textPrimary,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = Telly.spacing.sm)
                    .semantics { heading() },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (channels.size > 1) {
                    MobileButton(
                        text = stringResource(if (editMode) R.string.mobile_done else R.string.mobile_edit_order),
                        onClick = { editMode = !editMode },
                        style = TellyButtonStyle.Quiet,
                        icon = if (editMode) TellyIcons.Check else TellyIcons.Sort,
                    )
                }
                IconButton(onClick = { manageGroups = true }) {
                    Icon(TellyIcons.Edit, contentDescription = stringResource(R.string.mobile_manage_groups))
                }
            }
        }
        val groupScroll = rememberScrollState()
        Row(
            Modifier
                .fillMaxWidth()
                .fadeHorizontalEdges(groupScroll)
                .horizontalScroll(groupScroll)
                .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            for (g in groups.sortedBy { it.position }) {
                TellyFilterChip(
                    label = g.name,
                    selected = g.id == selectedId,
                    count = g.channelCount,
                    onClick = { favVm.selectGroup(g.id) },
                )
            }
            TellyFilterChip(
                label = stringResource(UiR.string.settings_new_group),
                selected = false,
                leadingIcon = TellyIcons.Plus,
                onClick = { manageGroups = true },
            )
        }
        // Spoken confirmation after Move up / Move down.
        Box(
            Modifier
                .size(1.dp)
                .semantics {
                    contentDescription = announcement
                    liveRegion = LiveRegionMode.Polite
                },
        )
        if (order.isEmpty()) {
            Text(
                text = stringResource(
                    if (selectedId == FavoriteGroup.DEFAULT_ID) R.string.mobile_favorites_empty else R.string.mobile_group_empty,
                ),
                style = Telly.type.body,
                color = c.textSecondary,
                modifier = Modifier.padding(Telly.spacing.xl),
            )
        }
        val moveUp = stringResource(UiR.string.action_move_up)
        val moveDown = stringResource(UiR.string.action_move_down)
        val removeLabel = stringResource(
            if (selectedId == FavoriteGroup.DEFAULT_ID) UiR.string.action_remove_favorite else R.string.mobile_remove_from_group,
        )
        val dragLabel = stringResource(R.string.mobile_drag_handle)
        ChannelRowsFitting(trailing = FavoriteToggleWidth * 2 + Telly.spacing.md, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Telly.spacing.xs,
                    end = Telly.spacing.xs,
                    bottom = padding.bottom.dp + Telly.spacing.lg,
                ),
            ) {
                itemsIndexed(order, key = { _, ch -> ch.id }, contentType = { _, _ -> "favorite" }) { index, ch ->
                    val dragging = draggingId == ch.id
                    val actions = buildList {
                        if (index > 0) add(CustomAccessibilityAction(moveUp) { moveTo(index, index - 1); true })
                        if (index < order.lastIndex) add(CustomAccessibilityAction(moveDown) { moveTo(index, index + 1); true })
                        add(CustomAccessibilityAction(removeLabel) { remove(ch); true })
                    }
                    Box(
                        Modifier
                            .then(
                                if (dragging) {
                                    Modifier
                                } else {
                                    Modifier.animateItem(
                                        fadeInSpec = null,
                                        fadeOutSpec = null,
                                        placementSpec = if (motion.reduced) null else tween(motion.duration(motion.medium)),
                                    )
                                },
                            )
                            .zIndex(if (dragging) 1f else 0f)
                            .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                            .then(if (dragging) Modifier.background(c.surfaceFocused, RoundedCornerShape(Telly.radius.md)) else Modifier)
                            .semantics { customActions = actions },
                    ) {
                        ChannelRow(
                            channel = ch,
                            nowProgram = nowPlaying[ch.id],
                            playing = ch.id == state.channel?.id,
                            onClick = { nav.watch(ch, filter) },
                            onLongClick = { nav.openChannelActions(ch) },
                            // Edit order: room for the name next to the Move up / Move down / Remove buttons.
                            showLogo = !editMode && LocalChannelRowLogo.current,
                            trailingExtra = {
                                if (editMode) {
                                    IconButton(onClick = { moveTo(index, index - 1) }, enabled = index > 0) {
                                        Icon(TellyIcons.ChevronUp, contentDescription = moveUp)
                                    }
                                    IconButton(onClick = { moveTo(index, index + 1) }, enabled = index < order.lastIndex) {
                                        Icon(TellyIcons.ChevronDown, contentDescription = moveDown)
                                    }
                                    IconButton(onClick = { remove(ch) }) {
                                        Icon(TellyIcons.Delete, contentDescription = removeLabel)
                                    }
                                } else {
                                    IconButton(onClick = { remove(ch) }) {
                                        Icon(
                                            TellyIcons.Star,
                                            contentDescription = removeLabel,
                                            tint = c.favorite,
                                        )
                                    }
                                }
                                if (order.size > 1 && !editMode) {
                                    Box(
                                        Modifier
                                            .size(48.dp)
                                            .semantics { contentDescription = dragLabel }
                                            .pointerInput(ch.id) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        draggingId = ch.id
                                                        dragOffset = 0f
                                                    },
                                                    onDrag = { change, amount ->
                                                        change.consume()
                                                        dragOffset += amount.y
                                                        stepDrag()
                                                    },
                                                    onDragEnd = { endDrag() },
                                                    onDragCancel = { endDrag() },
                                                )
                                            }
                                            // Inner modifier: sees the down first and consumes it, so the row's own
                                            // tap / long-press (channel actions) never fires for a press on the handle.
                                            .pointerInput(Unit) {
                                                awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(TellyIcons.DragHandle, contentDescription = null, tint = secondaryContentColor())
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (manageGroups) {
        TellySheet(onDismiss = { manageGroups = false }, title = stringResource(R.string.mobile_manage_groups)) {
            FavoriteGroupsEditor(favVm = favVm, modifier = Modifier.padding(bottom = Telly.spacing.lg))
        }
    }
}
