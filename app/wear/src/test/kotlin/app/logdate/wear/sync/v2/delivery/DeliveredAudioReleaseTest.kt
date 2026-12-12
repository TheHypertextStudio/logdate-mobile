package app.logdate.wear.sync.v2.delivery

import app.logdate.client.repository.journals.JournalNote
import app.logdate.client.repository.journals.JournalNotesRepository
import app.logdate.client.sync.metadata.EntityType
import app.logdate.client.sync.metadata.PendingOperation
import app.logdate.client.sync.metadata.PendingUpload
import app.logdate.client.sync.metadata.SyncMetadataService
import app.logdate.wear.storage.WatchStorage
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class DeliveredAudioReleaseTest {
    private val mb = 1024L * 1024
    private val link = "link:current"
    private val oldest = recording(createdAt = 1)
    private val middle = recording(createdAt = 2)
    private val newest = recording(createdAt = 3)
    private val stored = mutableMapOf(oldest.uid to oldest, middle.uid to middle, newest.uid to newest)
    private val notes = mockk<JournalNotesRepository>()
    private val outbox = mockk<SyncMetadataService>()
    private var waiting = emptyList<PendingUpload>()
    private var free = WatchStorage.ALMOST_FULL_BYTES - 1
    private var currentLink: String? = link
    private var playing: Uuid? = null
    private val sizes =
        mutableMapOf(oldest.mediaRef to 150 * mb, middle.mediaRef to 150 * mb, newest.mediaRef to 150 * mb)
    private val deleted = mutableListOf<String>()
    private var deleteFails = false
    private val delivered = MemoryDeliveredRecordings(mapOf(oldest.uid to link, middle.uid to link, newest.uid to link))
    private val release =
        DeliveredAudioRelease(
            delivered = delivered,
            notes = notes,
            outbox = outbox,
            freeBytes = { free },
            currentLink = { currentLink },
            inUse = { it == playing },
            deleteAudio = { ref ->
                if (deleteFails) {
                    null
                } else {
                    deleted += ref
                    (sizes.remove(ref) ?: 0L).also { free += it }
                }
            },
        )

    init {
        coEvery { notes.getNoteById(any()) } answers { stored[firstArg()] }
        coEvery { outbox.getPendingUploads(EntityType.NOTE) } answers { waiting }
    }

    @Test
    fun `nothing leaves the watch while space is fine`() =
        runTest {
            free = WatchStorage.ALMOST_FULL_BYTES
            assertEquals(0, release.releaseIfLow())
            assertTrue(deleted.isEmpty())
            assertEquals(3, delivered.all().size)
        }

    @Test
    fun `nothing leaves the watch when free space can't be read`() =
        runTest {
            free = 0
            assertEquals(0, release.releaseIfLow())
            assertTrue(deleted.isEmpty())
        }

    @Test
    fun `the oldest delivered audio leaves first, only until there is enough room`() =
        runTest {
            assertEquals(2, release.releaseIfLow())
            assertEquals(listOf(oldest.mediaRef, middle.mediaRef), deleted)
            assertEquals(setOf(newest.uid), delivered.all().keys)
            assertEquals(setOf(oldest.uid, middle.uid), delivered.released)
        }

    @Test
    fun `audio confirmed by an earlier phone stays, and its mark is dropped`() =
        runTest {
            currentLink = "link:new-phone"
            assertEquals(0, release.releaseIfLow())
            assertTrue(deleted.isEmpty())
            assertTrue(delivered.all().isEmpty())
        }

    @Test
    fun `nothing leaves a watch with no current link`() =
        runTest {
            currentLink = null
            assertEquals(0, release.releaseIfLow())
            assertEquals(3, delivered.all().size)
        }

    @Test
    fun `the recording that is playing keeps its audio`() =
        runTest {
            playing = oldest.uid
            release.releaseIfLow()
            assertTrue(oldest.mediaRef !in deleted)
            assertTrue(oldest.uid in delivered.all())
        }

    @Test
    fun `a recording with a change waiting to be sent keeps its audio`() =
        runTest {
            waiting = listOf(PendingUpload(oldest.uid.toString(), PendingOperation.DELETE, operationId = "op"))
            release.releaseIfLow()
            assertTrue(oldest.mediaRef !in deleted)
            assertTrue(oldest.uid in delivered.all())
        }

    @Test
    fun `a recording deleted from the watch is forgotten`() =
        runTest {
            stored.remove(oldest.uid)
            release.releaseIfLow()
            assertTrue(oldest.uid !in delivered.all())
        }

    @Test
    fun `audio that could not be deleted is tried again next time`() =
        runTest {
            deleteFails = true
            assertEquals(0, release.releaseIfLow())
            assertEquals(3, delivered.all().size)
        }

    @Test
    fun `a recording with no audio file left is forgotten without counting`() =
        runTest {
            sizes.clear()
            assertEquals(0, release.releaseIfLow())
            assertTrue(delivered.all().isEmpty())
            assertTrue(delivered.released.isEmpty())
        }

    private fun recording(createdAt: Long): JournalNote.Audio {
        val id = Uuid.random()
        return JournalNote.Audio(
            mediaRef = "/watch/recordings/$id.m4a",
            uid = id,
            creationTimestamp = Instant.fromEpochMilliseconds(createdAt),
            lastUpdated = Instant.fromEpochMilliseconds(createdAt),
        )
    }
}
