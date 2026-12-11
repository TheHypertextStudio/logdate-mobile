package app.logdate.client.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class PreferenceEntriesTest {
    @Test
    fun `entries with a prefix read every value type as text and leave once removed`() {
        val directory = Files.createTempDirectory("logdate-preference-entries").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store =
                PreferenceDataStoreFactory.createWithPath(scope = scope) {
                    directory.resolve("settings.preferences_pb").absolutePath.toPath()
                }
            val storage = DataStoreKeyValueStorage(store)
            runBlocking {
                storage.putLong("sync_retry_NOTE_n1", 1_700_000_000_000)
                storage.putString("sync_media_ref_photo", "ref")
                storage.putBoolean("theme_dark", true)

                val moved = storage.entriesWithPrefixesOrThrow(setOf("sync_retry_", "sync_media_ref_"))
                assertEquals(mapOf("sync_retry_NOTE_n1" to "1700000000000", "sync_media_ref_photo" to "ref"), moved)

                storage.removeAllOrThrow(moved.keys)
                assertEquals(emptyMap(), storage.entriesWithPrefixesOrThrow(setOf("sync_")))
                assertEquals(true, storage.getBoolean("theme_dark"))
            }
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }
}
