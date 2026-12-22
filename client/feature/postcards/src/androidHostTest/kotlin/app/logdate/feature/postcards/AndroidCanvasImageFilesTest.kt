package app.logdate.feature.postcards

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.test.core.app.ApplicationProvider
import app.logdate.client.media.AndroidMediaManager
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A finished image has to be one that both the photo library and the share sheet can take. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidCanvasImageFilesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val files = AndroidCanvasImageFiles(context)

    @Test
    fun `a finished image is a file at the size it was drawn`() =
        runTest {
            val file = write("slide")

            val picture = assertNotNull(BitmapFactory.decodeFile(file.path))
            assertEquals(1080 to 1350, picture.width to picture.height)
        }

    @Test
    fun `a finished image can be saved to the photo library`() =
        runTest {
            val address = assertNotNull(files.write("slide", ImageBitmap(1080, 1350), isPhotographic = true))
            val library = PhotoLibrary(File(context.cacheDir, "saved.jpg"))
            library.attachInfo(context, ProviderInfo().apply { authority = MediaStore.AUTHORITY })
            ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, library)

            AndroidMediaManager(context.contentResolver, context).addToDefaultCollection(address)

            val row = library.added.single()
            assertEquals("slide.jpg", row.getAsString(MediaStore.MediaColumns.DISPLAY_NAME))
            assertEquals("image/jpeg", row.getAsString(MediaStore.MediaColumns.MIME_TYPE))
            assertContentEquals(File(assertNotNull(Uri.parse(address).path)).readBytes(), library.saved.readBytes())
        }

    @Test
    fun `old images are cleared so the cache stays small`() =
        runTest {
            repeat(45) { write("slide-$it") }

            assertTrue(
                write("last")
                    .parentFile
                    ?.listFiles()
                    .orEmpty()
                    .size <= 41,
            )
        }

    private suspend fun write(name: String): File {
        val address = files.write(name, ImageBitmap(1080, 1350), isPhotographic = true)
        return File(assertNotNull(Uri.parse(address).path))
    }
}

/** The part of the phone's photo library that saving uses: rows go in, and one file is written. */
private class PhotoLibrary(
    val saved: File,
) : ContentProvider() {
    val added = mutableListOf<ContentValues>()

    override fun onCreate() = true

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri {
        added += ContentValues(values)
        return ContentUris.withAppendedId(uri, added.size.toLong())
    }

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor = ParcelFileDescriptor.open(saved, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.parseMode(mode))

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ) = MatrixCursor(projection.orEmpty())

    override fun getType(uri: Uri): String? = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 1

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0
}
