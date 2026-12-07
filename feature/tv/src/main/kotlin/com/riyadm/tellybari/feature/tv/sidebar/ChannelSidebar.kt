package com.riyadm.tellybari.feature.tv.sidebar

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.component.FavoriteMark
import com.riyadm.tellybari.core.designsystem.component.ScrimEdge
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyIconButton
import com.riyadm.tellybari.core.designsystem.component.TellySurface
import com.riyadm.tellybari.core.designsystem.component.TellySurfaceDefaults
import com.riyadm.tellybari.core.designsystem.component.VideoScrim
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.model.SidebarWidth
import com.riyadm.tellybari.core.model.TextSize
import com.riyadm.tellybari.core.model.effectiveTextSize
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.text.latinPluralResource
import com.riyadm.tellybari.core.ui.text.latinStringResource
import com.riyadm.tellybari.feature.tv.R as TvR
import com.riyadm.tellybari.feature.tv.components.KEY_OK
import com.riyadm.tellybari.feature.tv.components.KeyHint
import com.riyadm.tellybari.feature.tv.components.KeyHintItem
import com.riyadm.tellybari.feature.tv.components.KeyHintRow
import com.riyadm.tellybari.feature.tv.components.TvChannelRow
import com.riyadm.tellybari.feature.tv.components.WholeRows
import com.riyadm.tellybari.feature.tv.components.wholeRowsEdgeFade
import com.riyadm.tellybari.feature.tv.components.backCloseHint
import com.riyadm.tellybari.feature.tv.components.containFocus
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import com.riyadm.tellybari.feature.tv.input.TvKeys
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Everything the sidebar shows. Plain data so the panel can be previewed and screenshot-tested with fakes. */
data class SidebarData(
    /**
     * The channels of the list on screen ([filter]). It starts as the Up/Down list; picking another list in the Lists column
     * only shows it — Up/Down follow it once OK tunes a channel from it (TV review 5 E).
     */
    val lineup: List<Channel>,
    val filter: ChannelFilter,
    val favoriteGroups: List<FavoriteGroup>,
    val categories: List<Facet>,
    val countries: List<Facet>,
    val languages: List<Facet>,
    val nowPlaying: Map<Long, Program>,
    val playingChannelId: Long?,
    /** The playing channel's streams failed: no now-playing bars on it, it says "Not working right now" instead. */
    val playingFailed: Boolean = false,
    /** Settings › Channels › "Channel categories" (D42): without it the Lists column offers no Categories entry. */
    val showCategories: Boolean = false,
    /** [filter]'s channels are still on their way; [lineup] is still the list shown before. */
    val loading: Boolean = false,
)

/**
 * The channel sidebar (Left by default). Two zones:
 *  - the channel list ([SidebarData.lineup]: it opens on the list Up/Down zap through; another list chosen in the Lists
 *    column is shown without changing Up/Down until OK tunes one of its channels), always visible, taking
 *    [widthFraction] of the screen;
 *  - the filter column (All / Favorites / Recently watched / Categories / Countries / Languages / Search), which
 *    slides in when the viewer presses Left in the list and slides away again with Right or Back.
 *
 * Moving focus never changes the channel; OK tunes; long-press OK or the star next to the focused row toggles the
 * favourite. A "Search channels" bar sits above the list. Back closes the filter column first; on a channel, Back moves
 * to the search bar, and Back there closes the sidebar. A "[◀] Lists" hint at the left edge and a footer
 * that follows the focused row ("[OK] Hold to add to Favorites" / "… remove from Favorites", or with the star focused
 * "[OK] Remove from Favorites") say how to reach both, so nothing has to be discovered by accident. The footer is
 * hidden while focus is in the Lists column.
 *
 * Focus is never left nowhere: when the focused row leaves the list (its favourite removed inside Favorites, a channel
 * hidden) focus moves to the row now in its place, and when the list becomes empty it moves to the Lists column.
 */
