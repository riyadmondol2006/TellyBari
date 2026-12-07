package com.riyadm.tellybari.feature.tv.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.searchViewModel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.tv.components.TvChannelRow
import com.riyadm.tellybari.feature.tv.components.TvScreen
import com.riyadm.tellybari.feature.tv.components.TvTextField
import com.riyadm.tellybari.feature.tv.components.WholeRows
import com.riyadm.tellybari.feature.tv.components.wholeRowsEdgeFade
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import com.riyadm.tellybari.feature.tv.R as TvR

/**
 * Channel search: a text field (system keyboard on OK) under a one-line instruction ("Type a channel name or number")
 * and the results, which appear while typing; OK on a result tunes it. While the keyboard is open the title row goes and the rows
 * are compact, so several results stay readable above the keyboard. Results are listed by match, then channel number.
 */
@Composable
fun TvSearch(watchVm: WatchViewModel, onTune: (Channel) -> Unit, onBack: () -> Unit) {
    val vm = searchViewModel()
    val query by vm.queryText.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val playing by watchVm.state.collectAsStateWithLifecycle()
    val field = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    val startEditing = remember { query.isEmpty() }
    var typing by remember { mutableStateOf(startEditing) }
    TvScreen(title = stringResource(R.string.action_search), onBack = onBack, showHeader = !typing) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (typing) Telly.spacing.xs else Telly.spacing.md)) {
            TvTextField(
                value = query,
                onValueChange = vm::setQuery,
                // The label is the instruction, so the screen never opens without guidance. Results appear while typing,
                // so it only asks for a name or number; the query is written larger than the result rows (TV review 4, L10).
                label = stringResource(TvR.string.tv_search_instruction),
                labelStyle = Telly.type.rowTitle,
                textStyle = Telly.type.title,
                onEditingChanged = { typing = it },
                placeholder = stringResource(R.string.search_hint),
                imeAction = ImeAction.Search,
                onSubmit = { if (state.results.isNotEmpty()) firstResult.tryRequestFocus() },
                focusRequester = field,
                startEditing = startEditing,
                modifier = Modifier.widthIn(max = 720.dp),
            )
            when {
                state.searching -> Box(Modifier.fillMaxWidth().padding(Telly.spacing.xl), contentAlignment = Alignment.Center) { TellyLoadingIndicator() }
                state.query.isNotEmpty() && state.results.isEmpty() -> Text(
                    text = stringResource(R.string.search_no_results, state.query),
                    style = Telly.type.body,
                    color = Telly.colors.textSecondary,
                )
                else -> {
                    val resultsState = rememberLazyListState()
                    // One width for every number, the widest one's, so the names line up (TV review 5, L8).
                    val measurer = rememberTextMeasurer()
                    val numberStyle = Telly.type.number
                    val density = LocalDensity.current
                    val numberWidth = remember(state.results, numberStyle, density) {
                        state.results.maxOfOrNull { measurer.measure(it.number.toString(), numberStyle).size.width }
                            ?.let { with(density) { it.toDp() } }
                    }
                    // Results scroll whole, so no half row hangs under the search field.
                    WholeRows(resultsState) {
                    LazyColumn(
                        state = resultsState,
                        contentPadding = PaddingValues(
                            start = Telly.spacing.listFocusPadding,
                            end = Telly.spacing.listFocusPadding,
                            // While typing the list cannot be focused: no room is needed for a focus ring above it.
                            top = if (typing) Telly.spacing.xs else Telly.spacing.listFocusPadding,
                            bottom = Telly.spacing.listFocusPadding + Telly.spacing.tvSafeVertical,
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 900.dp)
                            .wholeRowsEdgeFade(resultsState, Telly.colors.background, Telly.spacing.listEdgeFade),
                    ) {
                        itemsIndexed(state.results, key = { _, c -> c.id }) { i, ch ->
                            TvChannelRow(
                                channel = ch,
                                onClick = { onTune(ch) },
                                isPlaying = ch.id == playing.channel?.id,
                                compact = typing,
                                numberWidth = numberWidth,
                                modifier = if (i == 0) Modifier.focusRequester(firstResult) else Modifier,
                            )
                        }
                    }
                    }
                }
            }
        }
    }
    if (!startEditing) com.riyadm.tellybari.feature.tv.components.FocusOnShow(field)
}
