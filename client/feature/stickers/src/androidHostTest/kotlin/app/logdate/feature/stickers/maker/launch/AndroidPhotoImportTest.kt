package app.logdate.feature.stickers.maker.launch

import app.logdate.client.media.InMemoryMediaManager
import app.logdate.client.media.ManagedMediaImportSource
import app.logdate.client.media.ManagedMediaImporter
import app.logdate.client.media.StagedMediaFile
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidPhotoImportTest {
    private class FakeSource(
        private val fail: Boolean = false,
    ) : ManagedMediaImportSource {
        override suspend fun stage(sourceUri: String): StagedMediaFile {
            if (fail) error("The picker's grant expired")
            return StagedMediaFile(sourceFilePath = "/cache/picked.jpg", fileName = "picked.jpg", mimeType = "image/jpeg")
        }

        override suspend fun discard(stagedMedia: StagedMediaFile) = Unit
    }

    @Test
    fun `a picked photo is copied into LogDate media when the maker asks for it`() =
        runTest {
            val photo = pickedPhoto(ManagedMediaImporter(InMemoryMediaManager(), FakeSource()), "content://media/picker/1")

            assertEquals("file:///tmp/picked.jpg", photo.copy())
        }

    @Test
    fun `a picked photo that cannot be copied gives no photo`() =
        runTest {
            val photo = pickedPhoto(ManagedMediaImporter(InMemoryMediaManager(), FakeSource(fail = true)), "content://media/picker/1")

            assertNull(photo.copy())
        }
}
