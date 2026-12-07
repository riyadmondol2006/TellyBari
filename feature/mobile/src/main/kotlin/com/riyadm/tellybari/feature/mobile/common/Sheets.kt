package com.riyadm.tellybari.feature.mobile.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.R

/** True while the player is fullscreen: sheets then keep the system bars hidden in their own window too. */
val LocalImmersive = staticCompositionLocalOf { false }

/**
 * A modal bottom sheet in the Telly palette with an optional heading. Sheets expand fully (no half state: older
 * viewers found the half-open state confusing) and close with Back, a downward drag or a tap outside.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TellySheet(
    onDismiss: () -> Unit,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Hidden -> Expanded only (no half-open state).
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val c = Telly.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        contentColor = c.textPrimary,
        scrimColor = c.scrim,
    ) {
        if (LocalImmersive.current) ImmersiveDialogWindow()
        if (title != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Telly.spacing.xl, end = Telly.spacing.sm, bottom = Telly.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = Telly.type.title,
                    color = c.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                IconButton(onClick = onDismiss) {
                    Icon(TellyIcons.Close, contentDescription = stringResource(UiR.string.action_close))
                }
            }
        }
        content()
    }
}

/** The sheet is a separate window: hide its system bars as well, so fullscreen viewing stays immersive. */
@Composable
private fun ImmersiveDialogWindow() {
    val view = LocalView.current
    LaunchedEffect(view) {
        var parent = view.parent
        while (parent != null && parent !is DialogWindowProvider) parent = parent.parent
        val window = (parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** Maximum height for long lists inside a sheet, so the heading stays visible. */
@Composable
fun sheetListMaxHeight() = (windowHeightDp() * 0.75f).dp

/** Current window height in dp (configuration-aware, unlike Configuration.screenHeightDp). */
@Composable
fun windowHeightDp(): Float = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp().value }

/** One choice in a [ChoiceSheet]. */
data class Choice<T>(val value: T, val label: String, val supporting: String? = null)

/** Single-choice list in a sheet; the current value is marked selected (bar + check + "Selected"). */
@Composable
fun <T> ChoiceSheet(
    title: String,
    choices: List<Choice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    searchHint: String? = null,
) {
    TellySheet(onDismiss = onDismiss, title = title) {
        ChoiceList(choices, selected, searchHint) { onSelect(it); onDismiss() }
    }
}

@Composable
fun <T> ChoiceList(
    choices: List<Choice<T>>,
    selected: T,
    searchHint: String? = null,
    onSelect: (T) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(choices, query) {
        if (query.isBlank()) choices else choices.filter { it.label.contains(query.trim(), ignoreCase = true) }
    }
    Column(Modifier.fillMaxWidth()) {
        if (searchHint != null) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                hint = searchHint,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = sheetListMaxHeight()),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = Telly.spacing.sm,
                end = Telly.spacing.sm,
                bottom = Telly.spacing.lg,
            ),
        ) {
            items(shown, key = { it.value.toString() + "|" + it.label }) { choice ->
                TellyListItem(
                    headline = choice.label,
                    supporting = choice.supporting,
                    selected = choice.value == selected,
                    onClick = { onSelect(choice.value) },
                )
            }
        }
    }
}

/** Single-line search box with a leading magnifier and a clear button. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.heightIn(min = 56.dp),
        singleLine = true,
        textStyle = Telly.type.body,
        placeholder = { Text(hint, style = Telly.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(TellyIcons.Search, contentDescription = null, modifier = Modifier.size(22.dp)) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(TellyIcons.Close, contentDescription = stringResource(R.string.mobile_clear_search))
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(Telly.radius.pill),
    )
}

/** A heading inside sheets and settings pages. */
@Composable
fun SheetSectionLabel(text: String, modifier: Modifier = Modifier) {
    Box(modifier.padding(start = Telly.spacing.xl, end = Telly.spacing.xl, top = Telly.spacing.lg, bottom = Telly.spacing.xs)) {
        Text(
            text = text,
            style = Telly.type.bodyStrong,
            color = Telly.colors.accentBright,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** Vertical spacing used between groups in sheets. */
val SheetGap = Arrangement.spacedBy(4.dp)
