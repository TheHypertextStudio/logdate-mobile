package app.logdate.feature.stickers.vision

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFGetRetainCount
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.posix.getenv
import platform.posix.memcpy
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisionForegroundSessionTest {
    private val fixture = fixturePath("subject-photo.jpg")

    @Test
    fun `loads the photo upright at its size`() {
        val raster = assertNotNull(VisionImageLoader.load(fixture))
        raster.use {
            assertEquals(1200, it.width)
            assertEquals(900, it.height)
            assertEquals(1200 * 900 * 4, it.rgba.size)
            assertEquals(255, it.rgba[3].toInt() and 0xFF)
        }
    }

    @Test
    fun `applies the EXIF orientation`() {
        assertNotNull(VisionImageLoader.load(fixturePath("subject-photo-orientation-6.jpg"))).use { rotated ->
            assertEquals(900, rotated.width)
            assertEquals(1200, rotated.height)
            assertNotNull(VisionImageLoader.load(fixture)).use { upright ->
                // Orientation 6 displays the stored pixels turned 90 degrees clockwise.
                var mismatched = 0
                for (y in 0 until rotated.height) {
                    for (x in 0 until rotated.width) {
                        if (!samePixel(rotated, x, y, upright, y, upright.height - 1 - x)) mismatched++
                    }
                }
                assertEquals(0, mismatched, "pixels that differ from the upright photo turned clockwise")
            }
        }
    }

    @Test
    fun `decodes the same photo from its bytes`() {
        assertNotNull(VisionImageLoader.decode(readFile(fixture))).use {
            assertEquals(1200, it.width)
            assertEquals(900, it.height)
        }
    }

    @Test
    fun `downscales so the long edge fits`() {
        assertNotNull(VisionImageLoader.load(fixture, maxLongEdgePx = 600)).use {
            assertEquals(600, it.width)
            assertEquals(450, it.height)
        }
    }

    @Test
    fun `missing files and non-images do not load`() {
        assertNull(VisionImageLoader.load("/nonexistent/photo.jpg"))
        assertNull(VisionImageLoader.load("relative/photo.jpg"))
        assertNull(VisionImageLoader.decode(ByteArray(16)))
        assertNull(VisionImageLoader.decode(ByteArray(0)))
    }

    @Test
    fun `finds the subject and masks it`() {
        assertNotNull(VisionImageLoader.load(fixture)).use { raster ->
            VisionForegroundSession.run(raster).getOrThrow().use { session ->
                assertTrue(session.instanceLabels.isNotEmpty(), "Vision found no instance")
                assertTrue(session.instanceLabels.all { it > 0 })
                val label = assertNotNull(session.labelAt(0.5f, 0.6f), "no instance under the blanket")
                assertNull(session.labelAt(0.02f, 0.02f), "the corner should be background")
                val mask = session.mask(setOf(label)).getOrThrow()
                assertEquals(raster.width * raster.height, mask.size)
                val coverage = mask.count { (it.toInt() and 0xFF) >= 128 }.toDouble() / mask.size
                assertTrue(coverage in 0.1..0.8, "coverage $coverage")
                assertTrue((mask[540 * raster.width + 600].toInt() and 0xFF) >= 128)
            }
        }
    }

    @Test
    fun `labels and masks are not flipped vertically`() {
        assertNotNull(VisionImageLoader.load(fixture)).use { raster ->
            VisionForegroundSession.run(raster).getOrThrow().use { session ->
                // The lower-left fold of the blanket, and the forest at its vertical mirror image.
                val label = assertNotNull(session.labelAt(0.25f, 0.75f), "no instance on the lower-left blanket")
                assertNull(session.labelAt(0.25f, 0.25f), "the mirrored point should be background")
                val mask = session.mask(setOf(label)).getOrThrow()
                assertTrue((mask[675 * raster.width + 300].toInt() and 0xFF) >= 128, "the blanket is masked out")
                assertEquals(0, mask[225 * raster.width + 300].toInt() and 0xFF, "the forest is masked in")
            }
        }
    }

    @Test
    fun `an empty selection masks nothing`() {
        assertNotNull(VisionImageLoader.load(fixture)).use { raster ->
            VisionForegroundSession.run(raster).getOrThrow().use { session ->
                assertTrue(session.mask(emptySet()).getOrThrow().all { it.toInt() == 0 })
            }
        }
    }

    @Test
    fun `labels that are not instances of the photo fail`() {
        assertNotNull(VisionImageLoader.load(fixture)).use { raster ->
            VisionForegroundSession.run(raster).getOrThrow().use { session ->
                val outside = session.instanceLabels.max() + 1
                listOf(setOf(0), setOf(-1), setOf(outside), setOf(session.instanceLabels.first(), outside)).forEach { labels ->
                    val result = session.mask(labels)
                    assertIs<IllegalArgumentException>(result.exceptionOrNull(), "masking $labels should fail")
                }
            }
        }
    }

    @Test
    fun `a closed raster cannot start a session`() {
        val raster = assertNotNull(VisionImageLoader.load(fixture))
        raster.close()

        assertFailsWith<IllegalStateException> { VisionForegroundSession.run(raster) }
    }

    @Test
    fun `closing the raster before the session leaves its masks generatable`() {
        val raster = assertNotNull(VisionImageLoader.load(fixture))
        val width = raster.width
        val height = raster.height
        VisionForegroundSession.run(raster).getOrThrow().use { session ->
            val label = assertNotNull(session.labelAt(0.5f, 0.6f), "no instance under the blanket")
            raster.close()

            val mask = session.mask(setOf(label)).getOrThrow()

            assertEquals(width * height, mask.size)
            assertTrue((mask[540 * width + 600].toInt() and 0xFF) >= 128, "the blanket is masked out")
            assertEquals(0, mask[225 * width + 300].toInt() and 0xFF, "the forest is masked in")
        }
    }

    @Test
    fun `closing the session before the raster leaves the raster usable`() {
        assertNotNull(VisionImageLoader.load(fixture)).use { raster ->
            VisionForegroundSession.run(raster).getOrThrow().close()

            VisionForegroundSession.run(raster).getOrThrow().use { second ->
                assertTrue(second.instanceLabels.isNotEmpty(), "Vision found no instance after the first session closed")
            }
        }
    }

    @Test
    fun `closing a session releases the reference it took on the photo`() {
        assertNotNull(VisionImageLoader.load(fixture)).use { raster ->
            val session = VisionForegroundSession.run(raster).getOrThrow()
            val before = CFGetRetainCount(raster.image)

            session.close()

            val after = CFGetRetainCount(raster.image)
            assertTrue(after < before, "retain count went from $before to $after, so closing released nothing")
        }
    }

    @Test
    fun `closing a session twice is harmless`() {
        assertNotNull(VisionImageLoader.load(fixture)).use { raster ->
            val session = VisionForegroundSession.run(raster).getOrThrow()

            session.close()
            session.close()

            VisionForegroundSession.run(raster).getOrThrow().use { second ->
                assertTrue(second.instanceLabels.isNotEmpty())
            }
        }
    }

    @Test
    fun `a closed session cannot mask`() {
        assertNotNull(VisionImageLoader.load(fixture)).use { raster ->
            val session = VisionForegroundSession.run(raster).getOrThrow()
            val label = session.instanceLabels.first()
            session.close()

            assertFailsWith<IllegalStateException> { session.mask(setOf(label)) }
        }
    }
}

internal fun fixturePath(name: String): String {
    val directory =
        requireNotNull(getenv("STICKER_VISION_FIXTURES")?.toKString()) {
            "STICKER_VISION_FIXTURES is unset; run through Gradle"
        }
    return "$directory/$name"
}

private fun samePixel(
    a: VisionRaster,
    ax: Int,
    ay: Int,
    b: VisionRaster,
    bx: Int,
    by: Int,
): Boolean {
    val aOffset = (ay * a.width + ax) * 4
    val bOffset = (by * b.width + bx) * 4
    return (0 until 4).all { channel ->
        abs((a.rgba[aOffset + channel].toInt() and 0xFF) - (b.rgba[bOffset + channel].toInt() and 0xFF)) <= 2
    }
}

private fun readFile(path: String): ByteArray {
    val data = requireNotNull(NSData.dataWithContentsOfFile(path)) { "Cannot read $path" }
    val bytes = ByteArray(data.length.toInt())
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
    return bytes
}
