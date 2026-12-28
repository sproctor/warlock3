package warlockfe.warlock3.compose.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent

/**
 * A form field for picking a key. It shows [text] and can't be typed in: while it has focus, every
 * key event goes to [onKeyEvent] instead, including Tab and Enter.
 */
@Composable
expect fun KeyCaptureField(
    text: String,
    label: String,
    onKeyEvent: (KeyEvent) -> Unit,
    modifier: Modifier = Modifier,
)
