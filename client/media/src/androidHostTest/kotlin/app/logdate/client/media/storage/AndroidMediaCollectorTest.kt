package app.logdate.client.media.storage

import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.URI
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/** Erasing a file can't be undone, so most of these are about the files that must stay. */
class AndroidMediaCollectorTest {
    private val root = Files.createTempDirectory("media-collector-").toFile()
    private val filesDir = File(root, "files")
    private val privateDir = File(root, "no-backup")
    private val journal = AndroidMediaReclamationJournal(privateDir)
    private val store = AndroidCanonicalMediaStore(filesDir)
    private val tickets = AndroidMediaPublicationTickets(privateDir)
    private val owners = mutableSetOf<String>()
    private val mentions = mutableSetOf<String>()
    private var laterBy = Duration.ZERO

    /** What the Library lists though its entry is gone. The census counts it as used, as the real one does. */
    private val listedWithoutEntry = mutableSetOf<String>()
    private val leftovers =
        object : LibraryLeftovers {
            override suspend fun find(): Set<String> = listedWithoutEntry.toSet()

            override suspend fun remove(references: Set<String>) {
                listedWithoutEntry -= references
            }
        }

    private val census =
        object : MediaOwnerCensus {
            override suspend fun references(): Set<String> = owners + listedWithoutEntry

            override suspend fun mentioned(fileNames: Set<String>): Set<String> = fileNames intersect mentions
        }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `a deleted entry's photo is erased after a day and not before`() =
        runBlocking {
            val photo = photo("beach")
            journal.recordCandidate(photo)

            assertEquals(0, collect(after = 23.hours))
            assertTrue(file(photo).exists())

            assertEquals(1, collect(after = 25.hours))
            assertFalse(file(photo).exists())
            assertTrue(journal.pendingCandidates().isEmpty())
        }

    @Test
    fun `a photo nobody released is never erased`() =
        runBlocking {
            val unexplained = photo("no sign of an entry")

            assertEquals(0, collect(after = 400.days))

            assertTrue(file(unexplained).exists())
        }

    @Test
    fun `a photo left by an earlier version's deletion leaves the Library and is erased after a day`() =
        runBlocking {
            val leftover = photo("left by an earlier version")
            listedWithoutEntry += leftover

            assertEquals(0, collect(after = Duration.ZERO))
            assertEquals(setOf(leftover), listedWithoutEntry)
            assertTrue(file(leftover).exists())

            assertEquals(1, collect(after = 25.hours))
            assertTrue(listedWithoutEntry.isEmpty())
            assertFalse(file(leftover).exists())
        }

    @Test
    fun `a leftover on a carousel leaves the Library and keeps its file`() =
        runBlocking {
            val leftover = photo("on a carousel")
            listedWithoutEntry += leftover
            mentions += file(leftover).name

            collect(after = Duration.ZERO)
            assertEquals(0, collect(after = 25.hours))

            assertTrue(listedWithoutEntry.isEmpty())
            assertTrue(file(leftover).exists())
        }

    @Test
    fun `leftovers are looked for once`() =
        runBlocking {
            collect(after = Duration.ZERO)
            val later = photo("listed without an entry later")
            listedWithoutEntry += later

            collect(after = Duration.ZERO)
            assertEquals(0, collect(after = 400.days))

            assertEquals(setOf(later), listedWithoutEntry)
            assertTrue(file(later).exists())
        }

    @Test
    fun `a failed look for leftovers erases nothing and is tried again`() =
        runBlocking {
            val leftover = photo("left by an earlier version")
            val released = photo("released")
            journal.recordCandidate(released)
            listedWithoutEntry += leftover
            val unreadable =
                object : LibraryLeftovers by leftovers {
                    override suspend fun find(): Set<String> = error("Unreadable")
                }

            assertFailsWith<IllegalStateException> { collect(after = 25.hours, leftovers = unreadable) }
            assertTrue(file(released).exists())

            collect(after = Duration.ZERO)
            assertEquals(setOf(leftover, released), journal.pendingCandidates().toSet())
        }

    @Test
    fun `looking for leftovers does not restart the wait of a deleted entry's photo`() =
        runBlocking {
            val photo = photo("already released")
            journal.recordCandidate(photo)
            releasedTwoDaysAgo()
            listedWithoutEntry += photo

            assertEquals(1, collect(after = Duration.ZERO))

            assertFalse(file(photo).exists())
        }

    @Test
    fun `a photo another record owns stays, then waits a day after its last use`() =
        runBlocking {
            val photo = photo("shared")
            journal.recordCandidate(photo)
            owners += photo

            assertEquals(0, collect(after = 25.hours))
            assertEquals(listOf(photo), journal.pendingCandidates())

            owners.clear()
            assertEquals(1, collect(after = 25.hours))
            assertFalse(file(photo).exists())
        }

