package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher

/** A form field for the path of a sound to play, typed in or picked with the button beside it. */
@Composable
expect fun SoundFileField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
)

/** Opens the system's file picker, and puts the path of the file picked in [state]. */
@Composable
internal fun rememberSoundFilePicker(state: TextFieldState): () -> Unit {
    val launcher =
        rememberFilePickerLauncher { file ->
            if (file != null) {
                state.setTextAndPlaceCursorAtEnd(file.absolutePath())
            }
        }
    return launcher::launch
}
