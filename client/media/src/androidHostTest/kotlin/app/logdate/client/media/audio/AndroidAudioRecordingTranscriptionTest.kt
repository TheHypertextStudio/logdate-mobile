package app.logdate.client.media.audio

import app.logdate.client.media.audio.transcription.TranscriptionFailure
import app.logdate.client.media.audio.transcription.TranscriptionResult
import app.logdate.client.media.audio.transcription.TranscriptionStartResult
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionWorkToken
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
internal class AndroidAudioRecordingTranscriptionTest : RecordingManagerTestFixture() {
    @Test
    fun `stop still returns the file when transcription teardown throws`() =
        testScope.runTest {
            val transcription = FakeTranscriptionService(stopThrows = true)
            val manager = buildManager(transcription)
            startAndConfirm(manager)
            controller.stopResult = "/recordings/two.m4a"

            val path = manager.stopRecording()
            advanceUntilIdle()

            assertEquals("/recordings/two.m4a", path)
            assertFalse(manager.isRecording)
        }

    @Test
    fun `stop hands back the recording without waiting for a slow transcription teardown`() =
        testScope.runTest {
            val stopGate = CompletableDeferred<Unit>()
            val repository = FakeTranscriptionRepository()
            val noteId = Uuid.random()
            val transcription =
                FakeTranscriptionService(
                    stopGate = stopGate,
                    liveStopResult = TranscriptionResult.Success("The last words", isFinal = true),
                )
            val manager = buildManager(transcription, repository)
            startAndConfirm(manager, noteId)
            controller.stopResult = "/recordings/cold-model.m4a"

            var path: String? = null
            val stopper = launch { path = manager.stopRecording() }
            advanceTimeBy(AndroidAudioRecordingManager.TRANSCRIPTION_HANDOFF_TIMEOUT + 1.seconds)
            runCurrent()

            assertTrue(stopper.isCompleted, "A speech model that is still loading must not hold the recording")
            assertEquals("/recordings/cold-model.m4a", path)
            assertFalse(manager.isRecording)
            assertFalse(controller.microphoneActive)

            stopGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(noteId to "The last words", repository.nextUpdate.await())
        }

