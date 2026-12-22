package app.logdate.client.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.logdate.client.database.entities.media.IndexedImageEntity
import app.logdate.client.database.entities.media.IndexedVideoEntity
import app.logdate.client.database.entities.media.MediaDimensions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The sizes the Library lays photos and videos out with, kept in the real database. */
class IndexedMediaSizeDaoJvmTest {
    @Test
    fun `sizes are saved for photos and videos and leave the rest alone`() =
        runTest {
            val database = Room.inMemoryDatabaseBuilder<LogDateDatabase>().setDriver(BundledSQLiteDriver()).build()
            try {
                val dao = database.indexedMediaDao()
                val photo = image("photo")
                val other = image("other")
                val clip = video("clip")
                dao.insertImage(photo)
                dao.insertImage(other)
                dao.insertVideo(clip)

                dao.setSizes(
                    mapOf(
                        photo.uid to MediaDimensions(3000, 4000),
                        clip.uid to MediaDimensions(1920, 1080),
                        Uuid.random() to MediaDimensions(1, 1),
                    ),
                )

                assertEquals(photo.copy(dimensions = MediaDimensions(3000, 4000)), dao.getImageById(photo.uid).first())
                assertEquals(clip.copy(dimensions = MediaDimensions(1920, 1080)), dao.getVideoById(clip.uid).first())
                assertEquals(other, dao.getImageById(other.uid).first())
            } finally {
                database.close()
            }
        }

    private fun image(name: String) =
        IndexedImageEntity(
            uid = Uuid.random(),
            uri = "content://media/$name",
            timestamp = TAKEN_AT,
            indexedAt = TAKEN_AT,
            mimeType = "image/jpeg",
            fileSize = 0,
            dimensions = MediaDimensions(0, 0),
            location = null,
        )

    private fun video(name: String) =
        IndexedVideoEntity(
            uid = Uuid.random(),
            uri = "content://media/$name",
            timestamp = TAKEN_AT,
            indexedAt = TAKEN_AT,
            mimeType = "video/mp4",
            fileSize = 0,
            dimensions = MediaDimensions(0, 0),
            location = null,
            duration = 5.seconds,
        )

    private companion object {
        val TAKEN_AT = Instant.fromEpochMilliseconds(1_700_000_000_000L)
    }
}
