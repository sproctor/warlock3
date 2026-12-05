package warlockfe.warlock3.compose.ui.settings

import warlockfe.warlock3.core.client.GameCharacter
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsCharacterSelectorTest {
    private val ann = GameCharacter("a", "DR", "Ann")
    private val bob = GameCharacter("b", "GS3", "Bob")

    @Test
    fun globalComesFirstWhenAllowed() {
        assertEquals(listOf(null, ann, bob), characterChoices(listOf(ann, bob), allowGlobal = true))
    }

    @Test
    fun onlyCharactersWithoutGlobal() {
        assertEquals(listOf(ann, bob), characterChoices(listOf(ann, bob), allowGlobal = false))
    }

    @Test
    fun choicesAreLabelledByGameAndName() {
        assertEquals("Global", characterChoiceLabel(null))
        assertEquals("GS3 Bob", characterChoiceLabel(bob))
    }
}
