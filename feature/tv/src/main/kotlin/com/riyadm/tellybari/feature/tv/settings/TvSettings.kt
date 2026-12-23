package com.riyadm.tellybari.feature.tv.settings

import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.component.TellyTvSurface
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.settings.SourceText
import com.riyadm.tellybari.core.ui.settings.sourceOrigin
import com.riyadm.tellybari.core.ui.text.latinPluralResource
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.tv.TvBrowseViewModel
import com.riyadm.tellybari.feature.tv.components.TvChannelRow
import com.riyadm.tellybari.feature.tv.components.TvScreen
import com.riyadm.tellybari.feature.tv.components.WholeRows
import com.riyadm.tellybari.feature.tv.components.WholeRowsBringIntoViewSpec
import com.riyadm.tellybari.feature.tv.components.wholeRowsEdgeFade
import com.riyadm.tellybari.feature.tv.components.TvToastState
import com.riyadm.tellybari.feature.tv.components.displayZone
import com.riyadm.tellybari.feature.tv.components.rememberTimeFormat
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import com.riyadm.tellybari.feature.tv.player.diagnosticsRows
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.launch
import com.riyadm.tellybari.feature.tv.R as TvR

/**
 * Two-pane settings: sections on the left, the selected section's rows on the right. Moving through the sections
 * previews them; Right (or OK) enters the rows; Left returns. Every row writes through immediately (no Save step).
 * Sub-pages (pickers, lists) open in the right pane; Back closes them one at a time, then returns to the sections,
 * then leaves Settings.
 */
