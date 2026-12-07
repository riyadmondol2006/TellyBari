package com.riyadm.tellybari.feature.mobile.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLogo
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.watch.StartupState
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.MobileErrorPanel
import com.riyadm.tellybari.feature.mobile.common.latinStringResource

/**
 * Full-screen branded start-up states. Never an endless spinner: every waiting state shows what is happening and
 * every error offers a large action.
 */
@Composable
fun StartupScreen(
    startup: StartupState,
    onRetry: () -> Unit,
    onCancelSearch: () -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Telly.colors
    Box(
        modifier
            .fillMaxSize()
            .background(c.background)
            // Swallow touches so nothing underneath reacts.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center,
    ) {
        when (startup) {
            StartupState.Starting, StartupState.Ready -> TellyBariLogo(height = 96.dp, modifier = Modifier.padding(Telly.spacing.xxxl))
            is StartupState.LoadingChannels -> Waiting(
                title = stringResource(UiR.string.startup_loading_title),
                message = stringResource(UiR.string.startup_loading_message),
                progress = startup.progress,
            )
            is StartupState.FindingChannel -> Waiting(
                title = stringResource(UiR.string.startup_finding_channel),
                message = latinStringResource(UiR.string.startup_finding_channel_progress, startup.attempt, startup.total),
                progress = null,
                action = {
                    MobileButton(
                        text = stringResource(UiR.string.action_cancel),
                        onClick = onCancelSearch,
                        style = TellyButtonStyle.Secondary,
                        size = TellyButtonSize.Large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            )
            StartupState.NoInternet -> MobileErrorPanel(
                title = stringResource(UiR.string.startup_no_internet_title),
                message = stringResource(UiR.string.startup_no_internet_message),
                primaryActionLabel = stringResource(UiR.string.action_retry),
                onPrimaryAction = onRetry,
                icon = TellyIcons.WifiOff,
            )
            StartupState.LoadFailed -> MobileErrorPanel(
                title = stringResource(UiR.string.startup_load_failed_title),
                message = stringResource(UiR.string.startup_load_failed_message),
                primaryActionLabel = stringResource(UiR.string.action_retry),
                onPrimaryAction = onRetry,
            )
            StartupState.NoWorkingChannel -> MobileErrorPanel(
                title = stringResource(UiR.string.startup_no_working_channel_title),
                message = stringResource(UiR.string.startup_no_working_channel_message),
                primaryActionLabel = stringResource(UiR.string.action_retry),
                onPrimaryAction = onRetry,
                secondaryActionLabel = stringResource(UiR.string.action_browse_channels),
                onSecondaryAction = onBrowse,
                icon = TellyIcons.TvOff,
            )
        }
    }
}

@Composable
private fun Waiting(title: String, message: String, progress: Float?, action: (@Composable () -> Unit)? = null) {
    val c = Telly.colors
    Column(
        Modifier
            .widthIn(max = 480.dp)
            .padding(Telly.spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
    ) {
        TellyBariLockup(height = 48.dp)
        Spacer(Modifier.height(Telly.spacing.lg))
        TellyLoadingIndicator()
        Text(
            text = title,
            style = Telly.type.headline,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        )
        Text(
            text = message,
            style = Telly.type.body,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (progress != null) ProgressLine(progress, Modifier.fillMaxWidth())
        if (action != null) {
            Spacer(Modifier.height(Telly.spacing.sm))
            action()
        }
    }
}

/** Determinate progress line (download progress). */
@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier) {
    val c = Telly.colors
    val value = progress.coerceIn(0f, 1f)
    val track = c.outline
    val fill = c.accentBright
    Canvas(
        modifier
            .height(6.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f) },
    ) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(track, cornerRadius = r)
        drawRoundRect(fill, size = Size(size.width * value, size.height), cornerRadius = r)
    }
}
