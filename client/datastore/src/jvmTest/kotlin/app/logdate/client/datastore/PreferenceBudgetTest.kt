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
import kotlin.test.assertTrue

class PreferenceBudgetTest {
    private fun withStorage(
        budget: PreferenceBudget,
        block: suspend (KeyValueStorage) -> Unit,
    ) {
        val directory = Files.createTempDirectory("logdate-preference-budget").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store =
                PreferenceDataStoreFactory.createWithPath(scope = scope) {
                    directory.resolve("settings.preferences_pb").absolutePath.toPath()
                }
            runBlocking { block(DataStoreKeyValueStorage(store, budget = budget)) }
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test
    fun `a key per item warns once when the file passes its key budget`() {
        val reports = mutableListOf<String>()
        withStorage(PreferenceBudget(maxKeys = 3, report = reports::add)) { storage ->
            repeat(6) { storage.putStringOrThrow("sync_media_ref_$it", "ref") }
        }
        assertEquals(1, reports.size)
        assertTrue(reports.single().contains("4 keys"))
    }

    @Test
    fun `an oversized value warns once and names only the kind of record`() {
        val reports = mutableListOf<String>()
        withStorage(PreferenceBudget(maxValueChars = 10, report = reports::add)) { storage ->
            storage.updateStringsOrThrow(mapOf("sync_history_42:owner" to "x".repeat(11)))
            storage.putString("sync_history_43:owner", "y".repeat(20))
            storage.putString("small", "ok")
        }
        assertEquals(1, reports.size)
        assertTrue(reports.single().contains("sync_history "))
        assertTrue(!reports.single().contains("42"))
    }

    @Test
    fun `writes within budget stay quiet`() {
        val reports = mutableListOf<String>()
        withStorage(PreferenceBudget(report = reports::add)) { storage ->
            storage.putString("theme", "dark")
            storage.compareAndSetStringsOrThrow(mapOf("theme" to "dark"), mapOf("theme" to "light"))
        }
        assertEquals(emptyList(), reports)
    }
}