    @Test
    fun `a photo mentioned anywhere else stays`() =
        runBlocking {
            val photo = photo("in a carousel")
            journal.recordCandidate(photo)
            mentions += file(photo).name

            assertEquals(0, collect(after = 25.hours))

            assertTrue(file(photo).exists())
        }

    @Test
    fun `a photo saved again in the last day stays`() =
        runBlocking {
            val photo = photo("added again")
            journal.recordCandidate(photo)
            releasedTwoDaysAgo()
            tickets.reserve("canonical-media", "/staging/again", file(photo).toURI().toString())

            assertEquals(0, collect(after = Duration.ZERO, references = resolver()))

            assertTrue(file(photo).exists())
        }

    @Test
    fun `an import in progress holds everything`() =
        runBlocking {
            val photo = photo("maybe this one")
            journal.recordCandidate(photo)
            releasedTwoDaysAgo()
            tickets.reserve("camera-capture", "/camera-captures/new.jpg")

            assertEquals(0, collect(after = Duration.ZERO))

            assertTrue(file(photo).exists())
        }

    @Test
    fun `nothing is erased when the records can't be read`() =
        runBlocking {
            val photo = photo("kept")
            journal.recordCandidate(photo)

            assertFailsWith<IllegalStateException> { collect(after = 25.hours, census = { error("Unreadable") }) }

            assertTrue(file(photo).exists())
            assertEquals(listOf(photo), journal.pendingCandidates())
        }

    @Test
    fun `a deleted recording is erased and one being received is not`() =
        runBlocking {
            val folder = File(filesDir, "audio_notes")
            val finished = File(folder, "recording_1.m4a").apply { parentFile!!.mkdirs() }.apply { writeText("voice") }
            val receiving = File(folder, "staging/recording_2.m4a").apply { parentFile!!.mkdirs() }.apply { writeText("voice") }
            journal.recordCandidate("logdate-media://recordings/recording_1.m4a")
            journal.recordCandidate("logdate-media://recordings/staging/recording_2.m4a")

            assertEquals(1, collect(after = 25.hours))

            assertFalse(finished.exists())
            assertTrue(receiving.exists())
        }

    @Test
    fun `files outside LogDate's own folders are never erased`() =
        runBlocking {
            val gallery = File(root, "DCIM/IMG_1.jpg").apply { parentFile!!.mkdirs() }.apply { writeText("gallery") }
            journal.recordCandidate("content://media/external/images/media/1")
            journal.recordCandidate(gallery.toURI().toString())

            assertEquals(0, collect(after = 25.hours))

            assertTrue(gallery.exists())
            assertTrue(journal.pendingCandidates().isEmpty())
        }

    @Test
    fun `clearing out many entries at once erases every file`() =
        runBlocking {
            val photos = List(120) { photo("photo $it") }
            photos.forEach { journal.recordCandidate(it) }
            owners += photos[7]

            assertEquals(119, collect(after = 25.hours))

            assertEquals(listOf(photos[7]), photos.filter { file(it).exists() })
        }

    private suspend fun collect(
        after: Duration,
        census: MediaOwnerCensus = this.census,
        references: StoredMediaReferences = StoredMediaReferences.Unchanged,
        leftovers: LibraryLeftovers = this.leftovers,
    ): Int {
        laterBy = after
        val clock =
            object : Clock {
                override fun now() = Clock.System.now() + laterBy
            }
        return AndroidMediaCollector(
            AndroidMediaClaimFence(privateDir),
            census,
            references,
            journal,
            tickets,
            store,
            leftovers,
            clock,
        ).collect()
    }

    private fun resolver() = MediaFileResolver(AndroidMediaDirectories(filesDir))

    /** Backdates every release, for tests that need a newer import beside an old release. */
    private fun releasedTwoDaysAgo() {
        File(privateDir, "media-reclamation").listFiles().orEmpty().filter { it.name.endsWith(".candidate") }.forEach {
            it.setLastModified((Clock.System.now() - 2.days).toEpochMilliseconds())
        }
    }

    private suspend fun photo(content: String): String {
        val saved = store.store(content.byteInputStream(), "image/jpeg", content.length.toLong())
        return "logdate-media://library/${File(URI(saved)).relativeTo(File(filesDir, "media")).invariantSeparatorsPath}"
    }

    private fun file(reference: String) = File(filesDir, "media/${reference.removePrefix("logdate-media://library/")}")
}
