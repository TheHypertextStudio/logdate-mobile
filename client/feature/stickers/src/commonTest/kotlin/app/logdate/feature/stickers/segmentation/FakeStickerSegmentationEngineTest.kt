package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.stickerkit.AlphaMask
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FakeStickerSegmentationEngineTest {
    @Test
    fun `open records the uri and opens a fresh session`() =
        runTest {
            val engine = FakeStickerSegmentationEngine()

            val opened = assertIs<OpenResult.Opened>(engine.open("file:///a.jpg"))

            assertEquals(listOf("file:///a.jpg"), engine.openedUris)
            assertSame(opened.session, engine.sessions.single())
        }

    @Test
    fun `prepare replays the scripted statuses on every collection`() =
        runTest {
            val engine = FakeStickerSegmentationEngine()
            engine.prepareStatuses = flowOf(ModelDownloadStatus.Downloading(1, 2), ModelDownloadStatus.Completed)

            val first = engine.prepare().toList()
            engine.prepare().toList()

            assertEquals(listOf(ModelDownloadStatus.Downloading(1, 2), ModelDownloadStatus.Completed), first)
            assertEquals(2, engine.prepareCollections)
        }

    @Test
    fun `a failed prepare leaves the model tools unavailable until a later prepare completes`() =
        runTest {
            val engine = FakeStickerSegmentationEngine(initialCapabilities = modelTools(Capability.NeedsDownload(bytes = null)))
            engine.prepareStatuses = flowOf(ModelDownloadStatus.Downloading(1, 2), ModelDownloadStatus.NoNetwork)

            engine.prepare().toList()

            val failed = Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED)
            assertEquals(failed, engine.capabilities.value.autoSubjects)
            assertEquals(failed, engine.capabilities.value.pickSubject)
            assertEquals(Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM), engine.capabilities.value.promptAnything)
            assertTrue(engine.capabilities.value.canCreate)

            engine.prepareStatuses = flowOf(ModelDownloadStatus.Completed)
            engine.prepare().toList()

            assertEquals(Capability.Available, engine.capabilities.value.autoSubjects)
            assertEquals(Capability.Available, engine.capabilities.value.pickSubject)
            assertEquals(2, engine.prepareCollections)
        }

    @Test
    fun `the outcome is published before the collector sees its status`() =
        runTest {
            val engine = FakeStickerSegmentationEngine(initialCapabilities = modelTools(Capability.Preparing(ModelDownloadStatus.Idle)))
            engine.prepareStatuses = flowOf(ModelDownloadStatus.OutOfStorage)
            val seen = mutableListOf<Capability>()

            engine.prepare().collect { seen += engine.capabilities.value.autoSubjects }

            assertEquals(listOf<Capability>(Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED)), seen)
        }

    @Test
    fun `preparing never changes a tool that is unavailable for another reason`() =
        runTest {
            val permanent = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING)
            val engine = FakeStickerSegmentationEngine(initialCapabilities = modelTools(permanent))

            engine.prepareStatuses = flowOf(ModelDownloadStatus.Completed)
            engine.prepare().toList()
            engine.prepareStatuses = flowOf(ModelDownloadStatus.UnknownError)
            engine.prepare().toList()

            assertEquals(permanent, engine.capabilities.value.autoSubjects)
            assertEquals(permanent, engine.capabilities.value.pickSubject)
        }

    @Test
    fun `a failed prepare does not take tools that are already available away`() =
        runTest {
            val engine = FakeStickerSegmentationEngine()
            engine.prepareStatuses = flowOf(ModelDownloadStatus.NoNetwork)

            engine.prepare().toList()

            assertEquals(FakeStickerSegmentationEngine.SubjectToolsAvailable, engine.capabilities.value)
        }

    @Test
    fun `a failed prepare demotes both subject tools together`() =
        runTest {
            val engine =
                FakeStickerSegmentationEngine(
                    initialCapabilities =
                        SegmentationCapabilities(
                            autoSubjects = Capability.Preparing(ModelDownloadStatus.Idle),
                            pickSubject = Capability.Available,
                            promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
                        ),
                )
            engine.prepareStatuses = flowOf(ModelDownloadStatus.NoNetwork)

            engine.prepare().toList()

            val failed = Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED)
            assertEquals(failed, engine.capabilities.value.autoSubjects)
            assertEquals(failed, engine.capabilities.value.pickSubject)
        }

    @Test
    fun `demoting the automatic tool leaves a pick tool that is unavailable for another reason alone`() =
        runTest {
            val permanent = Capability.Unavailable(UnavailableReason.PLAY_SERVICES_MISSING)
            val engine =
                FakeStickerSegmentationEngine(
                    initialCapabilities =
                        SegmentationCapabilities(
                            autoSubjects = Capability.Preparing(ModelDownloadStatus.Idle),
                            pickSubject = permanent,
                            promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
                        ),
                )
            engine.prepareStatuses = flowOf(ModelDownloadStatus.NoNetwork)

            engine.prepare().toList()

            assertEquals(Capability.Unavailable(UnavailableReason.MODEL_INSTALL_FAILED), engine.capabilities.value.autoSubjects)
            assertEquals(permanent, engine.capabilities.value.pickSubject)
        }

    @Test
    fun `capabilities can change during a test`() {
        val engine = FakeStickerSegmentationEngine()

        engine.mutableCapabilities.value = SegmentationCapabilities.None

        assertEquals(SegmentationCapabilities.None, engine.capabilities.value)
    }

    private fun modelTools(model: Capability) =
        SegmentationCapabilities(
            autoSubjects = model,
            pickSubject = model,
            promptAnything = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM),
        )

    @Test
    fun `sessions record picks and cutouts`() =
        runTest {
            val session = FakeSegmentationSession()
            val subject = fakeSubject(id = 1, width = 8, height = 8) { x, _ -> x < 4 }
            session.pickHandler = { Result.success(subject.mask) }

            val picked = session.pick(NormalizedPoint(0.25f, 0.5f)).getOrThrow()
            val cutout = assertNotNull(session.renderCutout(subject.mask, maxLongEdgePx = 512).getOrThrow())

            assertSame(subject.mask, picked)
            assertEquals(listOf(NormalizedPoint(0.25f, 0.5f)), session.picks)
            assertEquals(512, session.cutoutRequests.single().maxLongEdgePx)
            assertEquals(64, cutout.sha256.length)
        }

    @Test
    fun `by default a tap finds nothing and a prompt selects nothing while a cut-out succeeds for any mask`() =
        runTest {
            val session = FakeSegmentationSession()
            val mask = AlphaMask(width = 2, height = 2, alpha = ByteArray(4) { 0xFF.toByte() })

            assertNull(session.pick(NormalizedPoint(0.5f, 0.5f)).getOrThrow())
            assertNull(session.prompt(SegmentationPrompt.Point(NormalizedPoint(0.5f, 0.5f))).getOrThrow())
            assertSame(mask, session.renderCutout(mask).getOrThrow()?.mask)
        }

    @Test
    fun `scripted failures reach the caller as failures instead of as nothing`() =
        runTest {
            val session = FakeSegmentationSession()
            val mask = AlphaMask(width = 2, height = 2, alpha = ByteArray(4))
            val failure = SegmentationException(SegmentationError.Unexpected("scripted"))
            session.pickHandler = { Result.failure(failure) }
            session.promptHandler = { Result.failure(failure) }
            session.cutoutHandler = { _, _ -> Result.failure(failure) }

            assertSame(failure, session.pick(NormalizedPoint(0.5f, 0.5f)).exceptionOrNull())
            assertSame(failure, session.prompt(SegmentationPrompt.Point(NormalizedPoint(0.5f, 0.5f))).exceptionOrNull())
            assertSame(failure, session.renderCutout(mask).exceptionOrNull())
        }

    @Test
    fun `subjects wait for the gate`() =
        runTest {
            val session = FakeSegmentationSession()
            val gate = CompletableDeferred<Unit>()
            session.subjectsGate = gate

            val pending = async { session.subjects() }
            runCurrent()
            assertFalse(pending.isCompleted)
            gate.complete(Unit)

            assertTrue(pending.await().getOrThrow().isEmpty())
            assertEquals(1, session.subjectsCalls)
        }

    @Test
    fun `closing is recorded`() {
        val session = FakeSegmentationSession()

        session.close()

        assertTrue(session.closed)
    }

    @Test
    fun `every call after close fails as a closed session without reaching the scripted handlers`() =
        runTest {
            val session = FakeSegmentationSession()
            val mask = AlphaMask(width = 2, height = 2, alpha = ByteArray(4) { 0xFF.toByte() })
            var handled = 0
            session.pickHandler = { handled++.let { Result.success(null) } }
            session.promptHandler = { handled++.let { Result.success(null) } }
            session.cutoutHandler = { _, _ -> handled++.let { Result.success(null) } }
            session.close()
            val closed = SegmentationError.Unexpected("the sticker session is closed")

            assertEquals(closed, session.subjects().carriedError())
            assertEquals(closed, session.pick(NormalizedPoint(0.5f, 0.5f)).carriedError())
            assertEquals(closed, session.prompt(SegmentationPrompt.Point(NormalizedPoint(0.5f, 0.5f))).carriedError())
            assertEquals(closed, session.renderCutout(mask).carriedError())
            assertEquals(0, handled)
        }

    @Test
    fun `calls made after close are still recorded`() =
        runTest {
            val session = FakeSegmentationSession()
            val mask = AlphaMask(width = 2, height = 2, alpha = ByteArray(4))
            session.close()

            session.subjects()
            session.pick(NormalizedPoint(0.25f, 0.5f))
            session.prompt(SegmentationPrompt.Point(NormalizedPoint(0.75f, 0.5f)))
            session.renderCutout(mask, maxLongEdgePx = 256)

            assertEquals(1, session.subjectsCalls)
            assertEquals(listOf(NormalizedPoint(0.25f, 0.5f)), session.picks)
            assertEquals(listOf<SegmentationPrompt>(SegmentationPrompt.Point(NormalizedPoint(0.75f, 0.5f))), session.prompts)
            assertEquals(256, session.cutoutRequests.single().maxLongEdgePx)
        }

    @Test
    fun `closing while subjects wait for the gate discards the detection like the real sessions`() =
        runTest {
            val session = FakeSegmentationSession()
            session.subjectsResult = Result.success(listOf(fakeSubject(id = 0, width = 8, height = 8) { x, _ -> x < 4 }))
            val gate = CompletableDeferred<Unit>()
            session.subjectsGate = gate
            val pending = async { session.subjects() }
            runCurrent()

            session.close()
            gate.complete(Unit)

            assertEquals(SegmentationError.Unexpected("the sticker session is closed"), pending.await().carriedError())
        }
}

private fun Result<*>.carriedError(): SegmentationError = assertIs<SegmentationException>(exceptionOrNull()).error
