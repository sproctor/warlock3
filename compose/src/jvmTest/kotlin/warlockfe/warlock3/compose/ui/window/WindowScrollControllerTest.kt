package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import warlockfe.warlock3.core.macro.ScrollEvent
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowScrollControllerTest {
    @Test
    fun aScrollReachesOnlyARegisteredWindow() {
        val controller = WindowScrollController()
        val received = mutableListOf<ScrollEvent>()
        controller.register("main") { received += it }

        assertTrue(controller.scroll("main", ScrollEvent.PAGE_UP))
        assertFalse(controller.scroll("thoughts", ScrollEvent.PAGE_DOWN), "an unregistered window takes nothing")
        assertEquals(listOf(ScrollEvent.PAGE_UP), received)
    }

    // The phone runs every tab through one call site, so a window can be registered again before
    // the composition that registered it first is disposed.
    @Test
    fun aStaleUnregisterLeavesTheNewerHandlerInPlace() {
        val controller = WindowScrollController()
        val old: (ScrollEvent) -> Unit = {}
        var newer = 0
        val current: (ScrollEvent) -> Unit = { newer++ }
        controller.register("main", old)
        controller.register("main", current)

        controller.unregister("main", old)

        assertTrue(controller.scroll("main", ScrollEvent.BUFFER_BOTTOM))
        assertEquals(1, newer)
    }

    @Test
    fun anUnregisteredWindowIsGone() {
        val controller = WindowScrollController()
        val handler: (ScrollEvent) -> Unit = {}
        controller.register("main", handler)
        controller.unregister("main", handler)

        assertFalse(controller.scroll("main", ScrollEvent.BUFFER_BOTTOM))
    }

    // A window just cleared, or one the game has not written to yet: BUFFER_BOTTOM used to call
    // scrollToItem(-1), which throws.
    @Test
    fun everyScrollIsSafeOnAnEmptyWindow() =
        withList(lineCount = 0) { _, scroll ->
            ScrollEvent.entries.forEach { scroll(it) }
        }

    @Test
    fun bufferBottomAndTopReachTheEnds() =
        withList(lineCount = 100) { state, scroll ->
            scroll(ScrollEvent.BUFFER_BOTTOM)
            assertFalse(state.canScrollForward, "at the bottom")
            scroll(ScrollEvent.BUFFER_TOP)
            assertEquals(0, state.firstVisibleItemIndex)
            assertFalse(state.canScrollBackward, "at the top")
        }

    private fun withList(
        lineCount: Int,
        block: (state: LazyListState, scroll: (ScrollEvent) -> Unit) -> Unit,
    ) {
        val thread = Executors.newSingleThreadExecutor()

        fun <T> call(action: () -> T): T = thread.submit(Callable(action)).get()
        try {
            val state = LazyListState()
            val scene = call { ImageComposeScene(300, 200, Density(1f), coroutineContext = thread.asCoroutineDispatcher()) }
            try {
                call {
                    scene.setContent {
                        LazyColumn(state = state) {
                            items(lineCount) { BasicText("line $it", Modifier.fillMaxWidth().height(20.dp)) }
                        }
                    }
                    scene.render()
                }
                block(state) { event ->
                    call {
                        runBlocking { state.applyScrollEvent(event) }
                        scene.render()
                    }
                }
            } finally {
                call { scene.close() }
            }
        } finally {
            thread.shutdown()
        }
    }
}
