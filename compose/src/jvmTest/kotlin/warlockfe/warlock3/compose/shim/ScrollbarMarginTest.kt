package warlockfe.warlock3.compose.shim

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class ScrollbarMarginTest {
    private fun band(
        os: String,
        maximized: Boolean = false,
        fullscreen: Boolean = false,
    ) = resizeBand(os, maximized, fullscreen)

    @Test
    fun aLinuxWindowResizesFromInsideItsEdgeUnlessMaximized() {
        assertEquals(5.dp, band("Linux"))
        assertEquals(0.dp, band("Linux", maximized = true))
    }

    @Test
    fun aMacWindowKeepsItsNarrowBandWhenZoomed() {
        assertEquals(3.dp, band("Mac OS X"))
        assertEquals(3.dp, band("Mac OS X", maximized = true))
    }

    @Test
    fun nothingIsTakenOnWindowsOrFromAFullscreenWindow() {
        assertEquals(0.dp, band("Windows 11"))
        for (os in listOf("Linux", "Mac OS X", "Windows 11")) {
            assertEquals(0.dp, band(os, fullscreen = true))
        }
    }
}
