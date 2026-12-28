package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.text.AnnotatedString
import kotlin.test.Test
import kotlin.test.assertEquals

/** The content size is cached between reads, so each thing it is worked out from has to refresh it. */
class LazyListMeasuredScrollModelTest {
    private var lines = listOf(line(0), line(1), line(2, showWhenClosed = "thoughts"))
    private var openWindows = listOf("main")
    private val heights = mutableStateMapOf<Long, Int>()
    private val model = LazyListMeasuredScrollModel(LazyListState(), { lines }, { openWindows }, heights)

    @Test
    fun theContentSizeFollowsTheHeights() {
        assertEquals(0.0, model.contentSize)

        heights[0] = 10
        assertEquals(30.0, model.contentSize, "lines not measured yet count as the average")

        heights[1] = 30
        assertEquals(60.0, model.contentSize)

        heights[1] = 50
        assertEquals(90.0, model.contentSize)
    }

    @Test
    fun theContentSizeFollowsTheLinesAndTheOpenWindows() {
        heights[0] = 10
        assertEquals(30.0, model.contentSize)

        lines = lines + line(3)
        assertEquals(40.0, model.contentSize)

        openWindows = openWindows + "thoughts"
        assertEquals(30.0, model.contentSize, "a line hidden by its open window has no height")
    }

    private fun line(
        serialNumber: Long,
        showWhenClosed: String? = null,
    ) = StreamTextLine(
        text = AnnotatedString("line $serialNumber"),
        entireLineStyle = null,
        serialNumber = serialNumber,
        showWhenClosed = showWhenClosed,
        isPrompt = false,
    )
}
