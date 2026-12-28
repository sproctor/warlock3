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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockConfirmationDialog
import warlockfe.warlock3.compose.shim.WarlockFormDialog
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.util.buildKeyCombo
import warlockfe.warlock3.compose.util.buildKeyString
import warlockfe.warlock3.compose.util.getKeyModifiers
import warlockfe.warlock3.compose.util.isModifier
import warlockfe.warlock3.compose.util.keyComboToKey
import warlockfe.warlock3.compose.util.toDisplayString
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.macro.Macro

@Composable
fun MacrosView(
    viewModel: MacrosViewModel,
    characters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val currentCharacter by viewModel.currentCharacter.collectAsState()
    val macros by viewModel.macros.collectAsState()
    var editing by remember { mutableStateOf<MacroEdit?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    SettingsListScaffold(
        selectedCharacter = currentCharacter,
        characters = characters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            macros.forEach { macro ->
                SettingsListItem(
                    headline = macro.keyCombo.toDisplayString(),
                    supporting = macro.action,
                    onEdit = { editing = MacroEdit(macro) },
                    onDelete = { viewModel.delete(macro) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            WarlockOutlinedButton(
                onClick = { confirmReset = true },
                text = "Reset global macros",
            )
            SettingsAddButton(
                onClick = { editing = MacroEdit(null) },
                text = "Add macro",
            )
        }
    }
    if (confirmReset) {
        WarlockConfirmationDialog(
            title = "Reset global macros",
            text = "Confirm that you want to delete all existing global macros and add the default macros",
            onConfirm = {
                confirmReset = false
                viewModel.resetGlobalMacros()
            },
            onDismiss = { confirmReset = false },
        )
    }
    editing?.let { (macro) ->
        EditMacroDialog(
            macro = macro,
            saveMacro = { newMacro ->
                viewModel.save(macro, newMacro) { editing = null }
            },
            onClose = { editing = null },
        )
    }
}

/** What the open dialog edits: [macro], or a new one when it is null. */
private data class MacroEdit(
    val macro: Macro?,
)

@Composable
private fun EditMacroDialog(
    macro: Macro?,
    saveMacro: (Macro) -> Unit,
    onClose: () -> Unit,
) {
    val (initialKey, initialModifiers) = macro?.let { keyComboToKey(it.keyCombo) } ?: (null to emptySet())
    var selectedKey by remember { mutableStateOf(initialKey) }
    var modifierKeys by remember { mutableStateOf(initialModifiers) }
    val action = rememberTextFieldState(macro?.action ?: "")

    WarlockFormDialog(
        title = "Edit Macro",
        onDismissRequest = onClose,
        onSubmit = {
            selectedKey?.let { key ->
                saveMacro(
                    Macro(
                        keyCombo = buildKeyCombo(key, modifierKeys),
                        action = action.text.toString(),
                    ),
                )
            }
        },
        desktopSize = DpSize(480.dp, 280.dp),
        submitEnabled = selectedKey != null,
    ) {
        KeyCaptureField(
            text = buildKeyString(selectedKey, modifierKeys),
            label = "Key",
            onKeyEvent = { event ->
                if (event.type == KeyEventType.KeyDown && !event.key.isModifier()) {
                    modifierKeys = event.getKeyModifiers()
                    selectedKey = event.key
                } else if (selectedKey == null) {
                    // Until a key is picked, show the modifiers being held.
                    modifierKeys = event.getKeyModifiers()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        WarlockLabeledTextField(
            state = action,
            label = "Command",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
