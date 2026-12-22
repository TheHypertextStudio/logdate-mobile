package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import kotlin.test.Test
import kotlin.test.assertEquals

class ImageLocationTest {
    private val resolver = MediaFileResolver(InstallDirectories, fileExists = { false })

    @Test
    fun `a portable reference resolves to its file in this install`() {
        assertEquals(
            ImageLocation.LocalFile("/install/media/objects/sha256/9f/9f86d081.jpg"),
            imageLocation("logdate-media://library/objects/sha256/9f/9f86d081.jpg", resolver::filePath),
        )
    }

    @Test
    fun `file uris and bare paths are local files`() {
        assertEquals(
            ImageLocation.LocalFile("/install/media/a b.jpg"),
            imageLocation("file:///install/media/a%20b.jpg", resolver::filePath),
        )
        assertEquals(ImageLocation.LocalFile("/elsewhere/photo.jpg"), imageLocation("/elsewhere/photo.jpg", resolver::filePath))
    }

    @Test
    fun `content and Photos uris stay external`() {
        val content = "content://media/external/images/media/7"

        assertEquals(ImageLocation.External(content), imageLocation(content, resolver::filePath))
        assertEquals(ImageLocation.External("ph://ABC/L0/001"), imageLocation("ph://ABC/L0/001", resolver::filePath))
    }

    @Test
    fun `an app owned reference the resolver cannot place is unresolvable`() {
        listOf(
            "logdate-media://cache/x.jpg",
            "logdate-media://library/../a.jpg",
            "logdate-media://library//a.jpg",
            "logdate-media://library/a.jpg?size=1",
            "logdate-media://library/a.jpg#top",
            "logdate-media:library/a.jpg",
            "LogDate-Media://cache/x.jpg",
        ).forEach { reference ->
            assertEquals(ImageLocation.Unresolvable(reference), imageLocation(reference, resolver::filePath), reference)
        }
    }

    @Test
    fun `a similar scheme is still external`() {
        val reference = "logdate-media-extra://library/a.jpg"

        assertEquals(ImageLocation.External(reference), imageLocation(reference, resolver::filePath))
    }
}

private object InstallDirectories : MediaDirectories {
    override fun directory(collection: MediaCollection): String =
        when (collection) {
            MediaCollection.Library -> "/install/media"
            MediaCollection.Recordings -> "/install/audio_notes"
        }
}
