package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import warlockfe.warlock3.compose.generated.resources.Res
import warlockfe.warlock3.compose.generated.resources.add
import warlockfe.warlock3.compose.generated.resources.close
import warlockfe.warlock3.compose.generated.resources.delete
import warlockfe.warlock3.compose.generated.resources.edit
import warlockfe.warlock3.compose.generated.resources.keyboard_double_arrow_down
import warlockfe.warlock3.compose.generated.resources.keyboard_double_arrow_up

@Composable
actual fun SettingsListItem(
    headline: String,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    modifier: Modifier,
    supporting: String?,
    leading: (@Composable () -> Unit)?,
) {
    ListItem(
        modifier = modifier.bleedIntoPageMargin(),
        leadingContent = leading,
        supportingContent = supporting?.let { @Composable { Text(it) } },
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                onEdit?.let {
                    IconButton(onClick = it) {
                        Icon(painter = painterResource(Res.drawable.edit), contentDescription = "Edit")
                    }
                }
                onDelete?.let {
                    IconButton(onClick = it) {
                        Icon(painter = painterResource(Res.drawable.delete), contentDescription = "Delete")
                    }
                }
            }
        },
    ) {
        Text(headline)
    }
}

@Composable
actual fun SettingsAddButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier,
) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(painter = painterResource(Res.drawable.add), contentDescription = null) },
        text = { Text(text) },
        modifier = modifier,
    )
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
    ListItem(
        // A dialog has no page margin to reach into.
        modifier = if (inDialog) modifier else modifier.bleedIntoPageMargin(),
        trailingContent = {
            Row {
                IconButton(onClick = { onMoveUp?.invoke() }, enabled = onMoveUp != null) {
                    Icon(painterResource(Res.drawable.keyboard_double_arrow_up), contentDescription = "Move up")
                }
                IconButton(onClick = { onMoveDown?.invoke() }, enabled = onMoveDown != null) {
                    Icon(painterResource(Res.drawable.keyboard_double_arrow_down), contentDescription = "Move down")
                }
                IconButton(onClick = onRemove) {
                    Icon(painterResource(Res.drawable.close), contentDescription = "Remove")
                }
            }
        },
    ) {
        Text(headline)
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
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { expanded = true }, enabled = items.isNotEmpty()) {
            Icon(painterResource(Res.drawable.add), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(text)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(itemLabel(item)) },
                    onClick = {
                        expanded = false
                        onPick(item)
                    },
                )
            }
        }
    }
}