@Composable
fun TvSettings(
    vm: SettingsViewModel,
    watchVm: WatchViewModel,
    browseVm: TvBrowseViewModel,
    backup: BackupController,
    toast: TvToastState,
    onOpenHome: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val watch by watchVm.state.collectAsStateWithLifecycle()
    val times = rememberTimeFormat(settings.displayZone())
    val sections = visibleSections(settings)
    var sectionName by rememberSaveable { mutableStateOf(SettingsSection.GENERAL.name) }
    val section = SettingsSection.valueOf(sectionName).takeIf { it in sections } ?: SettingsSection.GENERAL
    val pages = remember { mutableStateListOf<SettingsPage>() }
    val returnKeys = remember { mutableStateListOf<String>() }
    var restoreKey by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<SettingsDialogState?>(null) }
    var parentalUnlocked by remember { mutableStateOf(false) }
    // Unblocking a channel while a PIN is set asks for the PIN first (blocking is a parental control).
    var pendingUnblock by remember { mutableStateOf<Long?>(null) }
    var rightHasFocus by remember { mutableStateOf(false) }
    var lastRightKey by remember { mutableStateOf<String?>(null) }
    var dialogWasOpen by remember { mutableStateOf(false) }
    // Sections follow focus only when the viewer moves with Up/Down. When a focused row disappears (a sub-page or
    // dialog opens/closes) Compose re-assigns focus by itself; that must never switch the section.
    var lastSectionKeyAt by remember { mutableLongStateOf(0L) }
    val sectionFocus = remember { SettingsSection.entries.associateWith { FocusRequester() } }
    val rightEntry = remember { FocusRequester() }
    val rightGroup = remember { FocusRequester() }
    // Focus guardian: true while anything on this screen (outside dialogs) has focus.
    var screenHasFocus by remember { mutableStateOf(false) }
    var screenHadFocus by remember { mutableStateOf(false) }
    var rightWasFocused by remember { mutableStateOf(false) }
    // When the viewer last pressed a D-pad direction, and when code last meant to focus the sections (Back / Left /
    // opening the screen). A section that takes focus at any other moment got it from Compose because the focused row
    // on the right disappeared (a source deleted, PIN rows replaced): focus goes back to the right pane instead.
    var lastDirectionKeyAt by remember { mutableLongStateOf(0L) }
    var sectionsIntentAt by remember { mutableLongStateOf(0L) }
    // Set when a new app language is chosen. Changing the language recreates the activity; this flag survives that, so
    // the new screen comes back on General › Language (and says so) instead of dropping the viewer onto live TV.
    var languageJustChanged by rememberSaveable { mutableStateOf(false) }
    val resources = LocalResources.current

    LaunchedEffect(Unit) { backup.refreshDownloadsBackups() }

    val sectionsState = androidx.compose.foundation.lazy.rememberLazyListState()

    /**
     * Back/Left to the section list: bring the selected section into view first (its row may be scrolled away), keeping
     * it in the middle rather than jumping it to the top, so the list does not seem to move under the viewer.
     */
    fun focusSections() {
        sectionsIntentAt = SystemClock.uptimeMillis()
        rightWasFocused = false
        if (sectionFocus[section]?.tryRequestFocus() == true) return
        scope.launch {
            sectionsState.scrollToItem((sections.indexOf(section) - 2).coerceAtLeast(0))
            repeat(8) {
                awaitFrame()
                if (sectionFocus[section]?.tryRequestFocus() == true) return@launch
            }
        }
    }

    fun openPage(page: SettingsPage, fromKey: String) {
        returnKeys += fromKey
        pages += page
        restoreKey = null
    }

    fun popPage() {
        if (pages.isEmpty()) return
        pages.removeAt(pages.lastIndex)
        restoreKey = returnKeys.removeLastOrNull()
    }

    fun handleBack() {
        when {
            pages.isNotEmpty() -> popPage()
            rightHasFocus -> focusSections()
            else -> onBack()
        }
    }

    val env = SettingsEnv(
        vm = vm,
        browseVm = browseVm,
        settings = settings,
        currentChannel = watch.channel,
        backup = backup,
        toast = toast,
        times = times,
        parentalUnlocked = parentalUnlocked,
        openDialog = { dialog = it },
        onOpenHome = onOpenHome,
        clearImageCache = vm::clearImageCache,
        onLanguageChosen = { languageJustChanged = true },
        watchVm = watchVm,
    )

    TvScreen(title = stringResource(R.string.settings_title), onBack = ::handleBack) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        // 1280 x 720 at xhdpi leaves 544 dp: a slimmer, text-only section list so the setting rows keep room to read.
        val narrow = maxWidth < NARROW_SETTINGS_WIDTH
        // Extra large text gets one more summary line, so long (Bengali) summaries are read in full (TV review 4, L7).
        val extraLine = if (Telly.textScale >= XL_TEXT_SCALE) 1 else 0
        CompositionLocalProvider(LocalSummaryLines provides (if (narrow) SUMMARY_LINES_NARROW else SUMMARY_LINES) + extraLine) {
        Row(
            Modifier
                .fillMaxSize()
                .onFocusChanged {
                    screenHasFocus = it.hasFocus
                    if (it.hasFocus) screenHadFocus = true
                }
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key.nativeKeyCode in DpadDirectionCodes) lastDirectionKeyAt = SystemClock.uptimeMillis()
                    false
                },
            horizontalArrangement = Arrangement.spacedBy(if (narrow) Telly.spacing.sm else Telly.spacing.xl),
        ) {
            // Left: sections. The list scrolls to follow focus only while the viewer moves with Up/Down: when a sub-page
            // or dialog replaces the focused row, Compose briefly parks focus on a section, and following that made the
            // list jump between sub-pages. It scrolls by whole rows (D41), so no sliced section sits under the top edge
            // (TV review 5, L3: seen at Extra large text in Simple Mode).
            val fadePx = with(LocalDensity.current) { Telly.spacing.listEdgeFade.toPx() }
            val sectionSpec = remember(sectionsState, fadePx) {
                val wholeRows = WholeRowsBringIntoViewSpec(sectionsState, fadePx)
                object : BringIntoViewSpec {
                    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                        if (SystemClock.uptimeMillis() - lastSectionKeyAt < SECTION_FOLLOW_WINDOW_MS) {
                            wholeRows.calculateScrollDistance(offset, size, containerSize)
                        } else {
                            0f
                        }
                }
            }
            CompositionLocalProvider(LocalBringIntoViewSpec provides sectionSpec) {
            LazyColumn(
                state = sectionsState,
                contentPadding = PaddingValues(
                    start = Telly.spacing.listFocusPadding,
                    end = Telly.spacing.listFocusPadding,
                    top = Telly.spacing.listFocusPadding,
                    bottom = Telly.spacing.listFocusPadding + Telly.spacing.tvSafeVertical,
                ),
                modifier = Modifier
                    .width(if (narrow) 240.dp else 320.dp)
                    .fillMaxHeight()
                    .wholeRowsEdgeFade(sectionsState, Telly.colors.background, Telly.spacing.listEdgeFade)
                    .onPreviewKeyEvent { e ->
                        val code = e.key.nativeKeyCode
                        if (e.type == KeyEventType.KeyDown && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
                            lastSectionKeyAt = SystemClock.uptimeMillis()
                        }
                        if (e.type == KeyEventType.KeyDown && code == KeyEvent.KEYCODE_DPAD_RIGHT) rightEntry.tryRequestFocus() else false
                    },
            ) {
                itemsIndexed(sections, key = { _, s -> s.name }) { _, s ->
                    TellyListItem(
                        headline = sectionTitle(s),
                        supporting = sectionSummary(s),
                        selected = s == section,
                        onClick = { rightEntry.tryRequestFocus() },
                        headlineMaxLines = 2,
                        leading = if (narrow) null else { { Icon(sectionIcon(s), contentDescription = null, modifier = Modifier.size(26.dp)) } },
                        modifier = Modifier
                            .focusRequester(sectionFocus.getValue(s))
                            .onFocusChanged {
                                if (!it.isFocused) return@onFocusChanged
                                val now = SystemClock.uptimeMillis()
                                val intended = now - lastDirectionKeyAt < SECTION_FOLLOW_WINDOW_MS || now - sectionsIntentAt < SECTIONS_INTENT_MS
                                if (!intended && rightWasFocused && dialog == null) {
                                    scope.launch {
                                        awaitFrame()
                                        if (!rightEntry.tryRequestFocus()) rightGroup.tryRequestFocus()
                                    }
                                    return@onFocusChanged
                                }
                                if (intended) rightWasFocused = false
                                val byViewer = now - lastSectionKeyAt < SECTION_FOLLOW_WINDOW_MS
                                if (s != section && byViewer) {
                                    sectionName = s.name
                                    pages.clear()
                                    returnKeys.clear()
                                }
                            },
                    )
                }
            }
            }
            // Right: the section or a sub-page.
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onFocusChanged {
                        rightHasFocus = it.hasFocus
                        if (it.hasFocus) rightWasFocused = true
                    }
                    .focusRequester(rightGroup)
                    .focusRestorer()
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key.nativeKeyCode == KeyEvent.KEYCODE_DPAD_LEFT && pages.isEmpty()) {
                            focusSections()
                            true
                        } else {
                            false
                        }
                    },
            ) {
                // Every section and sub-page has its own list (and scroll position): a new one starts at the top, never
                // where the previous section was scrolled to.
                val shownPage = pages.lastOrNull() ?: SettingsPage.Section(section)
                key(shownPage) {
                when (val page = shownPage) {
                    is SettingsPage.Section -> ItemsPage(
                        title = sectionTitle(page.section),
                        items = sectionItems(page.section, env),
                        entry = rightEntry,
                        restoreKey = restoreKey,
                        // The About logo sits in the title row, which never scrolls: as the first list row it was sliced
                        // under the title once the page scrolled to "Check for updates" (TV review 4).
                        titleTrailing = if (page.section == SettingsSection.ABOUT) {
                            { TellyBariLockup(height = 32.dp) }
                        } else {
                            null
                        },
                        onOpen = { item, p -> openPage(p, item.key) },
                        onOpenChoice = { item -> openPage(SettingsPage.Choice(page.section, item.key), item.key) },
                        onItemFocused = { lastRightKey = it },
                    )
                    is SettingsPage.Choice -> {
                        val item = sectionItems(page.section, env).firstOrNull { it.key == page.itemKey } as? SettingItem.Choice
                        if (item == null) {
                            LaunchedEffect(Unit) { popPage() }
                        } else {
                            ChoicePage(item, rightEntry) { id ->
                                item.onChoose(id)
                                popPage()
                            }
                        }
                    }
                    SettingsPage.HiddenChannels -> ChannelUndoPage(
                        title = stringResource(R.string.settings_hidden_channels),
                        channelsFlow = vm.hiddenChannels,
                        emptyText = stringResource(R.string.settings_none_hidden),
                        explanation = stringResource(R.string.hide_channel_summary),
                        actionLabel = stringResource(R.string.action_unhide_channel),
                        entry = rightEntry,
                        onAction = { vm.setHidden(it, false) },
                    )
                    SettingsPage.BlockedChannels -> ChannelUndoPage(
                        title = stringResource(R.string.settings_blocked_channels),
                        channelsFlow = vm.blockedChannels,
                        emptyText = stringResource(R.string.settings_none_blocked),
                        explanation = stringResource(R.string.block_channel_summary),
                        actionLabel = stringResource(R.string.action_unblock_channel),
                        entry = rightEntry,
                        onAction = { id ->
                            if (settings.parentalPinHash != null && !parentalUnlocked) {
                                pendingUnblock = id
                                dialog = SettingsDialogState.Pin(PinFlow.UNLOCK)
                            } else {
                                vm.setBlocked(id, false)
                            }
                        },
                    )
                    SettingsPage.FavoriteGroups -> {
                        val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
                        val favoritesLabel = stringResource(R.string.filter_favorites)
                        ItemsPage(
                            title = stringResource(R.string.settings_favorite_groups),
                            items = listOf<SettingItem>(
                                SettingItem.Action("new", stringResource(R.string.settings_new_group), icon = TellyIcons.Plus) {
                                    dialog = SettingsDialogState.Text(TextKind.NEW_GROUP)
                                },
                            ) + groups.sortedBy { it.position }.map { g ->
                                SettingItem.Link(
                                    "g${g.id}",
                                    if (g.id == FavoriteGroup.DEFAULT_ID) favoritesLabel else g.name,
                                    SettingsPage.FavoriteGroup(g.id),
                                    summary = latinPluralResource(R.plurals.channel_count, g.channelCount, g.channelCount),
                                    icon = TellyIcons.Star,
                                )
                            },
                            entry = rightEntry,
                            restoreKey = restoreKey,
                            onOpen = { item, p -> openPage(p, item.key) },
                            onOpenChoice = {},
                            onItemFocused = { lastRightKey = it },
                        )
                    }
                    is SettingsPage.FavoriteGroup -> {
                        val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
                        val group = groups.firstOrNull { it.id == page.id }
                        val isDefault = page.id == FavoriteGroup.DEFAULT_ID
                        val name = if (isDefault) stringResource(R.string.filter_favorites) else group?.name.orEmpty()
                        ItemsPage(
                            title = name,
                            items = buildList {
                                add(SettingItem.Link("reorder", stringResource(TvR.string.tv_reorder), SettingsPage.ReorderGroup(page.id), icon = TellyIcons.DragHandle))
                                if (!isDefault && group != null) {
                                    add(SettingItem.Action("rename", stringResource(R.string.action_rename), icon = TellyIcons.Edit) {
                                        dialog = SettingsDialogState.Text(TextKind.RENAME_GROUP, page.id, group.name)
                                    })
                                    add(SettingItem.Action("delete", stringResource(R.string.action_delete), icon = TellyIcons.Delete) {
                                        dialog = SettingsDialogState.DeleteGroup(page.id, group.name)
                                    })
                                }
                            },
                            entry = rightEntry,
                            restoreKey = restoreKey,
                            onOpen = { item, p -> openPage(p, item.key) },
                            onOpenChoice = {},
                            onItemFocused = { lastRightKey = it },
                        )
                    }
                    is SettingsPage.ReorderGroup -> ReorderPage(page.id, browseVm, rightEntry)
                    SettingsPage.Playlists -> {
                        val sources by vm.playlistSources.collectAsStateWithLifecycle()
                        val refresh by vm.playlistRefresh.collectAsStateWithLifecycle()
                        val items = listOf<SettingItem>(
                            SettingItem.Action("add", stringResource(R.string.settings_add_source), icon = TellyIcons.Plus) {
                                dialog = SettingsDialogState.AddSource
                            },
                        ) + sources.map { p -> sourceItem(p, refresh is RefreshState.Running) { dialog = SettingsDialogState.Playlist(p) } }
                        ItemsPage(stringResource(R.string.settings_playlists), items, rightEntry, restoreKey, onOpen = { _, _ -> }, onOpenChoice = {}, onItemFocused = { lastRightKey = it })
                    }
                    SettingsPage.EpgSources -> {
                        val sources by vm.epgSources.collectAsStateWithLifecycle()
                        val epgRefresh by vm.epgRefresh.collectAsStateWithLifecycle()
                        val on = stringResource(R.string.settings_on)
                        val off = stringResource(R.string.settings_off)
                        val fromPlaylist = stringResource(R.string.settings_epg_source_playlist)
                        val titles = remember(sources) { SourceText.guideTitles(sources) }
                        val items = listOf<SettingItem>(
                            SettingItem.Action("add", stringResource(R.string.settings_add_epg), icon = TellyIcons.Plus) {
                                dialog = SettingsDialogState.Text(TextKind.ADD_EPG)
                            },
                        ) + sources.map { e ->
                            SettingItem.Action(
                                "e${e.id}",
                                titles.getValue(e.id),
                                summary = listOfNotNull(
                                    if (e.enabled) on else off,
                                    epgStatus(e, epgRefresh, times),
                                    fromPlaylist.takeIf { e.fromPlaylist },
                                ).joinToString(" · "),
                                icon = TellyIcons.Guide,
                            ) { dialog = SettingsDialogState.Epg(e, titles.getValue(e.id)) }
                        }
                        ItemsPage(stringResource(R.string.settings_epg_sources), items, rightEntry, restoreKey, onOpen = { _, _ -> }, onOpenChoice = {}, onItemFocused = { lastRightKey = it })
                    }
                    SettingsPage.LockedCategories -> {
                        val categories by vm.categories.collectAsStateWithLifecycle()
                        val items = categories.map { f ->
                            SettingItem.Toggle("c${f.id}", settingsCategoryLabel(f.id), f.id in settings.restrictedCategories) { on ->
                                vm.update { s -> s.copy(restrictedCategories = if (on) s.restrictedCategories + f.id else s.restrictedCategories - f.id) }
                            }
                        }
                        ItemsPage(stringResource(R.string.settings_parental_categories), items, rightEntry, restoreKey, onOpen = { _, _ -> }, onOpenChoice = {}, onItemFocused = { lastRightKey = it })
                    }
                    SettingsPage.PlaybackDetails -> {
                        val details by watchVm.diagnostics.collectAsStateWithLifecycle()
                        val none = stringResource(R.string.diag_none)
                        ItemsPage(
                            stringResource(R.string.quick_diagnostics),
                            diagnosticsRows(details, none).mapIndexed { i, (label, value) -> SettingItem.Info("diag$i", label, value) },
                            rightEntry,
                            restoreKey,
                            onOpen = { _, _ -> },
                            onOpenChoice = {},
                            onItemFocused = { lastRightKey = it },
                        )
                    }
                    SettingsPage.Libraries -> {
                        val license = stringResource(TvR.string.tv_apache_license)
                        ItemsPage(
                            stringResource(R.string.about_third_party),
                            ThirdPartyLibraries.mapIndexed { i, name -> SettingItem.Info("lib$i", name, license) },
                            rightEntry,
                            restoreKey,
                            onOpen = { _, _ -> },
                            onOpenChoice = {},
                            onItemFocused = { lastRightKey = it },
                        )
                    }
                }
                }
            }
        }
        }
        }
    }

    // Start with the selected section focused (brought into view first: the list only follows focus for Up/Down) — or,
    // right after a language change, on the Language row it was changed from.
    LaunchedEffect(Unit) {
        if (languageJustChanged) {
            languageJustChanged = false
            sectionName = SettingsSection.GENERAL.name
            pages.clear()
            returnKeys.clear()
            restoreKey = LANGUAGE_KEY
            toast.show(resources.getString(TvR.string.tv_language_changed))
            repeat(8) {
                awaitFrame()
                if (rightEntry.tryRequestFocus()) return@LaunchedEffect
            }
        }
        sectionsIntentAt = SystemClock.uptimeMillis()
        val index = sections.indexOf(section)
        if (sectionsState.layoutInfo.visibleItemsInfo.none { it.index == index }) sectionsState.scrollToItem((index - 2).coerceAtLeast(0))
        repeat(8) {
            awaitFrame()
            if (sectionFocus.getValue(section).tryRequestFocus()) return@LaunchedEffect
        }
    }
    // After a sub-page opens or closes, focus its first row or the row that opened it.
    LaunchedEffect(pages.size) {
        if (pages.isEmpty() && restoreKey == null) return@LaunchedEffect
        repeat(8) {
            awaitFrame()
            if (rightEntry.tryRequestFocus()) return@LaunchedEffect
        }
    }

    // Focus guardian: when the focused row disappears (a source was deleted, the PIN rows changed, a list refreshed)
    // focus must not drop out of the screen — the next key press would then land on an unrelated section. Put it back
    // in the pane the viewer was using.
    LaunchedEffect(screenHasFocus, dialog == null) {
        if (screenHasFocus || !screenHadFocus || dialog != null) return@LaunchedEffect
        repeat(8) {
            awaitFrame()
            if (screenHasFocus) return@LaunchedEffect
            sectionsIntentAt = SystemClock.uptimeMillis() // a fallback onto the sections is deliberate here
            val ok = if (rightWasFocused) {
                rightEntry.tryRequestFocus() || sectionFocus.getValue(section).tryRequestFocus()
            } else {
                sectionFocus.getValue(section).tryRequestFocus() || rightEntry.tryRequestFocus()
            }
            if (ok) return@LaunchedEffect
        }
    }

    // A closed dialog took its focused button with it: put focus back on the row that opened it.
    LaunchedEffect(dialog == null) {
        if (dialog != null) {
            dialogWasOpen = true
            return@LaunchedEffect
        }
        if (!dialogWasOpen) return@LaunchedEffect
        dialogWasOpen = false
        repeat(8) {
            awaitFrame()
            if (rightEntry.tryRequestFocus()) return@LaunchedEffect
        }
    }

    dialog?.let { d ->
        SettingsDialogHost(
            dialog = d,
            vm = vm,
            backup = backup,
            toast = toast,
            onUnlocked = {
                parentalUnlocked = true
                pendingUnblock?.let { vm.setBlocked(it, false) }
                pendingUnblock = null
            },
            onGroupDeleted = { popPage() },
            onDismiss = {
                // Hand focus back to the row that opened the dialog before the dialog leaves composition.
                pendingUnblock = null
                restoreKey = lastRightKey
                rightGroup.tryRequestFocus()
                dialog = null
            },
        )
    }
}

