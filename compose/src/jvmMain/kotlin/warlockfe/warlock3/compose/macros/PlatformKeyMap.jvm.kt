package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key
import java.awt.event.KeyEvent

internal actual val platformKeyMap: Map<String, Key> =
    desktopKeyMap(
        windows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true),
    )

/**
 * The keypad's keys with Num Lock off, where Windows and X11 disagree on the code. Compose's
 * Key.NumPadDirection* constants are what Windows sends; X11 sends VK_KP_*, which no constant covers.
 * Compose has no constant for the 5 key at all. macOS has no Num Lock, so none of these arrive there.
 */
internal fun desktopKeyMap(windows: Boolean): Map<String, Key> =
    if (windows) {
        mapOf("NUMPAD_BEGIN" to numPadKey(KeyEvent.VK_CLEAR))
    } else {
        mapOf(
            "NUMPAD_BEGIN" to numPadKey(KeyEvent.VK_BEGIN),
            "NUMPAD_UP" to numPadKey(KeyEvent.VK_KP_UP),
            "NUMPAD_DOWN" to numPadKey(KeyEvent.VK_KP_DOWN),
            "NUMPAD_LEFT" to numPadKey(KeyEvent.VK_KP_LEFT),
            "NUMPAD_RIGHT" to numPadKey(KeyEvent.VK_KP_RIGHT),
        )
    }

private fun numPadKey(code: Int): Key = Key(code, KeyEvent.KEY_LOCATION_NUMPAD)
