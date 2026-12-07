package com.riyadm.tellybari.core.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLogo
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellySurface
import com.riyadm.tellybari.core.designsystem.component.TellySurfaceDefaults
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppUpdate
import com.riyadm.tellybari.core.model.UpdateFailure
import com.riyadm.tellybari.core.model.UpdateRepository
import com.riyadm.tellybari.core.model.UpdateState
import com.riyadm.tellybari.core.ui.R
import kotlin.math.roundToInt
import kotlinx.coroutines.android.awaitFrame
import com.riyadm.tellybari.core.ui.text.latinStringResource

/**
 * "A new version is ready" popup, shared by TV and phone. Drawn in its own dialog window so the D-pad focus is
 * trapped inside it on TV; Back / tapping outside means "Later". Large buttons, two choices, plain words.
 *
 * [allowed] keeps it from interrupting start-up (shown only once TV is actually playing / the app is usable).
 */
@Composable
fun UpdatePrompt(updates: UpdateRepository, allowed: Boolean) {
    val state by updates.state.collectAsStateWithLifecycle()
    val visible = when (val s = state) {
        is UpdateState.Available, is UpdateState.Downloading, is UpdateState.Installing -> true
        is UpdateState.Failed -> s.update != null
        else -> false
    }
    if (!visible || !allowed) return
    val busy = state is UpdateState.Downloading || state is UpdateState.Installing
    Dialog(
        onDismissRequest = { if (!busy) updates.dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = !busy, dismissOnBackPress = true),
    ) {
        UpdateCard(state, onUpdate = { u -> updates.downloadAndInstall(u) }, onLater = { updates.dismiss() })
    }
}

/** The popup's content (public so the TV and phone screenshot tests can render it without a dialog window). */
@Composable
fun UpdateCard(state: UpdateState, onUpdate: (AppUpdate) -> Unit, onLater: () -> Unit) {
    val c = Telly.colors
    val sp = Telly.spacing
    val tv = Telly.isTv
    val primaryFocus = remember { FocusRequester() }
    // The text scrolls when it does not fit (large text, phone held sideways); the buttons always stay visible.
    Column(
        Modifier
            .padding(sp.xl)
            .widthIn(max = if (tv) 620.dp else 480.dp)
            .fillMaxWidth()
            .background(c.surfaceHigh, RoundedCornerShape(Telly.radius.xl))
            .padding(if (tv) sp.xxl else sp.xl),
        verticalArrangement = Arrangement.spacedBy(sp.lg),
    ) {
        val scroll = rememberScrollState()
        val fade = sp.xl
        Column(
            Modifier
                .weight(1f, fill = false)
                // Fade the bottom edge while more text is below, so a cut line reads as "scroll for more".
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (scroll.canScrollForward) {
                        val fadePx = fade.toPx()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Black,
                                1f to Color.Transparent,
                                startY = size.height - fadePx,
                                endY = size.height,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                }
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(sp.lg),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(sp.md)) {
                TellyBariLogo(height = if (tv) 48.dp else 40.dp, contentDescription = null)
                Text(stringResource(R.string.update_title), style = Telly.type.headline, color = c.textPrimary)
            }
            when (state) {
                is UpdateState.Available -> {
                    val u = state.update
                    Text(stringResource(R.string.update_message, u.versionName), style = Telly.type.body, color = c.textSecondary)
                    if (u.notes.isNotBlank()) {
                        Text(stringResource(R.string.update_whats_new), style = Telly.type.bodyStrong, color = c.textPrimary)
                        Text(u.notes, style = Telly.type.caption, color = c.textSecondary)
                    }
                }
                is UpdateState.Downloading -> {
                    val pct = state.progress?.let { (it * 100).roundToInt() }
                    Text(
                        if (pct != null) latinStringResource(R.string.update_downloading_percent, pct) else stringResource(R.string.update_downloading),
                        style = Telly.type.body,
                        color = c.textPrimary,
                    )
                    ProgramProgressBar(progress = state.progress ?: 0f, height = if (tv) 10.dp else 8.dp)
                    Text(stringResource(R.string.update_keep_watching_hint), style = Telly.type.caption, color = c.textSecondary)
                }
                is UpdateState.Installing -> {
                    Text(stringResource(R.string.update_installing), style = Telly.type.body, color = c.textPrimary)
                    Text(stringResource(R.string.update_confirm_hint), style = Telly.type.caption, color = c.textSecondary)
                }
                is UpdateState.Failed -> {
                    val message = when (state.reason) {
                        UpdateFailure.NO_NETWORK -> R.string.update_failed_network
                        UpdateFailure.VERIFY_FAILED -> R.string.update_failed_verify
                        UpdateFailure.PERMISSION_NEEDED -> R.string.update_failed_permission
                        else -> R.string.update_failed
                    }
                    Text(stringResource(message), style = Telly.type.body, color = c.textPrimary)
                }
                else -> Unit
            }
        }
        when (state) {
            is UpdateState.Available -> {
                val u = state.update
                UpdateButtons(
                    primary = stringResource(R.string.update_now) to { onUpdate(u) },
                    secondary = stringResource(R.string.update_later) to onLater,
                    primaryFocus = primaryFocus,
                )
                LaunchedEffect(u.versionCode) {
                    awaitFrame()
                    runCatching { primaryFocus.requestFocus() }
                }
            }
            is UpdateState.Failed -> {
                val u = state.update
                UpdateButtons(
                    primary = u?.let { stringResource(R.string.action_retry) to { onUpdate(it) } },
                    secondary = stringResource(R.string.action_close) to onLater,
                    primaryFocus = primaryFocus,
                )
                LaunchedEffect(state) {
                    awaitFrame()
                    runCatching { primaryFocus.requestFocus() }
                }
            }
            else -> Unit
        }
    }
}