/** An entry row this close to the top is shown with the page scrolled to the very top. */
private const val ENTRY_ROWS_AT_TOP = 3

/** A list of setting rows. [entry] is attached to the row to focus when entering the page. */
@Composable
private fun ItemsPage(
    title: String,
    items: List<SettingItem>,
    entry: FocusRequester,
    restoreKey: String?,
    onOpen: (SettingItem, SettingsPage) -> Unit,
    onOpenChoice: (SettingItem.Choice) -> Unit,
    /** Shown at the end of the title row (fixed, never scrolled away or cut). */
    titleTrailing: (@Composable () -> Unit)? = null,
    onItemFocused: (String) -> Unit = {},
) {
    if (titleTrailing == null) {
        PageTitle(title)
    } else {
        Row(
            Modifier.fillMaxWidth().padding(end = Telly.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            PageTitle(title)
            Box(Modifier.padding(bottom = Telly.spacing.sm)) { titleTrailing() }
        }
    }
    val entryIndex = items.indexOfFirst { it.key == restoreKey }.coerceAtLeast(0)
    // A page opens at the top; coming back to it (Back from a sub-page) it opens with the row that led there in view.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = if (entryIndex <= ENTRY_ROWS_AT_TOP) 0 else entryIndex - 2,
    )
    // Rows scroll whole (no half row under the page title); rows running off the bottom fade out instead of being cut
    // mid-glyph at the screen edge.
    WholeRows(listState) {
    LazyColumn(
        state = listState,
        contentPadding = settingsListPadding(),
        verticalArrangement = Arrangement.spacedBy(settingsRowGap()),
        modifier = Modifier.fillMaxSize().wholeRowsEdgeFade(listState, Telly.colors.background, Telly.spacing.listEdgeFade),
    ) {
        itemsIndexed(items, key = { _, it -> it.key }) { i, item ->
            SettingRow(
                item = item,
                modifier = (if (i == entryIndex) Modifier.focusRequester(entry) else Modifier)
                    .onFocusChanged { if (it.isFocused) onItemFocused(item.key) },
                onOpen = { onOpen(item, it) },
                onOpenChoice = { onOpenChoice(item as SettingItem.Choice) },
            )
        }
    }
    }
}

