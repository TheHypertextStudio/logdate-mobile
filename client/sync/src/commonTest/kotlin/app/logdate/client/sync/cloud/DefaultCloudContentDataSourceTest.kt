package app.logdate.client.sync.cloud

import app.logdate.client.repository.journals.JournalNote
import app.logdate.shared.model.PhotoPresentation
import app.logdate.shared.model.sync.VersionConstraint
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Tests for DefaultCloudContentDataSource.
 */
class DefaultCloudContentDataSourceTest {
    private val mockApiClient = MockCloudApiClientForContent()
    private val dataSource = DefaultCloudContentDataSource(mockApiClient)

    @Test
    fun `audio captions are uploaded and cleared explicitly`() =
        runTest {
            val note =
                JournalNote.Audio(
                    mediaRef = "file:///audio/station.m4a",
                    creationTimestamp = Clock.System.now(),
                    lastUpdated = Clock.System.now(),
                    caption = "At the station",
                )

            dataSource.uploadNote("test-token", note)
            assertEquals(
                "At the station",
                mockApiClient.uploadCalls
                    .single()
                    .second.caption,
            )

            dataSource.updateNote("test-token", note.copy(caption = ""))
            assertEquals(
                "",
                mockApiClient.updateCalls
                    .single()
                    .third.caption,
            )
        }

    @Test
    fun `downloaded audio retains its caption`() =
        runTest {
            mockApiClient.contentChangesResponse =
                Result.success(
                    ContentChangesResponse(
                        changes =
                            listOf(
                                ContentChange(
                                    id = Uuid.random().toString(),
                                    type = "AUDIO",
                                    mediaUri = "file:///audio/station.m4a",
                                    createdAt = 1,
                                    lastUpdated = 2,
                                    serverVersion = 1,
                                    caption = "At the station",
                                ),
                            ),
                        deletions = emptyList(),
                        lastTimestamp = 2,
                    ),
                )

            val note =
                dataSource
                    .getContentChanges("test-token", Instant.fromEpochMilliseconds(0))
                    .getOrThrow()
                    .changes
                    .single()

            assertEquals("At the station", (note as JournalNote.Audio).caption)
        }

    @Test
    fun `upload text note`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val textNote =
                JournalNote.Text(
                    uid = Uuid.random(),
                    content = "Test content",
                    creationTimestamp = Clock.System.now(),
                    lastUpdated = Clock.System.now(),
                )

            val uploadTime = Clock.System.now()
            mockApiClient.uploadContentResponse =
                Result.success(
                    ContentUploadResponse(
                        id = textNote.uid.toString(),
                        serverVersion = 1,
                        uploadedAt = uploadTime.toEpochMilliseconds(),
                    ),
                )

            // When
            val result = dataSource.uploadNote(accessToken, textNote)

            // Then
            assertTrue(result.isSuccess, "Upload should succeed")
            // Compare with millisecond precision since that's what the API returns
            val expectedTime = Instant.fromEpochMilliseconds(uploadTime.toEpochMilliseconds())
            val uploadResult = result.getOrNull()
            assertEquals(expectedTime, uploadResult?.syncedAt, "Should return upload timestamp")
            assertEquals(1, uploadResult?.serverVersion, "Should return server version")
            assertEquals(1, mockApiClient.uploadCalls.size, "Should make one API call")

