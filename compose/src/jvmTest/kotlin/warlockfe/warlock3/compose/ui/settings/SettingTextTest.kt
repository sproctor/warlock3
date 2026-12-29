package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class SettingTextTest {
    private val state = TextFieldState()
    private val saved = mutableListOf<String>()

    private fun TestScope.sync(
        accepts: (String) -> Boolean = { true },
        save: suspend (String) -> Unit = { saved += it },
    ) {
        backgroundScope.launch { syncSettingText(state, load = { "5000" }, save = save, accepts = accepts) }
        runCurrent()
    }

    private fun TestScope.type(text: String) {
        state.setTextAndPlaceCursorAtEnd(text)
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    @Test
    fun showingTheStoredValueDoesNotSaveIt() =
        runTest {
            sync()
            assertEquals("5000", state.text.toString())
            assertEquals(emptyList(), saved)
        }

    @Test
    fun typingTheStoredValueBackSavesIt() =
        runTest {
            sync()
            type("500")
            type("5000")
            assertEquals(listOf("500", "5000"), saved)
        }

    @Test
    fun textThatIsNotAcceptedIsNotSaved() =
        runTest {
            sync(accepts = String::isNotBlank)
            type("")
            assertEquals(emptyList(), saved)
            type("7")
            assertEquals(listOf("7"), saved)
        }

    @Test
    fun anEditReplacesTheOneStillBeingSaved() =
        runTest {
            sync(
                save = {
                    if (it == "500") awaitCancellation()
                    saved += it
                },
            )
            type("500")
            type("5000")
            assertEquals(listOf("5000"), saved)
        }

    @Test
    fun anEditWhoseSaveWasCanceledIsSavedWhenTypedAgain() =
        runTest {
            var blocked = true
            sync(
                accepts = String::isNotBlank,
                save = {
                    if (blocked) awaitCancellation()
                    saved += it
                },
            )
            type("7")
            type("")
            blocked = false
            type("7")
            assertEquals(listOf("7"), saved)
        }
}
