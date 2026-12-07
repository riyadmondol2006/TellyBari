package com.riyadm.tellybari.feature.tv.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLogo
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * A full-screen TV destination (Home, Guide, Settings, Search, Browse) drawn over the player. Opaque, inside the TV
 * safe area, focus contained, Back returns to the previous screen.
 */
@Composable
fun TvScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    /** False hides the logo / title row (e.g. while the system keyboard needs the room); the pane title stays. */
    showHeader: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Telly.colors
    BackHandler(onBack = onBack)
    Column(
        modifier
            .fillMaxSize()
            .background(c.background)
            .semantics { paneTitle = title }
            .padding(
                start = Telly.spacing.tvSafeHorizontal,
                end = Telly.spacing.tvSafeHorizontal,
                top = Telly.spacing.tvSafeVertical,
            )
            .containFocus(),
    ) {
        if (showHeader) Row(
            Modifier.fillMaxWidth().padding(bottom = Telly.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
        ) {
            TellyBariLogo(height = 32.dp, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = Telly.type.display,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                if (subtitle != null) {
                    Text(text = subtitle, style = Telly.type.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            actions?.invoke(this)
        }
        content()
    }
}
