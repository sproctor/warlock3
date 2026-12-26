package warlockfe.warlock3.compose.util

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.nativeKeyCode
import warlockfe.warlock3.compose.macros.KeyboardKeyMappings

/**
 * Android labels only the keys that print something and gives NUL for the rest, so those take their
 * label from the key table, as on iOS.
 */
actual fun Key.getLabel(): String {
    val label = android.view.KeyEvent(0, nativeKeyCode).displayLabel
    if (label.code > ' '.code) return label.toString()
    return KeyboardKeyMappings.getCode(this)?.let(::keyCodeLabel) ?: "Key $nativeKeyCode"
}
