package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * Puts the stored value of a setting, from [load], in [state], then saves each edit that [accepts]
 * passes. Runs until canceled, and an edit made while the one before is being saved replaces it.
 *
 * Text is compared with the last text saved, not with what was loaded, so that typing the old value
 * back saves it, and showing the stored value never writes it.
 */
internal suspend fun syncSettingText(
    state: TextFieldState,
    load: suspend () -> String,
    save: suspend (String) -> Unit,
    accepts: (String) -> Boolean = { true },
) {
    val loaded = load()
    state.setTextAndPlaceCursorAtEnd(loaded)
    // Null while a save is under way and after one was canceled, when either text may be the stored one.
    var saved: String? = loaded
    snapshotFlow { state.text.toString() }
        .collectLatest { text ->
            if (accepts(text) && text != saved) {
                saved = null
                save(text)
                saved = text
            }
        }
}
