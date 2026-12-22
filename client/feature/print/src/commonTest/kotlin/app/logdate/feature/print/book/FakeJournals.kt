package app.logdate.feature.print.book

import app.logdate.client.repository.journals.JournalContentRepository
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.repository.journals.JournalRepository
import app.logdate.shared.model.EditorDraft
import app.logdate.shared.model.Journal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Journals and what is in them, which can only be read. */
internal class FakeJournals(
    private val inside: Map<Journal, List<JournalNote>>,
) : JournalRepository {
    override val allJournalsObserved: Flow<List<Journal>> = flowOf(inside.keys.toList())

    override fun observeJournalById(id: Uuid): Flow<Journal> = error(NOT_USED)

    override suspend fun getJournalById(id: Uuid): Journal? = error(NOT_USED)

    override suspend fun create(journal: Journal): Uuid = error(NOT_USED)

    override suspend fun update(journal: Journal) = error(NOT_USED)

    override suspend fun delete(journalId: Uuid) = error(NOT_USED)

    override suspend fun saveDraft(draft: EditorDraft) = error(NOT_USED)

    override suspend fun getLatestDraft(): EditorDraft? = error(NOT_USED)

    override suspend fun getAllDrafts(): List<EditorDraft> = error(NOT_USED)

    override suspend fun getDraft(id: Uuid): EditorDraft? = error(NOT_USED)

    override suspend fun deleteDraft(id: Uuid) = error(NOT_USED)

    val contents =
        object : JournalContentRepository {
            override fun observeContentForJournal(journalId: Uuid): Flow<List<JournalNote>> =
                flowOf(inside.entries.single { it.key.id == journalId }.value)

            override fun observeJournalsForContent(contentId: Uuid): Flow<List<Journal>> = error(NOT_USED)

            override fun observeJournalsForContents(contentIds: Set<Uuid>): Flow<Map<Uuid, List<Journal>>> = error(NOT_USED)

            override suspend fun addContentToJournal(
                contentId: Uuid,
                journalId: Uuid,
            ) = error(NOT_USED)

            override suspend fun removeContentFromJournal(
                contentId: Uuid,
                journalId: Uuid,
            ) = error(NOT_USED)

            override suspend fun addContentToJournals(
                contentId: Uuid,
                journalIds: List<Uuid>,
            ) = error(NOT_USED)

            override suspend fun removeContentFromAllJournals(contentId: Uuid) = error(NOT_USED)
        }
}

/** Every entry, which can only be read. */
internal class FakeNotes(
    all: List<JournalNote>,
) : JournalNotesRepository {
    override val allNotesObserved: Flow<List<JournalNote>> = flowOf(all)

    override fun observeNotesInJournal(journalId: Uuid): Flow<List<JournalNote>> = error(NOT_USED)

    override fun observeNotesInRange(
        start: Instant,
        end: Instant,
    ): Flow<List<JournalNote>> = error(NOT_USED)

    override fun observeNotesPage(
        pageSize: Int,
        offset: Int,
    ): Flow<List<JournalNote>> = error(NOT_USED)

    override fun observeNotesStream(pageSize: Int): Flow<List<JournalNote>> = error(NOT_USED)

    override fun observeRecentNotes(limit: Int): Flow<List<JournalNote>> = error(NOT_USED)

    override suspend fun getNoteById(noteId: Uuid): JournalNote? = error(NOT_USED)

    override suspend fun create(note: JournalNote): Uuid = error(NOT_USED)

    override suspend fun create(
        note: JournalNote,
        journalId: Uuid,
    ) = error(NOT_USED)

    override suspend fun remove(note: JournalNote) = error(NOT_USED)

    override suspend fun removeById(noteId: Uuid) = error(NOT_USED)

    override suspend fun removeFromJournal(
        noteId: Uuid,
        journalId: Uuid,
    ) = error(NOT_USED)

    override suspend fun getAllJournalNoteLinks(): List<Pair<Uuid, Uuid>> = error(NOT_USED)
}

private const val NOT_USED = "Not used"
