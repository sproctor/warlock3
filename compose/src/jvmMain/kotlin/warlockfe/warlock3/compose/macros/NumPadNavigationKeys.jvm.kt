package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key
import java.awt.event.KeyEvent

actual val numPadNavigationKeys: NumPadNavigationKeys? =
    numPadNavigationKeys(
        windows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true),
    )

/**
 * AWT reports the keypad's navigation keys at KEY_LOCATION_NUMPAD, and Nucleus's Tao windows send the
 * same codes. Compose folds the location into Key.keyCode, so they never match the dedicated keys.
 * Windows and X11 disagree on the codes for the arrows and the 5 key. macOS has no Num Lock, so there
 * the keypad always sends its digits and these never arrive.
 */
internal fun numPadNavigationKeys(windows: Boolean): NumPadNavigationKeys =
    NumPadNavigationKeys(
        home = numPadKey(KeyEvent.VK_HOME),
        end = numPadKey(KeyEvent.VK_END),
        pageUp = numPadKey(KeyEvent.VK_PAGE_UP),
        pageDown = numPadKey(KeyEvent.VK_PAGE_DOWN),
        insert = numPadKey(KeyEvent.VK_INSERT),
        delete = numPadKey(KeyEvent.VK_DELETE),
        up = numPadKey(if (windows) KeyEvent.VK_UP else KeyEvent.VK_KP_UP),
        down = numPadKey(if (windows) KeyEvent.VK_DOWN else KeyEvent.VK_KP_DOWN),
        left = numPadKey(if (windows) KeyEvent.VK_LEFT else KeyEvent.VK_KP_LEFT),
        right = numPadKey(if (windows) KeyEvent.VK_RIGHT else KeyEvent.VK_KP_RIGHT),
        begin = numPadKey(if (windows) KeyEvent.VK_CLEAR else KeyEvent.VK_BEGIN),
    )

private fun numPadKey(code: Int): Key = Key(code, KeyEvent.KEY_LOCATION_NUMPAD)
