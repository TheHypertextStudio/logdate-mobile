@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.storage.MediaCollection
import app.logdate.client.media.storage.MediaDirectories
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.feature.stickers.vision.VisionRaster
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.create
import platform.Foundation.writeToFile
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VisionSegmentationEngineTest {
    private val library = NSTemporaryDirectory().trimEnd('/') + "/sticker-vision-${Random.nextLong()}"
    private val mediaFiles = MediaFileResolver(LibraryAt(library), fileExists = { false })
    private val externalReads = mutableListOf<String>()

    @AfterTest
    fun deleteLibrary() {
        NSFileManager.defaultManager.removeItemAtPath(library, error = null)
    }

    @Test
    fun `the simulator offers only the lasso and brush`() {
        assertTrue(isRunningInSimulator())
        val notSupported = Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM)

        val capabilities = VisionSegmentationEngine(mediaFiles::filePath, readMedia = { ByteArray(0) }).capabilities.value

        assertEquals(notSupported, capabilities.autoSubjects)
        assertEquals(notSupported, capabilities.pickSubject)
        assertEquals(notSupported, capabilities.promptAnything)
        assertTrue(capabilities.canCreate)
    }

    @Test
    fun `a device offers subjects and taps but never tap on anything`() {
        val capabilities = visionCapabilities(visionRuns = true)

        assertEquals(Capability.Available, capabilities.autoSubjects)
        assertEquals(Capability.Available, capabilities.pickSubject)
        assertEquals(Capability.Unavailable(UnavailableReason.NOT_SUPPORTED_ON_PLATFORM), capabilities.promptAnything)
    }

    @Test
    fun `the system model needs no download`() =
        runTest {
            val onDevice = engine(visionRuns = true).prepare().toList()
            val inSimulator = engine(visionRuns = false).prepare().toList()

            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.Completed), onDevice)
            assertEquals(listOf<ModelDownloadStatus>(ModelDownloadStatus.NotSupported), inSimulator)
        }

    @Test
    fun `opens a photo by its portable reference`() =
        runTest {
            writePng("photo.png", width = 40, height = 30)

            val opened = assertIs<OpenResult.Opened>(engine().open("logdate-media://library/photo.png"))

            opened.session.use { session ->
                assertEquals(40, session.width)
                assertEquals(30, session.height)
            }
            assertTrue(externalReads.isEmpty())
        }

    @Test
    fun `opens a Photos asset through the media manager`() =
        runTest {
            val png = requireNotNull(SkiaRasters.encodePng(white(24, 12)))

            val opened = assertIs<OpenResult.Opened>(engine(readMedia = { png }).open("ph://ASSET/L0/001"))

            opened.session.use { assertEquals(24, it.width) }
            assertEquals(listOf("ph://ASSET/L0/001"), externalReads)
        }

    @Test
    fun `leaving while a photo decodes releases the decoded photo`() =
        runTest {
            val png = requireNotNull(SkiaRasters.encodePng(white(24, 12)))
            val released = mutableListOf<VisionRaster>()
            val caller =
                launch {
                    val decoding = coroutineContext.job
                    val engine =
                        engine(
                            readMedia = {
                                decoding.cancel()
                                png
                            },
                            releaseRaster = { raster ->
                                released += raster
                                raster.close()
                            },
                        )
                    engine.open("ph://ASSET/L0/001")
                }

            caller.join()

            assertTrue(caller.isCancelled)
            assertEquals(1, released.size)
            assertEquals(24, released.single().width)
        }

    @Test
    fun `closing a session releases its decoded photo once`() =
        runTest {
            val png = requireNotNull(SkiaRasters.encodePng(white(24, 12)))
            var released = 0
            val opened =
                assertIs<OpenResult.Opened>(
                    engine(
                        readMedia = { png },
                        releaseRaster = { raster ->
                            released++
                            raster.close()
                        },
                    ).open("ph://ASSET/L0/001"),
                )

            opened.session.close()
            opened.session.close()

            assertEquals(1, released)
        }

    @Test
    fun `a missing or unreadable photo fails to decode`() =
        runTest {
            val missing = engine().open("logdate-media://library/missing.png")
            val unresolvable = engine().open("logdate-media://cache/x.png")
            val unreadable = engine(readMedia = { error("no such asset") }).open("ph://GONE")

            assertEquals(OpenResult.Failed(SegmentationError.DecodeFailed), missing)
            assertEquals(OpenResult.Failed(SegmentationError.DecodeFailed), unresolvable)
            assertEquals(OpenResult.Failed(SegmentationError.DecodeFailed), unreadable)
            assertEquals(listOf("ph://GONE"), externalReads)
        }

    @Test
    fun `in the simulator subjects fail with a reason instead of finding none`() =
        runTest {
            writePng("subject.png", width = 4, height = 4)
            val opened = assertIs<OpenResult.Opened>(engine(visionRuns = false).open("logdate-media://library/subject.png"))

            val error = opened.session.use { assertIs<SegmentationException>(it.subjects().exceptionOrNull()).error }

            val message = assertIs<SegmentationError.Unexpected>(error).message
            assertTrue("iOS Simulator" in message, message)
        }

    private fun engine(
        visionRuns: Boolean = false,
        readMedia: suspend (String) -> ByteArray = { error("not a Photos asset") },
        releaseRaster: (VisionRaster) -> Unit = VisionRaster::close,
    ): VisionSegmentationEngine =
        VisionSegmentationEngine(
            mediaFilePath = mediaFiles::filePath,
            readMedia = { uri ->
                externalReads += uri
                readMedia(uri)
            },
            visionRuns = visionRuns,
            releaseRaster = releaseRaster,
        )

    private fun writePng(
        name: String,
        width: Int,
        height: Int,
    ) {
        val created =
            NSFileManager.defaultManager.createDirectoryAtPath(
                library,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
        check(created) { "Could not create $library" }
        val bytes = requireNotNull(SkiaRasters.encodePng(white(width, height)))
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        check(data.writeToFile("$library/$name", atomically = true)) { "Could not write $name" }
    }
}

private fun white(
    width: Int,
    height: Int,
): RgbaRaster = RgbaRaster(width, height, ByteArray(width * height * 4) { 0xFF.toByte() })

/** A library collection in a fresh temporary directory, so references resolve without touching the app's media. */
private class LibraryAt(
    private val library: String,
) : MediaDirectories {
    override fun directory(collection: MediaCollection): String =
        when (collection) {
            MediaCollection.Library -> library
            MediaCollection.Recordings -> "$library-recordings"
        }
}
