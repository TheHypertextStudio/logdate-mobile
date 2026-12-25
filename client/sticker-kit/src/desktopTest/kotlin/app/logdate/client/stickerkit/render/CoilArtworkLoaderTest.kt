package app.logdate.client.stickerkit.render

import androidx.compose.ui.graphics.toPixelMap
import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.stickerkit.TestArtwork
import app.logdate.client.stickerkit.TestArtworkFiles
import app.logdate.client.stickerkit.isCloseTo
import app.logdate.ui.media.addLocalMedia
import coil3.Image
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Artwork is stored as `logdate-media://` references. Every platform's app image loader adds
 * `addLocalMedia(MediaFileResolver)`, so this test builds a loader the same way and checks that
 * the sticker kit's artwork loader resolves a reference to the file it names.
 */
class CoilArtworkLoaderTest {
    private val root: File = Files.createTempDirectory("sticker-media").toFile().apply { deleteOnExit() }
    private val directories =
        object : MediaDirectories {
            override fun directory(collection: MediaCollection): String = "${root.absolutePath}/${collection.id}"
        }
    private val imageLoader =
        ImageLoader
            .Builder(PlatformContext.INSTANCE)
            .components { addLocalMedia(MediaFileResolver(directories)) }
            .build()
    private val loader = CoilArtworkLoader(PlatformContext.INSTANCE) { imageLoader }

    @Test
    fun `logdate-media references load the file they name`() =
        runTest {
            val target = File(root, "${MediaCollection.Library.id}/objects/stickers/cat.png")
            TestArtworkFiles.write(TestArtwork.opaque(64, 48), EncodedImageFormat.PNG, target)

            val bitmap = assertNotNull(loader.load("logdate-media://library/objects/stickers/cat.png"))

            assertEquals(64, bitmap.width)
            assertEquals(48, bitmap.height)
            assertTrue(bitmap.toPixelMap()[32, 24].isCloseTo(TestArtwork.Orange))
        }

    @Test
    fun `WebP artwork behind a reference loads too`() =
        runTest {
            val target = File(root, "${MediaCollection.Library.id}/objects/stickers/dog.webp")
            TestArtworkFiles.write(TestArtwork.opaque(40, 40), EncodedImageFormat.WEBP, target)

            val bitmap = assertNotNull(loader.load("logdate-media://library/objects/stickers/dog.webp"))

            assertTrue(bitmap.toPixelMap()[20, 20].isCloseTo(TestArtwork.Orange, 0.06f))
        }

    @Test
    fun `artwork longer than 1024 pixels decodes down to the cap`() =
        runTest {
            val target = File(root, "${MediaCollection.Library.id}/objects/stickers/big.png")
            TestArtworkFiles.write(TestArtwork.opaque(3000, 1500), EncodedImageFormat.PNG, target)

            val bitmap = assertNotNull(loader.load("logdate-media://library/objects/stickers/big.png"))

            assertTrue(maxOf(bitmap.width, bitmap.height) <= 1024, "decoded ${bitmap.width} by ${bitmap.height}")
            assertTrue(abs(bitmap.width - 2 * bitmap.height) <= 2, "aspect ratio kept: ${bitmap.width} by ${bitmap.height}")
            assertTrue(bitmap.toPixelMap()[bitmap.width / 2, bitmap.height / 2].isCloseTo(TestArtwork.Orange))
        }

    @Test
    fun `small stickers read a smaller picture that never stands in for the full one`() =
        runTest {
            val target = File(root, "${MediaCollection.Library.id}/objects/stickers/tile.png")
            TestArtworkFiles.write(TestArtwork.opaque(1000, 500), EncodedImageFormat.PNG, target)
            val uri = "logdate-media://library/objects/stickers/tile.png"

            val small = assertNotNull(CoilArtworkLoader(PlatformContext.INSTANCE, maxDecodedEdge = 200) { imageLoader }.load(uri))
            val full = assertNotNull(loader.load(uri))

            assertEquals(200, small.width)
            assertEquals(1000, full.width)
        }

    @Test
    fun `artwork at the cap or smaller keeps its size`() =
        runTest {
            val target = File(root, "${MediaCollection.Library.id}/objects/stickers/cap.png")
            TestArtworkFiles.write(TestArtwork.opaque(1024, 600), EncodedImageFormat.PNG, target)

            val bitmap = assertNotNull(loader.load("logdate-media://library/objects/stickers/cap.png"))

            assertEquals(1024, bitmap.width)
            assertEquals(600, bitmap.height)
        }

    @Test
    fun `artwork cached at full size elsewhere is decoded to the cap again`() =
        runTest {
            val target = File(root, "${MediaCollection.Library.id}/objects/stickers/shared.png")
            TestArtworkFiles.write(TestArtwork.opaque(3000, 1500), EncodedImageFormat.PNG, target)
            val uri = "logdate-media://library/objects/stickers/shared.png"
            val fullSize =
                imageLoader.execute(
                    ImageRequest
                        .Builder(PlatformContext.INSTANCE)
                        .data(uri)
                        .size(Size.ORIGINAL)
                        .build(),
                )
            assertIs<SuccessResult>(fullSize)
            assertEquals(3000, fullSize.image.width)
            val memoryCache = assertNotNull(imageLoader.memoryCache)
            assertTrue(memoryCache.keys.isNotEmpty(), "the full-size decode is in the memory cache")

            val bitmap = assertNotNull(loader.load(uri))

            assertTrue(maxOf(bitmap.width, bitmap.height) <= 1024, "decoded ${bitmap.width} by ${bitmap.height}")
        }

    @Test
    fun `artwork that cannot be turned into a bitmap loads nothing`() =
        runTest {
            val failing =
                CoilArtworkLoader(PlatformContext.INSTANCE) { loaderReturning(UndrawableImage(IllegalStateException("no pixels"))) }

            assertNull(failing.load("logdate-media://library/objects/stickers/odd.png"))
        }

    @Test
    fun `a cancelled conversion is not swallowed`() =
        runTest {
            val cancelled =
                CoilArtworkLoader(PlatformContext.INSTANCE) { loaderReturning(UndrawableImage(CancellationException("stopped"))) }

            assertFailsWith<CancellationException> { cancelled.load("logdate-media://library/objects/stickers/odd.png") }
        }

    @Test
    fun `a reference to a missing file loads nothing`() =
        runTest {
            assertNull(loader.load("logdate-media://library/objects/stickers/missing.png"))
        }

    @Test
    fun `artwork still on the server is never fetched`() =
        runTest {
            var requests = 0
            val counting =
                CoilArtworkLoader(PlatformContext.INSTANCE) {
                    requests++
                    imageLoader
                }

            assertNull(counting.load("https://cloud.example/api/v1/media/a/binary"))
            assertEquals(0, requests)
        }

    private fun loaderReturning(image: Image): ImageLoader =
        ImageLoader
            .Builder(PlatformContext.INSTANCE)
            .components {
                add(
                    object : Interceptor {
                        override suspend fun intercept(chain: Interceptor.Chain): ImageResult =
                            SuccessResult(image, chain.request, DataSource.DISK)
                    },
                )
            }.build()
}

/** An image Coil decoded but that cannot be drawn into a bitmap. */
private class UndrawableImage(
    private val failure: Throwable,
) : Image {
    override val size: Long = 1L
    override val width: Int = 8
    override val height: Int = 8
    override val shareable: Boolean = true

    override fun draw(canvas: Canvas) = throw failure
}
