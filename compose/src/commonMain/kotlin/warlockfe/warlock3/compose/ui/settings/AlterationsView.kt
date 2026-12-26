package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import warlockfe.warlock3.compose.shim.WarlockCheckboxRow
import warlockfe.warlock3.compose.shim.WarlockFormDialog
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.util.regexErrorMessage
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.prefs.models.AlterationEntity
import kotlin.uuid.Uuid

@Composable
fun AlterationsView(
    viewModel: AlterationsViewModel,
    allCharacters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val selectedCharacter by viewModel.currentCharacter.collectAsState()
    val alterations by viewModel.alterations.collectAsState()
    var editingAlteration by remember { mutableStateOf<AlterationEntity?>(null) }

    SettingsListScaffold(
        selectedCharacter = selectedCharacter,
        characters = allCharacters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            alterations.forEach { alteration ->
                SettingsListItem(
                    headline = alteration.pattern,
                    onEdit = { editingAlteration = alteration },
                    onDelete = { viewModel.delete(alteration) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            SettingsAddButton(
                onClick = {
                    editingAlteration =
                        AlterationEntity(
                            id = Uuid.random(),
                            characterId = viewModel.characterId(),
                            pattern = "",
                            sourceStream = null,
                            destinationStream = null,
                            result = null,
                            ignoreCase = true,
                            keepOriginal = false,
                        )
                },
                text = "New alteration",
            )
        }
    }
    editingAlteration?.let { alteration ->
        EditAlterationDialog(
            alteration = alteration,
            saveAlteration = { newAlteration ->
                viewModel.save(newAlteration) { editingAlteration = null }
            },
            onClose = { editingAlteration = null },
        )
    }
}

@Composable
private fun EditAlterationDialog(
    alteration: AlterationEntity,
    saveAlteration: (AlterationEntity) -> Unit,
    onClose: () -> Unit,
) {
    val pattern = rememberTextFieldState(alteration.pattern)
    val sourceStream = rememberTextFieldState(alteration.sourceStream ?: "")
    val replacement = rememberTextFieldState(alteration.result ?: "")
    var ignoreCase by remember { mutableStateOf(alteration.ignoreCase) }
    var patternError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pattern) {
        snapshotFlow { pattern.text.toString() }
            .collectLatest {
                patternError = regexErrorMessage(it)
            }
    }

    WarlockFormDialog(
        title = "Edit Alteration",
        onDismissRequest = onClose,
        onSubmit = {
            saveAlteration(
                AlterationEntity(
                    id = alteration.id,
                    characterId = alteration.characterId,
                    pattern = pattern.text.toString(),
                    sourceStream = sourceStream.text.toString().ifBlank { null },
                    destinationStream = alteration.destinationStream,
                    result = replacement.text.toString().ifBlank { null },
                    ignoreCase = ignoreCase,
                    keepOriginal = alteration.keepOriginal,
                ),
            )
        },
        desktopSize = DpSize(500.dp, 400.dp),
        submitEnabled = patternError == null && pattern.text.isNotBlank(),
    ) {
        WarlockLabeledTextField(
            state = pattern,
            label = "Pattern",
            modifier = Modifier.fillMaxWidth(),
            error = patternError,
        )
        WarlockLabeledTextField(
            state = replacement,
            label = "Replacement",
            modifier = Modifier.fillMaxWidth(),
        )
        WarlockLabeledTextField(
            state = sourceStream,
            label = "Apply alteration to stream (leave blank for any)",
            modifier = Modifier.fillMaxWidth(),
        )
        WarlockCheckboxRow(
            checked = ignoreCase,
            onCheckedChange = { ignoreCase = it },
            text = "Ignore case",
        )
    }
}
