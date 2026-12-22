package app.logdate.feature.stickers.segmentation

import android.graphics.Bitmap
import app.logdate.client.stickerkit.AlphaMask
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentationResult
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.OutputStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MlKitSegmentationSessionTest {
    private val bitmap: Bitmap = testBitmap(width = 4, height = 4)
    private val segmenter = mockk<SubjectSegmenter>()
    private var segmentersCreated = 0
    private var segmentersClosed = 0

    @BeforeTest
    fun setUp() {
        stubInputImages()
        every { segmenter.close() } answers { segmentersClosed++ }
    }

    @AfterTest
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `subjects are detected once per session and served from the cache`() =
        runTest {
            detects(testResult(subject(startX = 0, startY = 0, confidence = 0.9f)))
            val session = session()

            val first = session.subjects().getOrThrow()
            val second = session.subjects().getOrThrow()

            assertEquals(1, first.size)
            assertSame(first, second)
            verify(exactly = 1) { segmenter.process(any<InputImage>()) }
        }

    @Test
    fun `a detected subject has the session's size, its bounds and the mean confidence of its pixels`() =
        runTest {
            detects(testResult(subject(startX = 1, startY = 2, confidence = 0.8f)))

            val candidate = session().subjects().getOrThrow().single()

            assertEquals(0, candidate.id)
            assertEquals(4, candidate.mask.width)
            assertEquals(4, candidate.mask.height)
            assertEquals(1, candidate.bounds.left)
            assertEquals(2, candidate.bounds.top)
            assertEquals(3, candidate.bounds.right)
            assertEquals(4, candidate.bounds.bottom)
            assertEquals(0.8f, candidate.score, 0.0001f)
        }

    @Test
    fun `pick returns the strongest subject under the point`() =
        runTest {
            detects(
                testResult(
                    subject(startX = 0, startY = 0, confidence = 0.6f),
                    subject(startX = 1, startY = 1, confidence = 0.9f),
                ),
            )
            val session = session()
            val strongest = session.subjects().getOrThrow()[1]

            assertSame(strongest.mask, session.pick(NormalizedPoint(0.4f, 0.4f)).getOrThrow())
        }

    @Test
    fun `pick finds nothing where no subject is, which is a success`() =
        runTest {
            detects(testResult(subject(startX = 0, startY = 0, confidence = 0.9f)))

            assertNull(session().pick(NormalizedPoint(0.9f, 0.9f)).getOrThrow())
        }

    @Test
    fun `pick reports why detection failed instead of finding nothing`() =
        runTest {
            val session = MlKitSegmentationSession(bitmap, createSegmenter = { notRunnable(SegmentationError.ModelNotReady) })

            assertEquals(SegmentationError.ModelNotReady, session.pick(NormalizedPoint(0.5f, 0.5f)).segmentationError())
        }

    @Test
    fun `a subject without a confidence mask fails detection with its own error`() =
        runTest {
            detects(testResult(testSubject(startX = 0, startY = 0, width = 2, height = 2, confidences = null)))

            val error = session().subjects().segmentationError()

            assertEquals(SegmentationError.Unexpected("ML Kit returned subject 0 without a confidence mask"), error)
        }

    @Test
    fun `a confidence mask whose size is not the subject's fails detection instead of shifting the mask`() =
        runTest {
            detects(testResult(testSubject(startX = 0, startY = 0, width = 2, height = 2, confidences = FloatArray(3) { 0.9f })))

            val error = assertIs<SegmentationError.Unexpected>(session().subjects().segmentationError())

            assertEquals("ML Kit returned 3 confidence values for subject 0, which is 2x2 (4 pixels)", error.message)
        }

    @Test
    fun `a subject with no pixel at half confidence is ignored and the others stay`() =
        runTest {
            detects(
                testResult(
                    subject(startX = 0, startY = 0, confidence = 0.3f),
                    subject(startX = 2, startY = 2, confidence = 0.9f),
                ),
            )

            assertEquals(listOf(1), session().subjects().getOrThrow().map { it.id })
        }

    @Test
    fun `nothing detected is an empty list, not a failure`() =
        runTest {
            detects(testResult())

            assertEquals(emptyList(), session().subjects().getOrThrow())
        }

    @Test
    fun `ML Kit reporting the model unavailable fails as model not ready`() =
        runTest {
            every { segmenter.process(any<InputImage>()) } returns
                Tasks.forException(mlKitException(MlKitException.UNAVAILABLE, "Waiting for the module"))

            assertEquals(SegmentationError.ModelNotReady, session().subjects().segmentationError())
        }

    @Test
    fun `a Play services error fails as Play services missing`() =
        runTest {
            every { segmenter.process(any<InputImage>()) } returns
                Tasks.forException(ApiException(Status(ConnectionResult.SERVICE_DISABLED)))

            assertEquals(SegmentationError.PlayServicesMissing, session().subjects().segmentationError())
        }

    @Test
    fun `any other ML Kit failure keeps its message and is not cached`() =
        runTest {
            every { segmenter.process(any<InputImage>()) } returnsMany
                listOf(
                    Tasks.forException(IllegalStateException("out of memory")),
                    Tasks.forResult(testResult(subject(startX = 0, startY = 0, confidence = 0.9f))),
                )
            val session = session()

            assertEquals(SegmentationError.Unexpected("out of memory"), session.subjects().segmentationError())
            assertEquals(1, session.subjects().getOrThrow().size)
        }

    @Test
    fun `a task ML Kit cancelled is a failure when the caller is still active`() =
        runTest {
            every { segmenter.process(any<InputImage>()) } returns Tasks.forCanceled()

            assertIs<SegmentationError.Unexpected>(session().subjects().segmentationError())
        }

    @Test
    fun `a segmenter that cannot be created fails as an unexpected error`() =
        runTest {
            val session = MlKitSegmentationSession(bitmap, createSegmenter = { error("ML Kit is not initialized") })

            assertEquals(SegmentationError.Unexpected("ML Kit is not initialized"), session.subjects().segmentationError())
        }

    @Test
    fun `a segmenter that may not run is reported as it is and retried on the next call`() =
        runTest {
            detects(testResult(subject(startX = 0, startY = 0, confidence = 0.9f)))
            var model = SegmentationError.ModelNotReady as SegmentationError?
            val session =
                MlKitSegmentationSession(
                    bitmap,
                    createSegmenter = { model?.let(::notRunnable) ?: created() },
                )

            assertEquals(SegmentationError.ModelNotReady, session.subjects().segmentationError())
            verify(exactly = 0) { segmenter.process(any<InputImage>()) }

            model = null

            assertEquals(1, session.subjects().getOrThrow().size)
        }

    @Test
    fun `cancelling detection is not a failure and leaves the session usable`() =
        runTest {
            every { segmenter.process(any<InputImage>()) } returnsMany
                listOf(
                    TaskCompletionSource<SubjectSegmentationResult>().task,
                    Tasks.forResult(testResult(subject(startX = 0, startY = 0, confidence = 0.9f))),
                )
            val session = session()
            var outcome: Result<List<SubjectCandidate>>? = null
            val detecting = launch { outcome = session.subjects() }
            runCurrent()

            detecting.cancelAndJoin()

            assertTrue(detecting.isCancelled)
            assertNull(outcome)
            assertEquals(1, session.subjects().getOrThrow().size)
        }

    @Test
    fun `no tap or scribble selects anything because ML Kit cannot prompt, which is a success`() =
        runTest {
            val session = session()

            assertNull(session.prompt(SegmentationPrompt.Point(NormalizedPoint(0.5f, 0.5f))).getOrThrow())
            assertNull(
                session.prompt(SegmentationPrompt.Scribble(listOf(NormalizedPoint(0.1f, 0.1f), NormalizedPoint(0.9f, 0.9f)))).getOrThrow(),
            )
        }

    @Test
    fun `the session creates its segmenter on first detection, keeps it and closes it with the session`() =
        runTest {
            detects(testResult(subject(startX = 0, startY = 0, confidence = 0.9f)))
            val session = session()
            assertEquals(0, segmentersCreated)

            session.subjects().getOrThrow()
            session.subjects().getOrThrow()

            assertEquals(1, segmentersCreated)
            assertEquals(0, segmentersClosed)

            session.close()

            assertEquals(1, segmentersClosed)
        }

    @Test
    fun `closing a session that never detected creates and closes nothing`() {
        val session = session()

        session.close()

        assertEquals(0, segmentersCreated)
        assertEquals(0, segmentersClosed)
    }

    @Test
    fun `closing twice closes the segmenter once and never recycles the bitmap the preview may still show`() =
        runTest {
            detects(testResult(subject(startX = 0, startY = 0, confidence = 0.9f)))
            val session = session()
            session.subjects().getOrThrow()

            session.close()
            session.close()

            assertEquals(1, segmentersClosed)
            verify(exactly = 0) { bitmap.recycle() }
        }

    @Test
    fun `every call after close fails as a closed session instead of finding nothing`() =
        runTest {
            detects(testResult(subject(startX = 0, startY = 0, confidence = 0.9f)))
            val session = session()
            session.subjects().getOrThrow()
            session.close()
            val closed = SegmentationError.Unexpected("the sticker session is closed")

            assertEquals(closed, session.subjects().segmentationError())
            assertEquals(closed, session.pick(NormalizedPoint(0.5f, 0.5f)).segmentationError())
            assertEquals(closed, session.prompt(SegmentationPrompt.Point(NormalizedPoint(0.5f, 0.5f))).segmentationError())
            assertEquals(closed, session.renderCutout(opaqueMask()).segmentationError())
            verify(exactly = 1) { segmenter.process(any<InputImage>()) }
        }

    @Test
    fun `closing during detection discards its result and closes the segmenter when it ends`() =
        runTest {
            val pending = TaskCompletionSource<SubjectSegmentationResult>()
            every { segmenter.process(any<InputImage>()) } returns pending.task
            val session = session()
            var outcome: Result<List<SubjectCandidate>>? = null
            val detecting = launch { outcome = session.subjects() }
            runCurrent()

            session.close()

            assertEquals(0, segmentersClosed)

            pending.setResult(testResult(subject(startX = 0, startY = 0, confidence = 0.9f)))
            detecting.join()

            assertEquals(SegmentationError.Unexpected("the sticker session is closed"), assertNotNull(outcome).segmentationError())
            assertEquals(1, segmentersClosed)
            assertEquals(SegmentationError.Unexpected("the sticker session is closed"), session.subjects().segmentationError())
            verify(exactly = 1) { segmenter.process(any<InputImage>()) }
        }

    @Test
    fun `a cut-out is encoded as lossless WebP from the trimmed photo`() =
        runTest {
            val encoded = encoderWrites(byteArrayOf(1, 2, 3))

            val artwork = assertNotNull(session().renderCutout(opaqueMask(left = 1, top = 1, right = 3, bottom = 3)).getOrThrow())

            assertContentEquals(byteArrayOf(1, 2, 3), artwork.bytes)
            assertEquals("image/webp", artwork.mimeType)
            assertEquals(ArtworkDigest.sha256Hex(byteArrayOf(1, 2, 3)), artwork.sha256)
            assertEquals(4, artwork.width)
            assertEquals(4, artwork.height)
            verify(exactly = 1) { encoded.recycle() }
        }

    @Test
    fun `an encoder that fails is reported instead of reading as no cut-out`() =
        runTest {
            val encoded = mockk<Bitmap>(relaxed = true)
            every { encoded.compress(any(), any(), any<OutputStream>()) } returns false
            mockkStatic(Bitmap::class)
            every { Bitmap.createBitmap(any<Int>(), any<Int>(), any<Bitmap.Config>()) } returns encoded

            val error = session().renderCutout(opaqueMask()).segmentationError()

            assertEquals(SegmentationError.Unexpected("could not encode the sticker artwork"), error)
            verify(exactly = 1) { encoded.recycle() }
        }

    @Test
    fun `a bitmap that cannot be created is reported as an encoding failure`() =
        runTest {
            mockkStatic(Bitmap::class)
            every { Bitmap.createBitmap(any<Int>(), any<Int>(), any<Bitmap.Config>()) } throws
                IllegalArgumentException("width and height must be > 0")

            val error = session().renderCutout(opaqueMask()).segmentationError()

            assertEquals(SegmentationError.Unexpected("could not encode the sticker artwork"), error)
        }

    @Test
    fun `an encoder that throws is reported and still releases its bitmap`() =
        runTest {
            val failures =
                mapOf<String, (Bitmap) -> Unit>(
                    "copying the pixels" to {
                        every {
                            it.copyPixelsFromBuffer(
                                any(),
                            )
                        } throws IllegalArgumentException("buffer too small")
                    },
                    "compressing" to
                        { every { it.compress(any(), any(), any<OutputStream>()) } throws IllegalStateException("encoder died") },
                )

            for ((step, breakStep) in failures) {
                val encoded = mockk<Bitmap>(relaxed = true)
                breakStep(encoded)
                mockkStatic(Bitmap::class)
                every { Bitmap.createBitmap(any<Int>(), any<Int>(), any<Bitmap.Config>()) } returns encoded

                val error = session().renderCutout(opaqueMask()).segmentationError()

                assertEquals(SegmentationError.Unexpected("could not encode the sticker artwork"), error, "failure while $step")
                verify(exactly = 1) { encoded.recycle() }
            }
        }

    @Test
    fun `cancelling while the artwork is encoded is not reported as an encoding failure`() =
        runTest {
            val encoded = mockk<Bitmap>(relaxed = true)
            every { encoded.compress(any(), any(), any<OutputStream>()) } throws CancellationException("cancelled")
            mockkStatic(Bitmap::class)
            every { Bitmap.createBitmap(any<Int>(), any<Int>(), any<Bitmap.Config>()) } returns encoded

            assertFailsWith<CancellationException> { session().renderCutout(opaqueMask()) }

            verify(exactly = 1) { encoded.recycle() }
        }

    @Test
    fun `a mask that selects nothing is a successful absence of cut-out and nothing is encoded`() =
        runTest {
            mockkStatic(Bitmap::class)

            assertNull(session().renderCutout(AlphaMask(4, 4, ByteArray(16))).getOrThrow())
            verify(exactly = 0) { Bitmap.createBitmap(any<Int>(), any<Int>(), any<Bitmap.Config>()) }
        }

    private fun session() = MlKitSegmentationSession(bitmap, createSegmenter = ::created)

    private fun created(): Result<SubjectSegmenter> {
        segmentersCreated++
        return Result.success(segmenter)
    }

    private fun notRunnable(error: SegmentationError): Result<SubjectSegmenter> = Result.failure(SegmentationException(error))

    private fun detects(result: SubjectSegmentationResult) {
        every { segmenter.process(any<InputImage>()) } returns Tasks.forResult(result)
    }

    private fun encoderWrites(bytes: ByteArray): Bitmap {
        val encoded = mockk<Bitmap>(relaxed = true)
        every { encoded.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, any(), any<OutputStream>()) } answers {
            thirdArg<OutputStream>().write(bytes)
            true
        }
        every { encoded.recycle() } just runs
        mockkStatic(Bitmap::class)
        every { Bitmap.createBitmap(any<Int>(), any<Int>(), any<Bitmap.Config>()) } returns encoded
        return encoded
    }

    /** A mask of the session's size that is opaque inside the given rectangle. */
    private fun opaqueMask(
        left: Int = 0,
        top: Int = 0,
        right: Int = 4,
        bottom: Int = 4,
    ) = AlphaMask(
        width = 4,
        height = 4,
        alpha = ByteArray(16) { index -> if (index % 4 in left until right && index / 4 in top until bottom) 0xFF.toByte() else 0 },
    )

    /** A 2x2 subject at ([startX], [startY]) whose pixels all have [confidence]. */
    private fun subject(
        startX: Int,
        startY: Int,
        confidence: Float,
    ) = testSubject(startX = startX, startY = startY, width = 2, height = 2, confidences = FloatArray(4) { confidence })
}
