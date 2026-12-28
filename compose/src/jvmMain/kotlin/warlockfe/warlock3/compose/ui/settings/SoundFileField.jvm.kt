package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.compose.shim.WarlockTextField

@Composable
actual fun SoundFileField(
    state: TextFieldState,
    modifier: Modifier,
) {
    val pickFile = rememberSoundFilePicker(state)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WarlockText("Sound file")
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            WarlockTextField(state = state, modifier = Modifier.weight(1f))
            WarlockOutlinedButton(onClick = pickFile, text = "Browse")
        }
    }
}
