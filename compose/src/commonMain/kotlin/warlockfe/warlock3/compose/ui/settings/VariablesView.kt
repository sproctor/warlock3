package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockFormDialog
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.prefs.models.VariableEntity

@Composable
fun VariablesView(
    viewModel: VariablesViewModel,
    characters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val currentCharacter by viewModel.currentCharacter.collectAsState()
    val variables by viewModel.variables.collectAsState()
    var editingVariable by remember { mutableStateOf<VariableEntity?>(null) }
    val character = currentCharacter
    if (character == null) {
        WarlockText("No characters created")
        return
    }
    val characterId = character.id

    SettingsListScaffold(
        selectedCharacter = character,
        characters = characters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
        allowGlobal = false,
    ) {
        WarlockScrollableColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            variables.forEach { variable ->
                SettingsListItem(
                    headline = variable.name,
                    supporting = variable.value,
                    onEdit = { editingVariable = variable },
                    onDelete = { viewModel.delete(variable) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            SettingsAddButton(
                onClick = { editingVariable = VariableEntity(characterId, "", "") },
                text = "New variable",
            )
        }
    }
    editingVariable?.let { variable ->
        EditVariableDialog(
            name = variable.name,
            value = variable.value,
            saveVariable = { name, value ->
                viewModel.save(variable, name, value) { editingVariable = null }
            },
            onClose = { editingVariable = null },
        )
    }
}

@Composable
private fun EditVariableDialog(
    name: String,
    value: String,
    saveVariable: (String, String) -> Unit,
    onClose: () -> Unit,
) {
    val newName = rememberTextFieldState(name)
    val newValue = rememberTextFieldState(value)
    WarlockFormDialog(
        title = "Edit Variable",
        onDismissRequest = onClose,
        onSubmit = { saveVariable(newName.text.toString(), newValue.text.toString()) },
        desktopSize = DpSize(400.dp, 280.dp),
        submitText = "OK",
    ) {
        WarlockLabeledTextField(
            state = newName,
            label = "Name",
            modifier = Modifier.fillMaxWidth(),
        )
        WarlockLabeledTextField(
            state = newValue,
            label = "Value",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
