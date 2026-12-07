package com.riyadm.tellybari.feature.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.component.ErrorPanel
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.text.latinStringResource
import com.riyadm.tellybari.core.ui.watch.StartupState
import com.riyadm.tellybari.feature.tv.components.FocusOnShow
import com.riyadm.tellybari.feature.tv.components.containFocus
import kotlin.math.roundToInt

/**
 * Full-screen, branded start-up states. Everything here is reached without any input and has exactly one obvious
 * action in focus; nothing waits forever (the ViewModel bounds every step).
 */
@Composable
fun StartupScreen(
    startup: StartupState,
    onCancelSearch: () -> Unit,
    onRetry: () -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Telly.colors
    Box(
        modifier
            .fillMaxSize()
            .background(c.background)
            .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical)
            .containFocus(),
    ) {
        TellyBariLockup(height = 44.dp, modifier = Modifier.align(Alignment.TopCenter).padding(top = Telly.spacing.xl))
        Box(Modifier.align(Alignment.Center).padding(top = 72.dp)) {
            when (startup) {
                StartupState.Starting, StartupState.Ready -> TellyLoadingIndicator(size = 64.dp)
                is StartupState.LoadingChannels -> LoadingChannels(startup.progress)
                is StartupState.FindingChannel -> FindingChannel(startup, onCancelSearch)
                StartupState.NoInternet -> ErrorPanel(
                    title = stringResource(R.string.startup_no_internet_title),
                    message = stringResource(R.string.startup_no_internet_message),
                    primaryActionLabel = stringResource(R.string.action_retry),
                    onPrimaryAction = onRetry,
                    icon = TellyIcons.WifiOff,
                )
                StartupState.LoadFailed -> ErrorPanel(
                    title = stringResource(R.string.startup_load_failed_title),
                    message = stringResource(R.string.startup_load_failed_message),
                    primaryActionLabel = stringResource(R.string.action_retry),
                    onPrimaryAction = onRetry,
                    icon = TellyIcons.Playlist,
                )
                StartupState.NoWorkingChannel -> ErrorPanel(
                    title = stringResource(R.string.startup_no_working_channel_title),
                    message = stringResource(R.string.startup_no_working_channel_message),
                    primaryActionLabel = stringResource(R.string.action_retry),
                    onPrimaryAction = onRetry,
                    secondaryActionLabel = stringResource(R.string.action_browse_channels),
                    onSecondaryAction = onBrowse,
                    icon = TellyIcons.TvOff,
                )
            }
        }
    }
}

@Composable
private fun LoadingChannels(progress: Float?) {
    val c = Telly.colors
    Column(
        Modifier.widthIn(max = 640.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (progress == null) {
            TellyLoadingIndicator(size = 64.dp)
        } else {
            DeterminateBar(progress)
        }
        Spacer(Modifier.height(Telly.spacing.xl))
        Text(
            text = stringResource(R.string.startup_loading_title),
            style = Telly.type.display,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(Telly.spacing.sm))
        Text(
            text = stringResource(R.string.startup_loading_message),
            style = Telly.type.body,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DeterminateBar(progress: Float) {
    val c = Telly.colors
    val value = progress.coerceIn(0f, 1f)
    val percent = (value * 100).roundToInt()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .width(420.dp)
                .height(10.dp)
                .background(c.outline, androidx.compose.foundation.shape.RoundedCornerShape(Telly.radius.pill))
                .clearAndSetSemantics {
                    contentDescription = "$percent%"
                    progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                },
        ) {
            Box(
                Modifier
                    .width(420.dp * value)
                    .height(10.dp)
                    .background(c.accentBright, androidx.compose.foundation.shape.RoundedCornerShape(Telly.radius.pill)),
            )
        }
        Spacer(Modifier.height(Telly.spacing.sm))
        Text(text = "$percent%", style = Telly.type.bodyStrong, color = c.textSecondary)
    }
}

@Composable
private fun FindingChannel(state: StartupState.FindingChannel, onCancel: () -> Unit) {
    val c = Telly.colors
    val cancel = remember { FocusRequester() }
    Column(
        Modifier.widthIn(max = 640.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TellyLoadingIndicator(size = 64.dp)
        Spacer(Modifier.height(Telly.spacing.xl))
        Text(
            text = stringResource(R.string.startup_finding_channel),
            style = Telly.type.display,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(Telly.spacing.sm))
        Text(
            text = latinStringResource(R.string.startup_finding_channel_progress, state.attempt, state.total),
            style = Telly.type.body,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(Telly.spacing.xxl))
        TellyButton(
            text = stringResource(R.string.action_cancel),
            onClick = onCancel,
            style = TellyButtonStyle.Secondary,
            size = TellyButtonSize.Large,
            modifier = Modifier.focusRequester(cancel),
        )
    }
    FocusOnShow(cancel)
}

/** Ready, but nothing is tuned (the Home start-up option, or the first-channel search was cancelled). */
@Composable
fun NothingPlayingPanel(onBrowse: () -> Unit, onHome: () -> Unit, modifier: Modifier = Modifier) {
    val browse = remember { FocusRequester() }
    Box(modifier.fillMaxSize().background(Telly.colors.background).containFocus(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TellyBariLockup(height = 44.dp)
            Spacer(Modifier.height(Telly.spacing.xxl))
            Text(
                text = stringResource(com.riyadm.tellybari.feature.tv.R.string.tv_nothing_playing),
                style = Telly.type.headline,
                color = Telly.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Telly.spacing.xl))
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
                TellyButton(
                    text = stringResource(R.string.action_browse_channels),
                    onClick = onBrowse,
                    size = TellyButtonSize.Large,
                    icon = TellyIcons.ChannelList,
                    modifier = Modifier.focusRequester(browse),
                )
                TellyButton(
                    text = stringResource(R.string.home_title),
                    onClick = onHome,
                    style = TellyButtonStyle.Secondary,
                    size = TellyButtonSize.Large,
                    icon = TellyIcons.Home,
                )
            }
        }
    }
    FocusOnShow(browse)
}
