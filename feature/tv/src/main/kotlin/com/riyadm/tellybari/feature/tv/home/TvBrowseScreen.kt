package com.riyadm.tellybari.feature.tv.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.component.scrollEdgeFade
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.text.latinPluralResource
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.tv.TvBrowseViewModel
import com.riyadm.tellybari.feature.tv.components.TvChannelRow
import com.riyadm.tellybari.feature.tv.components.TvScreen
import com.riyadm.tellybari.feature.tv.components.rememberFocusMemory
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * All channels of one category / country / language (opened from Home). Browsing does not change the zapping
 * lineup; picking a channel does (Up/Down then moves through this same list).
 */
@Composable
fun TvBrowseScreen(
    filter: ChannelFilter,
    browseVm: TvBrowseViewModel,
    watchVm: WatchViewModel,
    onTune: (Channel) -> Unit,
    onBack: () -> Unit,
) {
    val channels by remember(filter) { browseVm.channelsFor(filter) }.collectAsStateWithLifecycle(null)
    val playing by watchVm.state.collectAsStateWithLifecycle()
    val list = channels
    var visible by remember { mutableStateOf<List<Long>>(emptyList()) }
    val nowPlaying by remember(visible) { watchVm.nowPlaying(visible) }.collectAsStateWithLifecycle(emptyMap())
    TvScreen(
        title = filterLabel(filter),
        subtitle = list?.let { latinPluralResource(R.plurals.channel_count, it.size, it.size) },
        onBack = onBack,
    ) {
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TellyLoadingIndicator() }
            list.isEmpty() -> Text(text = stringResource(R.string.list_empty), style = Telly.type.body, color = Telly.colors.textSecondary)
            else -> {
                val memory = rememberFocusMemory()
                val gridState = rememberLazyGridState()
                LaunchedEffect(gridState) {
                    snapshotFlow { gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } }
                        .distinctUntilChanged()
                        .debounce(150)
                        .collect { visible = it }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 400.dp),
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = Telly.spacing.listFocusPadding,
                        end = Telly.spacing.listFocusPadding,
                        top = Telly.spacing.listFocusPadding,
                        bottom = Telly.spacing.listFocusPadding + Telly.spacing.tvSafeVertical,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
                    modifier = Modifier.fillMaxSize().scrollEdgeFade(gridState, Telly.colors.background, Telly.spacing.listEdgeFade),
                ) {
                    items(list, key = { it.id }) { ch ->
                        TvChannelRow(
                            channel = ch,
                            onClick = { onTune(ch) },
                            nowTitle = nowPlaying[ch.id]?.title,
                            isPlaying = ch.id == playing.channel?.id,
                            modifier = with(memory) { Modifier.trackFocus("c${ch.id}", isDefault = ch.id == list.first().id) },
                        )
                    }
                }
            }
        }
    }
}
