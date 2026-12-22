package app.logdate.client.media

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/** A file is added to the day its camera wrote in it, and never to the day it was saved or sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidMediaDetailsReaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val reader =
        AndroidMediaDetailsReader(ApplicationProvider.getApplicationContext<Context>(), now = { Instant.parse("2026-12-22T20:00:00Z") })

    private val otherApp = Robolectric.setupContentProvider(OtherApp::class.java, "chat.example")

    @Test
    fun `a photo's date and time zone come from its camera`() =
        runTest {
            val photo = photo("2026:07:04 18:30:00", offset = "+03:00")
            assertEquals(MediaDetails(MediaKind.Photo, Instant.parse("2026-07-04T15:30:00Z")), reader.read(otherApp.share(photo)))
        }

    @Test
    fun `a photo with no date does not borrow the date of its file`() =
        runTest {
            assertEquals(MediaDetails(MediaKind.Photo, takenAt = null), reader.read(otherApp.share(photo(null))))
        }

    @Test
    fun `a date from an unset or wrong clock is ignored`() =
        runTest {
            listOf("1970:01:01 00:00:00", "2031:01:01 00:00:00", "0000:00:00 00:00:00").forEach { written ->
                assertNull(reader.read(otherApp.share(photo(written)))?.takenAt, written)
            }
        }

    @Test
    fun `a document is not something to add`() =
        runTest {
            assertNull(reader.read(otherApp.share(folder.newFile("tickets.pdf"), type = "application/pdf")))
        }

    @Test
    fun `the gallery's own date comes first`() =
        runTest {
            val moved = Instant.parse("2026-07-05T09:00:00Z")
            val shared = otherApp.share(photo("2026:07:04 18:30:00", offset = "+03:00"), galleryDate = moved)
            assertEquals(moved, reader.read(shared)?.takenAt)
        }

    @Test
    fun `videos write their date in UTC`() {
        assertEquals(Instant.parse("2026-07-04T18:30:00Z"), containerDate("20260704T183000.000Z"))
        assertNull(containerDate("2019"))
    }

    @Test
    fun `a camera that wrote no time zone was in the phone's`() {
        val before = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            assertEquals(Instant.parse("2026-07-05T01:30:00Z"), cameraDate("2026:07:04 18:30:00", offset = null))
        } finally {
            TimeZone.setDefault(before)
        }
    }

    private fun photo(
        takenAt: String?,
        offset: String? = null,
    ): File {
        val file = File.createTempFile("photo", ".jpg", folder.root)
        file.outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file).apply {
            takenAt?.let { setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, it) }
            offset?.let { setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, it) }
            saveAttributes()
        }
        return file
    }

    /** Another app that hands over one file at a time. */
    class OtherApp : ContentProvider() {
        private lateinit var file: File
        private lateinit var type: String
        private var galleryDate: Instant? = null

        fun share(
            file: File,
            type: String = "image/jpeg",
            galleryDate: Instant? = null,
        ): String {
            this.file = file
            this.type = type
            this.galleryDate = galleryDate
            return "content://chat.example/${file.name}"
        }

        override fun onCreate() = true

        override fun getType(uri: Uri) = type

        override fun openFile(
            uri: Uri,
            mode: String,
        ): ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)

        override fun query(
            uri: Uri,
            projection: Array<String>?,
            selection: String?,
            selectionArgs: Array<String>?,
            sortOrder: String?,
        ): Cursor =
            MatrixCursor(arrayOf(MediaStore.MediaColumns.DATE_TAKEN)).apply {
                addRow(arrayOf(galleryDate?.toEpochMilliseconds()))
            }

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? = null

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<String>?,
        ) = 0

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<String>?,
        ) = 0
    }
}
