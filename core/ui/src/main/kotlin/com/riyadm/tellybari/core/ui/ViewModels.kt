package com.riyadm.tellybari.core.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.riyadm.tellybari.core.ui.browse.SearchViewModel
import com.riyadm.tellybari.core.ui.guide.GuideViewModel
import com.riyadm.tellybari.core.ui.home.HomeViewModel
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel

/*
 * ViewModel accessors for Compose. Watch / Settings / Guide are Activity-scoped so every screen and overlay
 * shares one instance; Search and Home follow the nearest owner (navigation destination).
 */

@Composable
private fun activityOwner(): ViewModelStoreOwner =
    (LocalActivity.current as? ComponentActivity) ?: checkNotNull(LocalViewModelStoreOwner.current)

@Composable
fun watchViewModel(): WatchViewModel {
    val graph = LocalContext.current.appGraph
    return viewModel(viewModelStoreOwner = activityOwner(), factory = WatchViewModel.factory(graph))
}

@Composable
fun settingsViewModel(): SettingsViewModel {
    val graph = LocalContext.current.appGraph
    return viewModel(viewModelStoreOwner = activityOwner(), factory = SettingsViewModel.factory(graph))
}

@Composable
fun guideViewModel(): GuideViewModel {
    val graph = LocalContext.current.appGraph
    return viewModel(viewModelStoreOwner = activityOwner(), factory = GuideViewModel.factory(graph))
}

@Composable
fun searchViewModel(): SearchViewModel {
    val graph = LocalContext.current.appGraph
    return viewModel(factory = SearchViewModel.factory(graph))
}

@Composable
fun homeViewModel(): HomeViewModel {
    val graph = LocalContext.current.appGraph
    return viewModel(factory = HomeViewModel.factory(graph))
}
