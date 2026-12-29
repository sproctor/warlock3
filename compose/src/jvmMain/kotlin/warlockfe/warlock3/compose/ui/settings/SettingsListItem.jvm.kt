package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockButton
import warlockfe.warlock3.compose.shim.WarlockListItem
import warlockfe.warlock3.compose.shim.WarlockMenuButton
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockText

@Composable
actual fun SettingsListItem(
    headline: String,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    modifier: Modifier,
    supporting: String?,
    leading: (@Composable () -> Unit)?,
) {
    WarlockListItem(
        modifier = modifier,
        leading = leading,
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                onEdit?.let { WarlockOutlinedButton(onClick = it, text = "Edit") }
                onDelete?.let { WarlockOutlinedButton(onClick = it, text = "Delete") }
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

@Composable
actual fun SettingsOrderedItem(
    headline: String,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier,
    inDialog: Boolean,
) {
    WarlockListItem(
        modifier = modifier,
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                WarlockOutlinedButton(onClick = { onMoveUp?.invoke() }, text = "Up", enabled = onMoveUp != null)
                WarlockOutlinedButton(onClick = { onMoveDown?.invoke() }, text = "Down", enabled = onMoveDown != null)
                WarlockOutlinedButton(onClick = onRemove, text = "Remove")
            }
        },
    ) {
        WarlockText(headline)
    }
}

@Composable
actual fun <T> SettingsAddMenu(
    items: List<T>,
    itemLabel: (T) -> String,
    onPick: (T) -> Unit,
    text: String,
    modifier: Modifier,
) {
    WarlockMenuButton(
        anchor = { toggle ->
            WarlockOutlinedButton(onClick = toggle, text = text, enabled = items.isNotEmpty())
        },
        modifier = modifier,
        horizontalAlignment = Alignment.Start,
    ) { dismiss ->
        items.forEach { item ->
            selectableItem(
                selected = false,
                onClick = {
                    dismiss()
                    onPick(item)
                },
            ) {
                WarlockText(itemLabel(item))
            }
        }
    }
}
