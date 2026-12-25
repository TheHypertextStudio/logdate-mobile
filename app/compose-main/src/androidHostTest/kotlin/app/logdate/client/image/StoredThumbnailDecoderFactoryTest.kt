package app.logdate.client.image

import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.SourceFetchResult
import coil3.request.CachePolicy
import coil3.request.Options
import coil3.size.Size
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [30])
class StoredThumbnailDecoderFactoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()
    private val decodedFiles = mutableListOf<Path>()
    private var sampled = true
    private var unreadable: Path? = null

    private val original by lazy {
        folder.newFile("photo.jpg").apply { writeBytes(ByteArray(64)) }
    }
    private val thumbnails by lazy {
        DiskCache
            .Builder()
            .directory(folder.newFolder("thumbnails").toOkioPath())
            .maxSizeBytes(1024L * 1024)
            .build()
    }
    private val factory by lazy { StoredThumbnailDecoderFactory(thumbnails) }

    /** Stands in for the real decoders and records which file each decode read. */
    private val recording =
        Decoder.Factory { result, _, _ ->
            Decoder {
                val file = result.source.file()
                decodedFiles += file
                check(file != unreadable) { "Damaged file" }
                DecodeResult(Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).asImage(), sampled)
            }
        }
    private val loader by lazy {
        ImageLoader
            .Builder(context)
            .components {
                add(factory)
                add(recording)
            }.build()
    }

    @Test
    fun `a tile drawn once is read from its stored copy the next time`() =
        runTest {
            decodeTile()
            val second = decodeTile()

            assertEquals(originalPath(), decodedFiles.first())
            assertEquals(2, decodedFiles.size)
            assertTrue(decodedFiles.last() != originalPath(), "the full-size photo was decoded again")
            assertTrue(second.isSampled, "a larger view could reuse the small copy")
        }

    @Test
    fun `an edited photo is read again`() =
        runTest {
            decodeTile()
            original.writeBytes(ByteArray(128))
            decodeTile()

            assertEquals(listOf(originalPath(), originalPath()), decodedFiles)
        }

    @Test
    fun `a damaged stored copy falls back to the photo`() =
        runTest {
            decodeTile()
            decodeTile()
            unreadable = decodedFiles.last()

            decodeTile()

            assertEquals(originalPath(), decodedFiles.last())
        }

    @Test
    fun `a photo already at tile size is not copied`() =
        runTest {
            sampled = false
            decodeTile()
            decodeTile()

            assertEquals(listOf(originalPath(), originalPath()), decodedFiles)
        }

    @Test
    fun `a large grid tile uses a stored copy while a full-screen view reads the original file`() =
        runTest {
            val largeTile = Size(StoredThumbnailDecoderFactory.MAX_THUMBNAIL_PX, StoredThumbnailDecoderFactory.MAX_THUMBNAIL_PX)
            assertNotNull(assertNotNull(factory.create(source(), Options(context, size = largeTile), loader)).decode())
            assertNotNull(assertNotNull(factory.create(source(), Options(context, size = largeTile), loader)).decode())

            assertEquals(originalPath(), decodedFiles.first())
            assertTrue(decodedFiles.last() != originalPath(), "the large grid tile decoded the full-size photo again")
            assertNull(factory.create(source(), Options(context, size = Size(1344, 2992)), loader))
            assertNull(factory.create(source(), Options(context, size = Size.ORIGINAL), loader))
        }

    @Test
    fun `a read-only policy still reads an existing stored copy`() =
        runTest {
            decodeTile()
            val readOnly = Options(context, size = Size(448, 448), diskCachePolicy = CachePolicy.READ_ONLY)
            val second = assertNotNull(assertNotNull(factory.create(source(), readOnly, loader)).decode())

            assertEquals(originalPath(), decodedFiles.first())
            assertEquals(2, decodedFiles.size)
            assertTrue(decodedFiles.last() != originalPath(), "read-only policy skipped the stored copy")
            assertTrue(second.isSampled)
        }

    @Test
    fun `a read-only policy does not store a new copy on a miss`() =
        runTest {
            val readOnly = Options(context, size = Size(448, 448), diskCachePolicy = CachePolicy.READ_ONLY)
            assertNotNull(assertNotNull(factory.create(source(), readOnly, loader)).decode())
            assertNotNull(assertNotNull(factory.create(source(), readOnly, loader)).decode())

            assertEquals(listOf(originalPath(), originalPath()), decodedFiles)
        }

    private suspend fun decodeTile(): DecodeResult =
        assertNotNull(assertNotNull(factory.create(source(), Options(context, size = Size(448, 448)), loader)).decode())

    private fun source() =
        SourceFetchResult(ImageSource(originalPath(), FileSystem.SYSTEM), mimeType = "image/jpeg", dataSource = DataSource.DISK)

    private fun originalPath(): Path = original.toOkioPath()
}
