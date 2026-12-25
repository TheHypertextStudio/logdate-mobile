package app.logdate.feature.editor.ui.editor

import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.PendingMediaRecord
import app.logdate.client.repository.journals.PendingMediaType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

class DraftsWithContentTest {
    private val at = Instant.parse("2026-10-28T12:00:00Z")

    @Test
    fun `a draft with nothing in it is left out and an unfinished recording is kept`() {
        val written = draft(notes = listOf(JournalNote.Text(content = "Lunch by the river", creationTimestamp = at, lastUpdated = at)))
        val recording = draft(pendingMedia = listOf(PendingMediaRecord(Uuid.random(), PendingMediaType.AUDIO, createdAt = at)))
        val state = EditorState(availableDrafts = listOf(written, draft(), recording))

        assertEquals(listOf(written, recording), state.draftsWithContent)
    }

    private fun draft(
        notes: List<JournalNote> = emptyList(),
        pendingMedia: List<PendingMediaRecord> = emptyList(),
    ) = EntryDraft(id = Uuid.random(), notes = notes, createdAt = at, updatedAt = at, pendingMedia = pendingMedia)
}
