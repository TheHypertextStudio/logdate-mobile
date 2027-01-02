package app.logdate.client.media.audio.transcription

import io.github.aakira.napier.Napier
import java.io.File
import java.security.MessageDigest
import kotlin.uuid.Uuid

/**
 * Per-note process-death circuit breaker for background file transcription.
 *
 * Each note gets one tiny sentinel file storing an unreturned-start count and
 * a SHA-256 digest of its media URI. Normal completion, caught exceptions, and
 * coroutine cancellation delete the file, so it survives only when the OS or
 * native runtime kills the process mid-transcription.
 */
internal class TranscriptionCrashGuard(
    private val guardDirectory: File,
    private val maxGuardFiles: Int = MAX_GUARD_FILES,
) {
    /**
     * Records the start of a native transcription attempt for [noteId].
     *
     * Returns `false` when [maxConsecutiveDeaths] prior processes died before
     * returning or advancing on the same [audioUri], signaling the caller to
     * fail the note instead of entering native code again.
     */
    fun beforeNativeTranscribe(
        noteId: Uuid,
        audioUri: String,
    ): Boolean {
        val uriDigest = digestUri(audioUri)
        val guardFile = guardFileFor(noteId)
        val previous = readGuard(guardFile)
        if (previous != null && previous.uriDigest == uriDigest && previous.unreturnedStarts >= MAX_CONSECUTIVE_PROCESS_DEATHS) {
            runCatching { guardFile.delete() }
            Napier.e("Trip transcription crash guard for note $noteId after ${previous.unreturnedStarts} unreturned process deaths")
            return false
        }
        val nextCount = if (previous?.uriDigest == uriDigest) previous.unreturnedStarts + 1 else 1
        writeGuard(guardFile, nextCount, uriDigest)
        trimDirectory()
        return true
    }

    /** Resets the counter when a long recording saves forward progress. */
    fun recordProgress(
        noteId: Uuid,
        audioUri: String,
    ) {
        writeGuard(guardFileFor(noteId), 1, digestUri(audioUri))
        trimDirectory()
    }

    /** Clears the sentinel once native transcription returns, throws, or cancels. */
    fun afterNativeTranscribeReturned(noteId: Uuid) {
        runCatching { guardFileFor(noteId).delete() }
            .onFailure { Napier.w("Could not delete transcription crash guard for note $noteId", it) }
    }

    private fun guardFileFor(noteId: Uuid): File = guardDirectory.resolve("$noteId.guard")

    private fun readGuard(file: File): GuardState? {
        if (!file.isFile) return null
        return runCatching {
            val lines = file.readLines()
            val count = lines.getOrNull(0)?.toIntOrNull() ?: return null
            val digest = lines.getOrNull(1)?.takeIf(String::isNotBlank) ?: return null
            GuardState(count, digest)
        }.getOrNull()
    }

    private fun writeGuard(
        file: File,
        unreturnedStarts: Int,
        uriDigest: String,
    ) {
        runCatching {
            if (!guardDirectory.exists()) guardDirectory.mkdirs()
            val temp = guardDirectory.resolve("${file.name}.tmp")
            temp.writeText("$unreturnedStarts\n$uriDigest\n")
            if (!temp.renameTo(file)) {
                file.writeText("$unreturnedStarts\n$uriDigest\n")
                temp.delete()
            }
        }.onFailure {
            Napier.w("Could not write transcription crash guard file '${file.name}'", it)
        }
    }

    private fun trimDirectory() {
        runCatching {
            val files =
                guardDirectory
                    .listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".guard") }
                    ?: return
            if (files.size <= maxGuardFiles) return
            files
                .sortedBy(File::lastModified)
                .take(files.size - maxGuardFiles)
                .forEach { it.delete() }
        }.onFailure {
            Napier.w("Could not trim transcription crash guard directory", it)
        }
    }

    private fun digestUri(audioUri: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(audioUri.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }

    private data class GuardState(
        val unreturnedStarts: Int,
        val uriDigest: String,
    )

    companion object {
        const val DIRECTORY_NAME = "transcription-crash-guards"
        private const val MAX_GUARD_FILES = 32
        private const val MAX_CONSECUTIVE_PROCESS_DEATHS = 2
    }
}
