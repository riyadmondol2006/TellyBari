package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * Filter chip (categories, countries, languages, favourite groups).
 *
 * Selected = check mark + selected container (+ "Selected" state for accessibility); unselected = outline.
 * The check mark makes selection readable without colour, and focus adds the ring + scale on top.
 *
 * @param count optional number of matching channels, shown in tabular digits after the label.
 */
@Composable
fun TellyFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    count: Int? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val tv = Telly.isTv
    // Phones: the full 48 dp touch target is the visual height too (easier for older hands).
    val height = if (tv) 44.dp else Telly.spacing.minTouchTarget
    val c = Telly.colors
    val outline = if (selected) Color.Transparent else c.outlineStrong
    TellySurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.defaultMinSize(minHeight = height),
        enabled = enabled,
        selected = selected,
        variant = TellyFocusVariant.Chip,
        shape = CircleShape,
        colors = TellySurfaceDefaults.chipColors().copy(container = Color.Transparent),
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .height(height)
                .border(1.dp, outline, CircleShape)
                .padding(start = if (selected || leadingIcon != null) 12.dp else 16.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val icon = if (selected) TellyIcons.Check else leadingIcon
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(if (tv) 20.dp else 18.dp))
            }
            Text(
                text = label,
                style = if (tv) Telly.type.bodyStrong else Telly.type.body,
                color = LocalContentColor.current,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = Telly.type.caption.copy(fontFeatureSettings = "tnum"),
                    color = LocalContentColor.current.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
        }
    }
}
