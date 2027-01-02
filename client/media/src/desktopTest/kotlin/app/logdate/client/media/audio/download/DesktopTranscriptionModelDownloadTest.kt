package app.logdate.client.media.audio.download

import app.logdate.client.media.audio.models.CompiledSpeechModelManifestSource
import app.logdate.client.media.audio.sherpa.DesktopSherpaModelManager
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopTranscriptionModelDownloadTest {
    private val manifest = CompiledSpeechModelManifestSource.currentManifest()
    private val refinementSpec = checkNotNull(manifest.selectForSlot("refinement", Long.MAX_VALUE))
    private val streamingSpec = checkNotNull(manifest.selectForSlot("streaming"))
    private val vadSpec = checkNotNull(manifest.selectForSlot("vad"))

    @Test
    fun cleanInstallationAcquiresParakeetVadAndStreamingBeforeReportingReady() {
        withServer(parakeetArchive(), streamingArchive()) { root, manager, _ ->
            assertFalse(manager.isRefinementModelReady())
            val statuses =
                runBlocking {
                    manager
                        .downloadRefinementModel()
                        .onEach {
                            if (it == ModelDownloadStatus.Completed) assertTrue(manager.isRefinementModelReady())
                        }.toList()
                }
            assertEquals(ModelDownloadStatus.Completed, statuses.last())
            assertEquals(1, statuses.count { it == ModelDownloadStatus.Completed })
            assertTrue(manager.isRefinementModelReady())
            assertTrue(manager.isStreamingModelReady())
            assertTrue(root.resolve("${vadSpec.slot}/${vadSpec.id}/silero_vad.onnx").isFile)
            assertFalse(root.resolve("${refinementSpec.slot}/${refinementSpec.id}.installing").exists())
        }
    }

    @Test
    fun truncatedArchiveNeverBecomesAnInstalledModel() {
        val archive = parakeetArchive()
        withServer(archive.copyOf(archive.size / 2)) { _, manager, _ ->
            val statuses = runBlocking { manager.downloadRefinementModel().toList() }
            assertEquals(ModelDownloadStatus.ArchiveCorrupt, statuses.last())
            assertFalse(statuses.contains(ModelDownloadStatus.Completed))
            assertFalse(manager.isRefinementModelReady())
        }
    }

    @Test
    fun failedDownloadDoesNotRemoveTheExistingDestinationOrLinkedFiles() {
        withServer(byteArrayOf(1, 2, 3)) { root, manager, _ ->
            val external = root.resolve("external").apply { mkdir() }
            val sentinel = external.resolve("keep.txt").apply { writeText("keep this file") }
            val destination = root.resolve("${refinementSpec.slot}/${refinementSpec.id}").apply { parentFile.mkdirs() }
            Files.createSymbolicLink(destination.toPath(), external.toPath())
            val statuses = runBlocking { manager.downloadRefinementModel().toList() }
            assertEquals(ModelDownloadStatus.ArchiveCorrupt, statuses.last())
            assertTrue(sentinel.exists())
            assertTrue(Files.isSymbolicLink(destination.toPath()))
        }
    }

    @Test
    fun aShortHttpBodyIsATemporaryConnectionFailure() {
        withServer(parakeetArchive(), announcedExtraBytes = 1_000) { _, manager, _ ->
            val statuses = runBlocking { manager.downloadRefinementModel().toList() }
            assertEquals(ModelDownloadStatus.NoNetwork, statuses.last())
        }
    }

    @Test
    fun connectionRefusalRemainsATemporaryConnectionFailure() {
        val root = Files.createTempDirectory("logdate-refused-download").toFile()
        try {
            val port = ServerSocket(0).use { it.localPort }
            val manager = DesktopSherpaModelManager(root, "http://127.0.0.1:$port/parakeet")
            assertEquals(ModelDownloadStatus.NoNetwork, runBlocking { manager.downloadRefinementModel().toList() }.last())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun waitingForUnpackingSpaceReusesTheCompleteArchiveEvenAfterRestart() {
        var freeBytes = 1_024L
        val transfers = AtomicInteger()
        withServer(
            archive = parakeetArchive(contentSize = 100_000),
            streamingArchive = streamingArchive(),
            availableBytes = { freeBytes },
            onParakeetRequest = { transfers.incrementAndGet() },
        ) { root, manager, origin ->
            root.resolve("${vadSpec.slot}/${vadSpec.id}").mkdirs()
            root.resolve("${vadSpec.slot}/${vadSpec.id}/silero_vad.onnx").writeText("existing speech detection")
            assertEquals(ModelDownloadStatus.OutOfStorage, runBlocking { manager.downloadRefinementModel().toList() }.last())
            assertEquals(1, transfers.get())
            assertEquals(ModelDownloadStatus.OutOfStorage, runBlocking { manager.downloadRefinementModel().toList() }.last())
            assertEquals(1, transfers.get())
            val restarted =
                DesktopSherpaModelManager(root, "$origin/parakeet", "$origin/vad", "$origin/streaming", { freeBytes })
            assertEquals(ModelDownloadStatus.OutOfStorage, runBlocking { restarted.downloadRefinementModel().toList() }.last())
            assertEquals(1, transfers.get())
            freeBytes = 1_000_000
            assertEquals(ModelDownloadStatus.Completed, runBlocking { restarted.downloadRefinementModel().toList() }.last())
            assertEquals(1, transfers.get())
            assertTrue(restarted.isRefinementModelReady())
            assertFalse(root.resolve("${refinementSpec.slot}/${refinementSpec.id}.downloaded").exists())
        }
    }

    @Test
    fun startupReconcilesCachedPackagesLeftAfterAnInstalledDirectoryWasPublished() {
        withServer(parakeetArchive(), streamingArchive()) { root, manager, _ ->
            assertEquals(ModelDownloadStatus.Completed, runBlocking { manager.downloadRefinementModel().toList() }.last())
            for (rel in listOf("${refinementSpec.slot}/${refinementSpec.id}", "${vadSpec.slot}/${vadSpec.id}")) {
                root.resolve("$rel.downloaded").writeText("leftover archive")
                root.resolve("$rel.transfer-state").writeText("leftover state")
            }
            assertTrue(manager.checkRefinementModelReady())
            for (rel in listOf("${refinementSpec.slot}/${refinementSpec.id}", "${vadSpec.slot}/${vadSpec.id}")) {
                assertFalse(root.resolve("$rel.downloaded").exists())
                assertFalse(root.resolve("$rel.transfer-state").exists())
            }
            assertTrue(manager.checkRefinementModelReady())
        }
    }

    @Test
    fun dotSlashTarEntriesExtractRequiredFilesAtDestinationRoot() {
        val archive =
            createTarBz2(
                folder = "./sherpa-onnx-nemo-parakeet_tdt_transducer_110m-en-36000-int8",
                names = refinementSpec.requiredFiles,
                contentSize = 0,
                includeDotRoot = true,
            )
        withServer(archive, streamingArchive()) { root, manager, _ ->
            val statuses = runBlocking { manager.downloadRefinementModel().toList() }
            assertEquals(ModelDownloadStatus.Completed, statuses.last())
            assertTrue(manager.isRefinementModelReady())
            val destination = root.resolve("${refinementSpec.slot}/${refinementSpec.id}")
            for (name in refinementSpec.requiredFiles) {
                assertTrue(destination.resolve(name).isFile, "Expected $name directly in $destination")
            }
        }
    }

    private fun parakeetArchive(contentSize: Int = 0): ByteArray = createTarBz2("parakeet", refinementSpec.requiredFiles, contentSize)

    private fun streamingArchive(): ByteArray = createTarBz2("kroko", streamingSpec.requiredFiles, contentSize = 0)

    private fun createTarBz2(
        folder: String,
        names: List<String>,
        contentSize: Int,
        includeDotRoot: Boolean = false,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        TarArchiveOutputStream(BZip2CompressorOutputStream(output)).use { tar ->
            if (includeDotRoot) {
                tar.putArchiveEntry(TarArchiveEntry("./"))
                tar.closeArchiveEntry()
                tar.putArchiveEntry(TarArchiveEntry("$folder/"))
                tar.closeArchiveEntry()
            }
            for (name in names) {
                val contents = if (contentSize > 0) ByteArray(contentSize) { 1 } else "test model contents for $name".toByteArray()
                val entry = TarArchiveEntry("$folder/$name").apply { size = contents.size.toLong() }
                tar.putArchiveEntry(entry)
                tar.write(contents)
                tar.closeArchiveEntry()
            }
        }
        return output.toByteArray()
    }

    private fun withServer(
        archive: ByteArray,
        streamingArchive: ByteArray = streamingArchive(),
        availableBytes: (File) -> Long = { it.usableSpace },
        onParakeetRequest: () -> Unit = {},
        announcedExtraBytes: Long = 0,
        block: (File, DesktopSherpaModelManager, String) -> Unit,
    ) {
        val directory = Files.createTempDirectory("logdate-transcription-install").toFile()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val bytes =
                when (path) {
                    "/parakeet" -> {
                        onParakeetRequest()
                        archive
                    }

                    "/streaming" -> {
                        streamingArchive
                    }

                    else -> {
                        "speech detection model".toByteArray()
                    }
                }
            val extra = if (path == "/parakeet") announcedExtraBytes else 0L
            exchange.sendResponseHeaders(200, bytes.size.toLong() + extra)
            try {
                exchange.responseBody.use { it.write(bytes) }
            } catch (_: IOException) {
                exchange.close()
            }
        }
        server.start()
        try {
            val origin = "http://127.0.0.1:${server.address.port}"
            block(
                directory,
                DesktopSherpaModelManager(directory, "$origin/parakeet", "$origin/vad", "$origin/streaming", availableBytes),
                origin,
            )
        } finally {
            server.stop(0)
            directory.deleteRecursively()
        }
    }
}
