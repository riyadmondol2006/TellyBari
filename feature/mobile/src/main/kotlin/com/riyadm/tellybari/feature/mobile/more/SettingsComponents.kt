package com.riyadm.tellybari.feature.mobile.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyMobileSurface
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.common.Choice
import com.riyadm.tellybari.feature.mobile.common.ChoiceSheet
import com.riyadm.tellybari.feature.mobile.common.SheetSectionLabel
import com.riyadm.tellybari.feature.mobile.common.imeOverlapPadding
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp

/** A More sub-page: Back + title, then scrolling content. */
@Composable
fun SettingsPage(
    title: String,
    padding: EdgesDp,
    onBack: () -> Unit,
    scroll: Boolean = true,
    bottomExtra: Dp = 0.dp,
    /** For pages with text fields: height of the navigation bar under the page, so the page ends above the keyboard. */
    belowContent: Dp? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .then(if (belowContent != null) Modifier.imeOverlapPadding(belowContent) else Modifier)
            .padding(start = padding.left.dp, top = padding.top.dp, end = padding.right.dp),
    ) {
        PageTitle(title, onBack)
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(start = Telly.spacing.xs, end = Telly.spacing.xs, bottom = padding.bottom.dp + bottomExtra + Telly.spacing.lg),
            content = content,
        )
    }
}

@Composable
fun PageTitle(title: String, onBack: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Telly.spacing.xs, end = Telly.spacing.lg, top = Telly.spacing.xs, bottom = Telly.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(TellyIcons.Back, contentDescription = stringResource(UiR.string.action_back))
            }
        }
        Text(
            text = title,
            style = Telly.type.headline,
            color = Telly.colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = if (onBack == null) Telly.spacing.md else Telly.spacing.xs)
                .semantics { heading() },
        )
    }
}

@Composable
fun SettingsSection(title: String) = SheetSectionLabel(title)

/**
 * Settings row: title and summary wrap (never truncated, also in Bengali and at large text sizes), optional leading
 * icon and trailing control. Built on [TellyMobileSurface] for the shared ripple/focus treatment.
 */
@Composable
fun SettingRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    TellyMobileSurface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
        variant = TellyFocusVariant.Row,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                Text(title, style = Telly.type.rowTitle, color = LocalContentColor.current)
                if (summary != null) {
                    Text(summary, style = Telly.type.caption, color = secondaryContentColor())
                }
            }
            trailing?.invoke()
        }
    }
}

/** On/off setting. The whole row toggles; state is shown by the switch and announced as On/Off. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    summary: String? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val on = stringResource(UiR.string.settings_on)
    val off = stringResource(UiR.string.settings_off)
    SettingRow(
        title = title,
        summary = summary,
        enabled = enabled,
        leading = leading,
        onClick = { onChange(!checked) },
        modifier = Modifier.semantics {
            role = Role.Switch
            stateDescription = if (checked) on else off
        },
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Telly.colors.onAccent,
                    checkedTrackColor = Telly.colors.accent,
                    uncheckedThumbColor = Telly.colors.textSecondary,
                    uncheckedTrackColor = Telly.colors.surfaceHigh,
                    uncheckedBorderColor = Telly.colors.outlineStrong,
                    // On but locked (e.g. "Included in Simple Mode"): still clearly on, just dimmer.
                    disabledCheckedThumbColor = Telly.colors.onAccent,
                    disabledCheckedTrackColor = Telly.colors.accent.copy(alpha = 0.55f),
                    disabledUncheckedThumbColor = Telly.colors.textTertiary,
                    disabledUncheckedTrackColor = Telly.colors.surfaceHigh,
                ),
            )
        },
    )
}

/** Opens a sub-page or runs an action. */
@Composable
fun ActionRow(
    title: String,
    onClick: () -> Unit,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    chevron: Boolean = true,
) {
    SettingRow(
        title = title,
        summary = summary,
        enabled = enabled,
        onClick = onClick,
        leading = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(24.dp)) } },
        trailing = if (chevron) {
            { Icon(TellyIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp)) }
        } else {
            null
        },
    )
}

/** A setting with a fixed set of values: shows the current value, opens a single-choice sheet. */
@Composable
fun <T> ChoiceRow(
    title: String,
    choices: List<Choice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    summaryOverride: String? = null,
    searchHint: String? = null,
    enabled: Boolean = true,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val current = choices.firstOrNull { it.value == selected }?.label
    SettingRow(
        title = title,
        summary = summaryOverride ?: current,
        enabled = enabled,
        onClick = { open = true },
        trailing = { Icon(TellyIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(20.dp)) },
    )
    if (open) {
        ChoiceSheet(
            title = title,
            choices = choices,
            selected = selected,
            onSelect = onSelect,
            onDismiss = { open = false },
            searchHint = searchHint,
        )
    }
}

/** Plain explanatory text inside a settings page. */
@Composable
fun SettingsNote(text: String) {
    Text(
        text = text,
        style = Telly.type.caption,
        color = Telly.colors.textSecondary,
        modifier = Modifier.padding(horizontal = Telly.spacing.xl, vertical = Telly.spacing.sm),
    )
}
