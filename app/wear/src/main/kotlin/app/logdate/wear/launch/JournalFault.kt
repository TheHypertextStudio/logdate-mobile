package app.logdate.wear.launch

import app.logdate.client.database.NewerDatabaseVersionException

/**
 * Why the watch's journal didn't open. Every cause the open can throw on a watch lands in exactly one
 * of these, and each has one way out, so startup never waits on a failure it can't end.
 *
 * Causes the shared opener has that a watch can't reach are not listed: the watch declares no backup
 * agent, so Android's device-transfer restore (and its privacy repair) never runs here.
 */
internal enum class JournalFault {
    /** No room to open or grow the journal. The person frees space; startup checks again when they return. */
    STORAGE_FULL,

    /** A newer version of the app wrote the journal. The person updates the app. */
    NEEDS_UPDATE,

    /** The file was locked or a read briefly failed. Tried a few more times, then treated as [UNREADABLE]. */
    BUSY,

    /**
     * The file can't be used: no key opens it, its pages are damaged, the open check failed, or its
     * schema can't be migrated. The file is set aside, never deleted, and a new journal is opened.
     */
    UNREADABLE,
}

/** Sorts a failed journal open by the most specific cause in [error]'s causes and suppressed errors. */
internal fun journalFaultOf(error: Throwable): JournalFault {
    val causes = error.causesAndSuppressed().toList()
    return when {
        causes.any(Throwable::isStorageFull) -> JournalFault.STORAGE_FULL
        causes.any { it is NewerDatabaseVersionException } -> JournalFault.NEEDS_UPDATE
        causes.any(Throwable::isBusy) -> JournalFault.BUSY
        else -> JournalFault.UNREADABLE
    }
}

private fun Throwable.isStorageFull(): Boolean =
    javaClass.simpleName == "SQLiteFullException" ||
        message.orEmpty().lowercase().let { "no space left" in it || "disk is full" in it || "enospc" in it }

private fun Throwable.isBusy(): Boolean =
    javaClass.simpleName in BUSY_TYPES ||
        message.orEmpty().lowercase().let { "database is locked" in it || "disk i/o error" in it }

private val BUSY_TYPES =
    setOf("SQLiteDatabaseLockedException", "SQLiteDiskIOException", "SQLiteCantOpenDatabaseException")

private fun Throwable.causesAndSuppressed(): Sequence<Throwable> =
    sequence {
        val pending = ArrayDeque<Throwable>()
        val visited = mutableSetOf<Throwable>()
        pending.addLast(this@causesAndSuppressed)
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            if (!visited.add(current)) continue
            yield(current)
            current.cause?.let(pending::addLast)
            current.suppressed.forEach(pending::addLast)
        }
    }
