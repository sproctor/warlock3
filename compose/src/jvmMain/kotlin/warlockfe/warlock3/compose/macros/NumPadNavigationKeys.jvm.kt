package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key
import java.awt.event.KeyEvent

// AWT reports the keypad's navigation keys at KEY_LOCATION_NUMPAD, with the code of the matching
// dedicated key or, for the arrows, a VK_KP_* code of their own. Compose folds the location into
// Key.keyCode, so they never match the dedicated keys.
actual val numPadNavigationKeys: NumPadNavigationKeys? =
    NumPadNavigationKeys(
        home = numPadKey(KeyEvent.VK_HOME),
        end = numPadKey(KeyEvent.VK_END),
        pageUp = numPadKey(KeyEvent.VK_PAGE_UP),
        pageDown = numPadKey(KeyEvent.VK_PAGE_DOWN),
        insert = numPadKey(KeyEvent.VK_INSERT),
        delete = numPadKey(KeyEvent.VK_DELETE),
        up = numPadKey(KeyEvent.VK_KP_UP),
        down = numPadKey(KeyEvent.VK_KP_DOWN),
        left = numPadKey(KeyEvent.VK_KP_LEFT),
        right = numPadKey(KeyEvent.VK_KP_RIGHT),
        begin = numPadKey(KeyEvent.VK_BEGIN),
    )

private fun numPadKey(code: Int): Key = Key(code, KeyEvent.KEY_LOCATION_NUMPAD)
