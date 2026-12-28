package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import kotlin.math.abs

/**
 * Tracks the measured pixel height of every line in a stream [androidx.compose.foundation.lazy.LazyColumn]
 * so a scrollbar can derive an exact content size and scroll offset instead of extrapolating from the
 * average height of the items that happen to be on screen.
 *
 * The stock lazy-list scrollbar adapter has no choice but to estimate: it only knows the items the
 * list has currently laid out, so it sets `contentSize = averageVisibleItemHeight * itemCount`. When
 * lines wrap to wildly different heights, that average shifts every time you drag into a taller or
 * shorter region, so the computed content size (and therefore the thumb height) jumps around. By
 * caching the real height of each line as it scrolls into view, regions contribute their exact
 * height; a line that has never been rendered falls back to the running average.
 *
 * That average is the mean of every height measured so far, not of the items currently on screen,
 * which is what keeps it stable: dragging into a region of tall lines does not move it, because
 * those lines' real heights join the pool as soon as they render. Heights are only ever recorded as
 * a side effect of a row being laid out, so the cache costs nothing to fill.
 *
 * Heights are keyed by [StreamLine.serialNumber] (stable across buffer trimming and re-filtering)
 * rather than by list index, which shifts whenever the scrollback buffer drops its oldest lines.
 *
 * The geometry is derived from [prefixSums], rebuilt only when a height, a line's visibility, or the
 * line set has changed - not on every scroll - so the per-frame `contentSize` / `scrollOffset` reads
 * the scrollbar makes while dragging are O(1) instead of re-summing the buffer.
 *
 * @param state the backing list state.
 * @param lines the current lines, which must be the lazy list's items.
 * @param openWindows the open windows, which decide the lines that paint a non-zero-height row (see
 *   [rendersContent]); hidden/collapsed lines occupy a zero-height slot and contribute 0.
 * @param measuredHeights cache of measured heights by serial number, populated by the caller as
 *   items are laid out. Keep it across width and style changes: those leave entries stale by
 *   whatever the re-wrap changed, which still estimates far better than having no height at all, and
 *   each stale entry is corrected the next time its line renders. Recreate it only when serial
 *   numbers restart (a buffer clear), where stale entries would be attributed to the wrong lines.
 */
@Stable
class LazyListMeasuredScrollModel(
    private val state: LazyListState,
    private val lines: () -> List<StreamLine>,
    private val openWindows: () -> List<String>,
    private val measuredHeights: SnapshotStateMap<Long, Int>,
) {
    private var cachedSums: PrefixSums? = null

    /**
     * Running prefix sums of the line heights: `prefixSums()[i]` is the summed height of lines
     * `0 until i`, so the last entry is the whole content (excluding the list's content padding).
     *
     * Cached by hand rather than with `derivedStateOf`, which Compose recalculates on every change to
     * tell whether the result differs. Scrolling into lines that have never rendered measures a
     * screenful of them, one change each, and summing the whole buffer for each made dragging the
     * scrollbar slow. This sums it once, for the next read. It also reads each piece of snapshot
     * state once and not once a line, as the tracked reads cost far more than the arithmetic.
     */
    private fun prefixSums(): DoubleArray {
        val lines = lines()
        val openWindows = openWindows()
        val heights = measuredHeights.toMap()
        cachedSums?.let { cached ->
            if (cached.lines === lines && cached.openWindows == openWindows && cached.heights === heights) {
                return cached.sums
            }
        }
        val average = averageOf(heights.values)
        val sums = DoubleArray(lines.size + 1)
        var total = 0.0
        for (i in lines.indices) {
            sums[i] = total
            if (lines.rendersContent(i, openWindows)) {
                total += heights[lines[i].serialNumber]?.toDouble() ?: average
            }
        }
        sums[lines.size] = total
        cachedSums = PrefixSums(lines, openWindows, heights, sums)
        return sums
    }

    /** Mean of the known heights, the fallback for any line not yet measured. */
    private fun averageOf(heights: Collection<Int>): Double {
        var sum = 0L
        var count = 0
        for (height in heights) {
            if (height > 0) {
                sum += height
                count++
            }
        }
        return if (count == 0) 0.0 else sum.toDouble() / count
    }

    /** Total height of the content, summing measured heights and estimating the rest. */
    val contentSize: Double
        get() {
            val sums = prefixSums()
            // Content padding is read live here (cheap, and changes only on a relayout) rather than
            // summed with the lines, so that scrolling does not invalidate the sums. This
            // matches the stock adapter, which adds beforeContentPadding + afterContentPadding so the
            // scrollable range (contentSize - viewportSize) reaches the list's true bottom.
            val info = state.layoutInfo
            return sums[sums.size - 1] + info.beforeContentPadding + info.afterContentPadding
        }

    val viewportSize: Double
        get() {
            val info = state.layoutInfo
            return (info.viewportEndOffset - info.viewportStartOffset).toDouble()
        }

    /** Distance from the top of the content to the top of the viewport. */
    val scrollOffset: Double
        get() {
            val sums = prefixSums()
            val first = state.firstVisibleItemIndex.coerceIn(0, sums.size - 1)
            return sums[first] + state.firstVisibleItemScrollOffset
        }

    /** Jump so the content top sits [scrollOffset] pixels above the viewport top. */
    suspend fun scrollTo(scrollOffset: Double) {
        // For moves within a viewport, scroll incrementally through the list's own scrollBy instead of
        // snapping to a computed item. snapToItemIndex (used by scrollToItem) bypasses ScrollScope's
        // scrollBy, so it never sets the list's lastScrolledBackward/Forward flags that the sticky
        // auto-scroll keys on; a thumb drag would then leave "sticky" engaged and let the next incoming
        // line yank the view back to the bottom. scrollBy also keeps the motion smooth across lines of
        // differing height. Snap only for jumps larger than a viewport (track clicks, dragging across
        // the whole track), where an incremental scroll would be needlessly slow. This mirrors the
        // stock lazy-list scrollbar adapter.
        val distance = scrollOffset - this.scrollOffset
        if (abs(distance) <= viewportSize) {
            state.scrollBy(distance.toFloat())
        } else {
            snapTo(scrollOffset)
        }
    }

    private suspend fun snapTo(scrollOffset: Double) {
        val sums = prefixSums()
        val count = sums.size - 1
        if (count <= 0) return
        val target = scrollOffset.coerceAtLeast(0.0)
        for (i in 0 until count) {
            if (sums[i + 1] > target) {
                state.scrollToItem(i, (target - sums[i]).toInt().coerceAtLeast(0))
                return
            }
        }
        state.scrollToItem(count - 1)
    }

    /** The [sums] of [lines], and what they were worked out from. */
    private class PrefixSums(
        val lines: List<StreamLine>,
        val openWindows: List<String>,
        val heights: Map<Long, Int>,
        val sums: DoubleArray,
    )
}
