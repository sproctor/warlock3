package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import warlockfe.warlock3.core.macro.ScrollEvent
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [FollowTheBottom] on a list of fixed-height lines, with the game writing between frames. A busy
 * window gets several lines a frame, which is what broke `{BufferBottom}`: after any scroll back it
 * jumped to the bottom and stayed at that line while the text ran on past it.
 */
@OptIn(ExperimentalComposeUiApi::class)
class BottomFollowerTest {
    @Test
    fun bufferBottomResumesFollowingInABusyWindow() =
        withWindow {
            scrollBackWithTheWheel()
            assertFalse(follower.isFollowing, "a scroll back stops following")

            macro(ScrollEvent.BUFFER_BOTTOM)
            write(linesPerFrame = 10, frames = 10)

            assertShowsTheNewestLine()
        }

    @Test
    fun bufferBottomResumesFollowingWhenTextLandsBeforeTheJump() =
        withWindow {
            scrollBackWithTheWheel()

            macro(ScrollEvent.BUFFER_BOTTOM, framesAfter = 0)
            write(linesPerFrame = 3, frames = 10)

            assertShowsTheNewestLine()
        }

    @Test
    fun bufferTopStopsFollowing() =
        withWindow {
            macro(ScrollEvent.BUFFER_TOP)
            write(linesPerFrame = 3, frames = 10)

            assertFalse(follower.isFollowing)
            assertEquals(0, state.firstVisibleItemIndex, "the text pulled the view back down")
        }

    @Test
    fun bufferTopKeepsFollowingWhileTheTextFits() =
        withWindow(lineCount = 3) {
            macro(ScrollEvent.BUFFER_TOP)
            write(linesPerFrame = 3, frames = 10)

            assertShowsTheNewestLine()
        }

    // Nothing is written here: in a quiet window no later line comes along to make up for the jump.
    @Test
    fun bufferBottomInterruptsAWheelScroll() =
        withWindow {
            scrollBackWithTheWheel(framesAfter = 2)
            assertFalse(follower.isFollowing, "the wheel scroll has not started")

            macro(ScrollEvent.BUFFER_BOTTOM)
            assertShowsTheNewestLine()

            scrollBackWithTheWheel()
            assertFalse(follower.isFollowing, "the wheel no longer scrolls")
        }

    @Test
    fun aScrollBackHoldsTheView() =
        withWindow {
            scrollBackWithTheWheel()
            val held = state.firstVisibleItemIndex
            write(linesPerFrame = 3, frames = 10)

            assertEquals(held, state.firstVisibleItemIndex)
        }

    @Test
    fun pagingBackDownResumesFollowing() =
        withWindow {
            scrollBackWithTheWheel()
            repeat(20) { macro(ScrollEvent.PAGE_DOWN) }
            write(linesPerFrame = 10, frames = 10)

            assertShowsTheNewestLine()
        }

    private class Window(
        val state: LazyListState,
        val follower: BottomFollower,
        val lines: MutableList<Int>,
        private val scope: () -> CoroutineScope,
        private val scene: ImageComposeScene,
        private val call: (() -> Unit) -> Unit,
    ) {
        private var frameTime = 0L

        fun frames(count: Int) =
            repeat(count) {
                frameTime += 16_000_000
                call { scene.render(frameTime) }
            }

        fun write(
            linesPerFrame: Int,
            frames: Int,
        ) = repeat(frames) {
            call { repeat(linesPerFrame) { lines += lines.last() + 1 } }
            frames(1)
        }

        fun macro(
            event: ScrollEvent,
            framesAfter: Int = 2,
        ) {
            call { scope().launch { follower.scroll(state, event) } }
            frames(framesAfter)
        }

        fun scrollBackWithTheWheel(framesAfter: Int = 30) {
            call {
                scene.sendPointerEvent(
                    PointerEventType.Scroll,
                    Offset(100f, 100f),
                    scrollDelta = Offset(0f, -5f),
                    timeMillis = frameTime / 1_000_000,
                )
            }
            frames(framesAfter)
        }

        fun assertShowsTheNewestLine() {
            // Following lags a line by a frame: the scroll it launches is laid out in the next one.
            frames(2)
            assertTrue(follower.isFollowing, "not following")
            assertEquals(
                lines.last(),
                state.layoutInfo.visibleItemsInfo
                    .last()
                    .key,
                "the newest line is not in view",
            )
        }
    }

    private fun withWindow(
        lineCount: Int = 200,
        block: Window.() -> Unit,
    ) {
        val thread = Executors.newSingleThreadExecutor()

        fun <T> call(action: () -> T): T = thread.submit(Callable(action)).get()
        val lines = mutableStateListOf<Int>().apply { repeat(lineCount) { add(it) } }
        val state = LazyListState()
        val follower = BottomFollower()
        lateinit var scope: CoroutineScope
        val scene = call { ImageComposeScene(300, 200, Density(1f), coroutineContext = thread.asCoroutineDispatcher()) }
        try {
            call {
                scene.setContent {
                    scope = rememberCoroutineScope()
                    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                        items(lines, key = { it }) { BasicText("line $it", Modifier.fillMaxWidth().height(20.dp)) }
                    }
                    FollowTheBottom(
                        follower = follower,
                        scrollState = state,
                        lastKey = lines.lastOrNull(),
                        lastIndex = lines.lastIndex,
                        paused = false,
                    )
                }
            }
            val window = Window(state, follower, lines, { scope }, scene) { action -> call(action) }
            window.frames(5)
            window.assertShowsTheNewestLine()
            window.block()
        } finally {
            call { scene.close() }
            thread.shutdown()
        }
    }
}
