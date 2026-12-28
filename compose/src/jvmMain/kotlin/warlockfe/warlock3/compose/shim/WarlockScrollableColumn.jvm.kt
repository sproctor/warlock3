package warlockfe.warlock3.compose.shim

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import org.jetbrains.jewel.ui.component.VerticallyScrollableContainer

/**
 * The margin on the right of the content a [WarlockScrollableColumn] is in, for its scrollbar to sit in:
 * near the window's edge, clear of what scrolls. Zero where the column has no such margin.
 */
val LocalScrollbarMargin = staticCompositionLocalOf { 0.dp }

/**
 * How far a scrollbar in the margin stays from the window's edge. On Linux and macOS a press right at the
 * edge resizes the window instead of reaching the scrollbar, and Nucleus doesn't report how far in that goes.
 */
private val ScrollbarEdgeInset = 4.dp

/** Lays out [distance] wider than the space there is, reaching that far past its right edge. */
private fun Modifier.reachIntoMargin(distance: Dp): Modifier =
    layout { measurable, constraints ->
        val extra = distance.roundToPx()
        val placeable = measurable.measure(constraints.offset(horizontal = extra))
        layout(placeable.width - extra, placeable.height) { placeable.place(0, 0) }
    }

@Composable
actual fun WarlockScrollableColumn(
    modifier: Modifier,
    state: ScrollState,
    contentPadding: PaddingValues,
    verticalArrangement: Arrangement.Vertical,
    horizontalAlignment: Alignment.Horizontal,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollbarMargin = LocalScrollbarMargin.current
    VerticallyScrollableContainer(
        modifier = modifier.reachIntoMargin((scrollbarMargin - ScrollbarEdgeInset).coerceAtLeast(0.dp)),
        scrollState = state,
    ) {
        Column(
            // The whole margin, though the scrollbar uses less of it, to leave a gap between them.
            modifier = Modifier.fillMaxSize().padding(end = scrollbarMargin).padding(contentPadding),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
    }
}
