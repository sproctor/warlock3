package warlockfe.warlock3.compose.ui.settings

import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.input.TextFieldValue

@Composable
actual fun KeyCaptureField(
    text: String,
    label: String,
    onKeyEvent: (KeyEvent) -> Unit,
    modifier: Modifier,
) {
    TextField(
        value = TextFieldValue(text = text),
        onValueChange = {},
        modifier =
            modifier.onPreviewKeyEvent { event ->
                onKeyEvent(event)
                true
            },
        label = { Text(label) },
        maxLines = 1,
        colors =
            TextFieldDefaults.colors(
                cursorColor = Color.Transparent,
                errorCursorColor = Color.Transparent,
            ),
    )
}