@Composable
private fun PageTitle(title: String) {
    Text(
        text = title,
        style = Telly.type.headline,
        color = Telly.colors.textPrimary,
        modifier = Modifier.padding(start = Telly.spacing.lg, bottom = Telly.spacing.sm).semantics { heading() },
    )
}

@Composable
internal fun SettingRow(item: SettingItem, modifier: Modifier, onOpen: (SettingsPage) -> Unit, onOpenChoice: () -> Unit) {
    when (item) {
        is SettingItem.Toggle -> TellyListItem(
            headline = item.title,
            headlineMaxLines = 2,
            supporting = listOfNotNull(item.includedBy, item.summary).joinToString(" · ").ifEmpty { null },
            supportingMaxLines = maxOf(item.summaryLines ?: 0, LocalSummaryLines.current),
            // A row another setting already turns on explains itself on OK (its onToggle), never a press that does nothing.
            onClick = { item.onToggle(!item.checked) },
            trailing = { OnOffPill(item.checked) },
            modifier = modifier,
        )
        is SettingItem.Choice -> TellyListItem(
            headline = item.title,
            headlineMaxLines = 2,
            // The value on its own line: a summary written after it read as part of the value.
            supporting = listOfNotNull(item.value, item.summary).joinToString("\n"),
            supportingMaxLines = LocalSummaryLines.current,
            onClick = onOpenChoice,
            trailing = { Icon(TellyIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(22.dp)) },
            modifier = modifier,
        )
        is SettingItem.Action -> TellyListItem(
            headline = item.title,
            headlineMaxLines = 2,
            supporting = item.summary,
            supportingMaxLines = maxOf(item.summaryLines ?: 0, LocalSummaryLines.current),
            onClick = item.onClick,
            enabled = item.enabled,
            leading = item.icon?.let { icon -> { Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp)) } },
            modifier = modifier,
        )
        is SettingItem.Link -> TellyListItem(
            headline = item.title,
            headlineMaxLines = 2,
            supporting = item.summary,
            supportingMaxLines = LocalSummaryLines.current,
            onClick = { onOpen(item.page) },
            leading = item.icon?.let { icon -> { Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp)) } },
            trailing = { Icon(TellyIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(22.dp)) },
            modifier = modifier,
        )
        is SettingItem.Info -> InfoRow(item, modifier)
    }
}