@Composable
fun ChannelSidebar(
    data: SidebarData,
    screenWidth: Dp,
    widthFraction: Float,
    compactRows: Boolean,
    initialFocusChannelId: Long?,
    startInFilters: Boolean,
    onSelectFilter: (ChannelFilter) -> Unit,
    onTune: (Channel) -> Unit,
    /** `held`: by holding OK on the row (false: OK on the star). */
    onToggleFavorite: (Channel, held: Boolean) -> Unit,
    /** Opens Search; says which control opened it, so coming back can focus that control again. */
    onSearch: (SidebarSearchOrigin) -> Unit,
    onFocusedChannel: (Long) -> Unit,
    onVisibleChannelsChanged: (List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    /** The list reopens after Search (Back there): focus the control that opened it instead of a channel. */
    returnFromSearch: SidebarSearchOrigin? = null,
) {
    val c = Telly.colors
    val motion = Telly.motion
    var filtersOpen by remember {
        mutableStateOf(startInFilters || data.lineup.isEmpty() || returnFromSearch == SidebarSearchOrigin.LISTS)
    }
    var facetPage by remember { mutableStateOf(FacetPage.ROOT) }
    // Back from Search opened in the Lists column: that column opens on its "Search channels" entry.
    var focusSearchEntry by remember { mutableStateOf(returnFromSearch == SidebarSearchOrigin.LISTS) }
    var lastFocusedId by remember { mutableStateOf(initialFocusChannelId) }
    var focusRequestId by remember { mutableStateOf<Long?>(null) }
    var starFocused by remember { mutableStateOf(false) }
    // Index of the last focused row, and whether the channel list (not the Lists column) had focus last: used to put focus
    // back on a row when the focused one leaves the list.
    var lastFocusedIndex by remember { mutableIntStateOf(-1) }
    var listOwnsFocus by remember { mutableStateOf(false) }
    var listHasFocus by remember { mutableStateOf(false) }
    var awaitingLineupFor by remember { mutableStateOf<ChannelFilter?>(null) }
    // The lineup on screen when a filter was chosen: the new one has arrived once this changes.
    var lineupWhenChosen by remember { mutableStateOf<List<Channel>?>(null) }
    val filterFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    var searchBarFocused by remember { mutableStateOf(false) }
    // Focus reaches the search bar by the viewer's own doing only: Back on a channel, a D-pad key (Up from the first row),
    // or coming back from Search. Anything else is Android handing focus to the first focusable thing because the focused
    // row left the list (a favourite removed inside Favorites, TV review 5 A): focus then goes on to the row in its place.
    var searchFocusExpected by remember { mutableStateOf(returnFromSearch == SidebarSearchOrigin.SEARCH_BAR) }
    // While Up/Down is held: the row the last accelerated step aimed at (focus may still be on its way there).
    var heldTarget by remember { mutableIntStateOf(-1) }
    // The focused row's position ("Row 1,182 of 11,423") shows only while a held key scrolls fast and a moment after,
    // never in Simple Mode: at rest the header gives the list's size, never a number that looks like a channel's (TV review 5 N).
    var fastScrollPulse by remember { mutableIntStateOf(0) }
    var showPosition by remember { mutableStateOf(false) }
    val simpleMode = Telly.simpleMode
    val currentData by rememberUpdatedState(data)
    val scope = rememberCoroutineScope()
    val paneTitle = filterLabel(data.filter)

    val startIndex = remember {
        val id = initialFocusChannelId ?: data.playingChannelId
        data.lineup.indexOfFirst { it.id == id }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (startIndex - 3).coerceAtLeast(0))

    fun focusList(preferId: Long?) {
        val lineup = currentData.lineup
        if (lineup.isEmpty()) return
        val target = lineup.firstOrNull { it.id == preferId }
            ?: lineup.firstOrNull { it.id == currentData.playingChannelId }
            ?: lineup.first()
        focusRequestId = target.id
        filtersOpen = false
    }

    // Initial focus: the playing / remembered channel, or the filter column when the list is empty. Back from Search
    // returns to the control that opened it: the search bar (Down then goes to the channel focused before) or the
    // Lists column's "Search channels".
    LaunchedEffect(Unit) {
        if (filtersOpen) {
            awaitFrame()
            filterFocus.tryRequestFocus()
        } else if (returnFromSearch == SidebarSearchOrigin.SEARCH_BAR) {
            awaitFrame()
            searchFocusExpected = true
            searchFocus.tryRequestFocus()
        } else {
            focusList(initialFocusChannelId)
        }
    }

    // After a filter is chosen, move into the new list as soon as it arrives. A big list (11k channels) can take a
    // while: focusing earlier would land on a row of the old list. Choosing the list already shown changes nothing,
    // hence the safety timeout.
    LaunchedEffect(awaitingLineupFor, data.lineup, data.loading) {
        val wanted = awaitingLineupFor ?: return@LaunchedEffect
        if (data.filter != wanted) return@LaunchedEffect
        delay(if (data.loading || data.lineup === lineupWhenChosen) LINEUP_WAIT_MAX_MS else LINEUP_SETTLE_MS)
        awaitingLineupFor = null
        if (currentData.lineup.isNotEmpty()) {
            focusList(currentData.playingChannelId)
        } else {
            filterFocus.tryRequestFocus()
        }
    }

    // The focused row left the list (removed from Favorites while showing Favorites, hidden, list refreshed): focus the
    // row that took its place, or the Lists column when nothing is left — never nothing (Down / Left would then be dead).
    LaunchedEffect(data.lineup) {
        if (!listOwnsFocus || filtersOpen || awaitingLineupFor != null) return@LaunchedEffect
        val lineup = data.lineup
        if (lineup.any { it.id == lastFocusedId }) return@LaunchedEffect
        if (lineup.isEmpty()) {
            listOwnsFocus = false
            filtersOpen = true // focuses the Lists column (below)
            return@LaunchedEffect
        }
        focusRequestId = lineup[lastFocusedIndex.coerceIn(0, lineup.lastIndex)].id
    }

    // Now-playing titles for the rows on screen only.
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } }
            .distinctUntilChanged()
            .debounce(VISIBLE_DEBOUNCE_MS)
            .collect { onVisibleChannelsChanged(it) }
    }

    BackHandler(enabled = filtersOpen && facetPage != FacetPage.ROOT) { facetPage = FacetPage.ROOT }
    BackHandler(enabled = filtersOpen && facetPage == FacetPage.ROOT && data.lineup.isNotEmpty()) { focusList(lastFocusedId) }
    // Back on a channel goes to the search bar first; Back there closes the list (the player's own Back handling).
    BackHandler(enabled = !filtersOpen && !searchBarFocused) {
        searchFocusExpected = true
        searchFocus.tryRequestFocus()
    }

    // The configured share of the screen (30-40 %), but never so narrow that names cannot be read on small canvases.
    val listWidth = (screenWidth * widthFraction).coerceAtLeast(minOf(MIN_LIST_WIDTH, screenWidth * 0.6f))
    // Larger type (Simple Mode, Large, Extra large) needs a wider column so "Recently watched" and country names are not
    // cut short; names that still do not fit take a second line (TV review 5 G).
    val filterWidth = filterColumnWidth(screenWidth, Telly.simpleMode, Telly.textScale)

    Row(
        modifier
            .fillMaxHeight()
            .semantics { this.paneTitle = paneTitle }
            .containFocus(),
    ) {
        AnimatedVisibility(
            visible = filtersOpen,
            enter = expandHorizontally(tween(motion.duration(motion.medium), easing = motion.enter)),
            exit = shrinkHorizontally(tween(motion.duration(motion.fast), easing = motion.exit)),
        ) {
            FilterColumn(
                data = data,
                page = facetPage,
                onPage = {
                    focusSearchEntry = false
                    facetPage = it
                },
                focusRequester = filterFocus,
                focusSearchEntry = focusSearchEntry,
                onSelect = { f ->
                    facetPage = FacetPage.ROOT
                    lineupWhenChosen = data.lineup
                    awaitingLineupFor = f
                    onSelectFilter(f)
                },
                onSearch = { onSearch(SidebarSearchOrigin.LISTS) },
                modifier = Modifier
                    .width(filterWidth)
                    .fillMaxHeight()
                    .background(c.surface)
                    .onFocusChanged { if (it.hasFocus) listOwnsFocus = false }
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key.nativeKeyCode == KeyEvent.KEYCODE_DPAD_RIGHT && data.lineup.isNotEmpty()) {
                            focusList(lastFocusedId)
                            true
                        } else {
                            false
                        }
                    },
            )
        }
        Box(Modifier.width(listWidth).fillMaxHeight()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(c.scrimStrong)
                    .padding(start = if (filtersOpen) Telly.spacing.sm else Telly.spacing.lg, top = Telly.spacing.tvSafeVertical)
                    .onPreviewKeyEvent { e ->
                        val code = e.key.nativeKeyCode
                        val down = e.type == KeyEventType.KeyDown
                        // A D-pad move is the viewer's own: it may take focus to the search bar (Up from the first row).
                        if (down && code in TvKeys.DPAD) searchFocusExpected = true
                        when {
                            down && code == KeyEvent.KEYCODE_DPAD_LEFT && !starFocused && !filtersOpen -> {
                                if (e.nativeKeyEvent.repeatCount == 0) {
                                    filtersOpen = true
                                }
                                true
                            }
                            // A held Up/Down speeds up after a short hold (a press still moves exactly one row).
                            down && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) && listOwnsFocus &&
                                !starFocused && !filtersOpen -> {
                                val native = e.nativeKeyEvent
                                val rows = HeldKeyStep.rows(native.eventTime - native.downTime, native.repeatCount)
                                if (native.repeatCount == 0) heldTarget = -1
                                if (rows <= 1) {
                                    false // the list's own focus move: one row
                                } else {
                                    val lineup = currentData.lineup
                                    val from = heldTarget.takeIf { focusRequestId != null && it in lineup.indices }
                                        ?: lineup.indexOfFirst { it.id == lastFocusedId }
                                    if (from >= 0) {
                                        val target = HeldKeyStep.target(from, if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1, rows, lineup.size)
                                        heldTarget = target
                                        if (target != from) focusRequestId = lineup[target].id
                                    }
                                    if (!simpleMode) {
                                        showPosition = true
                                        fastScrollPulse++
                                    }
                                    true
                                }
                            }
                            code in TvKeys.CHANNEL_UP || code in TvKeys.CHANNEL_DOWN -> {
                                if (down) {
                                    val lineup = currentData.lineup
                                    val from = lineup.indexOfFirst { it.id == lastFocusedId }.coerceAtLeast(0)
                                    val dir = if (code in TvKeys.CHANNEL_UP) -1 else 1
                                    scope.launch { pageList(listState, lineup, from, dir) { focusRequestId = it } }
                                }
                                true
                            }
                            else -> false
                        }
                    },
            ) {
                // The "[◀] Lists and search" cue has its own place beside the logo (on the next line when it does not fit),
                // so it never reads as one phrase with the list's name (TV review 4, L11).
                FlowRow(
                    Modifier.fillMaxWidth().padding(start = Telly.spacing.sm, end = Telly.spacing.lg, bottom = Telly.spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    TellyBariLockup(height = 28.dp, modifier = Modifier.padding(start = Telly.spacing.xs, end = Telly.spacing.lg))
                    // "[◀] Lists": Left opens All / Favorites / Categories / Countries / Languages / Search. A hint, not a button.
                    if (!filtersOpen) KeyHintItem(KeyHint(listOf("◀"), stringResource(TvR.string.tv_lists_and_search)), style = Telly.type.label)
                }
                // "Row 1,182 of 11,423" while a held key scrolls a long list fast (and a moment after), else "11423 channels".
                val position = data.lineup.indexOfFirst { it.id == lastFocusedId }
                    .takeIf { it >= 0 && showPosition && listHasFocus && !filtersOpen && data.lineup.size >= POSITION_MIN_ROWS }
                ListHeader(data, position = position)
                // Always visible, so viewers can see that channels can be searched. Back from any channel (or Up from the
                // first one, or Left then Search at the top of the Lists column) reaches it; Down goes back to the channel
                // that was focused; Back again closes the list.
                SidebarSearchBar(
                    onClick = { onSearch(SidebarSearchOrigin.SEARCH_BAR) },
                    modifier = Modifier
                        .padding(start = Telly.spacing.xs, end = Telly.spacing.lg, bottom = Telly.spacing.xs)
                        .focusRequester(searchFocus)
                        .onFocusChanged {
                            searchBarFocused = it.isFocused
                            if (!it.isFocused) return@onFocusChanged
                            val lineup = currentData.lineup
                            when {
                                searchFocusExpected || !listOwnsFocus -> listOwnsFocus = false
                                // Parked here because the focused row left the list: the Lists column when nothing is
                                // left, else the row now in its place (or the row itself, if it is still there).
                                lineup.isEmpty() -> {
                                    listOwnsFocus = false
                                    filtersOpen = true
                                }
                                else -> focusRequestId = (
                                    lineup.firstOrNull { c -> c.id == lastFocusedId }
                                        ?: lineup[lastFocusedIndex.coerceIn(0, lineup.lastIndex)]
                                    ).id
                            }
                            searchFocusExpected = false
                        }
                        .onPreviewKeyEvent { e ->
                            val lineup = currentData.lineup
                            if (e.type == KeyEventType.KeyDown && e.key.nativeKeyCode == KeyEvent.KEYCODE_DPAD_DOWN && lineup.isNotEmpty()) {
                                focusList(lastFocusedId?.takeIf { id -> lineup.any { it.id == id } } ?: lineup.first().id)
                                true
                            } else {
                                false
                            }
                        },
                )
                if (data.lineup.isEmpty()) {
                    Text(
                        text = stringResource(
                            when (data.filter) {
                                is ChannelFilter.Favorites -> TvR.string.tv_favorites_empty
                                ChannelFilter.Recent -> R.string.recent_empty
                                else -> R.string.list_empty
                            },
                        ),
                        style = Telly.type.body,
                        color = c.textSecondary,
                        modifier = Modifier.padding(Telly.spacing.md),
                    )
                } else {
                    // What OK does on the focused row: follows the row (add / remove) and is hidden off the list.
                    val focusedChannel = data.lineup.firstOrNull { it.id == lastFocusedId }
                    // On a channel Back goes to the search bar first (D30), so the footer says so next to what OK does.
                    val backSearch = KeyHint(listOf(stringResource(TvR.string.tv_key_back)), stringResource(TvR.string.tv_hint_search))
                    val footer = if (searchBarFocused) listOf(backCloseHint()) else focusedChannel?.takeIf { listHasFocus && !filtersOpen }?.let { ch ->
                        val ok = if (starFocused) {
                            KeyHint(listOf(KEY_OK), stringResource(if (ch.isFavorite) R.string.action_remove_favorite else R.string.action_add_favorite))
                        } else {
                            KeyHint(
                                listOf(KEY_OK),
                                stringResource(if (ch.isFavorite) TvR.string.tv_hint_hold_remove_favorite else TvR.string.tv_hint_hold_add_favorite),
                            )
                        }
                        listOf(ok, backSearch)
                    }
                    ChannelList(
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { listHasFocus = it.hasFocus },
                        data = data,
                        listState = listState,
                        compact = compactRows,
                        focusRequestId = focusRequestId,
                        bottomPadding = if (footer == null) Telly.spacing.tvSafeVertical else Telly.spacing.sm,
                        onFocusRequestHandled = { focusRequestId = null },
                        onFocused = { id, index ->
                            lastFocusedId = id
                            lastFocusedIndex = index
                            listOwnsFocus = true
                            searchFocusExpected = false
                            onFocusedChannel(id)
                        },
                        onStarFocus = { starFocused = it },
                        onTune = onTune,
                        onToggleFavorite = onToggleFavorite,
                    )
                    if (footer != null) {
                        // Two short hints on one line, or one under the other when they do not fit (large text, Bengali).
                        KeyHintRow(
                            footer,
                            style = Telly.type.label,
                            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xl),
                            modifier = Modifier.padding(start = Telly.spacing.md, end = Telly.spacing.sm, top = Telly.spacing.sm, bottom = Telly.spacing.tvSafeVertical),
                        )
                    }
                }
            }
        }
        VideoScrim(ScrimEdge.Start, Modifier.width(48.dp).fillMaxHeight())
    }

    LaunchedEffect(filtersOpen) {
        if (filtersOpen) {
            awaitFrame()
            filterFocus.tryRequestFocus()
        }
    }
    LaunchedEffect(fastScrollPulse) {
        if (!showPosition) return@LaunchedEffect
        delay(POSITION_LINGER_MS)
        showPosition = false
    }
}

