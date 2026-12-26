package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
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
import warlockfe.warlock3.compose.shim.WarlockCheckboxRow
import warlockfe.warlock3.compose.shim.WarlockFormDialog
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockRadioRow
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.util.regexErrorMessage
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.prefs.models.Ignore
import warlockfe.warlock3.core.prefs.models.IgnoreMatchMode
import kotlin.uuid.Uuid

@Composable
fun IgnoresView(
    viewModel: IgnoresViewModel,
    allCharacters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val selectedCharacter by viewModel.currentCharacter.collectAsState()
    val ignores by viewModel.ignores.collectAsState()
    var editingIgnore by remember { mutableStateOf<Ignore?>(null) }

    SettingsListScaffold(
        selectedCharacter = selectedCharacter,
        characters = allCharacters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            ignores.forEach { ignore ->
                SettingsListItem(
                    headline = ignore.pattern,
                    supporting = ignore.matchSummary(),
                    onEdit = { editingIgnore = ignore },
                    onDelete = { viewModel.delete(ignore) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            SettingsAddButton(
                onClick = {
                    editingIgnore =
                        Ignore(
                            id = Uuid.random(),
                            pattern = "",
                            isRegex = false,
                            matchMode = IgnoreMatchMode.CONTAINS,
                            ignoreCase = true,
                        )
                },
                text = "New ignore",
            )
        }
    }
    editingIgnore?.let { ignore ->
        EditIgnoreDialog(
            ignore = ignore,
            saveIgnore = { newIgnore ->
                viewModel.save(newIgnore) { editingIgnore = null }
            },
            onClose = { editingIgnore = null },
        )
    }
}

@Composable
private fun EditIgnoreDialog(
    ignore: Ignore,
    saveIgnore: (Ignore) -> Unit,
    onClose: () -> Unit,
) {
    val pattern = rememberTextFieldState(ignore.pattern)
    var isRegex by remember { mutableStateOf(ignore.isRegex) }
    var matchMode by remember { mutableStateOf(ignore.matchMode) }
    var ignoreCase by remember { mutableStateOf(ignore.ignoreCase) }

    // Only a regex ignore needs a valid regex; a text ignore may freely contain regex metacharacters.
    val patternError = if (isRegex) regexErrorMessage(pattern.text.toString()) else null

    WarlockFormDialog(
        title = "Edit Ignore",
        onDismissRequest = onClose,
        onSubmit = {
            saveIgnore(
                Ignore(
                    id = ignore.id,
                    pattern = pattern.text.toString(),
                    isRegex = isRegex,
                    matchMode = matchMode,
                    ignoreCase = ignoreCase,
                ),
            )
        },
        desktopSize = DpSize(500.dp, 400.dp),
        submitEnabled = patternError == null && pattern.text.isNotBlank(),
    ) {
        Row(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WarlockRadioRow(
                selected = !isRegex,
                onClick = { isRegex = false },
                text = "Text ignore",
            )
            WarlockRadioRow(
                selected = isRegex,
                onClick = { isRegex = true },
                text = "Regex ignore",
            )
        }
        WarlockLabeledTextField(
            state = pattern,
            label = "Pattern",
            modifier = Modifier.fillMaxWidth(),
            error = patternError?.let { "Error: $it" },
        )
        if (!isRegex) {
            Column(modifier = Modifier.selectableGroup()) {
                matchModeOptions.forEach { (mode, label) ->
                    WarlockRadioRow(
                        selected = matchMode == mode,
                        onClick = { matchMode = mode },
                        text = label,
                    )
                }
            }
        }
        WarlockCheckboxRow(
            checked = !ignoreCase,
            onCheckedChange = { ignoreCase = !it },
            text = "Case sensitive",
        )
    }
}

private val matchModeOptions =
    listOf(
        IgnoreMatchMode.CONTAINS to "Match anywhere in line",
        IgnoreMatchMode.WORD to "Match whole word",
        IgnoreMatchMode.LINE to "Match entire line",
    )

private fun Ignore.matchSummary(): String =
    buildList {
        if (isRegex) {
            add("Regex")
        } else {
            add(
                when (matchMode) {
                    IgnoreMatchMode.CONTAINS -> "Anywhere in line"
                    IgnoreMatchMode.WORD -> "Whole word"
                    IgnoreMatchMode.LINE -> "Entire line"
                },
            )
        }
        if (!ignoreCase) add("Case sensitive")
    }.joinToString(" · ")
