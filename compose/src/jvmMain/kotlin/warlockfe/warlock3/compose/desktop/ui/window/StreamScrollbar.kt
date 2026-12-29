package warlockfe.warlock3.compose.desktop.ui.window

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.ui.window.LazyListMeasuredScrollModel
import warlockfe.warlock3.compose.ui.window.scrollbarSkinColors
import warlockfe.warlock3.compose.util.onPress

/**
 * The scrollbar of a stream window.
 *
 * The stock lazy-list scrollbar (Jewel's VerticallyScrollableContainer) extrapolates the content size
 * from the average height of the visible lines, so its thumb jumps when lines wrap to different heights.
 * This drives a native scrollbar from a custom adapter backed by per-line measured heights instead; the
 * LazyColumn still handles wheel scrolling.
 */
@Composable
internal fun StreamScrollbar(
    heightModel: LazyListMeasuredScrollModel,
    modifier: Modifier = Modifier,
) {
    val adapter = remember(heightModel) { MeasuredScrollbarAdapter(heightModel) }
    val scrollbar = scrollbarSkinColors
    // Share an interaction source with the scrollbar so the track gutter follows the
    // thumb's own state: VerticalScrollbar drives its highlight from this same source
    // (hoverable + DragInteraction), so the gutter fades in (to its skin alpha) exactly
    // when the thumb does and stays hidden while idle. canScroll keeps the lane clear when
    // content fits.
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val dragged by interactionSource.collectIsDraggedAsState()
    val canScroll = heightModel.canScroll
    val gutterAlpha by animateFloatAsState(
        targetValue = if (canScroll && (hovered || dragged)) 0.1f else 0f,
        label = "scrollbarGutter",
    )
    VerticalScrollbar(
        adapter = adapter,
        interactionSource = interactionSource,
        modifier =
            modifier
                // The window's SelectionContainer is around the scrollbar too, and starts a selection
                // on any press nothing has consumed. It then scrolls to keep the row that was beside
                // the press in view, undoing part of what the press on the scrollbar scrolled. This runs
                // after the scrollbar has seen the press, which it leaves unconsumed. When the content
                // fits there is no scrollbar to see, and the press is the text's.
                .onPress(PointerEventPass.Main, key = heightModel) { event ->
                    if (heightModel.canScroll) event.changes.forEach { it.consume() }
                }.background(scrollbar.gutter.copy(alpha = gutterAlpha))
                .padding(top = 2.dp, bottom = 4.dp),
        style =
            defaultScrollbarStyle().copy(
                minimalHeight = 24.dp,
                unhoverColor = scrollbar.thumb,
                hoverColor = scrollbar.thumb,
            ),
    )
}

private val LazyListMeasuredScrollModel.canScroll: Boolean
    get() = contentSize > viewportSize
