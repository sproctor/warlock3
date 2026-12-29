package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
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
import warlockfe.warlock3.compose.desktop.ui.window.StreamScrollbar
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

    // The scrollbar is inside the window's SelectionContainer, which scrolls to keep a selection it is
    // making in view: a press on the track must not start one on the row beside it.
    @Test
    fun aClickOnTheScrollbarTrackPagesAndStaysThere() =
        withView { scope ->
            window = window("main", scope, lineCount = 90)
            frames(5)
            val bottom = heightModel.scrollOffset
            val page = heightModel.viewportSize

            click(Offset(296f, 100f))
            frames(30)
            assertEquals(bottom - page, heightModel.scrollOffset, "the page up did not stay")

            click(Offset(296f, 190f))
            frames(30)
            assertEquals(bottom, heightModel.scrollOffset, "the page down did not stay")
        }

    @Test
    fun theScrollbarThumbDrags() =
        withView { scope ->
            window = window("main", scope, lineCount = 90)
            frames(5)

            pointer(PointerEventType.Move, Offset(296f, 180f))
            pointer(PointerEventType.Press, Offset(296f, 180f), button = PointerButton.Primary)
            for (y in 170 downTo 0 step 10) {
                pointer(PointerEventType.Move, Offset(296f, y.toFloat()))
                frames(1)
            }
            pointer(PointerEventType.Release, Offset(296f, 0f), button = PointerButton.Primary)
            frames(30)

            assertEquals(0.0, heightModel.scrollOffset)
        }

    // The scrollbar is there but invisible, so its strip belongs to the text.
    @Test
    fun aShiftClickAtTheEdgeExtendsTheSelectionWhenThereIsNothingToScroll() =
        withView { scope ->
            window = window("main", scope, lineCount = 3)
            frames(5)

            click(Offset(2f, 10f))
            frames(60)
            click(Offset(296f, 10f), PointerKeyboardModifiers(isShiftPressed = true))
            frames(1)

            assertEquals(listOf("line 0"), selectedTexts())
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
        lateinit var heightModel: LazyListMeasuredScrollModel
        val selections = WindowSelectionController()
        private var frameTime = 0L

        fun selectedTexts(): List<String> {
            var texts = emptyList<String>()
            call {
                texts =
                    selections
                        .selectionFor(window?.name)
                        ?.selectedTexts
                        .orEmpty()
                        .map { it.text }
            }
            return texts
        }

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
            keyboardModifiers: PointerKeyboardModifiers = PointerKeyboardModifiers(),
        ) = call {
            scene.sendPointerEvent(
                type,
                position,
                scrollDelta,
                timeMillis = frameTime / 1_000_000,
                keyboardModifiers = keyboardModifiers,
                button = button,
            )
        }

        fun click(
            position: Offset,
            keyboardModifiers: PointerKeyboardModifiers = PointerKeyboardModifiers(),
        ) {
            pointer(PointerEventType.Move, position)
            pointer(PointerEventType.Press, position, button = PointerButton.Primary, keyboardModifiers = keyboardModifiers)
            frames(1)
            pointer(PointerEventType.Release, position, button = PointerButton.Primary, keyboardModifiers = keyboardModifiers)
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
                        val uiState = view.window ?: return@Box
                        CompositionLocalProvider(LocalWindowSelectionController provides view.selections) {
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
                                listContainer = { scrollState, heightModel, content ->
                                    view.scrollState = scrollState
                                    view.heightModel = heightModel
                                    Box(Modifier.fillMaxSize()) {
                                        content()
                                        StreamScrollbar(heightModel, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                                    }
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
