package warlockfe.warlock3.compose.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.oikvpqya.compose.fastscroller.ScrollbarAdapter
import io.github.oikvpqya.compose.fastscroller.ScrollbarStyle
import io.github.oikvpqya.compose.fastscroller.ThumbStyle
import io.github.oikvpqya.compose.fastscroller.TrackStyle
import io.github.oikvpqya.compose.fastscroller.VerticalScrollbar
import io.github.oikvpqya.compose.fastscroller.rememberScrollbarAdapter

/**
 * Whether a [ScrollableColumn] keeps its content clear of its scrollbar. Off, the scrollbar is drawn over
 * the column's trailing edge, which suits text that runs to the edge, like a game window. On, the content
 * stops short of the scrollbar, so controls that reach the edge (a form's buttons and fields) stay
 * uncovered and clickable.
 */
val LocalScrollbarGutter = staticCompositionLocalOf { false }

@Composable
fun ScrollableColumn(
    modifier: Modifier = Modifier,
    innerModifier: @Composable BoxScope.() -> Modifier = { Modifier },
    state: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    scrollbarStyle: ScrollbarStyle = defaultScrollbarStyle(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier) {
        ScrollableColumn(
            modifier = innerModifier(),
            state = state,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            contentPadding = contentPadding,
            scrollbarStyle = scrollbarStyle,
            content = content,
        )
    }
}

@Composable
fun BoxScope.ScrollableColumn(
    modifier: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    scrollbarStyle: ScrollbarStyle = defaultScrollbarStyle(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val gutter = if (LocalScrollbarGutter.current) scrollbarStyle.thickness else 0.dp
    var height by remember { mutableIntStateOf(0) }
    Column(
        modifier
            .padding(
                start = contentPadding.calculateStartPadding(layoutDirection),
                end = contentPadding.calculateEndPadding(layoutDirection) + gutter,
            ).onGloballyPositioned { coordinates ->
                height = coordinates.size.height
            }.verticalScroll(state),
        verticalArrangement,
        horizontalAlignment,
    ) {
        Spacer(Modifier.height(contentPadding.calculateTopPadding()))
        content()
        Spacer(Modifier.height(contentPadding.calculateBottomPadding()))
    }
    FittingVerticalScrollbar(
        adapter = rememberScrollbarAdapter(state),
        style = scrollbarStyle,
        modifier =
            Modifier
                .align(Alignment.CenterEnd)
                .height(with(LocalDensity.current) { height.toDp() }),
    )
}

@Composable
fun ScrollableLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical =
        if (!reverseLayout) Arrangement.Top else Arrangement.Bottom,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(),
    userScrollEnabled: Boolean = true,
    scrollbarStyle: ScrollbarStyle = defaultScrollbarStyle(),
    content: LazyListScope.() -> Unit,
) {
    Box(modifier) {
        var height by remember { mutableIntStateOf(0) }
        LazyColumn(
            modifier =
                Modifier.onGloballyPositioned { coordinates ->
                    height = coordinates.size.height
                },
            state = state,
            contentPadding = contentPadding,
            reverseLayout = reverseLayout,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            flingBehavior = flingBehavior,
            userScrollEnabled = userScrollEnabled,
            content = content,
        )
        FittingVerticalScrollbar(
            adapter = rememberScrollbarAdapter(state),
            style = scrollbarStyle,
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .height(with(LocalDensity.current) { height.toDp() }),
        )
    }
}

/**
 * fastscroller's [VerticalScrollbar], left out while it is no taller than its thumb's minimum height.
 * The library draws nothing at that size but still takes drags, and a drag there crashes: below the
 * minimum on an empty range, exactly at it on a division by zero
 * (https://github.com/oikvpqya/fastscroller-compose-multiplatform/issues/21). The keyboard opening can
 * squeeze a window that far.
 */
@Composable
fun FittingVerticalScrollbar(
    adapter: ScrollbarAdapter,
    style: ScrollbarStyle,
    modifier: Modifier = Modifier,
) {
    var trackHeight by remember { mutableIntStateOf(0) }
    Box(modifier.onSizeChanged { trackHeight = it.height }) {
        if (trackHeight > with(LocalDensity.current) { style.minimalHeight.toPx() }) {
            VerticalScrollbar(
                adapter = adapter,
                style = style,
                modifier = Modifier.fillMaxHeight(),
            )
        }
    }
}

// Make scrollbar properties individually configurable
@Composable
fun defaultScrollbarStyle(
    minimalHeight: Dp = 52.dp,
    thickness: Dp = 8.dp,
    hoverDurationMillis: Int = 300,
    thumbStyle: ThumbStyle =
        ThumbStyle(
            shape = RoundedCornerShape(4.dp),
            unhoverColor = Color(MaterialTheme.colorScheme.primary.toArgb()),
            hoverColor = Color(MaterialTheme.colorScheme.primary.toArgb()),
        ),
    trackStyle: TrackStyle =
        TrackStyle(
            shape = RoundedCornerShape(4.dp),
            unhoverColor = Color(MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp).toArgb()),
            hoverColor = Color(MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp).toArgb()),
        ),
): ScrollbarStyle =
    ScrollbarStyle(
        minimalHeight = minimalHeight,
        thickness = thickness,
        hoverDurationMillis = hoverDurationMillis,
        thumbStyle = thumbStyle,
        trackStyle = trackStyle,
    )

@Composable
private fun defaultMaterialScrollbarStyle(): ScrollbarStyle =
    ScrollbarStyle(
        minimalHeight = 52.dp,
        thickness = 8.dp,
        hoverDurationMillis = 300,
        thumbStyle =
            ThumbStyle(
                shape = RoundedCornerShape(4.dp),
                unhoverColor = Color(MaterialTheme.colorScheme.primary.toArgb()),
                hoverColor = Color(MaterialTheme.colorScheme.primary.toArgb()),
            ),
        trackStyle =
            TrackStyle(
                shape = RoundedCornerShape(4.dp),
                unhoverColor = Color(MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp).toArgb()),
                hoverColor = Color(MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp).toArgb()),
            ),
    )
