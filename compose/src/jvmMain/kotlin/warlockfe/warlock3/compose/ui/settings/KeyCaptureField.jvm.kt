package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.compose.shim.WarlockTextField

@Composable
actual fun KeyCaptureField(
    text: String,
    label: String,
    onKeyEvent: (KeyEvent) -> Unit,
    modifier: Modifier,
) {
    val state = rememberTextFieldState(text)
    LaunchedEffect(text) {
        state.setTextAndPlaceCursorAtEnd(text)
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WarlockText(label)
        WarlockTextField(
            state = state,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { event ->
                        onKeyEvent(event)
                        true
                    },
            readOnly = true,
        )
    }
}