internal enum class FacetPage { ROOT, CATEGORIES, COUNTRIES, LANGUAGES }

/** Where in the channel list Search was opened from. */
enum class SidebarSearchOrigin {
    /** The "Search channels" bar above the rows. */
    SEARCH_BAR,

    /** "Search channels" at the top of the Lists column. */
    LISTS,
}

/**
 * The list's share of the screen: the viewer's choice, at least Wide in Simple Mode (its larger type) and at least
 * [XL_MIN_FRACTION] with Extra large text, so names, the header and the footer keep room (TV review 4, M3).
 */
fun sidebarWidthFraction(settings: AppSettings): Float {
    var f = settings.sidebarWidth.fraction
    if (settings.simpleMode) f = maxOf(f, SidebarWidth.WIDE.fraction)
    if (settings.effectiveTextSize() == TextSize.EXTRA_LARGE) f = maxOf(f, XL_MIN_FRACTION)
    return f
}

private const val XL_MIN_FRACTION = 0.45f

private const val FILTER_FRACTION = 0.3f
private const val FILTER_FRACTION_SIMPLE = 0.38f

/**
 * The Lists column's width: 30 % of the screen at Normal text, wider as the text grows (by the text scale; at least
 * Simple Mode's 38 %), never more than 45 % (TV review 5 G: "Recently watched" and the focus ring were cut at Extra large).
 */
