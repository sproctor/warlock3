package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import warlockfe.warlock3.core.macro.ScrollEvent

/**
 * Whether a window keeps its newest line in view as text arrives.
 *
 * A scroll back stops following and reaching the bottom again resumes it, which [FollowTheBottom]
 * reads off the list's own state. `{BufferBottom}` and `{BufferTop}` say so outright instead (see
 * [scroll]), because a jump cannot be read that way. It is not a scroll in Compose's terms, so it
 * leaves `lastScrolledBackward` as the last real scroll set it. And in a busy window more text
 * can land between the jump and the next frame, so no frame ever lays the window out at the bottom.
 */
@Stable
internal class BottomFollower {
    var isFollowing by mutableStateOf(true)
}

@Composable
internal fun rememberBottomFollower(): BottomFollower = remember { BottomFollower() }

/**
 * Applies a scroll macro to this window, with what it means for following: `{BufferBottom}` resumes
 * it and `{BufferTop}` stops it, unless the text all fits and the top is the bottom too. The other
 * scrolls move the list, and [FollowTheBottom] sees them.
 */
internal suspend fun BottomFollower.scroll(
    state: LazyListState,
    event: ScrollEvent,
) {
    if (event == ScrollEvent.BUFFER_BOTTOM) isFollowing = true
    state.applyScrollEvent(event)
    if (event == ScrollEvent.BUFFER_TOP && state.canScrollForward) isFollowing = false
}

/**
 * Keeps [scrollState] on the newest line while [follower] is following, and decides from the list's
 * scrolling when it should. [lastKey] changes whenever a line arrives; [paused] holds the view where
 * it is (find keeps its match in view) without changing whether the window is following.
 */
@Composable
internal fun FollowTheBottom(
    follower: BottomFollower,
    scrollState: LazyListState,
    lastKey: Any?,
    lastIndex: Int,
    paused: Boolean,
) {
    LaunchedEffect(lastKey, follower.isFollowing) {
        if (lastKey != null && lastIndex >= 0 && follower.isFollowing && !paused) {
            scrollState.scrollToItem(lastIndex)
        }
    }
    LaunchedEffect(scrollState.lastScrolledBackward, scrollState.canScrollForward) {
        if (scrollState.lastScrolledBackward && scrollState.canScrollForward) {
            follower.isFollowing = false
        } else if (!scrollState.canScrollForward) {
            follower.isFollowing = true
            // At the bottom, a scroll back is history. A jump here (a scrollbar drag, say) did not
            // clear it, and left set it would stop following as soon as the next line arrives.
            if (scrollState.lastScrolledBackward) scrollState.scrollBy(0f)
        }
    }
}
