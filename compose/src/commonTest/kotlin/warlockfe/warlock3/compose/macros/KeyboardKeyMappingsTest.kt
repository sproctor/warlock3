package warlockfe.warlock3.compose.macros

import warlockfe.warlock3.compose.util.defaultGlobalMacros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Runs on every platform: macros sync between them, so each must know every keypad name. */
class KeyboardKeyMappingsTest {
    private val numPadNavigationNames =
        listOf("HOME", "END", "PAGE_UP", "PAGE_DOWN", "INSERT", "DELETE", "UP", "DOWN", "LEFT", "RIGHT", "BEGIN").map { "NUMPAD_$it" }

    // A key that shared its code with another would be saved under the other's name.
    @Test
    fun keypadNavigationKeysKeepTheirOwnNames() {
        for (name in numPadNavigationNames) {
            val code = assertNotNull(KeyboardKeyMappings.keyCodeMap[name], "$name has no key")
            assertEquals(name, KeyboardKeyMappings.reverseKeyCodeMap[code])
        }
    }

    // An unnamed key would be saved as UNKNOWN, on whichever platform resets the macros.
    @Test
    fun everyDefaultMacroHasANamedKey() {
        for (macro in defaultGlobalMacros) {
            assertNotNull(KeyboardKeyMappings.reverseKeyCodeMap[macro.keyCombo.keyCode], "$macro has no key name")
        }
        // The keypad scroll keys are seeded everywhere, so a reset on a phone keeps them.
        assertEquals(8, defaultGlobalMacros.count { it.sinceVersion == 6 })
    }
}
