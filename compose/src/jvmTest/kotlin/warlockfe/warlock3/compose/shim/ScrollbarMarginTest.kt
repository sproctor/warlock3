package warlockfe.warlock3.compose.shim

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.dp
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScrollbarMarginTest {
    @AfterTest
    fun reset() {
        TouchInput.inUse = false
    }

    private fun band(
        os: String,
        maximized: Boolean = false,
        fullscreen: Boolean = false,
        touch: Boolean = false,
    ) = resizeBand(os, maximized, fullscreen, touch)

    @Test
    fun aLinuxWindowResizesFromInsideItsEdgeAndFartherInForTouch() {
        assertEquals(5.dp, band("Linux"))
        assertEquals(16.dp, band("Linux", touch = true))
        for (touch in listOf(false, true)) {
            assertEquals(0.dp, band("Linux", maximized = true, touch = touch))
        }
    }

    @Test
    fun aMacWindowKeepsItsNarrowBandWhenZoomed() {
        assertEquals(3.dp, band("Mac OS X"))
        assertEquals(3.dp, band("Mac OS X", maximized = true))
    }

    @Test
    fun nothingIsTakenOnWindowsOrFromAFullscreenWindow() {
        assertEquals(0.dp, band("Windows 11"))
        assertEquals(0.dp, band("Windows 11", touch = true))
        for (os in listOf("Linux", "Mac OS X", "Windows 11")) {
            assertEquals(0.dp, band(os, fullscreen = true))
        }
    }

    @Test
    fun touchCountsOnceThePressEndsAndUntilTheMouseIsPressed() {
        val scene = ImageComposeScene(100, 100) { Box(Modifier.fillMaxSize().trackTouchInput()) }
        try {
            scene.render()

            fun send(
                event: PointerEventType,
                pointer: PointerType,
            ) = scene.sendPointerEvent(event, Offset(50f, 50f), type = pointer)

            send(PointerEventType.Press, PointerType.Touch)
            assertFalse(TouchInput.inUse, "nothing moves while the finger is down")
            send(PointerEventType.Release, PointerType.Touch)
            assertTrue(TouchInput.inUse)

            send(PointerEventType.Move, PointerType.Mouse)
            assertTrue(TouchInput.inUse, "moving the mouse over it is not using it")
            send(PointerEventType.Press, PointerType.Mouse)
            send(PointerEventType.Release, PointerType.Mouse)
            assertFalse(TouchInput.inUse)
        } finally {
            scene.close()
        }
    }
}
