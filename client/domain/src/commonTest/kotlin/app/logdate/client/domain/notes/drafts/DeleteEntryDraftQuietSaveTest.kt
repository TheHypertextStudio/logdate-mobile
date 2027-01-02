package app.logdate.client.domain.notes.drafts

import app.logdate.client.repository.journals.EntryDraft
import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.PendingMediaType
import app.logdate.client.repository.journals.QuietSaveOutcome
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid

class DeleteEntryDraftQuietSaveTest : DeleteEntryDraftTestFixture() {
    @Test
    fun `invoke preserves a quiet save recording while cleaning unrelated unreferenced media`() =
        runTest {
            val now = Clock.System.now()
            val draftId = Uuid.random()
            val quietAudioId = Uuid.random()
            val quietAudioPath = "file:///audio_notes/quiet-save.m4a"
            val unrelatedPhotoPath = "file:///media/unrelated.jpg"
            mockRepository.seedDraft(
                EntryDraft(
                    id = draftId,
                    notes =
                        listOf(
                            JournalNote.Audio(
                                uid = quietAudioId,
                                creationTimestamp = now,
                                lastUpdated = now,
                                mediaRef = quietAudioPath,
                            ),
                            JournalNote.Image(
                                uid = Uuid.random(),
                                creationTimestamp = now,
                                lastUpdated = now,
                                mediaRef = unrelatedPhotoPath,
                            ),
                        ),
                    createdAt = now,
                    updatedAt = now,
                    quietSave = QuietSaveOutcome(savedAt = now, ownerId = "owner-1", blockId = quietAudioId.toString()),
                ),
            )

            useCase(draftId)

            assertEquals(listOf(draftId), mockRepository.deletedDraftIds)
            assertFalse(quietAudioPath in mediaCleaner.deletedPaths, "a Quiet Save recording must be preserved on discard")
            assertTrue(unrelatedPhotoPath in mediaCleaner.deletedPaths, "unrelated unreferenced media should still be cleaned up")
        }

    @Test
    fun `invoke preserves audio recordings in a legacy quiet save draft without blockId`() =
        runTest {
            val now = Clock.System.now()
            val draftId = Uuid.random()
            val quietAudioPath = "file:///audio_notes/legacy-quiet-save.m4a"
            val unrelatedPhotoPath = "file:///media/unrelated-legacy.jpg"
            mockRepository.seedDraft(
                EntryDraft(
                    id = draftId,
                    notes =
                        listOf(
                            JournalNote.Audio(
                                uid = Uuid.random(),
                                creationTimestamp = now,
                                lastUpdated = now,
                                mediaRef = quietAudioPath,
                            ),
                            JournalNote.Image(
                                uid = Uuid.random(),
                                creationTimestamp = now,
                                lastUpdated = now,
                                mediaRef = unrelatedPhotoPath,
                            ),
                        ),
                    createdAt = now,
                    updatedAt = now,
                    quietSave = QuietSaveOutcome(savedAt = now, ownerId = "owner-1", blockId = null),
                ),
            )

            useCase(draftId)

            assertEquals(listOf(draftId), mockRepository.deletedDraftIds)
            assertFalse(quietAudioPath in mediaCleaner.deletedPaths, "a legacy Quiet Save recording must be preserved on discard")
            assertTrue(unrelatedPhotoPath in mediaCleaner.deletedPaths)
        }

    @Test
    fun `invoke preserves pending quiet save audio paths and cleans unrelated pending audio`() =
        runTest {
            val now = Clock.System.now()
            val draftId = Uuid.random()
            val quietBlockId = Uuid.random()
            val quietPath = "file:///audio_notes/quiet-pending.m4a"
            val unrelatedPath = "file:///audio_notes/other-pending.m4a"
            mockRepository.seedDraft(
                EntryDraft(
                    id = draftId,
                    notes = emptyList(),
                    createdAt = now,
                    updatedAt = now,
                    pendingMedia =
                        listOf(
                            app.logdate.client.repository.journals.PendingMediaRecord(
                                blockId = quietBlockId,
                                mediaType = PendingMediaType.AUDIO,
                                createdAt = now,
                                filePath = quietPath,
                            ),
                            app.logdate.client.repository.journals.PendingMediaRecord(
                                blockId = Uuid.random(),
                                mediaType = PendingMediaType.AUDIO,
                                createdAt = now,
                                filePath = unrelatedPath,
                            ),
                        ),
                    quietSave = QuietSaveOutcome(savedAt = now, ownerId = "owner-1", blockId = quietBlockId.toString()),
                ),
            )

            useCase(draftId)

            assertFalse(quietPath in mediaCleaner.deletedPaths)
            assertTrue(unrelatedPath in mediaCleaner.deletedPaths)
        }
}
