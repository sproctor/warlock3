package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockFormDialog
import warlockfe.warlock3.compose.shim.WarlockFormTextArea
import warlockfe.warlock3.compose.shim.WarlockHeading
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.shim.WarlockSecondaryText
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.prefs.models.Action
import kotlin.uuid.Uuid

/**
 * Edits the per-character action buttons. The top section is the toolbar (the ordered buttons shown
 * on the game screen, a list of references into the pool); below it is the pool of all defined
 * actions. A leaf action runs a WSL script; a group references other actions and opens a drill-down
 * menu when pressed.
 */
@Composable
fun ActionsView(
    viewModel: ActionsViewModel,
    allCharacters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val selectedCharacter by viewModel.currentCharacter.collectAsState()
    val pool by viewModel.pool.collectAsState()
    val toolbar by viewModel.toolbar.collectAsState()
    val poolById = remember(pool) { pool.associateBy { it.id } }
    var editingAction by remember { mutableStateOf<Action?>(null) }

    SettingsListScaffold(
        selectedCharacter = selectedCharacter,
        characters = allCharacters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            WarlockHeading("Button bar")
            ActionIdListEditor(
                ids = toolbar,
                pool = poolById,
                candidates = pool.filterNot { it.id in toolbar },
                emptyText = "No buttons yet. Add an action below to the bar.",
                onChange = viewModel::setToolbar,
            )

            Spacer(Modifier.height(24.dp))
            WarlockHeading("All actions")
            if (pool.isEmpty()) {
                WarlockSecondaryText("No actions defined yet.")
            }
            pool.forEach { action ->
                SettingsListItem(
                    headline = action.displayName(),
                    supporting = if (action.isGroup) "Group" else "Script",
                    onEdit = { editingAction = action },
                    onDelete = { viewModel.delete(action) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, alignment = Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WarlockOutlinedButton(
                onClick = { editingAction = Action(id = Uuid.random(), name = "", script = null) },
                text = "New group",
            )
            SettingsAddButton(
                onClick = { editingAction = Action(id = Uuid.random(), name = "", script = "") },
                text = "New action",
            )
        }
    }

    editingAction?.let { action ->
        EditActionDialog(
            action = action,
            pool = pool,
            onSave = { updated ->
                viewModel.save(updated) { editingAction = null }
            },
            onClose = { editingAction = null },
        )
    }
}

private fun Action.displayName(): String = name.ifBlank { "(unnamed)" }

/** [displayName], marking a group where nothing else beside the name tells it from a script. */
private fun Action.label(): String = displayName() + if (isGroup) "  (group)" else ""

/**
 * Edits an ordered list of action ids (the toolbar, or a group's children): each entry can be moved
 * up/down or removed, and an "Add" menu appends an action picked from [candidates]. [inDialog] is
 * whether the list is in a dialog rather than on the page.
 */
@Composable
private fun ActionIdListEditor(
    ids: List<Uuid>,
    pool: Map<Uuid, Action>,
    candidates: List<Action>,
    emptyText: String,
    onChange: (List<Uuid>) -> Unit,
    inDialog: Boolean = false,
) {
    if (ids.isEmpty()) {
        WarlockSecondaryText(emptyText)
    }
    ids.forEachIndexed { index, id ->
        SettingsOrderedItem(
            headline = pool[id]?.label() ?: "(missing action)",
            onMoveUp = { onChange(ids.moveItem(index, index - 1)) }.takeIf { index > 0 },
            onMoveDown = { onChange(ids.moveItem(index, index + 1)) }.takeIf { index < ids.lastIndex },
            onRemove = { onChange(ids.filterIndexed { i, _ -> i != index }) },
            inDialog = inDialog,
        )
    }
    SettingsAddMenu(
        items = candidates,
        itemLabel = { it.label() },
        onPick = { onChange(ids + it.id) },
        text = "Add",
    )
}

@Composable
private fun EditActionDialog(
    action: Action,
    pool: List<Action>,
    onSave: (Action) -> Unit,
    onClose: () -> Unit,
) {
    val isGroup = action.isGroup
    val name = rememberTextFieldState(action.name)
    val script = rememberTextFieldState(action.script ?: "")
    var childIds by remember { mutableStateOf(action.children) }
    val poolById = remember(pool) { pool.associateBy { it.id } }

    WarlockFormDialog(
        title = if (isGroup) "Edit group" else "Edit action",
        onDismissRequest = onClose,
        onSubmit = {
            onSave(
                action.copy(
                    name = name.text.toString(),
                    script = if (isGroup) null else script.text.toString(),
                    children = if (isGroup) childIds else emptyList(),
                ),
            )
        },
        desktopSize = DpSize(520.dp, 480.dp),
        submitEnabled = name.text.isNotBlank(),
    ) {
        WarlockLabeledTextField(
            state = name,
            label = "Name",
            modifier = Modifier.fillMaxWidth(),
        )
        if (isGroup) {
            WarlockHeading("Actions in this group")
            ActionIdListEditor(
                ids = childIds,
                pool = poolById,
                candidates = childCandidates(action.id, pool).filterNot { it.id in childIds },
                emptyText = "No actions in this group yet.",
                onChange = { childIds = it },
                inDialog = true,
            )
        } else {
            WarlockFormTextArea(state = script, label = "Script (WSL)")
        }
    }
}