/** "On"/"Off" written out, with a filled/outlined pill: state is never colour alone. */
@Composable
internal fun OnOffPill(on: Boolean) {
    val content = LocalContentColor.current
    val c = Telly.colors
    Text(
        text = stringResource(if (on) R.string.settings_on else R.string.settings_off),
        style = Telly.type.label,
        color = if (on) c.onAccent else content,
        modifier = Modifier
            .then(if (on) Modifier.background(c.accentBright, CircleShape) else Modifier.border(1.5.dp, content.copy(alpha = 0.6f), CircleShape))
            .padding(horizontal = Telly.spacing.md, vertical = Telly.spacing.xs),
    )
}

/** Read-only text row. Focusable (OK does nothing) so long pages scroll with the D-pad. */
@Composable
private fun InfoRow(item: SettingItem.Info, modifier: Modifier) {
    TellyTvSurface(onClick = {}, modifier = modifier.fillMaxWidth(), variant = TellyFocusVariant.Row) {
        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm)) {
            Text(text = item.title, style = Telly.type.rowTitle, color = LocalContentColor.current)
            item.text?.let { Text(text = it, style = Telly.type.body, color = secondaryContentColor()) }
        }
    }
}

@Composable
private fun ChoicePage(item: SettingItem.Choice, entry: FocusRequester, onChoose: (String) -> Unit) {
    PageTitle(item.title)
    item.summary?.let {
        Text(text = it, style = Telly.type.caption, color = Telly.colors.textSecondary, modifier = Modifier.padding(start = Telly.spacing.lg, bottom = Telly.spacing.sm))
    }
    val selectedIndex = item.options.indexOfFirst { it.first == item.selectedId }.coerceAtLeast(0)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 3).coerceAtLeast(0))
    WholeRows(listState) {
    LazyColumn(
        state = listState,
        contentPadding = settingsListPadding(),
        verticalArrangement = Arrangement.spacedBy(settingsRowGap()),
        modifier = Modifier.fillMaxSize().wholeRowsEdgeFade(listState, Telly.colors.background, Telly.spacing.listEdgeFade),
    ) {
        itemsIndexed(item.options, key = { _, o -> o.first }) { i, (id, label) ->
            TellyListItem(
                headline = label,
                selected = id == item.selectedId,
                onClick = { onChoose(id) },
                modifier = if (i == selectedIndex) Modifier.focusRequester(entry) else Modifier,
            )
        }
    }
    }
}

