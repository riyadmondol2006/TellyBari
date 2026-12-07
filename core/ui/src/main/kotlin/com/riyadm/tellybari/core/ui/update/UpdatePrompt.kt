package com.riyadm.tellybari.core.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Text
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLogo
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.UpdateFailure
import com.riyadm.tellybari.core.model.UpdateRepository
import com.riyadm.tellybari.core.model.UpdateState
import com.riyadm.tellybari.core.ui.R
import kotlinx.coroutines.android.awaitFrame
import kotlin.math.roundToInt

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

@Composable
private fun UpdateCard(state: UpdateState, onUpdate: (com.riyadm.tellybari.core.model.AppUpdate) -> Unit, onLater: () -> Unit) {
    val c = Telly.colors
    val sp = Telly.spacing
    val tv = Telly.isTv
    val primaryFocus = remember { FocusRequester() }
    Box(
        Modifier
            .padding(sp.xl)
            .widthIn(max = if (tv) 620.dp else 480.dp)
            .fillMaxWidth()
            .background(c.surfaceHigh, RoundedCornerShape(Telly.radius.xl))
            .padding(if (tv) sp.xxl else sp.xl),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(sp.lg)) {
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
                        Text(
                            u.notes,
                            style = Telly.type.caption,
                            color = c.textSecondary,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(sp.md)) {
                        TellyButton(
                            text = stringResource(R.string.update_now),
                            onClick = { onUpdate(u) },
                            size = TellyButtonSize.Large,
                            modifier = Modifier.focusRequester(primaryFocus),
                        )
                        TellyButton(
                            text = stringResource(R.string.update_later),
                            onClick = onLater,
                            style = TellyButtonStyle.Secondary,
                            size = TellyButtonSize.Large,
                        )
                    }
                    LaunchedEffect(u.versionCode) {
                        awaitFrame()
                        runCatching { primaryFocus.requestFocus() }
                    }
                }
                is UpdateState.Downloading -> {
                    val pct = state.progress?.let { (it * 100).roundToInt() }
                    Text(
                        if (pct != null) stringResource(R.string.update_downloading_percent, pct) else stringResource(R.string.update_downloading),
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
                    Row(horizontalArrangement = Arrangement.spacedBy(sp.md)) {
                        state.update?.let { u ->
                            TellyButton(
                                text = stringResource(R.string.action_retry),
                                onClick = { onUpdate(u) },
                                size = TellyButtonSize.Large,
                                modifier = Modifier.focusRequester(primaryFocus),
                            )
                        }
                        TellyButton(
                            text = stringResource(R.string.action_close),
                            onClick = onLater,
                            style = TellyButtonStyle.Secondary,
                            size = TellyButtonSize.Large,
                        )
                    }
                    LaunchedEffect(state) {
                        awaitFrame()
                        runCatching { primaryFocus.requestFocus() }
                    }
                }
                else -> Unit
            }
        }
    }
}
