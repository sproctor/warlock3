package warlockfe.warlock3.compose.shim

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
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

// Nucleus's ResizeFrameDecoration, on Linux, which does not publish it. A finger gets 16, which is left out
// because it scrolls by dragging the content and not the scrollbar.
private val LinuxResizeBand = 5.dp

// AppKit publishes no number either: this is what a window was measured to take, zoomed or not.
private val MacResizeBand = 3.dp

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
            os = System.getProperty("os.name").orEmpty(),
            maximized = maximized,
            fullscreen = fullscreen,
        )
    CompositionLocalProvider(LocalScrollbarMargin provides ScrollbarMargin(width, edgeInset), content = content)
}

/**
 * How far in from its edge a window takes mouse presses to resize itself, so that nothing there can be
 * clicked. A maximized window has no such band on Linux, but keeps it on macOS. Windows takes only the top of
 * a window, where no scrollbar goes.
 */
internal fun resizeBand(
    os: String,
    maximized: Boolean,
    fullscreen: Boolean,
): Dp =
    when {
        fullscreen -> 0.dp
        os.startsWith("Mac", ignoreCase = true) -> MacResizeBand
        !os.startsWith("Linux", ignoreCase = true) || maximized -> 0.dp
        else -> LinuxResizeBand
    }
