package app.logdate.wear.launch

import app.logdate.client.database.JournalOpenCheck
import app.logdate.client.database.LogDateDatabase

/** A journal whose open check didn't come back "ok". Startup sets it aside as [JournalFault.UNREADABLE]. */
internal class JournalCheckFailedException(
    result: String?,
) : IllegalStateException("The journal's quick check reported: ${result ?: "no result"}")

/**
 * Runs SQLite's quick check each time the watch opens its journal, so a damaged page is found at
 * open, where startup can set the file aside, instead of in the middle of a later read.
 */
internal object JournalQuickCheck : JournalOpenCheck {
    override fun verify(database: LogDateDatabase) {
        val result =
            database.openHelper.writableDatabase.query("PRAGMA quick_check(1)").use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        check(result)
    }

    /** Fails on anything but SQLite's "ok". */
    fun check(result: String?) {
        if (result != "ok") throw JournalCheckFailedException(result)
    }
}
