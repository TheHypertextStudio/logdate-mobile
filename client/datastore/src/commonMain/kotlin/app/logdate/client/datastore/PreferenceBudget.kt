package app.logdate.client.datastore

import androidx.datastore.preferences.core.Preferences
import io.github.aakira.napier.Napier

/**
 * Warns when the shared preferences file grows past what DataStore handles cheaply.
 *
 * DataStore Preferences keeps the whole file in memory, copies it on every edit, and rewrites it on
 * disk each time. A key per entity or one ever-growing value turns every settings write into work
 * that scales with the user's library, which is how background sync ran out of memory before. Each
 * limit reports once per process so a hot write path cannot flood the log. Call [check] inside a
 * DataStore edit, which serializes it, so this state needs no lock.
 */
class PreferenceBudget(
    private val maxKeys: Int = MAX_KEYS,
    private val maxValueChars: Int = MAX_VALUE_CHARS,
    private val report: (String) -> Unit = { Napier.w(it, tag = "StorageBudget") },
) {
    private var reportedKeys = false
    private val reportedValueKeys = mutableSetOf<String>()

    /** Checks [snapshot] during an edit, looking only at the string values that edit wrote. */
    internal fun check(
        snapshot: Preferences,
        writtenValues: Map<String, String?> = emptyMap(),
    ) {
        val keyCount = snapshot.asMap().size
        if (keyCount > maxKeys && !reportedKeys) {
            reportedKeys = true
            report("Preferences hold $keyCount keys (budget $maxKeys); move per-item records to the database")
        }
        writtenValues.forEach { (key, value) ->
            val length = value?.length ?: return@forEach
            val family = keyFamily(key)
            if (length > maxValueChars && reportedValueKeys.add(family)) {
                report(
                    "Preference $family holds $length characters (budget $maxValueChars); bound it or move it to a file",
                )
            }
        }
    }

    companion object {
        const val MAX_KEYS = 1_000
        const val MAX_VALUE_CHARS = 64 * 1024

        /** Drops per-item suffixes so a log line names the kind of record, never an identifier. */
        internal fun keyFamily(key: String): String = key.takeWhile { !it.isDigit() && it != ':' }.trimEnd('_', '-')
    }
}
