package com.riyadm.tellybari.feature.mobile.guide

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.TellySheet
import com.riyadm.tellybari.feature.mobile.common.TimeFormatter
import com.riyadm.tellybari.feature.mobile.common.sheetListMaxHeight

/**
 * Program details: channel, day and time, subtitle, category, description, Remind me / Cancel reminder and Watch.
 *
 * Reminders are confirmed inside the sheet ("Reminder set for <title>"), not in a snackbar hidden under the sheet's
 * scrim. On Android 13+, before the system's notification permission prompt, the sheet says in one sentence why it
 * is needed, with Continue / Not now; if permission is refused no reminder is set and the sheet says so.
 */
@Composable
fun ProgramSheet(
    program: Program,
    channel: Channel,
    hasReminder: Boolean,
    fmt: TimeFormatter,
    zone: java.time.ZoneId,
    onWatch: () -> Unit,
    onToggleReminder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Telly.colors
    val context = LocalContext.current
    val resources = LocalResources.current
    val now = System.currentTimeMillis()
    val live = program.isLiveAt(now)
    val future = program.startMillis > now
    val needsPermission = stringResource(R.string.mobile_reminder_needs_permission)
    var note by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    var leadIn by remember { mutableStateOf(false) }
    val setReminder = {
        onToggleReminder()
        confirmation = resources.getString(UiR.string.reminder_set_for, program.title)
        note = null
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) setReminder() else note = needsPermission
    }
    val day = when (GuideMath.dayOffset(program.startMillis, now, zone)) {
        0 -> stringResource(UiR.string.guide_today)
        1 -> stringResource(UiR.string.guide_tomorrow)
        else -> fmt.day(program.startMillis)
    }
    TellySheet(onDismiss = onDismiss, title = program.title) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = sheetListMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.xl, end = Telly.spacing.xl, bottom = Telly.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 40.dp)
                ChannelNumberBadge(channel.number, emphasized = true)
                Text(channel.name, style = Telly.type.bodyStrong, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
            ) {
                if (live) LiveBadge(Modifier.align(Alignment.CenterVertically))
                Text(
                    day + "  " + stringResource(UiR.string.program_time_range, fmt.time(program.startMillis), fmt.time(program.endMillis)),
                    style = Telly.type.body,
                    color = c.textSecondary,
                )
            }
            program.subtitle?.let { Text(it, style = Telly.type.bodyStrong, color = c.textPrimary) }
            program.category?.let { Text(it, style = Telly.type.caption, color = c.textSecondary) }
            program.description?.let { Text(it, style = Telly.type.body, color = c.textSecondary) }
            if (!live && !future) Text(stringResource(R.string.mobile_program_ended), style = Telly.type.body, color = c.textSecondary)
            confirmation?.let { Notice(it, TellyIcons.Bell, c.accentBright) }
            note?.let { Notice(it, TellyIcons.Warning, c.warning) }
            if (future && leadIn) {
                // One plain sentence before the system prompt, so the request is not a surprise.
                Text(
                    stringResource(UiR.string.reminder_permission_lead_in),
                    style = Telly.type.bodyStrong,
                    color = c.textPrimary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                MobileButton(
                    text = stringResource(R.string.mobile_continue),
                    icon = TellyIcons.Bell,
                    style = TellyButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        leadIn = false
                        // The lead-in is only shown on Android 13+, where this permission exists.
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
                MobileButton(
                    text = stringResource(R.string.mobile_not_now),
                    style = TellyButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { leadIn = false },
                )
            } else if (future) {
                MobileButton(
                    text = stringResource(if (hasReminder) UiR.string.action_cancel_reminder else UiR.string.action_set_reminder),
                    icon = TellyIcons.Bell,
                    style = if (hasReminder) TellyButtonStyle.Secondary else TellyButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                            PackageManager.PERMISSION_GRANTED
                        when {
                            hasReminder -> {
                                onToggleReminder()
                                confirmation = resources.getString(UiR.string.reminder_cancelled)
                                note = null
                            }
                            // Only reachable on Android 13+ (granted is always true below).
                            !granted -> leadIn = true
                            !NotificationManagerCompat.from(context).areNotificationsEnabled() -> {
                                setReminder()
                                note = needsPermission
                            }
                            else -> setReminder()
                        }
                    },
                )
            }
            MobileButton(
                text = stringResource(UiR.string.action_watch) + " · " + channel.name,
                icon = TellyIcons.Play,
                style = if (live) TellyButtonStyle.Primary else TellyButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
                onClick = onWatch,
            )
        }
    }
}

/** A short confirmation or warning inside the sheet (icon + text, announced politely). */
@Composable
private fun Notice(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Telly.colors.surfaceHigh, RoundedCornerShape(Telly.radius.md))
            .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.md)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Text(text, style = Telly.type.bodyStrong, color = Telly.colors.textPrimary)
    }
}
