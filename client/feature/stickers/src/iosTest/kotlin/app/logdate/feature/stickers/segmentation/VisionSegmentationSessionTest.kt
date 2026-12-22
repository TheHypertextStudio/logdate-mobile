package app.logdate.feature.stickers.segmentation

import app.logdate.client.stickerkit.AlphaMask
import app.logdate.feature.stickers.vision.VisionException
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisionSegmentationSessionTest {
    @Test
    fun `every Vision instance becomes a subject`() =
        runTest {
            val session = session(halves())

            val subjects = session.subjects().getOrThrow()

            assertEquals(listOf(1, 2), subjects.map { it.id })
            assertEquals(255, subjects[0].mask[0, 0])
            assertEquals(0, subjects[0].mask[7, 0])
            assertTrue(subjects.all { it.score == 1f })
        }

    @Test
    fun `a tap picks the instance under it`() =
        runTest {
            val session = session(halves())

            val picked = assertNotNull(session.pick(NormalizedPoint(0.9f, 0.5f)).getOrThrow())

            assertEquals(255, picked[7, 0])
            assertEquals(0, picked[0, 0])
        }

    @Test
    fun `a tap on the background picks nothing which is a success`() =
        runTest {
            assertNull(session(halves(background = true)).pick(NormalizedPoint(0.5f, 0.5f)).getOrThrow())
        }

    @Test
    fun `a tap reports why Vision failed instead of picking nothing`() =
        runTest {
            val session = solidSession { Result.failure(VisionException(9, "Could not create inference context")) }

            val error = assertIs<SegmentationException>(session.pick(NormalizedPoint(0.5f, 0.5f)).exceptionOrNull()).error

            assertEquals(SegmentationError.Unexpected("Apple Vision error 9: Could not create inference context"), error)
        }

    @Test
    fun `Vision failures surface as segmentation errors`() =
        runTest {
            val session = solidSession { Result.failure(VisionException(9, "Could not create inference context")) }

            val error = assertIs<SegmentationException>(session.subjects().exceptionOrNull()).error

            assertEquals(SegmentationError.Unexpected("Apple Vision error 9: Could not create inference context"), error)
        }

    @Test
    fun `nothing standing out is an empty list`() =
        runTest {
            assertTrue(session(FakeInstances(labels = emptyList())).subjects().getOrThrow().isEmpty())
        }

    @Test
    fun `Vision runs once per session`() =
        runTest {
            var runs = 0
            val session =
                solidSession {
                    runs++
                    Result.success(halves())
                }

            session.subjects().getOrThrow()
            session.pick(NormalizedPoint(0.9f, 0.5f)).getOrThrow()
            session.subjects().getOrThrow()

            assertEquals(1, runs)
        }

    @Test
    fun `a retry after Vision fails runs Vision again and can succeed`() =
        runTest {
            val outcomes =
                ArrayDeque(
                    listOf<Result<ForegroundInstances>>(
                        Result.failure(VisionException(9, "Could not create inference context")),
                        Result.success(halves()),
                    ),
                )
            val session = solidSession { outcomes.removeFirst() }

            assertIs<SegmentationException>(session.subjects().exceptionOrNull())
            val subjects = session.subjects().getOrThrow()

            assertEquals(listOf(1, 2), subjects.map { it.id })
            assertTrue(outcomes.isEmpty())
        }

    @Test
    fun `a failed mask releases Vision and a retry runs it again`() =
        runTest {
            val failing = halves(maskFails = true)
            val working = halves()
            val outcomes = ArrayDeque(listOf<ForegroundInstances>(failing, working))
            val session = solidSession { Result.success(outcomes.removeFirst()) }

            val error = assertIs<SegmentationException>(session.subjects().exceptionOrNull()).error
            assertEquals(SegmentationError.Unexpected("Apple Vision error 4: Could not scale the mask"), error)
            assertEquals(1, failing.closes)

            assertEquals(listOf(1, 2), session.subjects().getOrThrow().map { it.id })
        }

    @Test
    fun `Vision is released once its masks are copied and taps still pick`() =
        runTest {
            val instances = halves()
            var photoReleased = false
            val session =
                VisionSegmentationSession(
                    redRaster(),
                    findInstances = { Result.success(instances) },
                    onClose = { photoReleased = true },
                )

            session.subjects().getOrThrow()

            assertEquals(1, instances.closes)
            assertEquals(false, photoReleased)
            assertNotNull(session.pick(NormalizedPoint(0.1f, 0.5f)).getOrThrow())
            session.close()
            assertEquals(1, instances.closes)
            assertTrue(photoReleased)
        }

    @Test
    fun `closing during detection releases Vision before the photo`() =
        runTest {
            val events = mutableListOf<String>()
            val instances = halves(onClose = { events += "vision" })
            var openSession: VisionSegmentationSession? = null
            val session =
                VisionSegmentationSession(
                    redRaster(),
                    findInstances = {
                        openSession?.close()
                        events += "closed"
                        Result.success(instances)
                    },
                    onClose = { events += "photo" },
                )
            openSession = session

            val error = assertIs<SegmentationException>(session.subjects().exceptionOrNull()).error

            assertEquals(SegmentationError.Unexpected("the sticker session is closed"), error)
            assertEquals(listOf("closed", "vision", "photo"), events)
        }

    @Test
    fun `prompts are not offered`() =
        runTest {
            assertNull(session(halves()).prompt(SegmentationPrompt.Point(NormalizedPoint(0.5f, 0.5f))).getOrThrow())
        }

    @Test
    fun `renders a trimmed PNG cutout`() =
        runTest {
            val mask = AlphaMask(8, 4, ByteArray(32) { if (it % 8 < 4) 0xFF.toByte() else 0 })

            val cutout = assertNotNull(session(halves()).renderCutout(mask, maxLongEdgePx = 1024).getOrThrow())

            assertEquals("image/png", cutout.mimeType)
            assertEquals(6, cutout.width)
            assertEquals(4, cutout.height)
            assertEquals(6, cutout.mask.width)
            assertContentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47), cutout.bytes.copyOfRange(0, 4))
            assertEquals(ArtworkDigest.sha256Hex(cutout.bytes), cutout.sha256)
            val decoded = Bitmap.makeFromImage(Image.makeFromEncoded(cutout.bytes))
            assertEquals(6, decoded.width)
            assertEquals(0xFFFF0000.toInt(), decoded.getColor(0, 0))
            assertEquals(0, decoded.getColor(5, 0) ushr 24)
        }

    @Test
    fun `a half covered pixel keeps its full colour at half alpha in the PNG`() =
        runTest {
            val mask = AlphaMask(8, 4, ByteArray(32) { 0x80.toByte() })

            val cutout = assertNotNull(session(halves()).renderCutout(mask).getOrThrow())

            val decoded = Bitmap.makeFromImage(Image.makeFromEncoded(cutout.bytes))
            assertEquals(0x80FF0000.toInt(), decoded.getColor(0, 0))
            assertEquals(0x80FF0000.toInt(), decoded.getColor(7, 3))
        }

    @Test
    fun `closing runs the release hook once however often it is called`() {
        var released = 0
        val session = VisionSegmentationSession(redRaster(), findInstances = { Result.success(halves()) }, onClose = { released++ })

        session.close()
        session.close()

        assertEquals(1, released)
    }

    @Test
    fun `every call after close fails as a closed session instead of finding nothing`() =
        runTest {
            val session = session(halves())
            session.subjects().getOrThrow()
            session.close()
            val closed = SegmentationError.Unexpected("the sticker session is closed")
            val mask = AlphaMask(8, 4, ByteArray(32) { 0xFF.toByte() })

            assertEquals(closed, assertIs<SegmentationException>(session.subjects().exceptionOrNull()).error)
            assertEquals(closed, assertIs<SegmentationException>(session.pick(NormalizedPoint(0.9f, 0.5f)).exceptionOrNull()).error)
            assertEquals(
                closed,
                assertIs<SegmentationException>(
                    session.prompt(SegmentationPrompt.Point(NormalizedPoint(0.5f, 0.5f))).exceptionOrNull(),
                ).error,
            )
            assertEquals(closed, assertIs<SegmentationException>(session.renderCutout(mask).exceptionOrNull()).error)
        }
}

