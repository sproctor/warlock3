package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key
import warlockfe.warlock3.compose.util.getLabel
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NumPadNavigationKeysTest {
    @Test
    fun windowsSendsTheDedicatedArrowCodesAtTheKeypad() {
        val keys = numPadNavigationKeys(windows = true)
        assertEquals(numPadKey(KeyEvent.VK_UP), keys.up)
        assertEquals(numPadKey(KeyEvent.VK_DOWN), keys.down)
        assertEquals(numPadKey(KeyEvent.VK_LEFT), keys.left)
        assertEquals(numPadKey(KeyEvent.VK_RIGHT), keys.right)
        assertEquals(numPadKey(KeyEvent.VK_CLEAR), keys.begin)
    }

    @Test
    fun x11SendsKeypadArrowCodes() {
        val keys = numPadNavigationKeys(windows = false)
        assertEquals(numPadKey(KeyEvent.VK_KP_UP), keys.up)
        assertEquals(numPadKey(KeyEvent.VK_KP_DOWN), keys.down)
        assertEquals(numPadKey(KeyEvent.VK_KP_LEFT), keys.left)
        assertEquals(numPadKey(KeyEvent.VK_KP_RIGHT), keys.right)
        assertEquals(numPadKey(KeyEvent.VK_BEGIN), keys.begin)
    }

    // The macro editor shows only the label, so a keypad key must not read like the dedicated one.
    @Test
    fun keypadKeysAreLabelledApartFromTheDedicatedKeys() {
        for (windows in listOf(true, false)) {
            val labels = numPadNavigationKeys(windows).all().map { it.getLabel() }
            assertTrue(labels.all { it.startsWith("NumPad ") }, "windows=$windows: $labels")
            assertEquals(labels.size, labels.toSet().size, "windows=$windows: $labels")
        }
    }

    private fun NumPadNavigationKeys.all() = listOf(home, end, pageUp, pageDown, insert, delete, up, down, left, right, begin)

    private fun numPadKey(code: Int) = Key(code, KeyEvent.KEY_LOCATION_NUMPAD)
}
