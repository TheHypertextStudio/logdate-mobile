package app.logdate.wear.launch

import android.content.Context
import app.logdate.client.data.notes.toModel
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.RetainedDatabaseCopy
import app.logdate.client.database.entities.GenericNoteData
import app.logdate.client.database.openRetainedDatabaseCopy
import app.logdate.client.database.readRetainedDatabasePassphrases
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.transcription.TranscriptDocument
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.PendingOperation
import app.logdate.wear.capture.extraOrNull
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import kotlin.uuid.Uuid

/**
 * Opens a copy of the journal in [folder] with the watch's current keys and the key backup that was
 * set aside with it. The files in [folder] are only read.
 *
 * @return null when no key opens the copy.
 * @throws IOException when the watch has no room for the copy, so the folder is tried again later.
 */
internal fun openSetAsideJournal(
    context: Context,
    folder: File,
    currentKeys: List<ByteArray>,
    scratchRoot: File,
): SetAsideJournal? {
    val sources =
        DATABASE_FILES
            .associateWith { File(folder, it) }
            .filterValues(File::isFile)
    val needed = sources.values.sumOf(File::length) + SCRATCH_MARGIN_BYTES
    scratchRoot.mkdirs()
    if (scratchRoot.usableSpace <
        needed
    ) {
        throw IOException("Not enough room to read the set-aside journal ${folder.name}")
    }
    val setAsideKeys =
        readRetainedDatabasePassphrases(
            folder.listFiles().orEmpty().filter { it.isFile && it.name !in DATABASE_FILES && it.name !in MARKERS },
        )
    val keys = (currentKeys + setAsideKeys).distinctBy { it.toList() }
    return try {
        openRetainedDatabaseCopy(context, sources, keys, scratchRoot, requireIntact = false)?.let(::RoomSetAsideJournal)
    } finally {
        setAsideKeys.forEach { it.fill(0) }
    }
}

/**
 * Reads a set-aside journal row by row where it has to. A table that can't be read whole is read one
 * row at a time, so a damaged page costs only the rows on it.
 */
internal class RoomSetAsideJournal(
    private val copy: RetainedDatabaseCopy,
) : SetAsideJournal {
    private val database: LogDateDatabase get() = copy.database
    private var unreadable = 0

    override suspend fun read(): SetAsideContent {
        unreadable = 0
        val text = rows("text_notes", { database.textNoteDao().getAll() }) { database.textNoteDao().getNoteOneOff(it) }
        val images =
            rows("image_notes", { database.imageNoteDao().getAll() }) { database.imageNoteDao().getNoteOneOff(it) }
        val videos =
            rows("video_notes", { database.videoNoteDao().getAll() }) { database.videoNoteDao().getNoteOneOff(it) }
        val audio =
            rows("audio_notes", { database.audioNoteDao().getAll() }) { database.audioNoteDao().getNoteOneOff(it) }
        val notes =
            buildList<JournalNote> {
                text.forEach { add(it.toModel()) }
                images.forEach { add(it.toModel(caption = caption(it.uid))) }
                videos.forEach { add(it.toModel(caption = caption(it.uid))) }
                audio.forEach { entity ->
                    val note = entity.toModel(caption = caption(entity.uid))
                    add(transcript(entity.uid)?.let { note.copy(transcript = it) } ?: note)
                }
            }
        val outbox =
            extraOrNull("set-aside outbox") {
                database.syncMetadataDao().getAllPending().filter { it.entityType == EntityType.NOTE.name }
            }
        val deleted = outbox.orEmpty().filter { PendingOperation.fromStorage(it.operation) == PendingOperation.DELETE }
        return SetAsideContent(
            notes = notes,
            waitingToSend = outbox?.filterNot { it in deleted }?.mapNotNull { Uuid.parseOrNull(it.entityId) }?.toSet(),
            deletionsToSend = deleted.mapNotNull { Uuid.parseOrNull(it.entityId) }.toSet(),
            unreadableRows = unreadable,
        )
    }

    override fun close() = copy.close()

    /** Live rows of [table]: all at once, or one at a time when the table can't be read whole. */
    private suspend fun <E : GenericNoteData> rows(
        table: String,
        all: suspend () -> List<E>,
        one: suspend (Uuid) -> E,
    ): List<E> {
        val whole = readOrNull(table) { all() }
        val read = whole ?: idsIn(table).mapNotNull { id -> readOrNull("$table $id") { one(id) } }
        return read.filter { it.deletedAt == null }
    }

    /** The IDs in [table], as many as can be read before a damaged page. */
    private fun idsIn(table: String): List<Uuid> {
        val ids = mutableListOf<Uuid>()
        try {
            database.openHelper.readableDatabase.query("SELECT uid FROM $table").use { cursor ->
                while (cursor.moveToNext()) Uuid.parseOrNull(cursor.getString(0))?.let(ids::add)
            }
        } catch (error: Exception) {
            unreadable++
            Napier.w("Only ${ids.size} IDs of $table could be read from a set-aside journal", error)
        }
        return ids
    }

    private suspend fun <T> readOrNull(
        what: String,
        read: suspend () -> T,
    ): T? =
        try {
            read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            unreadable++
            Napier.w("Couldn't read $what from a set-aside journal", error)
            null
        }

    private suspend fun caption(id: Uuid): String =
        extraOrNull("caption") { database.mediaCaptionDao().getCaption(id)?.caption }.orEmpty()

    private suspend fun transcript(id: Uuid): TranscriptDocument? =
        extraOrNull("transcript") {
            database
                .transcriptionDao()
                .getTranscriptionByNoteId(id)
                ?.documentJson
                ?.let { json.decodeFromString<TranscriptDocument>(it) }
        }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

private val DATABASE_FILES = setOf("logdate", "logdate-wal", "logdate-shm", "logdate-journal")
private val MARKERS = setOf(SetAsideJournalRecovery.RECOVERED, SetAsideJournalRecovery.UNREADABLE)

/** Room for SQLite's own temporary files beside the copy. */
private const val SCRATCH_MARGIN_BYTES = 4L * 1024 * 1024
