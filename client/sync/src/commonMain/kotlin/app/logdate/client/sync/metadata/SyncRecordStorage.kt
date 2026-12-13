package app.logdate.client.sync.metadata

import app.logdate.client.database.dao.sync.SyncRecordDao
import app.logdate.client.datastore.KeyValueStorage
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile

/**
 * Sync bookkeeping that grows with the library, kept in the database instead of the shared
 * preferences file. DataStore copies and rewrites that whole file on every edit, so a key per
 * photo made every settings change and every upload slower as the library grew.
 *
 * On first use this copies the existing records out of [legacy] in one transaction, then removes
 * them there. Rows already in the database win, so an import interrupted before the cleanup can run
 * again without bringing back a record that was cleared since. Values of every type are stored as
 * text, matching how they read back from preferences.
 */
class SyncRecordStorage(
    private val dao: SyncRecordDao,
    private val legacy: KeyValueStorage,
) : KeyValueStorage {
    private val readiness = Mutex()

    @Volatile
    private var ready = false

    override suspend fun getString(key: String): String? = quietly("read $key", null) { getStringOrThrow(key) }

    override suspend fun getStringOrThrow(key: String): String? {
        ensureReady()
        return dao.get(key)
    }

    override suspend fun getStringsOrThrow(keys: Set<String>): Map<String, String?> {
        ensureReady()
        val found = dao.getAll(keys)
        return keys.associateWith { found[it] }
    }

    override suspend fun updateStringsOrThrow(values: Map<String, String?>) {
        ensureReady()
        dao.apply(values)
    }

    override suspend fun compareAndSetStringsOrThrow(
        expected: Map<String, String?>,
        values: Map<String, String?>,
    ): Boolean {
        ensureReady()
        return dao.compareAndSet(expected, values)
    }

    override suspend fun putStringOrThrow(
        key: String,
        value: String,
    ) = write(key, value)

    override suspend fun putString(
        key: String,
        value: String,
    ) = write(key, value)

    override suspend fun getBoolean(
        key: String,
        defaultValue: Boolean,
    ): Boolean = getString(key)?.toBooleanStrictOrNull() ?: defaultValue

    override suspend fun getBooleanOrThrow(
        key: String,
        defaultValue: Boolean,
    ): Boolean = getStringOrThrow(key)?.toBooleanStrictOrNull() ?: defaultValue

    override suspend fun putBoolean(
        key: String,
        value: Boolean,
    ) = write(key, value.toString())

    override suspend fun getInt(
        key: String,
        defaultValue: Int,
    ): Int = getString(key)?.toIntOrNull() ?: defaultValue

    override suspend fun putInt(
        key: String,
        value: Int,
    ) = write(key, value.toString())

    override suspend fun getLong(
        key: String,
        defaultValue: Long,
    ): Long = getString(key)?.toLongOrNull() ?: defaultValue

    override suspend fun putLong(
        key: String,
        value: Long,
    ) = write(key, value.toString())

    override suspend fun getFloat(
        key: String,
        defaultValue: Float,
    ): Float = getString(key)?.toFloatOrNull() ?: defaultValue

    override suspend fun putFloat(
        key: String,
        value: Float,
    ) = write(key, value.toString())

    override suspend fun remove(key: String) {
        ensureReady()
        dao.delete(key)
    }

    override suspend fun removeAllOrThrow(keys: Set<String>) {
        ensureReady()
        dao.apply(keys.associateWith { null })
    }

    override suspend fun contains(key: String): Boolean = getString(key) != null

    override suspend fun clear() {
        ensureReady()
        dao.clear()
        dao.importOnce(IMPORT_MARKER, emptyMap())
    }

    override fun observeString(key: String): Flow<String?> =
        flow {
            ensureReady()
            emitAll(dao.observe(key))
        }

    override fun observeBoolean(
        key: String,
        defaultValue: Boolean,
    ): Flow<Boolean> = observeString(key).map { it?.toBooleanStrictOrNull() ?: defaultValue }

    override fun observeInt(
        key: String,
        defaultValue: Int,
    ): Flow<Int> = observeString(key).map { it?.toIntOrNull() ?: defaultValue }

    override fun observeLong(
        key: String,
        defaultValue: Long,
    ): Flow<Long> = observeString(key).map { it?.toLongOrNull() ?: defaultValue }

    override fun observeFloat(
        key: String,
        defaultValue: Float,
    ): Flow<Float> = observeString(key).map { it?.toFloatOrNull() ?: defaultValue }

    private suspend fun write(
        key: String,
        value: String,
    ) {
        ensureReady()
        dao.apply(mapOf(key to value))
    }

    /** Imports the preference records once, then clears them from preferences; throws if the import fails. */
    private suspend fun ensureReady() {
        if (ready) return
        readiness.withLock {
            if (ready) return
            val importedKeys =
                if (dao.get(IMPORT_MARKER) == null) {
                    val records = legacy.entriesWithPrefixesOrThrow(LEGACY_PREFIXES)
                    if (dao.importOnce(IMPORT_MARKER, records)) {
                        Napier.i("Moved ${records.size} sync records out of preferences", tag = TAG)
                    }
                    records.keys
                } else {
                    null
                }
            try {
                val leftovers = importedKeys ?: legacy.entriesWithPrefixesOrThrow(LEGACY_PREFIXES).keys
                if (leftovers.isNotEmpty()) legacy.removeAllOrThrow(leftovers)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The database already holds these records; the copies only cost space until the next launch retries.
                Napier.w("Could not remove moved sync records from preferences", e, tag = TAG)
            }
            ready = true
        }
    }

    private suspend fun <T> quietly(
        description: String,
        fallback: T,
        block: suspend () -> T,
    ): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.e("Failed to $description", e, tag = TAG)
            fallback
        }

    companion object {
        private const val TAG = "SyncRecordStorage"
        internal const val IMPORT_MARKER = "sync_records_imported_from_preferences_v1"

        /** Key prefixes of every record that moved here; each one names a store bound to this storage. */
        val LEGACY_PREFIXES =
            setOf(
                "sync_media_ref_",
                "media_upload_intent_v1_",
                "media_receipt_required_v1_",
                "sync_retry_",
                "sync_inflight_",
                "space_migration_v1_",
                "space_migration_media_v1_",
            )
    }
}