/**
 * Large buttons side by side, or stacked at full width when the labels do not fit next to each other (large text,
 * Bengali, narrow phones). Labels wrap instead of being cut. The primary button gets [primaryFocus].
 */
@Composable
private fun UpdateButtons(primary: Pair<String, () -> Unit>?, secondary: Pair<String, () -> Unit>, primaryFocus: FocusRequester) {
    val style = Telly.type.title
    val padding = Telly.spacing.xxl
    val gap = Telly.spacing.md
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labels = listOfNotNull(primary?.first, secondary.first)
        val neededPx = labels.sumOf { measurer.measure(it, style, maxLines = 1).size.width } +
            with(density) { (padding * 2 * labels.size + gap * (labels.size - 1)).roundToPx() }
        val stacked = neededPx > constraints.maxWidth
        val fill = if (stacked) Modifier.fillMaxWidth() else Modifier
        val buttons: @Composable () -> Unit = {
            primary?.let { (text, onClick) ->
                UpdateButton(text, onClick, primary = true, stacked = stacked, modifier = fill.focusRequester(primaryFocus))
            }
            UpdateButton(secondary.first, secondary.second, primary = false, stacked = stacked, modifier = fill)
        }
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) { buttons() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) { buttons() }
        }
    }
}

/** A large pill like TellyButton, but its label wraps onto more lines instead of being cut. */
@Composable
private fun UpdateButton(text: String, onClick: () -> Unit, primary: Boolean, stacked: Boolean, modifier: Modifier = Modifier) {
    TellySurface(
        onClick = onClick,
        modifier = modifier,
        variant = TellyFocusVariant.Button,
        shape = if (stacked) RoundedCornerShape(Telly.radius.xl) else CircleShape,
        colors = if (primary) TellySurfaceDefaults.primaryButtonColors() else TellySurfaceDefaults.secondaryButtonColors(),
    ) {
        Box(
            // Size the content, not the surface: tv-material's Surface does not pass minimum constraints to content.
            (if (stacked) Modifier.fillMaxWidth() else Modifier)
                .heightIn(min = if (Telly.isTv) 64.dp else 56.dp)
                .padding(horizontal = Telly.spacing.xxl, vertical = Telly.spacing.sm),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = text, style = Telly.type.title, color = LocalContentColor.current, textAlign = TextAlign.Center)
        }
    }
}
