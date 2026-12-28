package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockButton
import warlockfe.warlock3.compose.shim.WarlockListItem
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockText

@Composable
actual fun SettingsListItem(
    headline: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier,
    supporting: String?,
    leading: (@Composable () -> Unit)?,
) {
    WarlockListItem(
        modifier = modifier,
        leading = leading,
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                WarlockOutlinedButton(onClick = onEdit, text = "Edit")
                WarlockOutlinedButton(onClick = onDelete, text = "Delete")
            }
        },
    ) {
        Column {
            WarlockText(headline)
            supporting?.let { WarlockText(it) }
        }
    }
}

@Composable
actual fun SettingsAddButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier,
) {
    WarlockButton(onClick = onClick, text = text, modifier = modifier)
}
