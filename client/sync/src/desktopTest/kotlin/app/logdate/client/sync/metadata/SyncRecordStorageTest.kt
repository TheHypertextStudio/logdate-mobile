package app.logdate.client.sync.metadata

import androidx.room.Room
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.getRoomDatabase
import app.logdate.client.sync.InMemoryKeyValueStorage
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncRecordStorageTest {
    private fun withDatabase(block: suspend (open: () -> LogDateDatabase) -> Unit) =
        runTest {
            val path = Files.createTempFile("logdate-sync-records", ".db")
            Files.delete(path)
            val opened = mutableListOf<LogDateDatabase>()
            try {
                block { getRoomDatabase(Room.databaseBuilder<LogDateDatabase>(path.toString())).also(opened::add) }
            } finally {
                opened.forEach { it.close() }
                listOf("", "-wal", "-shm").forEach { Files.deleteIfExists(Path.of("$path$it")) }
            }
        }

    @Test
    fun `existing sync records move out of preferences and settings stay behind`() =
        withDatabase { open ->
            val preferences = InMemoryKeyValueStorage()
            preferences.values +=
                mapOf(
                    "sync_media_ref_v2_5:owner18:https://a.example:photo-1" to "ref-1",
                    "media_upload_intent_v1_scope:content:hash" to "intent",
                    "media_receipt_required_v1_photo-1" to "true",
                    "sync_retry_NOTE_n1" to "1700000000000",
                    "space_migration_media_v1_5:owner:1:x:photo-1" to "{}",
                    "theme" to "dark",
                )
            val storage = SyncRecordStorage(open().syncRecordDao(), preferences)

            assertEquals("ref-1", storage.getStringOrThrow("sync_media_ref_v2_5:owner18:https://a.example:photo-1"))
            assertEquals(1_700_000_000_000, storage.getLong("sync_retry_NOTE_n1", 0))
            assertEquals("true", storage.getStringOrThrow("media_receipt_required_v1_photo-1"))
            assertEquals(mapOf("theme" to "dark"), preferences.values)
        }

    @Test
    fun `records survive reopening and are never imported twice`() =
        withDatabase { open ->
            val preferences = InMemoryKeyValueStorage()
            preferences.values += mapOf("sync_inflight_NOTE_n1" to "5", "sync_media_ref_photo-2" to "ref-2")
            preferences.failBatchRemoval = true
            val first = SyncRecordStorage(open().syncRecordDao(), preferences)
            first.remove("sync_inflight_NOTE_n1")
            first.putStringOrThrow("sync_media_ref_photo-3", "ref-3")

            preferences.failBatchRemoval = false
            val reopened = SyncRecordStorage(open().syncRecordDao(), preferences)

            assertNull(reopened.getStringOrThrow("sync_inflight_NOTE_n1"))
            assertEquals("ref-2", reopened.getStringOrThrow("sync_media_ref_photo-2"))
            assertEquals("ref-3", reopened.getStringOrThrow("sync_media_ref_photo-3"))
            assertTrue(preferences.values.isEmpty())
        }

    @Test
    fun `a conditional write changes nothing when a value moved on`() =
        withDatabase { open ->
            val storage = SyncRecordStorage(open().syncRecordDao(), InMemoryKeyValueStorage())
            storage.putStringOrThrow("media_upload_intent_v1_a", "first")

            val key = "media_upload_intent_v1_a"
            assertFalse(storage.compareAndSetStringsOrThrow(mapOf(key to null), mapOf(key to "other")))
            assertTrue(
                storage.compareAndSetStringsOrThrow(
                    mapOf("media_upload_intent_v1_a" to "first"),
                    mapOf("media_upload_intent_v1_a" to "second", "media_receipt_required_v1_a" to "true"),
                ),
            )
            assertEquals(
                mapOf("media_upload_intent_v1_a" to "second", "media_receipt_required_v1_a" to "true", "missing" to null),
                storage.getStringsOrThrow(setOf("media_upload_intent_v1_a", "media_receipt_required_v1_a", "missing")),
            )
        }

    @Test
    fun `first-time migration scans legacy preferences once`() =
        withDatabase { open ->
            val backing = InMemoryKeyValueStorage()
            backing.values += mapOf("sync_media_ref_photo-1" to "ref-1", "theme" to "dark")
            var prefixScans = 0
            val countingPreferences =
                object : app.logdate.client.datastore.KeyValueStorage by backing {
                    override suspend fun entriesWithPrefixesOrThrow(prefixes: Set<String>): Map<String, String> {
                        prefixScans++
                        return backing.entriesWithPrefixesOrThrow(prefixes)
                    }
                }
            val storage = SyncRecordStorage(open().syncRecordDao(), countingPreferences)

            assertEquals("ref-1", storage.getStringOrThrow("sync_media_ref_photo-1"))
            assertEquals(1, prefixScans)
            assertEquals(mapOf("theme" to "dark"), backing.values)
        }
}
