package app.logdate.client.stickerkit.bake

import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.StickerContour
import app.logdate.client.stickerkit.render.StickerGeometry
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerShape
import app.logdate.shared.model.stickers.StickerStyle
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class BakedStickerCacheTest {
    private val directory = "/cache/stickers/baked".toPath()
    private val artwork = StickerArtwork("file:///art.webp", "ab".repeat(32), 128, 128)

    @Test
    fun `a written image reads back by key`() {
        val cache = BakedStickerCache(FakeFileSystem(), directory)
        val key = cache.key(artwork, StickerStyle.Default, 512, BakeFormat.PNG)

        cache.write(key, png(extraBytes = 3))

        assertContentEquals(png(extraBytes = 3), cache.read(key))
    }

    @Test
    fun `a written WebP image reads back by key`() {
        val cache = BakedStickerCache(FakeFileSystem(), directory)
        val key = cache.key(artwork, StickerStyle.Default, 512, BakeFormat.WEBP)

        cache.write(key, webp())

        assertContentEquals(webp(), cache.read(key))
    }

    @Test
    fun `a missing key reads as null`() {
        assertNull(BakedStickerCache(FakeFileSystem(), directory).read("absent.png"))
    }

    @Test
    fun `files without an image header are deleted and read as a miss`() {
        val fileSystem = FakeFileSystem()
        val cache = BakedStickerCache(fileSystem, directory)
        val damaged =
            mapOf(
                "empty.png" to ByteArray(0),
                "text.png" to "not an image".encodeToByteArray(),
                "short.png" to png().copyOf(PNG_SIGNATURE_BYTES - 1),
                "riff-only.webp" to "RIFF".encodeToByteArray() + ByteArray(WEBP_HEADER_BYTES - 4),
                "short.webp" to webp().copyOf(WEBP_HEADER_BYTES - 1),
            )
        fileSystem.createDirectories(directory)
        damaged.forEach { (key, bytes) -> fileSystem.write(directory / key) { write(bytes) } }

        damaged.keys.forEach { key ->
            assertNull(cache.read(key), key)
            assertFalse(fileSystem.exists(directory / key), "$key is still cached")
        }
    }

    @Test
    fun `keys are stable for equal inputs`() {
        val cache = BakedStickerCache(FakeFileSystem(), directory)

        assertEquals(
            cache.key(artwork, StickerStyle(), 512, BakeFormat.PNG),
            cache.key(artwork.copy(), StickerStyle(), 512, BakeFormat.PNG),
        )
    }

    @Test
    fun `keys change with style size and format`() {
        val cache = BakedStickerCache(FakeFileSystem(), directory)
        val base = cache.key(artwork, StickerStyle.Default, 512, BakeFormat.PNG)

        assertNotEquals(base, cache.key(artwork, StickerStyle(outlineColor = "#000000"), 512, BakeFormat.PNG))
        assertNotEquals(base, cache.key(artwork, StickerStyle(shape = StickerShape.CIRCLE), 512, BakeFormat.PNG))
        assertNotEquals(base, cache.key(artwork, StickerStyle.Default, 256, BakeFormat.PNG))
        assertTrue(cache.key(artwork, StickerStyle.Default, 512, BakeFormat.WEBP).endsWith(".webp"))
        assertTrue(base.startsWith("ab".repeat(32) + "-"))
        assertTrue(base.endsWith("-512-r${StickerRenderer.VERSION}c${StickerContour.ALGORITHM_VERSION}.png"))
    }

    @Test
    fun `style values drawing cannot use key like the values it does use`() {
        val cache = BakedStickerCache(FakeFileSystem(), directory)

        fun keyOf(style: StickerStyle) = cache.key(artwork, style, 512, BakeFormat.PNG)

        assertEquals(
            keyOf(StickerStyle(tilt = 0f, outlineWidth = 0f)),
            keyOf(StickerStyle(tilt = Float.POSITIVE_INFINITY, outlineWidth = Float.NaN)),
        )
        assertEquals(keyOf(StickerStyle(tilt = 0f)), keyOf(StickerStyle(tilt = Float.NaN)))
        assertEquals(keyOf(StickerStyle(tilt = 0f)), keyOf(StickerStyle(tilt = Float.NEGATIVE_INFINITY)))
        assertEquals(keyOf(StickerStyle(outlineWidth = 0f)), keyOf(StickerStyle(outlineWidth = -3f)))
        assertEquals(keyOf(StickerStyle(outlineWidth = 0f)), keyOf(StickerStyle(outlineWidth = Float.NEGATIVE_INFINITY)))
        val widest = StickerGeometry.MAX_OUTLINE_FRACTION
        assertEquals(keyOf(StickerStyle(outlineWidth = widest)), keyOf(StickerStyle(outlineWidth = Float.POSITIVE_INFINITY)))
        assertEquals(keyOf(StickerStyle(outlineWidth = widest)), keyOf(StickerStyle(outlineWidth = widest + 1f)))
        assertNotEquals(keyOf(StickerStyle(outlineWidth = 0.04f)), keyOf(StickerStyle(outlineWidth = 0.05f)))
        assertNotEquals(keyOf(StickerStyle(tilt = 0f)), keyOf(StickerStyle(tilt = 4f)))
    }

    @Test
    fun `negative zero keys like zero`() {
        val cache = BakedStickerCache(FakeFileSystem(), directory)

        fun keyOf(style: StickerStyle) = cache.key(artwork, style, 512, BakeFormat.PNG)

        assertEquals(keyOf(StickerStyle(tilt = 0f)), keyOf(StickerStyle(tilt = -0.0f)))
        assertEquals(keyOf(StickerStyle(outlineWidth = 0f)), keyOf(StickerStyle(outlineWidth = -0.0f)))
    }

    @Test
    fun `migrated artwork is keyed by its URI without collisions`() {
        val cache = BakedStickerCache(FakeFileSystem(), directory)
        val one = cache.key(StickerArtwork("file:///old/one.jpg", "", 0, 0), StickerStyle.Default, 512, BakeFormat.PNG)
        val two = cache.key(StickerArtwork("file:///old/two.jpg", "", 0, 0), StickerStyle.Default, 512, BakeFormat.PNG)

        assertNotEquals(one, two)
        assertTrue(one.startsWith("u"))
        assertTrue('/' !in one && ':' !in one)
    }

    @Test
    fun `the oldest files are trimmed beyond the byte budget and the newest stays`() {
        val fileSystem = FakeFileSystem()
        val cache = BakedStickerCache(fileSystem, directory, maxBytes = 25)

        cache.write("a.png", png(extraBytes = 2))
        cache.write("b.png", png(extraBytes = 2))
        cache.write("c.png", png(extraBytes = 2))

        val total = fileSystem.list(directory).sumOf { fileSystem.metadata(it).size ?: 0L }
        assertTrue(total <= 25, "total $total")
        assertContentEquals(png(extraBytes = 2), cache.read("c.png"))
    }

    @Test
    fun `a finished write leaves only the image in the directory`() {
        val fileSystem = FakeFileSystem()
        val cache = BakedStickerCache(fileSystem, directory)

        cache.write("a.png", png())

        assertEquals(listOf(directory / "a.png"), fileSystem.list(directory))
    }

    @Test
    fun `a write that cannot finish leaves no staging file behind`() {
        val fileSystem = FakeFileSystem()
        fileSystem.createDirectories(directory / "blocked.png")
        val cache = BakedStickerCache(fileSystem, directory)

        cache.write("blocked.png", png())

        assertEquals(listOf(directory / "blocked.png"), fileSystem.list(directory))
        assertNull(cache.read("blocked.png"))
    }

    @Test
    fun `a staging file from a write in progress is not trimmed`() {
        val clock = TestClock(Instant.fromEpochSeconds(START_SECONDS))
        val fileSystem = FakeFileSystem(clock)
        val cache = BakedStickerCache(fileSystem, directory, maxBytes = 15, clock = clock)
        fileSystem.createDirectories(directory)
        fileSystem.write(directory / "other.png.in-flight.partial") { write(ByteArray(10)) }
        clock.now += 10.seconds
        cache.write("old.png", png(extraBytes = 2))
        clock.now += 10.seconds

        cache.write("new.png", png(extraBytes = 2))

        assertTrue(fileSystem.exists(directory / "other.png.in-flight.partial"), "the in-flight write lost its staging file")
        assertFalse(fileSystem.exists(directory / "old.png"), "the oldest finished image stayed")
        assertTrue(fileSystem.exists(directory / "new.png"))
    }

    @Test
    fun `an abandoned staging file ages out with the oldest files`() {
        val clock = TestClock(Instant.fromEpochSeconds(START_SECONDS))
        val fileSystem = FakeFileSystem(clock)
        val cache = BakedStickerCache(fileSystem, directory, maxBytes = 15, clock = clock)
        fileSystem.createDirectories(directory)
        fileSystem.write(directory / "crashed.png.in-flight.partial") { write(ByteArray(10)) }
        clock.now += 10.minutes

        cache.write("new.png", png(extraBytes = 2))

        assertFalse(fileSystem.exists(directory / "crashed.png.in-flight.partial"), "the abandoned staging file stayed")
        assertTrue(fileSystem.exists(directory / "new.png"))
    }

    private class TestClock(
        var now: Instant,
    ) : Clock {
        override fun now(): Instant = now
    }

    private fun png(extraBytes: Int = 0): ByteArray =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(extraBytes)

    private fun webp(): ByteArray = "RIFF".encodeToByteArray() + byteArrayOf(4, 0, 0, 0) + "WEBP".encodeToByteArray()

    private companion object {
        const val PNG_SIGNATURE_BYTES = 8
        const val WEBP_HEADER_BYTES = 12
        const val START_SECONDS = 1_000_000L
    }
}
