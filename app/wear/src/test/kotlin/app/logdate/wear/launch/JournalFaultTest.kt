package app.logdate.wear.launch

import app.logdate.client.database.NewerDatabaseVersionException
import app.logdate.client.database.encryption.DatabaseKeyRecoveryRequiredException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Every failure the journal open can throw on a watch lands in one fault with one way out. */
class JournalFaultTest {
    @Test
    fun aFullDiskIsStorageFullByTypeOrMessageAnywhereInTheCauses() {
        assertEquals(JournalFault.STORAGE_FULL, journalFaultOf(SQLiteFullException()))
        assertEquals(
            JournalFault.STORAGE_FULL,
            journalFaultOf(IllegalStateException("open failed", SQLiteFullException())),
        )
        assertEquals(
            JournalFault.STORAGE_FULL,
            journalFaultOf(java.io.IOException("write failed: ENOSPC (No space left on device)")),
        )
        val suppressed = IllegalStateException("migration failed").apply { addSuppressed(SQLiteFullException()) }
        assertEquals(JournalFault.STORAGE_FULL, journalFaultOf(suppressed))
    }

    @Test
    fun aNewerJournalNeedsAnUpdate() {
        assertEquals(
            JournalFault.NEEDS_UPDATE,
            journalFaultOf(NewerDatabaseVersionException(retainedVersion = 99, supportedVersion = 1)),
        )
        assertEquals(
            JournalFault.NEEDS_UPDATE,
            journalFaultOf(
                IllegalStateException(
                    "open failed",
                    NewerDatabaseVersionException(retainedVersion = 99, supportedVersion = 1),
                ),
            ),
        )
    }

    @Test
    fun aFullDiskWinsOverEverythingElseSinceFreeingSpaceIsTheFix() {
        val both =
            IllegalStateException("open failed", SQLiteFullException()).apply {
                addSuppressed(NewerDatabaseVersionException(99, 1))
            }
        assertEquals(JournalFault.STORAGE_FULL, journalFaultOf(both))
    }

    @Test
    fun aLockedOrBrieflyFailingFileIsBusy() {
        assertEquals(JournalFault.BUSY, journalFaultOf(SQLiteDatabaseLockedException()))
        assertEquals(JournalFault.BUSY, journalFaultOf(SQLiteDiskIOException()))
        assertEquals(JournalFault.BUSY, journalFaultOf(SQLiteCantOpenDatabaseException()))
        assertEquals(JournalFault.BUSY, journalFaultOf(RuntimeException("database is locked")))
    }

    @Test
    fun aMissingKeyDamagedPagesAFailedCheckOrAnythingUnknownIsUnreadable() {
        assertEquals(JournalFault.UNREADABLE, journalFaultOf(DatabaseKeyRecoveryRequiredException()))
        assertEquals(JournalFault.UNREADABLE, journalFaultOf(SQLiteDatabaseCorruptException()))
        assertEquals(JournalFault.UNREADABLE, journalFaultOf(RuntimeException("file is not a database")))
        assertEquals(JournalFault.UNREADABLE, journalFaultOf(JournalCheckFailedException("*** in database main ***")))
        assertEquals(
            JournalFault.UNREADABLE,
            journalFaultOf(IllegalStateException("Migration didn't properly handle notes")),
        )
    }

    @Test
    fun theOpenCheckPassesOnlyOnOk() {
        JournalQuickCheck.check("ok")
        assertFailsWith<JournalCheckFailedException> { JournalQuickCheck.check("row 3 missing from index") }
        assertFailsWith<JournalCheckFailedException> { JournalQuickCheck.check(null) }
    }

    @Test
    fun aCauseThatPointsAtItselfStillEnds() {
        val loop = SelfCause()
        assertEquals(JournalFault.UNREADABLE, journalFaultOf(loop))
    }

    // Same simple names as Android's SQLite exceptions, which can't be built on the JVM.
    private class SQLiteFullException : RuntimeException("database or disk is full")

    private class SQLiteDatabaseLockedException : RuntimeException()

    private class SQLiteDiskIOException : RuntimeException()

    private class SQLiteCantOpenDatabaseException : RuntimeException()

    private class SQLiteDatabaseCorruptException : RuntimeException()

    private class SelfCause : RuntimeException() {
        override val cause: Throwable get() = this
    }
}
