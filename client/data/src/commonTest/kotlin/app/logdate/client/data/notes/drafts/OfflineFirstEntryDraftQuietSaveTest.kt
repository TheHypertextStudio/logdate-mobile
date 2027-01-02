package app.logdate.client.data.notes.drafts

import app.logdate.client.data.fakes.FakeLocalEntryDraftStore
import app.logdate.client.media.storage.MediaReclamationJournal
import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.QuietSaveOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineFirstEntryDraftQuietSaveTest {
    @Test
    fun `deleting a quiet save draft does not journal its saved recording for reclamation`() {
        val dispatcher = StandardTestDispatcher()
        runTest(dispatcher) {
            val recorded = mutableListOf<String>()
            val local =
                OfflineFirstEntryDraftRepository(
                    FakeLocalEntryDraftStore(),
                    CoroutineScope(dispatcher),
                    mediaReclamation = MediaReclamationJournal { recorded += it },
                )
            val now = Clock.System.now()
            val quietBlockId = Uuid.random()
            val quietAudioPath = "file:///data/user/0/studio.hypertext.logdate/files/audio_notes/quiet.m4a"
            val unrelatedPhotoPath = "file:///data/user/0/studio.hypertext.logdate/files/media/unrelated.jpg"
            val draftId = Uuid.random()
            local.saveDraftSnapshot(
                EntryDraft(
                    id = draftId,
                    notes =
                        listOf(
                            JournalNote.Audio(
                                uid = quietBlockId,
                                mediaRef = quietAudioPath,
                                durationMs = 15_000L,
                                creationTimestamp = now,
                                lastUpdated = now,
                            ),
                            JournalNote.Image(
                                uid = Uuid.random(),
                                mediaRef = unrelatedPhotoPath,
                                creationTimestamp = now,
                                lastUpdated = now,
                            ),
                        ),
                    createdAt = now,
                    updatedAt = now,
                    quietSave = QuietSaveOutcome(savedAt = now, ownerId = "owner", blockId = quietBlockId.toString()),
                ),
            )

            local.deleteDraft(draftId)

            assertEquals(listOf(unrelatedPhotoPath), recorded)
        }
    }
}
