package warlockfe.warlock3.compose.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A row of a settings list: what it is ([headline], with [supporting] under it), and its Edit and
 * Delete buttons. [leading] goes before the headline.
 */
@Composable
expect fun SettingsListItem(
    headline: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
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
