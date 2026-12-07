package com.riyadm.tellybari.feature.mobile.favorites

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.channels.channelCountText
import com.riyadm.tellybari.feature.mobile.common.ConfirmDialog
import com.riyadm.tellybari.feature.mobile.common.TextInputDialog

/** Create, rename and delete favorite groups. The built-in "Favorites" group can be renamed but not deleted. */
@Composable
fun FavoriteGroupsEditor(favVm: MobileFavoritesViewModel, modifier: Modifier = Modifier) {
    val groups by favVm.groups.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val resources = LocalResources.current
    Column(modifier.padding(horizontal = Telly.spacing.sm)) {
        for (g in groups.sortedBy { it.position }) {
            TellyListItem(
                headline = g.name,
                supporting = channelCountText(resources, g.channelCount),
                onClick = { renaming = g.id },
                trailing = {
                    IconButton(onClick = { renaming = g.id }) {
                        Icon(TellyIcons.Edit, contentDescription = stringResource(UiR.string.action_rename) + ": " + g.name)
                    }
                    if (g.id != FavoriteGroup.DEFAULT_ID) {
                        IconButton(onClick = { deleting = g.id }) {
                            Icon(TellyIcons.Delete, contentDescription = stringResource(UiR.string.action_delete) + ": " + g.name)
                        }
                    }
                },
            )
        }
        TellyButton(
            text = stringResource(UiR.string.settings_new_group),
            icon = TellyIcons.Plus,
            onClick = { creating = true },
            style = TellyButtonStyle.Secondary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(Telly.spacing.lg),
        )
    }
    if (creating) {
        TextInputDialog(
            title = stringResource(UiR.string.settings_new_group),
            label = stringResource(UiR.string.settings_group_name),
            onConfirm = { favVm.createGroup(it) },
            onDismiss = { creating = false },
            validate = { if (it.isBlank()) "" else null },
        )
    }
    renaming?.let { id ->
        val g = groups.firstOrNull { it.id == id }
        if (g != null) {
            TextInputDialog(
                title = stringResource(UiR.string.action_rename),
                label = stringResource(UiR.string.settings_group_name),
                initial = g.name,
                onConfirm = { favVm.renameGroup(id, it) },
                onDismiss = { renaming = null },
                validate = { if (it.isBlank()) "" else null },
            )
        }
    }
    deleting?.let { id ->
        val g = groups.firstOrNull { it.id == id }
        if (g != null) {
            ConfirmDialog(
                title = stringResource(UiR.string.action_delete),
                message = stringResource(R.string.mobile_delete_group_confirm, g.name),
                confirmLabel = stringResource(UiR.string.action_delete),
                onConfirm = { favVm.deleteGroup(id) },
                onDismiss = { deleting = null },
            )
        }
    }
}
