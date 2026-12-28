package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.painterResource
import warlockfe.warlock3.compose.generated.resources.Res
import warlockfe.warlock3.compose.generated.resources.audio_file

@Composable
actual fun SoundFileField(
    state: TextFieldState,
    modifier: Modifier,
) {
    val pickFile = rememberSoundFilePicker(state)
    TextField(
        state = state,
        modifier = modifier,
        label = { Text("Sound file") },
        trailingIcon = {
            IconButton(onClick = pickFile) {
                Icon(
                    painter = painterResource(Res.drawable.audio_file),
                    contentDescription = "Select sound file",
                )
            }
        },
        lineLimits = TextFieldLineLimits.SingleLine,
    )
}
