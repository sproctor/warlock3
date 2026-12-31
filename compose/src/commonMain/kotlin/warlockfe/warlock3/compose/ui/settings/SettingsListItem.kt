package warlockfe.warlock3.compose.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A row of a settings list: what it is ([headline], with [supporting] under it), and its Edit and
 * Delete buttons, each left out when null. [leading] goes before the headline.
 */
@Composable
expect fun SettingsListItem(
    headline: String,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
)

/** The button under a settings list that adds a row to it. */
@Composable
expect fun SettingsAddButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
)

/**
 * A row of a list the user puts in order: what it is ([headline]), and buttons to move it and take it
 * off the list. [onMoveUp] is null for the first row and [onMoveDown] for the last, which disables the
 * button. [inDialog] is whether the list is in a dialog rather than on a settings page.
 */
@Composable
expect fun SettingsOrderedItem(
    headline: String,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    inDialog: Boolean = false,
)

/** A button that opens a menu of [items], to add the one picked to a list. Disabled when there are none. */
@Composable
expect fun <T> SettingsAddMenu(
    items: List<T>,
    itemLabel: (T) -> String,
    onPick: (T) -> Unit,
    text: String,
    modifier: Modifier = Modifier,
)
