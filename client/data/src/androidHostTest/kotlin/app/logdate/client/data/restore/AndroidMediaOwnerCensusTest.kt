package app.logdate.client.data.restore

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.logdate.client.data.notes.drafts.AndroidLocalEntryDraftStore
import app.logdate.client.database.LogDateDatabase
import app.logdate.client.database.entities.PostcardEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class AndroidMediaOwnerCensusTest {
    @Test
    fun `soft-deleted rows remain media owners until their rows are purged`() {
        val queries = mutableListOf<String>()
        val references =
            collectAndroidMediaOwnerReferences { sql ->
                queries += sql
                listOf("tombstoned:$sql")
            }

        assertEquals(16, queries.size)
        assertTrue(queries.any { it == "SELECT contentUri FROM image_notes" })
        assertTrue(queries.any { it == "SELECT coverImageUri FROM journals" })
        assertTrue(queries.any { it == "SELECT cover_image_uri FROM events" })
        assertTrue(queries.any { it == "SELECT photo_uri FROM people" })
        assertTrue(queries.any { it == "SELECT mediaUri FROM transcriptions" })
        assertTrue(queries.any { it == "SELECT contentUri FROM storage_metadata" })
        assertTrue(queries.any { it == "SELECT source_media_ref FROM stickers" })
        assertTrue(queries.any { it == "SELECT uri FROM indexed_media_images" })
        assertTrue(queries.any { it == "SELECT uri FROM indexed_media_videos" })
        assertTrue(queries.any { it == "SELECT uri FROM media_images" })
        assertTrue(queries.none { "WHERE" in it })
        assertEquals(16, references.size)
        assertFalse(references.isEmpty())
    }

    @Test
    fun `finds photos inside a carousel and in saved settings`() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val folder = Files.createTempDirectory("media-census-").toFile()
            val job = Job()
            val settings =
                PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { File(folder, "settings.preferences_pb") }
            val drafts =
                PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { File(folder, "drafts.preferences_pb") }
            val database = Room.inMemoryDatabaseBuilder(context, LogDateDatabase::class.java).build()
            try {
                val now = Instant.parse("2026-01-02T03:04:05Z")
                database.postcardDao().insert(
                    PostcardEntity(
                        id = Uuid.random(),
                        title = "Summer",
                        createdAt = now,
                        modifiedAt = now,
                        documentJson = """{"slides":[{"elements":[{"mediaUri":"${reference(ON_SLIDE)}"}]}]}""",
                    ),
                )
                settings.edit { it[stringPreferencesKey("profile_photo_uri")] = reference(PROFILE) }
                val census = AndroidMediaOwnerCensus(database, settings, AndroidLocalEntryDraftStore(drafts))

                assertEquals(setOf(ON_SLIDE, PROFILE), census.mentioned(setOf(ON_SLIDE, PROFILE, UNUSED)))
            } finally {
                database.close()
                job.cancelAndJoin()
                folder.deleteRecursively()
            }
        }

    private fun reference(name: String) = "logdate-media://library/objects/sha256/${name.take(2)}/$name"

    private companion object {
        val ON_SLIDE = "a1".repeat(32) + ".jpg"
        val PROFILE = "b2".repeat(32) + ".jpg"
        val UNUSED = "c3".repeat(32) + ".jpg"
    }
}
