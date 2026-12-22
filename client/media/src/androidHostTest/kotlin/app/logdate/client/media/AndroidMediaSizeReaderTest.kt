package app.logdate.client.media

import android.content.Context
import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import app.logdate.client.media.storage.androidMediaFileResolver
import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The size a photo is laid out at is the one it is shown at, whichever way the phone was held. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AndroidMediaSizeReaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val reader = AndroidMediaSizeReader(context, androidMediaFileResolver(context))

    @Test
    fun `reads a photo without turning it`() =
        runTest {
            assertEquals(MediaPixelSize(40, 30), reader.readSize("file://${photo()}", isVideo = false))
        }

    @Test
    fun `a photo the camera marked as turned is taller than it is wide`() =
        runTest {
            val photo = photo()
            ExifInterface(photo).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }

            assertEquals(MediaPixelSize(30, 40), reader.readSize("file://$photo", isVideo = false))
        }

    @Test
    fun `a missing or unreadable file has no size`() =
        runTest {
            val broken = folder.newFile("broken.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }

            assertNull(reader.readSize("file://$broken", isVideo = false))
            assertNull(reader.readSize("file://${folder.root}/missing.jpg", isVideo = false))
        }

    private fun photo(): File =
        folder.newFile("photo.jpg").apply {
            outputStream().use { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
}