            val (token, request) = mockApiClient.uploadCalls.first()
            assertEquals(accessToken, token, "Should use correct access token")
            assertEquals(textNote.uid.toString(), request.id, "Should preserve note ID")
            assertEquals("TEXT", request.type, "Should set correct note type")
            assertEquals(textNote.content, request.content, "Should preserve note content")
        }

    @Test
    fun `upload image note`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val imageNote =
                JournalNote.Image(
                    uid = Uuid.random(),
                    creationTimestamp = Clock.System.now(),
                    lastUpdated = Clock.System.now(),
                    mediaRef = "file:///test/image.jpg",
                )

            val uploadTime = Clock.System.now()
            mockApiClient.uploadContentResponse =
                Result.success(
                    ContentUploadResponse(
                        id = imageNote.uid.toString(),
                        serverVersion = 1,
                        uploadedAt = uploadTime.toEpochMilliseconds(),
                    ),
                )

            // When
            val result = dataSource.uploadNote(accessToken, imageNote)

            // Then
            assertTrue(result.isSuccess, "Upload should succeed")
            assertEquals(1, mockApiClient.uploadCalls.size, "Should make one API call")

            val (_, request) = mockApiClient.uploadCalls.first()
            assertEquals("IMAGE", request.type, "Should set correct note type")
            assertEquals(null, request.content, "Image note should have no text content")
            assertEquals(imageNote.mediaRef, request.mediaUri, "Should preserve media URI")
        }

    @Test
    fun `image and video captions survive a round trip`() =
        runTest {
            val note =
                JournalNote.Image(
                    uid = Uuid.random(),
                    creationTimestamp = Clock.System.now(),
                    lastUpdated = Clock.System.now(),
                    mediaRef = "file:///test/image.jpg",
                    caption = "Sunset from the ridge",
                    altText = "Two people on a pier",
                    presentation = PhotoPresentation.Framed,
                )
            mockApiClient.uploadContentResponse =
                Result.success(
                    ContentUploadResponse(
                        id = note.uid.toString(),
                        serverVersion = 1,
                        uploadedAt = Clock.System.now().toEpochMilliseconds(),
                    ),
                )

            dataSource.uploadNote("test-token", note)

            val (_, request) = mockApiClient.uploadCalls.first()
            assertEquals("Sunset from the ridge", request.caption, "caption must reach the server")

            assertEquals("Framed", request.photoPresentation)
            assertEquals("Two people on a pier", request.altText, "description must reach the server")

            // ...and come back on the device that did not write it.
            mockApiClient.contentChangesResponse =
                Result.success(
                    ContentChangesResponse(
                        changes =
                            listOf(
                                ContentChange(
                                    id = note.uid.toString(),
                                    type = "IMAGE",
                                    mediaUri = note.mediaRef,
                                    createdAt = note.creationTimestamp.toEpochMilliseconds(),
                                    lastUpdated = note.lastUpdated.toEpochMilliseconds(),
                                    serverVersion = 1,
                                    caption = "Sunset from the ridge",
                                    photoPresentation = "Framed",
                                    altText = "Two people on a pier",
                                ),
                            ),
                        deletions = emptyList(),
                        lastTimestamp = 1,
                    ),
                )

            val downloaded = dataSource.getContentChanges("test-token", Instant.fromEpochMilliseconds(0)).getOrThrow()
            val image = downloaded.changes.single() as JournalNote.Image
            assertEquals("Sunset from the ridge", image.caption, "caption must survive download")
            assertEquals(PhotoPresentation.Framed, image.presentation)
            assertEquals("Two people on a pier", image.altText, "description must survive download")
        }

    @Test
    fun `upload audio note includes duration`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val audioNote =
                JournalNote.Audio(
                    uid = Uuid.random(),
                    mediaRef = "file:///test/audio.m4a",
                    durationMs = 5300,
                    creationTimestamp = Clock.System.now(),
                    lastUpdated = Clock.System.now(),
                )

            mockApiClient.uploadContentResponse =
                Result.success(
                    ContentUploadResponse(
                        id = audioNote.uid.toString(),
                        serverVersion = 1,
                        uploadedAt = Clock.System.now().toEpochMilliseconds(),
                    ),
                )

            // When
            val result = dataSource.uploadNote(accessToken, audioNote)

            // Then
            assertTrue(result.isSuccess, "Upload should succeed")
            val (_, request) = mockApiClient.uploadCalls.first()
            assertEquals("AUDIO", request.type, "Should set correct note type")
            assertEquals(audioNote.mediaRef, request.mediaUri, "Should preserve media URI")
            assertEquals(audioNote.durationMs, request.durationMs, "Should include duration")
        }

    @Test
    fun `update note`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val textNote =
                JournalNote.Text(
                    uid = Uuid.random(),
                    content = "Updated content",
                    creationTimestamp = Clock.System.now(),
                    lastUpdated = Clock.System.now(),
                    syncVersion = 1,
                )

            val updateTime = Clock.System.now()
            mockApiClient.updateContentResponse =
                Result.success(
                    ContentUpdateResponse(
                        id = textNote.uid.toString(),
                        serverVersion = 2,
                        updatedAt = updateTime.toEpochMilliseconds(),
                    ),
                )

            // When
            val result = dataSource.updateNote(accessToken, textNote)

            // Then
            assertTrue(result.isSuccess, "Update should succeed")
            // Compare with millisecond precision since that's what the API returns
            val expectedTime = Instant.fromEpochMilliseconds(updateTime.toEpochMilliseconds())
            val updateResult = result.getOrNull()
            assertEquals(expectedTime, updateResult?.syncedAt, "Should return update timestamp")
            assertEquals(2, updateResult?.serverVersion, "Should return server version")
            assertEquals(1, mockApiClient.updateCalls.size, "Should make one API call")

            val (token, noteId, request) = mockApiClient.updateCalls.first()
            assertEquals(accessToken, token, "Should use correct access token")
            assertEquals(textNote.uid.toString(), noteId, "Should use correct note ID")
            assertEquals(textNote.content, request.content, "Should preserve updated content")
            val constraint = request.versionConstraint
            assertTrue(constraint is VersionConstraint.Known, "Should include version constraint")
            assertEquals(1, constraint.serverVersion, "Should pass current sync version")
        }

    @Test
    fun `delete note`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val noteId = Uuid.random()

            mockApiClient.deleteContentResponse = Result.success(Unit)

            // When
            val result = dataSource.deleteNote(accessToken, noteId)

            // Then
            assertTrue(result.isSuccess, "Delete should succeed")
            assertEquals(1, mockApiClient.deleteCalls.size, "Should make one API call")

            val (token, deletedNoteId) = mockApiClient.deleteCalls.first()
            assertEquals(accessToken, token, "Should use correct access token")
            assertEquals(noteId.toString(), deletedNoteId, "Should delete correct note")
        }

    @Test
    fun `get content changes`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val since = Clock.System.now()
            val lastTimestamp = Clock.System.now().toEpochMilliseconds()

            val noteChange =
                ContentChange(
                    id = Uuid.random().toString(),
                    type = "TEXT",
                    content = "Remote content",
                    mediaUri = null,
                    createdAt = Clock.System.now().toEpochMilliseconds(),
                    lastUpdated = Clock.System.now().toEpochMilliseconds(),
                    serverVersion = 1,
                    isDeleted = false,
                )

            val noteDeletion =
                ContentDeletion(
                    id = Uuid.random().toString(),
                    deletedAt = Clock.System.now().toEpochMilliseconds(),
                )

            mockApiClient.contentChangesResponse =
                Result.success(
                    ContentChangesResponse(
                        changes = listOf(noteChange),
                        deletions = listOf(noteDeletion),
                        lastTimestamp = lastTimestamp,
                    ),
                )

            // When
            val result = dataSource.getContentChanges(accessToken, since)

            // Then
            assertTrue(result.isSuccess, "Get changes should succeed")
            assertEquals(1, mockApiClient.getChangesCalls.size, "Should make one API call")

            val (token, timestamp, limit) = mockApiClient.getChangesCalls.first()
            assertEquals(accessToken, token, "Should use correct access token")
            assertEquals(since.toEpochMilliseconds(), timestamp, "Should pass correct timestamp")
            assertEquals(null, limit, "Should not set a limit by default")

            val syncResult = result.getOrNull()!!
            assertEquals(1, syncResult.changes.size, "Should have one change")
            assertEquals(1, syncResult.deletions.size, "Should have one deletion")
            assertEquals(Instant.fromEpochMilliseconds(lastTimestamp), syncResult.lastSyncTimestamp, "Should preserve last sync timestamp")

            val convertedNote = syncResult.changes.first()
            assertTrue(convertedNote is JournalNote.Text, "Should convert to correct note type")
            assertEquals(noteChange.content, convertedNote.content, "Should preserve content")
        }

    @Test
    fun `get content changes audio includes duration`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val since = Clock.System.now()
            val lastTimestamp = Clock.System.now().toEpochMilliseconds()
            val durationMs = 4200L

            val audioChange =
                ContentChange(
                    id = Uuid.random().toString(),
                    type = "AUDIO",
                    content = null,
                    mediaUri = "file:///test/audio.m4a",
                    durationMs = durationMs,
                    createdAt = Clock.System.now().toEpochMilliseconds(),
                    lastUpdated = Clock.System.now().toEpochMilliseconds(),
                    serverVersion = 2,
                    isDeleted = false,
                )

            mockApiClient.contentChangesResponse =
                Result.success(
                    ContentChangesResponse(
                        changes = listOf(audioChange),
                        deletions = emptyList(),
                        lastTimestamp = lastTimestamp,
                    ),
                )

            // When
            val result = dataSource.getContentChanges(accessToken, since)

            // Then
            assertTrue(result.isSuccess, "Get changes should succeed")
            val syncResult = result.getOrNull()!!
            val convertedNote = syncResult.changes.first() as JournalNote.Audio
            assertEquals(durationMs, convertedNote.durationMs, "Should preserve duration")
        }

    @Test
    fun `upload failure`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val note =
                JournalNote.Text(
                    uid = Uuid.random(),
                    content = "Test",
                    creationTimestamp = Clock.System.now(),
                    lastUpdated = Clock.System.now(),
                )

            val exception = CloudApiException("UPLOAD_ERROR", "Upload failed", 500)
            mockApiClient.uploadContentResponse = Result.failure(exception)

            // When
            val result = dataSource.uploadNote(accessToken, note)

            // Then
            assertFalse(result.isSuccess, "Upload should fail")
            assertEquals(exception, result.exceptionOrNull(), "Should preserve exception")
        }

    @Test
    fun `get content changes failure`() =
        runTest {
            // Given
            val accessToken = "test-token"
            val exception = CloudApiException("SERVER_ERROR", "Server error", 500)
            mockApiClient.contentChangesResponse = Result.failure(exception)

            // When
            val result = dataSource.getContentChanges(accessToken, Clock.System.now())

            // Then
            assertFalse(result.isSuccess, "Get changes should fail")
            assertEquals(exception, result.exceptionOrNull(), "Should preserve exception")
        }
}
