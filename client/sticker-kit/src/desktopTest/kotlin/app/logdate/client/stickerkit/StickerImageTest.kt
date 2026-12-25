@file:Suppress("ktlint:standard:function-naming")

package app.logdate.client.stickerkit

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.client.stickerkit.render.ArtworkLoader
import app.logdate.client.stickerkit.render.StickerGeometry
import app.logdate.client.stickerkit.render.StickerPainter
import app.logdate.client.stickerkit.render.StickerPlaceholderPainter
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import coil3.PlatformContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Composable
private fun Sticker(
    artwork: StickerArtwork,
    description: String,
    loader: ArtworkLoader,
) {
    MaterialTheme(lightColorScheme()) {
        StickerImage(artwork, StickerStyle.Default, description, Modifier.size(200.dp), loader)
    }
}

/** Artwork whose pixels cannot be read, like a bitmap the platform has already recycled. */
private class UnreadableBitmap(
    override val width: Int,
    override val height: Int,
) : ImageBitmap {
    val readAttempted = AtomicBoolean(false)
    override val colorSpace: ColorSpace get() = ColorSpaces.Srgb
    override val hasAlpha: Boolean get() = true
    override val config: ImageBitmapConfig get() = ImageBitmapConfig.Argb8888

    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) {
        readAttempted.set(true)
        error("The pixels of this bitmap cannot be read")
    }

    override fun prepareToDraw() = Unit
}

@OptIn(ExperimentalTestApi::class)
class StickerImageTest {
    @Test
    fun `a sticker from memory is described for screen readers`() =
        runDesktopComposeUiTest(width = 300, height = 300) {
            val artwork = TestArtwork.opaque(64, 64)
            setContent {
                StickerImage(
                    bitmap = artwork,
                    outline = EmptyStickerOutline,
                    style = StickerStyle(shape = StickerShape.CIRCLE),
                    contentDescription = "Orange sticker",
                    modifier = Modifier.size(200.dp),
                )
            }

            onNodeWithContentDescription("Orange sticker").assertExists()
        }

    @Test
    fun `PNG artwork on disk replaces the placeholder once loaded`() = assertLoads(EncodedImageFormat.PNG, "a1".repeat(32))

    @Test
    fun `WebP artwork on disk replaces the placeholder once loaded`() = assertLoads(EncodedImageFormat.WEBP, "c3".repeat(32))

    @Test
    fun `migrated artwork without a SHA-256 or size still renders`() =
        runDesktopComposeUiTest(width = 300, height = 300) {
            val file = TestArtworkFiles.write(TestArtwork.opaque(64, 64), EncodedImageFormat.PNG)
            val artwork = StickerArtwork(uri = "file://${file.absolutePath}", sha256 = "", width = 0, height = 0)
            setContent { StickerImage(artwork, StickerStyle.Default, "Migrated sticker", Modifier.size(200.dp)) }

            waitUntil(timeoutMillis = 10_000) { centerColor("Migrated sticker").isCloseTo(TestArtwork.Orange, 0.06f) }
        }

    @Test
    fun `artwork larger than the decode cap still draws`() =
        runDesktopComposeUiTest(width = 300, height = 300) {
            val file = TestArtworkFiles.write(TestArtwork.opaque(3000, 1500), EncodedImageFormat.PNG)
            val artwork = StickerArtwork(uri = "file://${file.absolutePath}", sha256 = "d4".repeat(32), width = 3000, height = 1500)
            setContent { StickerImage(artwork, StickerStyle.Default, "Large sticker", Modifier.size(200.dp)) }

            waitUntil(timeoutMillis = 20_000) { centerColor("Large sticker").isCloseTo(TestArtwork.Orange, 0.06f) }
        }

    @Test
    fun `artwork that cannot load leaves the placeholder and its description`() =
        runDesktopComposeUiTest(width = 300, height = 300) {
            val gate = CompletableDeferred<Unit>()
            val loads = AtomicInteger()
            val answered = AtomicBoolean(false)
            val loader =
                ArtworkLoader {
                    loads.incrementAndGet()
                    gate.await()
                    answered.set(true)
                    null
                }
            val artwork = StickerArtwork(uri = "logdate-media://library/gone.png", sha256 = "b2".repeat(32), width = 64, height = 64)
            setContent { Sticker(artwork, "Missing sticker", loader) }

            waitUntil(timeoutMillis = 10_000) { loads.get() == 1 }
            assertPlaceholder("Missing sticker")
            gate.complete(Unit)
            waitUntil(timeoutMillis = 10_000) { answered.get() }
            waitForIdle()

            assertPlaceholder("Missing sticker")
            assertEquals(1, loads.get())
        }

