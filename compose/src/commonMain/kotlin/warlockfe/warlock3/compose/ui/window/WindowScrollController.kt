package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyLayoutScrollScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.staticCompositionLocalOf
import warlockfe.warlock3.core.macro.ScrollEvent

/**
 * The scroll macros' way into the stream windows: `{PageUp}`, `{BufferBottom}` and the rest.
 *
 * Each stream window registers a handler here while it is composed, and the view model hands a
 * scroll straight to the selected window's handler. Nothing is queued: a scroll aimed at a window
 * that is not composed - a panel, a hidden window, a tab that is not showing - has nowhere to go,
 * and [scroll] says so instead of leaving it for a window that will never take it.
 */
class WindowScrollController {
    private val handlers = mutableMapOf<String, (ScrollEvent) -> Unit>()

    fun register(
        windowName: String,
        handler: (ScrollEvent) -> Unit,
    ) {
        handlers[windowName] = handler
    }

    /** Removes [handler], unless another composition of the same window has replaced it since. */
    fun unregister(
        windowName: String,
        handler: (ScrollEvent) -> Unit,
    ) {
        if (handlers[windowName] === handler) {
            handlers.remove(windowName)
        }
    }

    /** Scrolls [windowName] if it is a composed stream window; returns whether it was. */
    fun scroll(
        windowName: String,
        event: ScrollEvent,
    ): Boolean {
        val handler = handlers[windowName] ?: return false
        handler(event)
        return true
    }
}

/**
 * Provided by the game views next to [LocalWindowSelectionController]. The default is an unattached
 * controller: windows register with it and nothing ever scrolls them.
 */
val LocalWindowScrollController = staticCompositionLocalOf { WindowScrollController() }

/**
 * Applies a scroll macro to a stream window's list. An empty list - a window just cleared, or one
 * the game has not written to yet - is left alone: there is no line to scroll to, and
 * `scrollToItem(-1)` throws.
 */
internal suspend fun LazyListState.applyScrollEvent(event: ScrollEvent) {
    val viewportHeight = layoutInfo.viewportSize.height.toFloat()
    val lastIndex = layoutInfo.totalItemsCount - 1
    when (event) {
        ScrollEvent.PAGE_UP -> scrollBy(-viewportHeight)
        ScrollEvent.PAGE_DOWN -> scrollBy(viewportHeight)
        ScrollEvent.LINE_UP -> scrollBy(-LINE_SCROLL_PX)
        ScrollEvent.LINE_DOWN -> scrollBy(LINE_SCROLL_PX)
        ScrollEvent.BUFFER_BOTTOM -> if (lastIndex >= 0) jumpTo(lastIndex)
        ScrollEvent.BUFFER_TOP -> if (lastIndex >= 0) jumpTo(0)
    }
}

private suspend fun LazyListState.jumpTo(index: Int) {
    // Above the user's own scrolls: a wheel turn runs on for a while after the last notch, and
    // Compose drops an ordinary jump made in that time rather than let it interrupt.
    scroll(MutatePriority.PreventUserInput) {
        with(LazyLayoutScrollScope(this@jumpTo, this)) {
            snapToItem(index)
            // A jump is not a scroll to Compose: clear the direction a scroll back left behind, or
            // [FollowTheBottom] would take the next line's arrival as the user scrolling back again.
            scrollBy(0f)
        }
    }
}

private const val LINE_SCROLL_PX = 20f
