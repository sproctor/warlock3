package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.drop

/**
 * DIAGNOSTIC BUILD ONLY. Logs everything that can move a stream window off its newest line, to find
 * what stops a player's story window from following: the input that reached the window, the
 * scrolls the list took and where they came from, focus, and every change in following.
 */
internal object FollowDiagnostics {
    val log = Logger.withTag("FollowDiag")

    fun state(
        state: LazyListState,
        follower: BottomFollower?,
        lastIndex: Int,
    ): String =
        "first=${state.firstVisibleItemIndex}+${state.firstVisibleItemScrollOffset} " +
            "lastVisible=${state.layoutInfo.visibleItemsInfo.lastOrNull()?.index} lastIndex=$lastIndex " +
            "canFwd=${state.canScrollForward} back=${state.lastScrolledBackward} " +
            "following=${follower?.isFollowing}"
}

/** Presses, releases and wheel turns that reach the window, before anything else sees them. */
internal fun Modifier.logFollowInput(
    windowName: String,
    describe: () -> String,
): Modifier =
    this
        .pointerInput(windowName) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val type = event.type
                    if (type == PointerEventType.Press || type == PointerEventType.Release || type == PointerEventType.Scroll) {
                        val change = event.changes.firstOrNull()
                        FollowDiagnostics.log.i {
                            "[$windowName] pointer $type kind=${change?.type} pos=${change?.position} " +
                                "scroll=${change?.scrollDelta} buttons=${event.buttons} | ${describe()}"
                        }
                    }
                }
            }
        }.onFocusChanged { FollowDiagnostics.log.i { "[$windowName] focus hasFocus=${it.hasFocus} isFocused=${it.isFocused}" } }

/** Every scroll the list's own gestures make (wheel, drag, keys, bring-into-view), with its source. */
internal fun Modifier.logFollowScrolls(
    windowName: String,
    describe: () -> String,
): Modifier =
    nestedScroll(
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y != 0f) {
                    FollowDiagnostics.log.i { "[$windowName] list scroll dy=${available.y} source=$source | ${describe()}" }
                }
                return Offset.Zero
            }
        },
    )

/** Following, the list's scroll-back flag and window focus, logged as each changes. */
@Composable
internal fun LogFollowChanges(
    windowName: String,
    follower: BottomFollower,
    scrollState: LazyListState,
    lastIndex: Int,
) {
    val currentLastIndex = rememberUpdatedState(lastIndex)
    val describe = remember(follower, scrollState) { { FollowDiagnostics.state(scrollState, follower, currentLastIndex.value) } }
    LaunchedEffect(windowName, follower) {
        FollowDiagnostics.log.i { "[$windowName] window shown | ${describe()}" }
        snapshotFlow { follower.isFollowing }.drop(1).collect {
            FollowDiagnostics.log.i { "[$windowName] FOLLOWING -> $it | ${describe()}" }
        }
    }
    LaunchedEffect(windowName, scrollState) {
        snapshotFlow { scrollState.lastScrolledBackward }.drop(1).collect {
            FollowDiagnostics.log.i { "[$windowName] lastScrolledBackward -> $it | ${describe()}" }
        }
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowName, windowFocused) {
        FollowDiagnostics.log.i { "[$windowName] app window focused=$windowFocused | ${describe()}" }
    }
}