    @Test
    fun `artwork whose pixels cannot be read leaves the placeholder`() =
        runDesktopComposeUiTest(width = 300, height = 300) {
            val unreadable = UnreadableBitmap(64, 64)
            val artwork = StickerArtwork(uri = "logdate-media://library/broken.png", sha256 = "e5".repeat(32), width = 64, height = 64)
            setContent { Sticker(artwork, "Broken sticker", { unreadable }) }

            waitUntil(timeoutMillis = 10_000) { unreadable.readAttempted.get() }
            waitForIdle()

            assertPlaceholder("Broken sticker")
        }

    @Test
    fun `the sticker keeps one semantics node while its artwork loads`() =
        runDesktopComposeUiTest(width = 300, height = 300) {
            val gate = CompletableDeferred<Unit>()
            val requested = AtomicBoolean(false)
            val loader =
                ArtworkLoader {
                    requested.set(true)
                    gate.await()
                    TestArtwork.opaque(64, 64)
                }
            val artwork = StickerArtwork(uri = "logdate-media://library/slow.png", sha256 = "f6".repeat(32), width = 64, height = 64)
            setContent { Sticker(artwork, "Slow sticker", loader) }
            waitUntil(timeoutMillis = 10_000) { requested.get() }
            assertPlaceholder("Slow sticker")
            val placeholderNode = onNodeWithContentDescription("Slow sticker").fetchSemanticsNode().id

            gate.complete(Unit)
            waitUntil(timeoutMillis = 10_000) { centerColor("Slow sticker").isCloseTo(TestArtwork.Orange, 0.06f) }

            assertEquals(placeholderNode, onNodeWithContentDescription("Slow sticker").fetchSemanticsNode().id)
        }

    @Test
    fun `a sticker loaded for drawing is complete and one that is gone is null`() =
        runTest {
            val file = TestArtworkFiles.write(TestArtwork.opaque(64, 32), EncodedImageFormat.PNG)
            val artwork = StickerArtwork(uri = "file://${file.absolutePath}", sha256 = "", width = 64, height = 32)

            val painter = assertNotNull(loadStickerPainter(PlatformContext.INSTANCE, artwork, StickerStyle.Default, maxArtworkEdge = 160))
            val gone = loadStickerPainter(PlatformContext.INSTANCE, artwork.copy(uri = "file:///gone.png"), StickerStyle.Default, 160)

            assertEquals(StickerGeometry.intrinsicSize(64, 32, StickerStyle.Default), painter.intrinsicSize)
            assertNull(gone)
        }

    @Test
    fun `the painter sizes like an image of the whole sticker`() {
        val painter = StickerPainter(TestArtwork.opaque(100, 50), EmptyStickerOutline, StickerStyle.Default)

        assertEquals(StickerGeometry.intrinsicSize(100, 50, StickerStyle.Default), painter.intrinsicSize)
    }

    @Test
    fun `a placeholder for unknown sizes has no intrinsic size`() {
        val painter = StickerPlaceholderPainter(0, 0, StickerStyle.Default, Color.Gray)

        assertEquals(Size.Unspecified, painter.intrinsicSize)
    }

    private fun assertLoads(
        format: EncodedImageFormat,
        sha256: String,
    ) = runDesktopComposeUiTest(width = 300, height = 300) {
        val file = TestArtworkFiles.write(TestArtwork.opaque(64, 64), format)
        val artwork = StickerArtwork(uri = "file://${file.absolutePath}", sha256 = sha256, width = 64, height = 64)
        setContent { StickerImage(artwork, StickerStyle.Default, "Orange sticker", Modifier.size(200.dp)) }

        waitUntil(timeoutMillis = 10_000) { centerColor("Orange sticker").isCloseTo(TestArtwork.Orange, 0.06f) }
    }

    private fun DesktopComposeUiTest.assertPlaceholder(description: String) {
        onNodeWithContentDescription(description).assertExists()
        assertTrue(
            centerColor(description).isCloseTo(lightColorScheme().surfaceContainerHigh, 0.01f),
            "expected the placeholder color, found ${centerColor(description)}",
        )
    }

    private fun DesktopComposeUiTest.centerColor(description: String): Color {
        val pixels = onNodeWithContentDescription(description).captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height / 2]
    }
}
