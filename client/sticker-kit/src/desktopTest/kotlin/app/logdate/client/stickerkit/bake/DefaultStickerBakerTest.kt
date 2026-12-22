package app.logdate.client.stickerkit.bake

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import app.logdate.client.stickerkit.AlphaMask
import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.BakedSticker
import app.logdate.client.stickerkit.TestArtwork
import app.logdate.client.stickerkit.cacheIdentity
import app.logdate.client.stickerkit.contour.OutlineCache
import app.logdate.client.stickerkit.isCloseTo
import app.logdate.client.stickerkit.render.ArtworkLoader
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import org.jetbrains.skia.Image
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefaultStickerBakerTest {
    private val artwork = StickerArtwork("file:///fixture/orange.webp", "0f".repeat(32), 128, 128)

    private val directory = "/cache/stickers/baked".toPath()

    private fun baker(loader: ArtworkLoader) = bakerOver(FakeFileSystem(), platformStickerImageEncoder(), loader)

    private fun bakerOver(
        fileSystem: FakeFileSystem,
        encoder: StickerImageEncoder,
        loader: ArtworkLoader,
    ) = DefaultStickerBaker(
        loader = loader,
        outlines = OutlineCache(),
        cache = BakedStickerCache(fileSystem, directory),
        encoder = encoder,
    )

    private fun bakerSharing(outlines: OutlineCache) =
        DefaultStickerBaker(
            loader = { TestArtwork.opaque(128, 128) },
            outlines = outlines,
            cache = BakedStickerCache(FakeFileSystem(), directory),
            encoder = platformStickerImageEncoder(),
        )

    /** Asks [outlines] for the sticker's outline with a stand-in mask: 0 reads means the baker had already cached it, 1 means it had not. */
    private suspend fun maskReadsToFindOutline(
        outlines: OutlineCache,
        style: StickerStyle,
    ): Int {
        var reads = 0
        outlines.getOrCompute(artwork.cacheIdentity(), OutlineCache.widthBucket(style.outlineWidth)) {
            reads++
            AlphaMask(1, 1, ByteArray(1))
        }
        return reads
    }

    private fun pixelsOf(baked: BakedSticker) = Image.makeFromEncoded(baked.bytes).toComposeImageBitmap().toPixelMap()

    @Test
    fun `bakes a square PNG of the requested size`() =
        runTest {
            val baked = assertNotNull(baker { TestArtwork.opaque(128, 128) }.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG))

            assertEquals(256, baked.width)
            assertEquals(256, baked.height)
            assertEquals("image/png", baked.format.mimeType)
            val pixels = Image.makeFromEncoded(baked.bytes).toComposeImageBitmap().toPixelMap()
            assertEquals(256, pixels.width)
            assertTrue(pixels[128, 128].isCloseTo(TestArtwork.Orange))
        }

    @Test
    fun `a second bake of the same sticker reads the cache`() =
        runTest {
            var loads = 0
            val baker = baker { loads++.let { TestArtwork.opaque(128, 128) } }

            baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG)
            baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG)

            assertEquals(1, loads)
        }

    @Test
    fun `a restyled sticker bakes again`() =
        runTest {
            var loads = 0
            val baker = baker { loads++.let { TestArtwork.opaque(128, 128) } }

            baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG)
            baker.bake(artwork, StickerStyle(outlineColor = "#FFD1DC"), 256, BakeFormat.PNG)

            assertEquals(2, loads)
        }

    @Test
    fun `artwork that cannot be decoded bakes nothing`() =
        runTest {
            assertNull(baker { null }.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG))
        }

    @Test
    fun `sizes outside the supported range bake nothing`() =
        runTest {
            var loads = 0
            val baker = baker { loads++.let { TestArtwork.opaque(8, 8) } }

            assertNull(baker.bake(artwork, StickerStyle.Default, 8, BakeFormat.PNG))
            assertNull(baker.bake(artwork, StickerStyle.Default, 5000, BakeFormat.PNG))
            assertEquals(0, loads)
        }

    @Test
    fun `two migrated stickers never share a baked image`() =
        runTest {
            val orange = StickerArtwork("file:///old/orange.jpg", "", 0, 0)
            val blue = StickerArtwork("file:///old/blue.jpg", "", 0, 0)
            val baker =
                baker { uri ->
                    if (uri == orange.uri) TestArtwork.opaque(64, 64) else TestArtwork.draw(64, 64) { drawRect(Color.Blue) }
                }

            val first = assertNotNull(baker.bake(orange, StickerStyle.Default, 128, BakeFormat.PNG))
            val second = assertNotNull(baker.bake(blue, StickerStyle.Default, 128, BakeFormat.PNG))

            val firstCenter = Image.makeFromEncoded(first.bytes).toComposeImageBitmap().toPixelMap()[64, 64]
            val secondCenter = Image.makeFromEncoded(second.bytes).toComposeImageBitmap().toPixelMap()[64, 64]
            assertTrue(firstCenter.isCloseTo(TestArtwork.Orange))
            assertTrue(secondCenter.isCloseTo(Color.Blue))
        }

    @Test
    fun `a die-cut bake surrounds the artwork with its outline`() =
        runTest {
            val baked = assertNotNull(baker { TestArtwork.opaque(128, 128) }.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG))

            val pixels = pixelsOf(baked)
            val row = (0 until pixels.width).map { pixels[it, 128] }
            val firstWhite = row.indexOfFirst { it.isCloseTo(Color.White) }
            val firstOrange = row.indexOfFirst { it.isCloseTo(TestArtwork.Orange) }
            assertTrue(firstWhite in 0 until firstOrange, "white at $firstWhite, orange at $firstOrange")
            assertTrue(firstOrange - firstWhite >= MIN_OUTLINE_PX, "outline is ${firstOrange - firstWhite} px wide")
            assertEquals(0f, pixels[0, 0].alpha, 0.01f)
        }

    @Test
    fun `a sticker without a shape has no outline`() =
        runTest {
            val outlines = OutlineCache()
            val style = StickerStyle(shape = StickerShape.NONE)

            val baked = assertNotNull(bakerSharing(outlines).bake(artwork, style, 256, BakeFormat.PNG))

            val pixels = pixelsOf(baked)
            assertTrue((0 until pixels.width).none { pixels[it, 128].isCloseTo(Color.White) })
            assertEquals(1, maskReadsToFindOutline(outlines, style), "the baker cached an outline that no drawing uses")
        }

    @Test
    fun `a die-cut bake leaves its outline in the shared outline cache`() =
        runTest {
            val outlines = OutlineCache()

            assertNotNull(bakerSharing(outlines).bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG))

            assertEquals(0, maskReadsToFindOutline(outlines, StickerStyle.Default), "the baker did not cache the die-cut outline")
        }

    @Test
    fun `an image that cannot be encoded bakes nothing and is not cached`() =
        runTest {
            val fileSystem = FakeFileSystem()
            val failing = bakerOver(fileSystem, StickerImageEncoder { _, _ -> null }) { TestArtwork.opaque(128, 128) }

            assertNull(failing.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG))

            assertFalse(fileSystem.exists(directory) && fileSystem.list(directory).isNotEmpty())
        }

    @Test
    fun `a cached bake returns the bytes of the first bake`() =
        runTest {
            val baker = baker { TestArtwork.opaque(128, 128) }

            val first = assertNotNull(baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG))
            val second = assertNotNull(baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG))

            assertContentEquals(first.bytes, second.bytes)
            assertEquals(first.width, second.width)
        }

    @Test
    fun `a style with infinite tilt and no outline width still bakes`() =
        runTest {
            var loads = 0
            val baker = baker { loads++.let { TestArtwork.opaque(128, 128) } }
            val unusable = StickerStyle(tilt = Float.POSITIVE_INFINITY, outlineWidth = Float.NaN)

            val baked = assertNotNull(baker.bake(artwork, unusable, 256, BakeFormat.PNG))

            assertTrue(pixelsOf(baked)[128, 128].isCloseTo(TestArtwork.Orange))
            baker.bake(artwork, StickerStyle(tilt = 0f, outlineWidth = 0f), 256, BakeFormat.PNG)
            assertEquals(1, loads, "the drawn values are the same, so they share a baked image")
        }

    @Test
    fun `a damaged cached image is baked again`() =
        runTest {
            val fileSystem = FakeFileSystem()
            val key = BakedStickerCache(fileSystem, directory).key(artwork, StickerStyle.Default, 256, BakeFormat.PNG)
            fileSystem.createDirectories(directory)
            fileSystem.write(directory / key) { write(ByteArray(40)) }
            var loads = 0
            val baker = bakerOver(fileSystem, platformStickerImageEncoder()) { loads++.let { TestArtwork.opaque(128, 128) } }

            val baked = assertNotNull(baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG))

            assertEquals(1, loads)
            assertTrue(pixelsOf(baked)[128, 128].isCloseTo(TestArtwork.Orange))
            assertContentEquals(baked.bytes, fileSystem.read(directory / key) { readByteArray() })
        }

    @Test
    fun `a bake cancelled after loading encodes and caches nothing`() =
        runTest {
            val fileSystem = FakeFileSystem()
            var encodes = 0
            val encoder = StickerImageEncoder { _, _ -> encodes++.let { ByteArray(0) } }
            val baker =
                bakerOver(fileSystem, encoder) {
                    currentCoroutineContext().cancel()
                    TestArtwork.opaque(128, 128)
                }

            assertFailsWith<CancellationException> { baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG) }

            assertEquals(0, encodes)
            assertFalse(fileSystem.exists(directory) && fileSystem.list(directory).isNotEmpty())
        }

    @Test
    fun `a bake cancelled while encoding caches nothing`() =
        runTest {
            val fileSystem = FakeFileSystem()
            var running: Job? = null
            val encoder =
                StickerImageEncoder { image, format ->
                    running?.cancel()
                    platformStickerImageEncoder().encode(image, format)
                }
            val baker = bakerOver(fileSystem, encoder) { TestArtwork.opaque(128, 128) }

            val bake = launch { baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG) }
            running = bake
            bake.join()

            assertTrue(bake.isCancelled)
            assertFalse(fileSystem.exists(directory) && fileSystem.list(directory).isNotEmpty())
        }

    @Test
    fun `cache files are read and written on the IO dispatcher`() =
        runTest {
            val io = CountingDispatcher()
            val baker =
                DefaultStickerBaker(
                    loader = { TestArtwork.opaque(128, 128) },
                    outlines = OutlineCache(),
                    cache = BakedStickerCache(FakeFileSystem(), directory),
                    encoder = platformStickerImageEncoder(),
                    ioDispatcher = io,
                )

            baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG)
            val afterMiss = io.dispatched
            baker.bake(artwork, StickerStyle.Default, 256, BakeFormat.PNG)

            assertTrue(afterMiss >= 2, "a miss reads and then writes, but only $afterMiss dispatches reached the IO dispatcher")
            assertTrue(io.dispatched > afterMiss, "a hit reads on the IO dispatcher")
        }

    private class CountingDispatcher : CoroutineDispatcher() {
        var dispatched = 0
            private set

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            dispatched++
            block.run()
        }
    }

    private companion object {
        const val MIN_OUTLINE_PX = 4
    }
}