internal fun filterColumnWidth(screenWidth: Dp, simpleMode: Boolean, textScale: Float): Dp {
    val fraction = maxOf(FILTER_FRACTION * textScale, if (simpleMode) FILTER_FRACTION_SIMPLE else 0f).coerceAtMost(FILTER_FRACTION_MAX)
    val max = if (simpleMode || textScale > 1f) 440.dp else 340.dp
    return (screenWidth * fraction).coerceIn(260.dp, max)
}

private const val FILTER_FRACTION_MAX = 0.45f
private val MIN_LIST_WIDTH = 380.dp
private const val LINEUP_SETTLE_MS = 120L
private const val LINEUP_WAIT_MAX_MS = 3_000L
private const val VISIBLE_DEBOUNCE_MS = 150L
/** Lists at least this long show the focused row's position ("Row 1,182 of 11,423") while a held key scrolls them fast. */
private const val POSITION_MIN_ROWS = 20
/** How long the position stays after the last fast step (the key was let go). */
private const val POSITION_LINGER_MS = 2_000L

@Composable
private fun ListHeader(data: SidebarData, position: Int?) {
    val c = Telly.colors
    // The built-in group's stored name is English: let filterLabel translate it ("প্রিয়"), name only the viewer's own groups.
    val groupName = (data.filter as? ChannelFilter.Favorites)?.takeIf { it.groupId != FavoriteGroup.DEFAULT_ID }?.let { f ->
        data.favoriteGroups.firstOrNull { it.id == f.groupId }?.name
    }
    Row(
        Modifier.fillMaxWidth().padding(start = Telly.spacing.md, end = Telly.spacing.lg, bottom = Telly.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The list's name has the whole width and may take two lines (long country / category names, Bengali); the count
        // follows on the same line when it fits, else underneath, so neither is cut short and large text keeps its rows.
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            itemVerticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = filterLabel(data.filter, groupName),
                style = Telly.type.title,
                color = c.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (position != null) {
                    latinStringResource(TvR.string.tv_list_position, position + 1, data.lineup.size)
                } else {
                    latinPluralResource(R.plurals.channel_count, data.lineup.size, data.lineup.size)
                },
                style = Telly.type.caption,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A search field look-alike: OK opens channel search with the keyboard ready. */
@Composable
private fun SidebarSearchBar(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.search_hint)
    TellySurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        variant = TellyFocusVariant.Row,
        shape = CircleShape,
        colors = TellySurfaceDefaults.cardColors(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Icon(TellyIcons.Search, contentDescription = null, modifier = Modifier.size(26.dp))
            Text(text = label, style = Telly.type.body, color = LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChannelList(
    modifier: Modifier,
    data: SidebarData,
    listState: LazyListState,
    compact: Boolean,
    focusRequestId: Long?,
    bottomPadding: Dp,
    onFocusRequestHandled: () -> Unit,
    onFocused: (id: Long, index: Int) -> Unit,
    onStarFocus: (Boolean) -> Unit,
    onTune: (Channel) -> Unit,
    onToggleFavorite: (Channel, held: Boolean) -> Unit,
) {
    // Bring a requested row into view first; the row itself takes focus once it is composed.
    LaunchedEffect(focusRequestId) {
        val id = focusRequestId ?: return@LaunchedEffect
        val index = data.lineup.indexOfFirst { it.id == id }
        if (index < 0) {
            onFocusRequestHandled()
            return@LaunchedEffect
        }
        val visible = listState.layoutInfo.visibleItemsInfo
        val fullyVisible = visible.any { it.index == index } && visible.firstOrNull()?.index != index && visible.lastOrNull()?.index != index
        if (!fullyVisible) listState.scrollToItem((index - rowsAbove(listState)).coerceAtLeast(0))
    }
    // Moving focus scrolls by whole rows, so the first row always starts cleanly under the search bar instead of a half
    // row peeking out (TV review 4, L11); rows that run off the bottom fade out instead of being sliced; the last row can
    // scroll clear of the screen's overscan area.
    WholeRows(listState) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = Telly.spacing.xs, end = Telly.spacing.sm, top = Telly.spacing.sm, bottom = bottomPadding),
        modifier = modifier
            .fillMaxWidth()
            .wholeRowsEdgeFade(listState, Telly.colors.scrimStrong, Telly.spacing.listEdgeFade),
    ) {
        itemsIndexed(data.lineup, key = { _, ch -> ch.id }, contentType = { _, _ -> 0 }) { index, channel ->
            val playingHere = channel.id == data.playingChannelId
            SidebarRow(
                channel = channel,
                nowTitle = data.nowPlaying[channel.id]?.title,
                isPlaying = playingHere && !data.playingFailed,
                notWorking = channel.isTemporarilyUnavailable || (playingHere && data.playingFailed),
                compact = compact,
                requestFocus = channel.id == focusRequestId,
                onFocusRequestHandled = onFocusRequestHandled,
                onFocused = { onFocused(channel.id, index) },
                onStarFocus = onStarFocus,
                onClick = { onTune(channel) },
                onToggleFavorite = { held -> onToggleFavorite(channel, held) },
            )
        }
    }
    }
}


@Composable
private fun SidebarRow(
    channel: Channel,
    nowTitle: String?,
    isPlaying: Boolean,
    notWorking: Boolean,
    compact: Boolean,
    requestFocus: Boolean,
    onFocusRequestHandled: () -> Unit,
    onFocused: () -> Unit,
    onStarFocus: (Boolean) -> Unit,
    onClick: () -> Unit,
    onToggleFavorite: (held: Boolean) -> Unit,
) {
    val rowFocus = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    var starHasFocus by remember { mutableStateOf(false) }
    val favoriteAction = stringResource(if (channel.isFavorite) R.string.action_remove_favorite else R.string.action_add_favorite)
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            awaitFrame()
            rowFocus.tryRequestFocus()
            onFocusRequestHandled()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { hasFocus = it.hasFocus }
            // With the star focused the row keeps a highlight, and its second line says what OK on the star does.
            .then(if (starHasFocus) Modifier.background(Telly.colors.surfaceHigh, RoundedCornerShape(Telly.radius.md)) else Modifier)
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TvChannelRow(
            channel = channel.copy(isFavorite = false), // the star column on the right shows favourites
            onClick = onClick,
            onLongClick = { onToggleFavorite(true) },
            nowTitle = if (starHasFocus) favoriteAction else nowTitle,
            isPlaying = isPlaying,
            compact = compact,
            dense = true,
            notWorking = notWorking && !starHasFocus,
            uniformHeight = true,
            modifier = Modifier
                .weight(1f)
                .focusRequester(rowFocus)
                .onFocusChanged { if (it.isFocused) onFocused() },
        )
        Box(Modifier.width(46.dp), contentAlignment = Alignment.Center) {
            if (hasFocus) {
                TellyIconButton(
                    icon = if (channel.isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
                    contentDescription = favoriteAction,
                    onClick = { onToggleFavorite(false) },
                    selected = channel.isFavorite,
                    size = 40.dp,
                    modifier = Modifier.onFocusChanged {
                        starHasFocus = it.isFocused
                        onStarFocus(it.isFocused)
                    },
                )
            } else if (channel.isFavorite) {
                FavoriteMark()
            }
        }
    }
}

/** Rows to keep above a row brought into view: up to three, fewer when only a few rows fit (640 x 360 dp). */
private fun rowsAbove(state: LazyListState): Int = ((state.layoutInfo.visibleItemsInfo.size - 1) / 2).coerceIn(0, 3)

/** CH+/CH- (and Page Up/Down) in the list move focus a whole page from [from]. */
private suspend fun pageList(state: LazyListState, lineup: List<Channel>, from: Int, direction: Int, focus: (Long) -> Unit) {
    if (lineup.isEmpty()) return
    val page = (state.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
    val target = (from + direction * page).coerceIn(0, lineup.lastIndex)
    state.scrollToItem((target - rowsAbove(state)).coerceAtLeast(0))
    focus(lineup[target].id)
}
