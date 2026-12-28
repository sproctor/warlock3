package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockCheckboxRow
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockSecondaryText
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.compose.shim.WarlockTextField
import warlockfe.warlock3.core.script.ScriptRepository

/**
 * Where scripts are downloaded from, for every character, and whether they are kept up to date.
 * [onAdd] tries to add an address, then hands its callback why it could not be, or null when it was.
 */
@Composable
fun ScriptRepositoriesSection(
    repositories: List<ScriptRepository>,
    autoUpdate: Boolean,
    onAdd: (address: String, onResult: (String?) -> Unit) -> Unit,
    onRemove: (ScriptRepository) -> Unit,
    onAutoUpdateChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val address = rememberTextFieldState()
    var problem by remember { mutableStateOf<String?>(null) }
    val add = {
        onAdd(address.text.toString()) { result ->
            problem = result
            if (result == null) address.clearText()
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WarlockSecondaryText(
            "Use /script in a game to find and download scripts from these. Scripts are their authors' work: add only ones you trust.",
        )
        repositories.forEach { repository ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WarlockText(repository.url, Modifier.weight(1f))
                WarlockOutlinedButton(onClick = { onRemove(repository) }, text = "Remove")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WarlockTextField(
                state = address,
                modifier = Modifier.weight(1f),
                onSubmit = add,
                placeholder = "owner/repository or https address",
            )
            WarlockOutlinedButton(onClick = add, text = "Add")
        }
        problem?.let { WarlockText(it) }
        WarlockCheckboxRow(
            checked = autoUpdate,
            onCheckedChange = onAutoUpdateChange,
            text = "Update downloaded scripts when Warlock starts",
        )
    }
}
