package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key

// Never sent here. Like Compose's own Key.NumPadMoveHome and the rest on these platforms, the code is
// a placeholder that only keeps the key distinct.
internal actual val platformKeyMap: Map<String, Key> = mapOf("NUMPAD_BEGIN" to Key(-1_999_999_999L))
