package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key
import java.awt.event.KeyEvent

internal actual val platformKeyMap: Map<String, Key> =
    desktopKeyMap(
        windows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true),
    )

/**
 * The keypad's 5 key with Num Lock off, which Compose has no constant for and where Windows and X11
 * disagree on the code. The other keypad keys match Compose's constants on both: Nucleus translates
 * X11's VK_KP_* arrows to Key.NumPadDirection*. macOS has no Num Lock, so this key never arrives there.
 */
internal fun desktopKeyMap(windows: Boolean): Map<String, Key> =
    mapOf("NUMPAD_BEGIN" to numPadKey(if (windows) KeyEvent.VK_CLEAR else KeyEvent.VK_BEGIN))

private fun numPadKey(code: Int): Key = Key(code, KeyEvent.KEY_LOCATION_NUMPAD)
