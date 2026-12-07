package com.riyadm.tellybari.feature.tv.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.theme.Telly
import kotlinx.coroutines.delay

/** Short, non-focusable messages ("Added to Favorites", "Press Back again to exit"). The newest replaces the last. */
@Stable
class TvToastState {
    var text by mutableStateOf<String?>(null)
        private set
    private var serial by mutableLongStateOf(0L)
    internal val token: Long get() = serial
    internal var durationMs = DEFAULT_DURATION_MS

    /**
     * Width taken by a panel along the start edge (the channel list) or the end edge (Options), measured from that
     * screen edge. While one is open toasts are placed in the rest of the screen, so they never cover its rows or
     * footer. Panels set it while shown and reset it to 0 when they close.
     */
    var reservedStart by mutableStateOf(0.dp)
    var reservedEnd by mutableStateOf(0.dp)

    fun show(message: String, durationMs: Long = DEFAULT_DURATION_MS) {
        text = message
        this.durationMs = durationMs
        serial++
    }

    fun dismiss() {
        text = null
    }

    companion object {
        const val DEFAULT_DURATION_MS = 3_000L
    }
}

@Composable
fun rememberTvToastState(): TvToastState = remember { TvToastState() }

/**
 * Bottom-centre toast inside the TV safe area, in large type on a solid outlined panel: never over a screen's title,
 * readable over any video. Never takes focus. Announced politely to screen readers. While a side panel is open
 * ([TvToastState.reservedStart] / [TvToastState.reservedEnd]) it is centred in the space beside the panel instead, so
 * the panel's rows and footer stay readable.
 */
@Composable
fun TvToastHost(state: TvToastState, modifier: Modifier = Modifier) {
    val motion = Telly.motion
    val c = Telly.colors
    var shown by remember { mutableStateOf<String?>(null) }
    val token = state.token
    LaunchedEffect(token) {
        val text = state.text ?: return@LaunchedEffect
        shown = text
        delay(state.durationMs)
        state.dismiss()
    }
    val safe = Telly.spacing.tvSafeHorizontal
    val gap = Telly.spacing.lg
    val start = if (state.reservedStart > 0.dp) maxOf(safe, state.reservedStart + gap) else safe
    val end = if (state.reservedEnd > 0.dp) maxOf(safe, state.reservedEnd + gap) else safe
    Box(
        modifier
            .fillMaxWidth()
            .padding(bottom = Telly.spacing.tvSafeVertical, start = start, end = end),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = state.text != null,
            enter = fadeIn(tween(motion.duration(motion.fast))) + slideInVertically(tween(motion.duration(motion.medium))) { it / 2 },
            exit = fadeOut(tween(motion.duration(motion.fast))) + slideOutVertically(tween(motion.duration(motion.fast))) { it / 2 },
        ) {
            val shape = RoundedCornerShape(Telly.radius.lg)
            Text(
                text = state.text ?: shown.orEmpty(),
                style = Telly.type.title,
                color = c.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .widthIn(max = 760.dp)
                    .background(c.surface, shape)
                    .border(1.dp, c.outlineStrong, shape)
                    .padding(horizontal = Telly.spacing.xxl, vertical = Telly.spacing.lg),
            )
        }
    }
}
