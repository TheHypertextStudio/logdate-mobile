package app.logdate.client.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhoneGalleryIdTest {
    @Test
    fun `one photo has one number however it was handed over`() {
        listOf(
            "content://media/external/images/media/123",
            "content://media/external_primary/video/media/123",
            "content://media/picker/0/com.android.providers.media.photopicker/media/123",
            "content://media/picker_get_content/0/com.android.providers.media.photopicker/media/123",
            "content://com.android.providers.media.documents/document/image%3A123",
        ).forEach { assertEquals(123, phoneGalleryId(it), it) }
    }

    @Test
    fun `other apps and cloud photos have no number of the phone's`() {
        listOf(
            "content://media/picker/0/com.google.android.apps.photos.cloudpicker/media/123",
            "content://com.android.providers.downloads.documents/document/123",
            "content://chat.example/files/123",
            "logdate-media:sha256/123",
        ).forEach { assertNull(phoneGalleryId(it), it) }
    }
}
