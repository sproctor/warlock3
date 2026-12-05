package warlockfe.warlock3.compose.ui.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import warlockfe.warlock3.compose.components.DropdownSelect
import warlockfe.warlock3.core.client.GameCharacter

@Composable
actual fun SettingsCharacterSelector(
    selectedCharacter: GameCharacter?,
    characters: List<GameCharacter>,
    onSelect: (GameCharacter?) -> Unit,
    modifier: Modifier,
    allowGlobal: Boolean,
) {
    DropdownSelect(
        items = characterChoices(characters, allowGlobal),
        selected = selectedCharacter,
        onSelect = onSelect,
        modifier = modifier,
        label = { Text("Character") },
        itemLabelBuilder = ::characterChoiceLabel,
    )
}