/** Instances 1 (left half) and 2 (right half) of an 8x4 photo. */
private fun halves(
    background: Boolean = false,
    maskFails: Boolean = false,
    onClose: () -> Unit = {},
): FakeInstances =
    FakeInstances(
        labels = listOf(1, 2),
        labelUnder = { point ->
            if (background) {
                null
            } else if (point.x < 0.5f) {
                1
            } else {
                2
            }
        },
        maskFails = maskFails,
        onClose = onClose,
    )

private class FakeInstances(
    override val labels: List<Int>,
    private val labelUnder: (NormalizedPoint) -> Int? = { null },
    private val maskFails: Boolean = false,
    private val onClose: () -> Unit = {},
) : ForegroundInstances {
    var closes = 0
        private set

    override fun labelAt(point: NormalizedPoint): Int? = labelUnder(point)

    override fun mask(labels: Set<Int>): Result<AlphaMask> {
        if (maskFails) return Result.failure(VisionException(4, "Could not scale the mask"))
        return Result.success(
            AlphaMask(8, 4, ByteArray(32) { index -> if ((if (index % 8 < 4) 1 else 2) in labels) 0xFF.toByte() else 0 }),
        )
    }

    override fun close() {
        closes++
        onClose()
    }
}

private fun redRaster(): RgbaRaster =
    RgbaRaster(8, 4, ByteArray(8 * 4 * 4) { index -> if (index % 4 == 1 || index % 4 == 2) 0 else 0xFF.toByte() })

private fun session(instances: ForegroundInstances): VisionSegmentationSession =
    VisionSegmentationSession(redRaster(), findInstances = { Result.success(instances) })

private fun solidSession(findInstances: () -> Result<ForegroundInstances>): VisionSegmentationSession =
    VisionSegmentationSession(redRaster(), findInstances = findInstances)
