package app.logdate.client.media.audio.transcription

import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptSegment
import app.logdate.client.repository.transcription.TranscriptionData
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.client.repository.transcription.TranscriptionWorkToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class LongRecordingTranscriptionTest {
    private val id = Uuid.random()

    private fun runner(
        store: ProgressStore,
        retryAllowed: Boolean = true,
        timeSource: TimeSource = TimeSource.Monotonic,
        transcribe: suspend FileTranscriptionProgress.(String) -> TranscriptionResult,
    ) = TranscriptionWorkRunner(
        update = store::updateTranscription,
        transcribe = transcribe,
        repository = store,
        retryAllowed = retryAllowed,
        timeSource = timeSource,
    )

    @Test
    fun `an hour long recording gets longer than five minutes`() =
        runTest {
            val store = ProgressStore(durationMs = 60.minutes.inWholeMilliseconds)
            val outcome =
                runner(store) {
                    delay(100.minutes)
                    TranscriptionResult.Success("Every word", isFinal = true)
                }.run(id, "memo.m4a")
            assertEquals(TranscriptionWorkOutcome.Success, outcome)
            assertEquals("Every word", store.document?.plainText)
        }

    @Test
    fun `a stopped try carries on where it left off even on its last attempt`() =
        runTest {
            val store = ProgressStore()
            assertFailsWith<CancellationException> {
                runner(store, retryAllowed = false) {
                    assertNull(resumeFrom)
                    report(spoken("First"))
                    report(spoken("First", "Second"))
                    throw CancellationException("The system stopped the work")
                }.run(id, "memo.m4a")
            }
            assertEquals("First Second", store.document?.plainText)
            assertEquals(TranscriptionStatus.PENDING, store.status)

            var resumed: TimedTranscript? = null
            runner(store) {
                resumed = resumeFrom
                val all = spoken("First", "Second", "Third")
                TranscriptionResult.Success(all.plainText, timedTranscript = all, isFinal = true)
            }.run(id, "memo.m4a")
            assertEquals(spoken("First", "Second"), resumed)
            assertEquals("First Second Third", store.document?.plainText)
            assertEquals(TranscriptionStatus.COMPLETED, store.status)
        }

    @Test
    fun `running out of time after getting further tries again`() =
        runTest {
            val store = ProgressStore()
            val outcome =
                runner(store, retryAllowed = false) {
                    report(spoken("First"))
                    awaitCancellation()
                }.run(id, "memo.m4a")
            assertEquals(TranscriptionWorkOutcome.Retry, outcome)
            assertEquals(TranscriptionStatus.PENDING, store.status)
            assertEquals("First", store.document?.plainText)
        }

    @Test
    fun `running out of time without getting further fails`() =
        runTest {
            val store = ProgressStore()
            val outcome = runner(store) { awaitCancellation() }.run(id, "memo.m4a")
            assertEquals(TranscriptionWorkOutcome.Failure, outcome)
            assertEquals(TranscriptionStatus.FAILED, store.status)
        }

    @Test
    fun `progress is saved every so often instead of for every sentence`() =
        runTest {
            val store = ProgressStore()
            runner(store, timeSource = testTimeSource) {
                val words = mutableListOf<String>()
                repeat(60) {
                    words += "word$it"
                    report(spoken(*words.toTypedArray()))
                    delay(1.seconds)
                }
                TranscriptionResult.Success("done", timedTranscript = spoken(*words.toTypedArray()), isFinal = true)
            }.run(id, "memo.m4a")
            assertEquals(3, store.progressSaves)
        }

    @Test
    fun `words heard while recording stay readable until they are recognized again`() {
        val live =
            TranscriptDocument(
                segments =
                    listOf(
                        TranscriptSegment("live-0", "furst", startMs = 0, endMs = 900),
                        TranscriptSegment("live-1", "secund", startMs = 1_000, endMs = 1_900),
                    ),
            )
        val progress = live.withFileProgress(spoken("First"))
        assertEquals("First secund", progress?.plainText)
        assertEquals(spoken("First"), progress?.fileProgress())
        assertNull(live.fileProgress())
    }

    @Test
    fun `text without times is never replaced by part of a transcript`() {
        assertNull(TranscriptDocument.fromPlainText("Everything that was said").withFileProgress(spoken("Everything")))
    }

    private fun spoken(vararg words: String) =
        TimedTranscript(words.mapIndexed { index, word -> TimedUtterance(word, index * 1_000L, index * 1_000L + 900) })

    private class ProgressStore(
        private val durationMs: Long = 0,
    ) : TranscriptionRepository {
        var document: TranscriptDocument? = null
        var status = TranscriptionStatus.PENDING
        var progressSaves = 0

        override suspend fun beginTranscription(
            noteId: Uuid,
            audioUri: String,
        ) = TranscriptionWorkToken(noteId, audioUri, 0, durationMs).also { status = TranscriptionStatus.IN_PROGRESS }

        override suspend fun saveTranscriptionProgress(
            work: TranscriptionWorkToken,
            document: TranscriptDocument,
        ): TranscriptionWorkToken {
            progressSaves++
            this.document = document
            return work
        }

        override suspend fun completeTranscription(
            work: TranscriptionWorkToken,
            document: TranscriptDocument,
            status: TranscriptionStatus,
            errorMessage: String?,
        ) = updateTranscriptDocument(work.noteId, document, status, errorMessage)

        override suspend fun deferTranscription(work: TranscriptionWorkToken): Boolean {
            status = TranscriptionStatus.PENDING
            return true
        }

        override suspend fun failTranscription(
            work: TranscriptionWorkToken,
            errorMessage: String,
        ): Boolean {
            status = TranscriptionStatus.FAILED
            return true
        }

        override suspend fun getTranscription(noteId: Uuid) =
            TranscriptionData(
                noteId = noteId,
                text = document?.plainText,
                transcriptDocument = document,
                status = status,
                created = Instant.fromEpochMilliseconds(0),
                lastUpdated = Instant.fromEpochMilliseconds(0),
                id = noteId,
            )

        override suspend fun updateTranscriptDocument(
            noteId: Uuid,
            document: TranscriptDocument,
            status: TranscriptionStatus,
            errorMessage: String?,
        ): Boolean {
            this.document = document
            this.status = status
            return true
        }

        override suspend fun requestTranscription(noteId: Uuid): Boolean = true

        override fun observeTranscription(noteId: Uuid): Flow<TranscriptionData?> = flowOf(null)

        override suspend fun getPendingTranscriptions(): List<TranscriptionData> = emptyList()

        override suspend fun updateTranscription(
            noteId: Uuid,
            text: String?,
            status: TranscriptionStatus,
            errorMessage: String?,
        ): Boolean = true

        override suspend fun deleteTranscription(noteId: Uuid): Boolean = true
    }
}
