package com.riyadm.tellybari.core.designsystem.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings

/**
 * Multipreview for design-system and feature components: a TV-width canvas (960 dp, the 1080p TV canvas, with the
 * television ui mode so [TellyPreviewSurface] picks the 10-foot type scale) and a phone-width canvas (411 dp).
 */
@Preview(
    name = "TV",
    group = "TV",
    widthDp = 960,
    uiMode = Configuration.UI_MODE_TYPE_TELEVISION or Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
    backgroundColor = 0xFF0B0E10,
)
@Preview(
    name = "Phone",
    group = "Phone",
    widthDp = 411,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
    backgroundColor = 0xFF0B0E10,
)
annotation class TellyPreviews

/**
 * Theme + background wrapper for previews and screenshot tests. TV vs phone follows the preview's ui mode unless
 * [isTv] is given.
 */
@Composable
fun TellyPreviewSurface(
    modifier: Modifier = Modifier,
    isTv: Boolean = LocalConfiguration.current.isTelevision(),
    settings: AppSettings = AppSettings(),
    content: @Composable () -> Unit,
) {
    TellyBariTheme(settings = settings, isTv = isTv) {
        Box(
            modifier
                .background(Telly.colors.background)
                .padding(if (isTv) 32.dp else 16.dp),
        ) {
            content()
        }
    }
}

private fun Configuration.isTelevision(): Boolean =
    (uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION

/**
 * An interaction source that reports "focused" after the first frame, so previews and screenshot tests can show
 * several focused components at once (real focus can only be in one place). Never use it in production UI.
 */
@Composable
fun rememberPreviewFocusedInteractionSource(): MutableInteractionSource {
    val source = remember { MutableInteractionSource() }
    LaunchedEffect(source) {
        // Wait one frame so the component has started collecting interactions.
        withFrameNanos { }
        source.emit(FocusInteraction.Focus())
    }
    return source
}
