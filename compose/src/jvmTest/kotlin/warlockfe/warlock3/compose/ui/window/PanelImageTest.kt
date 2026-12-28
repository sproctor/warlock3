package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import coil3.EventListener
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.ImageRequest
import warlockfe.warlock3.compose.model.SkinImage
import warlockfe.warlock3.compose.model.SkinObject
import warlockfe.warlock3.compose.util.LocalSkin
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.io.encoding.Base64
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(DelicateCoilApi::class)
class PanelImageTest {
    private val loads = AtomicInteger()
    private var skin by mutableStateOf(skinWithHead(RED))
    private var command by mutableStateOf("look")
    private var frameTime = 0L

    private lateinit var scene: ImageComposeScene

    @BeforeTest
    fun setUp() {
        SingletonImageLoader.setUnsafe { context ->
            ImageLoader
                .Builder(context)
                .eventListener(
                    object : EventListener() {
                        override fun onStart(request: ImageRequest) {
                            loads.incrementAndGet()
                        }
                    },
                ).build()
        }
        scene =
            ImageComposeScene(60, 60) {
                CompositionLocalProvider(LocalSkin provides skin) {
                    Box(Modifier.size(48.dp)) {
                        val cmd = command
                        PanelImage(skinObject = null, name = "head", contentColor = Color.White, onClick = { cmd.length })
                    }
                }
            }
        awaitColor(RED)
    }

    @AfterTest
    fun tearDown() {
        scene.close()
        SingletonImageLoader.reset()
    }

    @Test
    fun hoveringDoesNotLoadTheImageAgain() {
        scene.sendPointerEvent(PointerEventType.Enter, Offset(24f, 24f))
        repeat(5) { frame() }

        assertNotEquals(RED, frame(), "the image is tinted while hovered")
        assertEquals(1, loads.get())
    }

    @Test
    fun aPanelUpdateDoesNotLoadTheImageAgain() {
        command = "glance"
        repeat(5) { frame() }

        assertEquals(RED, frame())
        assertEquals(1, loads.get())
    }

    @Test
    fun anotherSkinShowsItsOwnImage() {
        skin = skinWithHead(BLUE)

        awaitColor(BLUE)
        assertEquals(2, loads.get())
    }

    /** Draws a frame and returns the color in the middle of the image. */
    private fun frame(): Int {
        frameTime += 16_000_000
        return scene
            .render(frameTime)
            .toComposeImageBitmap()
            .asSkiaBitmap()
            .getColor(24, 24)
    }

    private fun awaitColor(color: Int) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (frame() != color) {
            assertTrue(System.nanoTime() < deadline, "the image never showed")
            Thread.sleep(5)
        }
    }

    private companion object {
        const val RED = 0xFFFF0000.toInt()
        const val BLUE = 0xFF0000FF.toInt()

        fun skinWithHead(color: Int): Map<String, SkinObject> {
            val picture = BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB)
            for (x in 0 until 48) for (y in 0 until 48) picture.setRGB(x, y, color)
            val png = ByteArrayOutputStream().also { ImageIO.write(picture, "png", it) }.toByteArray()
            return mapOf("head" to SkinObject(image = SkinImage(data = Base64.encode(png))))
        }
    }
}
