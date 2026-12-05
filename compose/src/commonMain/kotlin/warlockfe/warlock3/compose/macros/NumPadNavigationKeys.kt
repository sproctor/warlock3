package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key

/**
 * The keypad's keys as they arrive with Num Lock off, on a platform that reports them as keys of
 * their own rather than as the Home, End, arrow and other keys they stand for. A macro bound to
 * Ctrl+Home there does not fire for Ctrl and the keypad's Home.
 */
class NumPadNavigationKeys(
    val home: Key,
    val end: Key,
    val pageUp: Key,
    val pageDown: Key,
    val insert: Key,
    val delete: Key,
    val up: Key,
    val down: Key,
    val left: Key,
    val right: Key,
    // The 5 key.
    val begin: Key,
)

/**
 * The desktop's keypad navigation keys. Null on platforms where the keypad sends the same keys as the
 * dedicated navigation keys.
 */
expect val numPadNavigationKeys: NumPadNavigationKeys?
