package app.logdate.wear.launch

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JournalSetAsideTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun theJournalAndItsSideFilesMoveAsideWithACopyOfTheKeyAndNothingIsLost() {
        val databases = folder.newFolder("databases")
        val journal = File(databases, "logdate").apply { writeText("pages") }
        File(databases, "logdate-wal").writeText("wal")
        File(databases, "logdate-shm").writeText("shm")
        val key = File(folder.newFolder("db_recovery"), "passphrase_backup").apply { writeText("key") }
        val root = File(folder.root, "journal-set-aside")

        val moved = JournalSetAside(journal, root, listOf(key, File("${key.path}.part")), now = { 42L }).setAside()

        assertTrue(moved)
        assertFalse(journal.exists())
        assertFalse(File(databases, "logdate-wal").exists())
        val kept = File(root, "42")
        assertEquals("pages", File(kept, "logdate").readText())
        assertEquals("wal", File(kept, "logdate-wal").readText())
        assertEquals("shm", File(kept, "logdate-shm").readText())
        assertEquals("key", File(kept, "passphrase_backup").readText())
        // The key stays in place too: the new journal opens with it.
        assertEquals("key", key.readText())
    }

    @Test
    fun leftoverSideFilesFromAnInterruptedMoveAreMovedNextTime() {
        val databases = folder.newFolder("databases")
        val journal = File(databases, "logdate")
        File(databases, "logdate-wal").writeText("wal")

        val moved = JournalSetAside(journal, File(folder.root, "aside"), emptyList(), now = { 7L }).setAside()

        assertTrue(moved)
        assertFalse(File(databases, "logdate-wal").exists())
        assertEquals("wal", File(folder.root, "aside/7/logdate-wal").readText())
    }

    @Test
    fun withNoJournalThereIsNothingToMove() {
        val journal = File(folder.newFolder("databases"), "logdate")

        assertTrue(JournalSetAside(journal, File(folder.root, "aside"), emptyList()).setAside())
        assertFalse(File(folder.root, "aside").exists())
    }

    @Test
    fun aMoveThatFailsReportsTheJournalStillInPlace() {
        val databases = folder.newFolder("databases")
        val journal = File(databases, "logdate").apply { writeText("pages") }
        // A file where the folder should go makes creating the folder fail.
        val root = folder.newFile("aside")

        assertFalse(JournalSetAside(journal, root, emptyList(), now = { 1L }).setAside())
        assertEquals("pages", journal.readText())
    }
}
