package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import warlockfe.warlock3.compose.generated.resources.Res
import warlockfe.warlock3.compose.generated.resources.add
import warlockfe.warlock3.compose.generated.resources.delete
import warlockfe.warlock3.compose.generated.resources.edit

@Composable
actual fun SettingsListItem(
    headline: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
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
                IconButton(onClick = onEdit) {
                    Icon(painter = painterResource(Res.drawable.edit), contentDescription = "Edit")
                }
                IconButton(onClick = onDelete) {
                    Icon(painter = painterResource(Res.drawable.delete), contentDescription = "Delete")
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
