package app.logdate.client.media.audio.transcription

import app.logdate.client.media.audio.FakeTranscriptionRepository
import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.repository.transcription.TranscriptionRepository
import app.logdate.client.repository.transcription.TranscriptionStatus
import app.logdate.client.repository.transcription.TranscriptionWorkToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class TranscriptionCrashGuardTest {
    @Test
    fun tripsCircuitBreakerAfterTwoUnreturnedProcessDeaths() =
        runTest {
            val dir = Files.createTempDirectory("tx-crash-guard").toFile()
            try {
                val guard = TranscriptionCrashGuard(dir)
                val noteId = Uuid.random()
                val audioUri = "file:///recording.m4a"
                val repository = RecordingTranscriptionRepository()
                var serviceCalls = 0
                val service =
                    object : NoOpTranscriptionService() {
                        override suspend fun transcribeAudioFile(
                            audioUri: String,
                            progress: FileTranscriptionProgress,
                        ): TranscriptionResult {
                            serviceCalls++
                            return TranscriptionResult.Success("ok", isFinal = true)
                        }
                    }

                assertTrue(guard.beforeNativeTranscribe(noteId, audioUri))
                assertTrue(guard.beforeNativeTranscribe(noteId, audioUri))

                val outcome =
                    runAndroidTranscriptionWork(
                        noteId = noteId,
                        audioUri = audioUri,
                        repository = repository,
                        service = service,
                        mediaFiles = passThroughMediaResolver(),
                        crashGuard = guard,
                    )

                assertEquals(TranscriptionWorkOutcome.Failure, outcome)
                assertEquals(0, serviceCalls)
                assertEquals(TranscriptionStatus.FAILED, repository.statuses.last())
                assertFalse(dir.resolve("$noteId.guard").exists())
            } finally {
                dir.deleteRecursively()
            }
        }

    @Test
    fun cancellationClearsGuardAndNeverTripsCircuitBreaker() =
        runTest {
            val dir = Files.createTempDirectory("tx-crash-cancel").toFile()
            try {
                val guard = TranscriptionCrashGuard(dir)
                val noteId = Uuid.random()
                val audioUri = "file:///recording.m4a"
                val repository = RecordingTranscriptionRepository()
                val cancellingService =
                    object : NoOpTranscriptionService() {
                        override suspend fun transcribeAudioFile(
                            audioUri: String,
                            progress: FileTranscriptionProgress,
                        ): TranscriptionResult = throw CancellationException("WorkManager stopped")
                    }

                repeat(4) {
                    assertFailsWith<CancellationException> {
                        runAndroidTranscriptionWork(
                            noteId = noteId,
                            audioUri = audioUri,
                            repository = repository,
                            service = cancellingService,
                            mediaFiles = passThroughMediaResolver(),
                            crashGuard = guard,
                        )
                    }
                    assertFalse(dir.resolve("$noteId.guard").exists())
                }
            } finally {
                dir.deleteRecursively()
            }
        }

    @Test
    fun trimsGuardDirectoryToConfiguredMaximum() {
        val dir = Files.createTempDirectory("tx-crash-bound").toFile()
        try {
            val guard = TranscriptionCrashGuard(dir, maxGuardFiles = 32)
            repeat(45) { index ->
                guard.beforeNativeTranscribe(Uuid.random(), "file:///note-$index.m4a")
            }
            val count = dir.listFiles()?.count { it.isFile && it.name.endsWith(".guard") } ?: 0
            assertTrue(count <= 32, "Expected at most 32 guard files, found $count")
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun passThroughMediaResolver(): MediaFileResolver =
        MediaFileResolver(
            object : MediaDirectories {
                override fun directory(collection: MediaCollection): String = "/recordings"
            },
            fileExists = { false },
        )

    private class RecordingTranscriptionRepository : TranscriptionRepository by FakeTranscriptionRepository() {
        val statuses = mutableListOf<TranscriptionStatus>()

        override suspend fun beginTranscription(
            noteId: Uuid,
            audioUri: String,
        ): TranscriptionWorkToken {
            statuses += TranscriptionStatus.IN_PROGRESS
            return TranscriptionWorkToken(noteId, audioUri, 0)
        }

        override suspend fun completeTranscription(
            work: TranscriptionWorkToken,
            document: TranscriptDocument,
            status: TranscriptionStatus,
            errorMessage: String?,
        ): Boolean {
            statuses += status
            return true
        }

        override suspend fun updateTranscription(
            noteId: Uuid,
            text: String?,
            status: TranscriptionStatus,
            errorMessage: String?,
        ): Boolean {
            statuses += status
            return true
        }
    }

    private open class NoOpTranscriptionService : TranscriptionService {
        private val flow = MutableSharedFlow<TranscriptionResult>()
        override val supportsLiveTranscription: Boolean = false
        override val supportsFileTranscription: Boolean = true

        override fun getTranscriptionFlow(): SharedFlow<TranscriptionResult> = flow

        override suspend fun startLiveTranscription(): TranscriptionStartResult =
            TranscriptionStartResult.Failed(TranscriptionFailure.NotAvailable)

        override suspend fun stopLiveTranscription(): TranscriptionResult = TranscriptionResult.Cancelled

        override suspend fun cancelTranscription() = Unit

        override suspend fun resetTranscription() = Unit

        override suspend fun transcribeAudioFile(audioUri: String): TranscriptionResult = TranscriptionResult.Cancelled

        override fun getSupportedLanguages(): List<String> = emptyList()

        override fun setLanguage(languageCode: String) = Unit

        override fun release() = Unit
    }
}
