package warlockfe.warlock3.compose.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import warlockfe.warlock3.core.client.GameCharacter

/**
 * Picks the character a settings page edits. With [allowGlobal], the first choice is "Global" (null): the
 * settings that apply to every character. Desktop labels the dropdown from above, mobile inside it.
 */
@Composable
expect fun SettingsCharacterSelector(
    selectedCharacter: GameCharacter?,
    characters: List<GameCharacter>,
    onSelect: (GameCharacter?) -> Unit,
    modifier: Modifier = Modifier,
    allowGlobal: Boolean = false,
)

/** The choices a [SettingsCharacterSelector] offers, in order. */
internal fun characterChoices(
    characters: List<GameCharacter>,
    allowGlobal: Boolean,
): List<GameCharacter?> = if (allowGlobal) listOf(null) + characters else characters

internal fun characterChoiceLabel(character: GameCharacter?): String =
    if (character == null) "Global" else "${character.gameCode} ${character.name}"