    @Test
    fun `a slow transcription teardown does not block the next recording`() =
        testScope.runTest {
            val stopGate = CompletableDeferred<Unit>()
            val order = mutableListOf<String>()
            val manager = buildManager(FakeTranscriptionService(stopGate = stopGate, callOrder = order))
            startAndConfirm(manager)
            controller.stopResult = "/recordings/first.m4a"
            val stopper = launch { manager.stopRecording() }
            advanceTimeBy(AndroidAudioRecordingManager.TRANSCRIPTION_HANDOFF_TIMEOUT + 1.seconds)
            runCurrent()
            stopper.join()
            assertEquals(listOf("startLiveTranscription"), order)
            order.clear()

            var started: Boolean? = null
            val next = launch { started = manager.startRecording(Uuid.random()) }
            runCurrent()
            controller.connect(RecordingServiceState(isRecording = true))
            runCurrent()

            assertEquals(true, started, "The next recording must start while the previous transcript is still finishing")
            next.join()
            assertTrue(order.isEmpty(), "The next live transcription must wait for the previous one to stop")

            stopGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf("stopLiveTranscription", "startLiveTranscription"), order)
            controller.stopResult = "/recordings/second.m4a"
            assertEquals("/recordings/second.m4a", manager.stopRecording())
        }

    @Test
    fun `rebinding the same transcription service does not restart its warm-up`() =
        testScope.runTest {
            val transcription = FakeTranscriptionService()
            val manager = buildManager(transcription)
            advanceUntilIdle()
            assertEquals(1, transcription.warmUpCalls)

            manager.setTranscriptionService(transcription)
            manager.setTranscriptionService(transcription)
            advanceUntilIdle()

            assertEquals(1, transcription.warmUpCalls)
        }

    @Test
    fun `start does not wait on transcription setup to report the recorder is running`() =
        testScope.runTest {
            val startGate = CompletableDeferred<Unit>()
            val manager = buildManager(FakeTranscriptionService(startGate = startGate))

            var result: Boolean? = null
            val starter = launch { result = manager.startRecording(Uuid.random()) }
            runCurrent()
            controller.connect(RecordingServiceState(isRecording = true))
            advanceUntilIdle()

            assertEquals(true, result, "Recording must be confirmed without waiting on a second microphone acquisition")
            starter.join()

            startGate.complete(Unit)
            advanceUntilIdle()
        }

    @Test
    fun `stop right after start waits for transcription setup before tearing it down`() =
        testScope.runTest {
            val startGate = CompletableDeferred<Unit>()
            val order = mutableListOf<String>()
            val manager = buildManager(FakeTranscriptionService(startGate = startGate, callOrder = order))
            controller.stopResult = "/recordings/quick.m4a"

            startAndConfirm(manager)
            val stopper = launch { manager.stopRecording() }
            runCurrent()

            assertTrue(order.isEmpty(), "Stop must not race a transcription start still in flight")

            startGate.complete(Unit)
            advanceUntilIdle()
            stopper.join()

            assertEquals(listOf("startLiveTranscription", "stopLiveTranscription"), order)
        }

    @Test
    fun `a recording without a live transcription start does not adopt a previous stop replay`() =
        testScope.runTest {
            val transcription =
                FakeTranscriptionService(
                    liveStartResult = TranscriptionStartResult.Failed(TranscriptionFailure.NotAvailable),
                    liveStopResult = TranscriptionResult.Success("A previous note's transcript", isFinal = true),
                )
            val manager = buildManager(transcription)
            startAndConfirm(manager)
            manager.stopRecording()
            runCurrent()

            assertNull(manager.getTranscriptionFlow().first())
        }

    @Test
    fun `outgoing live refinement stays with its note while a new recorder awaits confirmation`() =
        testScope.runTest {
            val repository = FakeTranscriptionRepository()
            val transcription = FakeTranscriptionService()
            val manager = buildManager(transcription, repository)
            val firstNoteId = Uuid.random()
            startAndConfirm(manager, firstNoteId)
            manager.stopRecording()
            val secondNoteId = Uuid.random()
            val starter = launch { manager.startRecording(secondNoteId) }
            runCurrent()
            assertEquals(secondNoteId, manager.currentRecordingTargetNoteId)
            assertFalse(manager.isRecording)

            transcription.emit(TranscriptionResult.Success("First note's final refinement", isFinal = true))
            runCurrent()
            controller.connect(RecordingServiceState(isRecording = true))
            runCurrent()
            starter.join()
            val saved = repository.nextUpdate.await()

            assertEquals(firstNoteId, saved.first)
            assertEquals("First note's final refinement", saved.second)
            assertNull(manager.getTranscriptionFlow().first(), "An outgoing refinement must not appear in the new recording")
        }

    @Test
    fun `start does not wait for transcript ownership capture before opening the recorder`() =
        testScope.runTest {
            val captureGate = CompletableDeferred<Unit>()
            val repository =
                object : TranscriptionRepository by FakeTranscriptionRepository() {
                    override suspend fun captureRecordingTranscript(
                        noteId: Uuid,
                        audioUri: String,
                    ): TranscriptionWorkToken {
                        captureGate.await()
                        return TranscriptionWorkToken(noteId, audioUri, 0)
                    }
                }
            val manager = buildManager(repository = repository)
            val noteId = Uuid.random()
            var started: Boolean? = null
            val job = launch { started = manager.startRecording(noteId) }
            runCurrent()

            assertEquals(1, controller.startCalls, "Recorder must start without waiting on Room transcript lookup")
            controller.connect(RecordingServiceState(isRecording = true))
            runCurrent()
            job.join()

            assertEquals(true, started)
            assertTrue(manager.isRecording)
            captureGate.complete(Unit)
            advanceUntilIdle()
            manager.stopRecording()
        }

    @Test
    fun `warm-up waits until an in-flight recording start completes`() =
        testScope.runTest {
            val transcription = FakeTranscriptionService()
            val manager = buildManager(transcription = null)
            val targetGate = CompletableDeferred<Unit>()
            val starting =
                launch {
                    manager.startRecording(Uuid.random()) {
                        targetGate.await()
                        true
                    }
                }
            runCurrent()
            assertTrue(manager.isStartingRecording)

            manager.setTranscriptionService(transcription)
            runCurrent()
            assertEquals(0, transcription.warmUpCalls, "Warm-up must wait while recording start is in flight")

            targetGate.complete(Unit)
            runCurrent()
            controller.connect(RecordingServiceState(isRecording = true))
            runCurrent()
            starting.join()
            advanceUntilIdle()

            assertEquals(1, transcription.warmUpCalls)
            manager.stopRecording()
        }

    @Test
    fun `stopRecordingDiscardingTranscript cancels live transcription without waiting on handoff`() =
        testScope.runTest {
            val stopGate = CompletableDeferred<Unit>()
            val transcription = FakeTranscriptionService(stopGate = stopGate)
            val manager = buildManager(transcription)
            startAndConfirm(manager, Uuid.random())
            controller.stopResult = "/recordings/restarted.m4a"

            var path: String? = null
            val stopper = launch { path = manager.stopRecordingDiscardingTranscript() }
            runCurrent()

            assertTrue(stopper.isCompleted, "Restart stop must not wait for a discarded take's transcription handoff")
            assertEquals("/recordings/restarted.m4a", path)
            advanceUntilIdle()
            assertEquals(1, transcription.cancelCalls)
        }
}
