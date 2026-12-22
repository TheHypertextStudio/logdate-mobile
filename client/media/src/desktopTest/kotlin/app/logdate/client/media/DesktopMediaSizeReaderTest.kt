package app.logdate.client.media

import app.logdate.client.media.storage.DesktopMediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.repository.media.MediaPixelSize
import kotlinx.coroutines.test.runTest
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The size a photo is laid out at is the one it is shown at, whichever way the camera was held. */
class DesktopMediaSizeReaderTest {
    private val home: Path = Files.createTempDirectory("logdate-home").toRealPath()
    private val library: Path = home.resolve(".logdate/media").also { it.createDirectories() }
    private val reader = DesktopMediaSizeReader(MediaFileResolver(DesktopMediaDirectories(home.resolve(".logdate").toFile())))

    @AfterTest
    fun cleanUp() {
        home.toFile().deleteRecursively()
    }

    @Test
    fun `reads a photo by its stored reference`() =
        runTest {
            library.resolve("wide.jpg").writeBytes(jpeg(width = 40, height = 30))

            assertEquals(MediaPixelSize(40, 30), reader.readSize("logdate-media://library/wide.jpg", isVideo = false))
        }

    @Test
    fun `a photo the camera marked as turned is taller than it is wide`() =
        runTest {
            val file = library.resolve("upright.jpg").apply { writeBytes(jpeg(width = 40, height = 30).markedAsTurned()) }

            assertEquals(MediaPixelSize(30, 40), reader.readSize("file://$file", isVideo = false))
        }

    @Test
    fun `a missing or unreadable file has no size`() =
        runTest {
            library.resolve("broken.jpg").writeBytes(byteArrayOf(1, 2, 3))

            assertNull(reader.readSize("logdate-media://library/broken.jpg", isVideo = false))
            assertNull(reader.readSize("logdate-media://library/missing.jpg", isVideo = false))
        }

    private fun jpeg(
        width: Int,
        height: Int,
    ): ByteArray =
        ByteArrayOutputStream()
            .also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", it) }
            .toByteArray()

    /** Adds the EXIF orientation a phone writes when it is held upright (6: turn a quarter clockwise). */
    private fun ByteArray.markedAsTurned(): ByteArray {
        val exif =
            "FFE10022457869660000" + "4D4D002A00000008" + "0001" + "011200030000000100060000" + "00000000"
        val startOfImage = 2
        return copyOfRange(0, startOfImage) + exif.hexToByteArray(HexFormat.UpperCase) + copyOfRange(startOfImage, size)
    }
}
