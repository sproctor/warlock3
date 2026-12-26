package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import warlockfe.warlock3.core.text.StyleDefinition
import warlockfe.warlock3.core.text.StyledString
import warlockfe.warlock3.core.window.WindowInfo
import warlockfe.warlock3.core.window.WindowType
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Following in the real window view, with something else holding focus as the command entry does. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class WindowViewFollowTest {
    @Test
    fun theJumpButtonLeavesTheKeyboardWorking() =
        withView { scope ->
            window = window("main", scope, lineCount = 90)
            frames(5)
            assertFalse(scrollState.canScrollForward, "the window starts at the bottom")
            pointer(PointerEventType.Scroll, Offset(100f, 100f), scrollDelta = Offset(0f, -5f))
            frames(30)
            assertTrue(scrollState.canScrollForward, "the wheel scrolls back")

            click(Offset(264f, 172f))
            frames(5)
            assertFalse(scrollState.canScrollForward, "the button goes to the newest line")

            pressKey()
            assertEquals(1, keysSeen)
        }

    // The phone shows every tab through one WindowView, handing it another window's state.
    @Test
    fun aManualWindowOpensAtTheTopAfterAnotherTab() =
        withView { scope ->
            window = window("main", scope, lineCount = 90)
            frames(5)
            assertFalse(scrollState.canScrollForward, "the first tab is at the bottom")

            window = window("bounty", scope, lineCount = 60, followsNewText = false)
            frames(5)

            assertEquals(60, scrollState.layoutInfo.totalItemsCount)
            assertEquals(0, scrollState.firstVisibleItemIndex)
        }

    private fun window(
        name: String,
        scope: CoroutineScope,
        lineCount: Int,
        followsNewText: Boolean = true,
    ) = WindowUiState(
        name = name,
        windowInfo =
            mutableStateOf(
                WindowInfo(
                    name = name,
                    title = name,
                    subtitle = null,
                    windowType = WindowType.STREAM,
                    showTimestamps = false,
                    backgroundImage = null,
                    followsNewText = followsNewText,
                ),
            ),
        style = StyleDefinition(),
        data =
            StreamWindowData(
                testTextStream(scope, name).apply {
                    runBlocking {
                        repeat(lineCount) { appendLine(StyledString("line $it"), ignoreWhenBlank = false, showWhenClosed = null) }
                        withTimeout(10.seconds) { lines.first { it.size == lineCount } }
                    }
                },
            ),
    )

    private class View(
        private val scene: ImageComposeScene,
        private val call: (() -> Unit) -> Unit,
    ) {
        var window by mutableStateOf<WindowUiState?>(null)
        var keysSeen = 0
        lateinit var scrollState: LazyListState
        private var frameTime = 0L

        fun frames(count: Int) =
            repeat(count) {
                frameTime += 16_000_000
                call { scene.render(frameTime) }
            }

        fun pointer(
            type: PointerEventType,
            position: Offset,
            scrollDelta: Offset = Offset.Zero,
            button: PointerButton? = null,
        ) = call {
            scene.sendPointerEvent(type, position, scrollDelta, timeMillis = frameTime / 1_000_000, button = button)
        }

        fun click(position: Offset) {
            pointer(PointerEventType.Move, position)
            pointer(PointerEventType.Press, position, button = PointerButton.Primary)
            frames(1)
            pointer(PointerEventType.Release, position, button = PointerButton.Primary)
        }

        fun pressKey() = call { scene.sendKeyEvent(KeyEvent(Key.A, KeyEventType.KeyDown)) }
    }

    private fun withView(block: View.(CoroutineScope) -> Unit) {
        val thread = Executors.newSingleThreadExecutor()

        fun <T> call(action: () -> T): T = thread.submit(Callable(action)).get()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val scene = call { ImageComposeScene(300, 200, Density(1f), coroutineContext = thread.asCoroutineDispatcher()) }
        try {
            val view = View(scene) { action -> call(action) }
            call {
                scene.setContent {
                    val entry = remember { FocusRequester() }
                    Box(
                        Modifier.fillMaxSize().onPreviewKeyEvent {
                            view.keysSeen++
                            false
                        },
                    ) {
                        Box(Modifier.size(1.dp).focusRequester(entry).focusable())
                        LaunchedEffect(Unit) { entry.requestFocus() }
                        view.window?.let { uiState ->
                            WindowViewScaffold(
                                uiState = uiState,
                                canHide = false,
                                defaultStyle = StyleDefinition(),
                                isSelected = true,
                                openWindows = listOf(uiState.name),
                                menuData = null,
                                onActionClick = { null },
                                onCloseClick = {},
                                onSelect = {},
                                onOpenWindowSettings = {},
                                clearStream = {},
                                defaultFontSize = 14.sp,
                                surface = { modifier, content -> Box(modifier) { content() } },
                                header = { _, _ -> },
                                listContainer = { scrollState, _, content ->
                                    view.scrollState = scrollState
                                    content()
                                },
                                actionContextMenu = { _, _, _ -> },
                                panelContent = { _, _, _, _, _ -> },
                            )
                        }
                    }
                }
            }
            view.block(scope)
        } finally {
            call { scene.close() }
            scope.cancel()
            thread.shutdown()
        }
    }
}