@Composable
private fun ChannelUndoPage(
    title: String,
    channelsFlow: kotlinx.coroutines.flow.StateFlow<List<com.riyadm.tellybari.core.model.Channel>>,
    emptyText: String,
    explanation: String,
    actionLabel: String,
    entry: FocusRequester,
    onAction: (Long) -> Unit,
) {
    val channels by channelsFlow.collectAsStateWithLifecycle()
    PageTitle(title)
    Text(
        text = explanation,
        style = Telly.type.caption,
        color = Telly.colors.textSecondary,
        modifier = Modifier.padding(start = Telly.spacing.lg, bottom = Telly.spacing.sm),
    )
    if (channels.isEmpty()) {
        // Keep a focus target so Back/Left behave and the viewer is not stranded.
        InfoRow(SettingItem.Info("empty", emptyText), Modifier.focusRequester(entry))
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    WholeRows(listState) {
    LazyColumn(
        state = listState,
        contentPadding = settingsListPadding(),
        verticalArrangement = Arrangement.spacedBy(settingsRowGap()),
        modifier = Modifier.fillMaxSize().wholeRowsEdgeFade(listState, Telly.colors.background, Telly.spacing.listEdgeFade),
    ) {
        itemsIndexed(channels, key = { _, c -> c.id }) { i, ch ->
            TvChannelRow(
                channel = ch,
                onClick = { onAction(ch.id) },
                nowTitle = actionLabel,
                modifier = if (i == 0) Modifier.focusRequester(entry) else Modifier,
                trailing = { Icon(TellyIcons.Eye, contentDescription = null, modifier = Modifier.size(22.dp)) },
            )
        }
    }
    }
}

/** Favourite group order: OK picks a channel up, Up/Down move it, OK or Back puts it down. Saved on every move. */
@Composable
private fun ReorderPage(groupId: Long, browseVm: TvBrowseViewModel, entry: FocusRequester) {
    val channels by remember(groupId) { browseVm.favoritesIn(groupId) }.collectAsStateWithLifecycle(emptyList())
    var moving by remember { mutableStateOf<Long?>(null) }
    BackHandler(enabled = moving != null) { moving = null }
    PageTitle(stringResource(TvR.string.tv_reorder))
    Text(
        text = stringResource(if (moving == null) TvR.string.tv_reorder_hint_pick else TvR.string.tv_reorder_hint_move),
        style = Telly.type.body,
        color = Telly.colors.textSecondary,
        modifier = Modifier.padding(start = Telly.spacing.lg, bottom = Telly.spacing.sm),
    )
    if (channels.isEmpty()) {
        InfoRow(SettingItem.Info("empty", stringResource(TvR.string.tv_favorites_empty)), Modifier.focusRequester(entry))
        return
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    WholeRows(listState) {
    LazyColumn(
        state = listState,
        contentPadding = settingsListPadding(),
        verticalArrangement = Arrangement.spacedBy(settingsRowGap()),
        modifier = Modifier.fillMaxSize().wholeRowsEdgeFade(listState, Telly.colors.background, Telly.spacing.listEdgeFade),
    ) {
        itemsIndexed(channels, key = { _, c -> c.id }) { i, ch ->
            val isMoving = moving == ch.id
            Box(
                Modifier.onPreviewKeyEvent { e ->
                    val code = e.key.nativeKeyCode
                    if (isMoving && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
                        if (e.type == KeyEventType.KeyDown) browseVm.move(groupId, channels, ch.id, if (code == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
                        true
                    } else {
                        false
                    }
                },
            ) {
                TvChannelRow(
                    channel = ch,
                    onClick = { moving = if (isMoving) null else ch.id },
                    nowTitle = if (isMoving) stringResource(TvR.string.tv_reorder_moving) else null,
                    modifier = if (i == 0) Modifier.focusRequester(entry) else Modifier,
                    trailing = {
                        Icon(
                            if (isMoving) TellyIcons.DragHandle else TellyIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                )
            }
        }
    }
    }
}

/**
 * Space between setting rows: Simple Mode's stronger focus scale and larger type made a focused two-line row touch its
 * neighbours (TV review 4, L12), so rows get a gap there and with larger text.
 */
@Composable
private fun settingsRowGap(): Dp = if (Telly.simpleMode || Telly.textScale > 1f) Telly.spacing.sm else 0.dp

/** Settings lists reach the bottom of the screen: the last row (and its focus ring) ends above the overscan area. */
@Composable
private fun settingsListPadding() = PaddingValues(
    start = Telly.spacing.listFocusPadding,
    end = Telly.spacing.listFocusPadding,
    top = Telly.spacing.listFocusPadding,
    bottom = Telly.spacing.listFocusPadding + Telly.spacing.tvSafeVertical,
)

private const val SECTION_FOLLOW_WINDOW_MS = 700L

/** Key of the app-language row in General (see generalItems). */
private const val LANGUAGE_KEY = "language"
private val NARROW_SETTINGS_WIDTH = 700.dp
private const val SECTIONS_INTENT_MS = 1_500L
private val DpadDirectionCodes = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)

/** Setting summaries wrap rather than being cut short at the larger TV caption size (one more line on 640 dp). */
private const val SUMMARY_LINES = 3
private const val SOURCE_SUMMARY_LINES = 10
private const val XL_TEXT_SCALE = 1.25f
private const val SUMMARY_LINES_NARROW = 4
private val LocalSummaryLines = androidx.compose.runtime.staticCompositionLocalOf { SUMMARY_LINES }

/** A channel list or account: what it is, where it comes from, and how its last update went. */
@Composable
internal fun sourceItem(p: PlaylistSource, refreshing: Boolean, onClick: () -> Unit) = SettingItem.Action(
    key = "p${p.id}",
    title = playlistLabel(p),
    summary = sourceOrigin(p) + "\n" + listOfNotNull(
        stringResource(if (p.enabled) R.string.settings_on else R.string.settings_off),
        playlistStatus(p, refreshing),
    ).joinToString(" · "),
    // Why an account stopped working is read in full.
    summaryLines = SOURCE_SUMMARY_LINES,
    icon = if (p.enabled && SourceText.failure(p) != null) TellyIcons.Warning else kindIcon(p.type),
    onClick = onClick,
)

/** "Loading…", "1,234 channels" or why it could not be loaded (its old channels stay), from what the source itself records. */
@Composable
private fun playlistStatus(p: PlaylistSource, refreshing: Boolean): String? {
    if (!p.enabled) return null
    val attempt = p.lastAttemptAt
    val success = p.lastSuccessAt
    val failedLast = attempt != null && (success == null || attempt > success)
    val count = latinPluralResource(R.plurals.channel_count, p.channelCount, p.channelCount)
    return when {
        attempt == null || (refreshing && failedLast) -> stringResource(R.string.source_status_loading)
        failedLast -> listOfNotNull(
            count.takeIf { p.channelCount > 0 },
            stringResource(SourceText.failure(p) ?: R.string.source_status_failed),
        ).joinToString("\n")
        else -> count
    }
}

/** Guide sources record only their last success: "Last updated …", "Loading…", "Could not be loaded" or "Not updated yet". */
@Composable
private fun epgStatus(e: com.riyadm.tellybari.core.model.EpgSource, refresh: RefreshState, times: com.riyadm.tellybari.feature.tv.components.TvTimeFormat): String? {
    if (!e.enabled) return null
    val success = e.lastSuccessAt
    return when {
        success != null -> stringResource(R.string.settings_refresh_last, times.date(success) + " " + times.time(success))
        refresh is RefreshState.Running -> stringResource(R.string.source_status_loading)
        refresh is RefreshState.Done -> stringResource(R.string.source_status_failed)
        else -> stringResource(R.string.settings_refresh_never)
    }
}

