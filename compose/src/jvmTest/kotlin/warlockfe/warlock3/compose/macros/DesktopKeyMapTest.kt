package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key
import warlockfe.warlock3.compose.util.getLabel
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopKeyMapTest {
    @Test
    fun windowsSendsTheDedicatedArrowCodesAtTheKeypad() {
        // Compose's arrow constants already match, so there must be nothing here to override them.
        assertEquals(mapOf("NUMPAD_BEGIN" to numPadKey(KeyEvent.VK_CLEAR)), desktopKeyMap(windows = true))
        assertEquals(numPadKey(KeyEvent.VK_UP), Key.NumPadDirectionUp)
        assertEquals(numPadKey(KeyEvent.VK_LEFT), Key.NumPadDirectionLeft)
    }

    @Test
    fun linuxLeavesTheArrowsToComposesConstants() {
        // Nucleus reports X11's VK_KP_* arrows as Key.NumPadDirection*, so an override would never match.
        assertEquals(mapOf("NUMPAD_BEGIN" to numPadKey(KeyEvent.VK_BEGIN)), desktopKeyMap(windows = false))
    }

    // The macro editor shows only the label, so a keypad key must not read like the dedicated one.
    @Test
    fun keypadKeysAreLabelledApartFromTheDedicatedKeys() {
        val names = listOf("HOME", "END", "PAGE_UP", "PAGE_DOWN", "INSERT", "DELETE", "UP", "DOWN", "LEFT", "RIGHT")
        for (windows in listOf(true, false)) {
            val keys = KeyboardKeyMappings.keyMap + desktopKeyMap(windows)
            for (name in names) {
                val dedicated = keys.getValue(name).getLabel()
                assertEquals("NumPad $dedicated", keys.getValue("NUMPAD_$name").getLabel(), "windows=$windows")
            }
        }
    }

    private fun numPadKey(code: Int) = Key(code, KeyEvent.KEY_LOCATION_NUMPAD)
}
