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
import warlockfe.warlock3.compose.shim.WarlockFormDialog
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.util.regexErrorMessage
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.prefs.models.AliasEntity
import kotlin.uuid.Uuid

@Composable
fun AliasView(
    viewModel: AliasesViewModel,
    allCharacters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val selectedCharacter by viewModel.currentCharacter.collectAsState()
    val aliases by viewModel.aliases.collectAsState()
    var editingAlias by remember { mutableStateOf<AliasEntity?>(null) }

    SettingsListScaffold(
        selectedCharacter = selectedCharacter,
        characters = allCharacters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            aliases.forEach { alias ->
                SettingsListItem(
                    headline = alias.pattern,
                    onEdit = { editingAlias = alias },
                    onDelete = { viewModel.delete(alias) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            SettingsAddButton(
                onClick = {
                    editingAlias =
                        AliasEntity(
                            id = Uuid.random(),
                            characterId = viewModel.characterId(),
                            pattern = "",
                            replacement = "",
                        )
                },
                text = "New alias",
            )
        }
    }
    editingAlias?.let { alias ->
        EditAliasDialog(
            alias = alias,
            saveAlias = { newAlias ->
                viewModel.save(newAlias) { editingAlias = null }
            },
            onClose = { editingAlias = null },
        )
    }
}

@Composable
private fun EditAliasDialog(
    alias: AliasEntity,
    saveAlias: (AliasEntity) -> Unit,
    onClose: () -> Unit,
) {
    val pattern = rememberTextFieldState(alias.pattern)
    val replacement = rememberTextFieldState(alias.replacement)
    var patternError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pattern) {
        snapshotFlow { pattern.text.toString() }
            .collectLatest {
                patternError = regexErrorMessage(it)
            }
    }

    WarlockFormDialog(
        title = "Edit Alias",
        onDismissRequest = onClose,
        onSubmit = {
            saveAlias(
                AliasEntity(
                    id = alias.id,
                    characterId = alias.characterId,
                    pattern = pattern.text.toString(),
                    replacement = replacement.text.toString(),
                ),
            )
        },
        desktopSize = DpSize(460.dp, 320.dp),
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
    }
}
