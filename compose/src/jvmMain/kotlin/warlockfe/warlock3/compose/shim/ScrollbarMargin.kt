package warlockfe.warlock3.compose.shim

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nucleusframework.application.LocalNucleusWindow

/**
 * The space on the right of the content a [WarlockScrollableColumn] is in, for its scrollbar to sit in.
 *
 * @param width from the content to the window's edge
 * @param edgeInset how much of that, at the window's edge, the scrollbar keeps out of
 */
@Immutable
data class ScrollbarMargin(
    val width: Dp,
    val edgeInset: Dp = 0.dp,
) {
    companion object {
        val None = ScrollbarMargin(width = 0.dp)
    }
}

/** Where a [WarlockScrollableColumn] puts its scrollbar. [ScrollbarMargin.None] keeps it inside the column. */
val LocalScrollbarMargin = compositionLocalOf { ScrollbarMargin.None }

// Nucleus's ResizeFrameDecoration, which publishes neither.
private val MouseResizeBand = 5.dp
private val TouchResizeBand = 16.dp

/**
 * Has the scrollbars in [content] sit in the margin of [width] between it and the edge of the resizable
 * window it is in.
 */
@Composable
internal fun ScrollbarsInWindowMargin(
    width: Dp,
    content: @Composable () -> Unit,
) {
    val window = LocalNucleusWindow.current
    val maximized by window.maximizedFlow.collectAsState()
    val fullscreen by window.fullscreenFlow.collectAsState()
    val edgeInset =
        resizeBand(
            linux = isLinux,
            resizable = !maximized && !fullscreen,
            touch = TouchInput.inUse,
        )
    CompositionLocalProvider(LocalScrollbarMargin provides ScrollbarMargin(width, edgeInset), content = content)
}

private val isLinux = System.getProperty("os.name").orEmpty().startsWith("Linux", ignoreCase = true)

/**
 * How far in from its edge a window takes presses to resize itself, so that nothing there can be used.
 * Only Linux does this inside the window, and a finger gets a wider band than the mouse.
 */
internal fun resizeBand(
    linux: Boolean,
    resizable: Boolean,
    touch: Boolean,
): Dp =
    when {
        !linux || !resizable -> 0.dp
        touch -> TouchResizeBand
        else -> MouseResizeBand
    }

/** Whether the app is being used by touch, in any of its windows: [trackTouchInput] keeps it up to date. */
internal object TouchInput {
    var inUse by mutableStateOf(false)
}

/**
 * Notes in [TouchInput] whether this was last pressed by touch or with the mouse. It waits for the press
 * to end, so that nothing moves out from under it.
 */
fun Modifier.trackTouchInput(): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Release && event.changes.none { it.pressed }) {
                    TouchInput.inUse = event.changes.any { it.type == PointerType.Touch }
                }
            }
        }
    }
