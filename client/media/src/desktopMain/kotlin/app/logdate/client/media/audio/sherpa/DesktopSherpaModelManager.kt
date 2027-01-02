package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.download.FileModelDownloadRequest
import app.logdate.client.media.audio.download.ModelDownloadRequest
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.audio.download.ModelPackageInstallation
import app.logdate.client.media.audio.download.checkedModelPackageReady
import app.logdate.client.media.audio.download.deleteModelDirectory
import app.logdate.client.media.audio.download.downloadModelPackage
import app.logdate.client.media.audio.models.CompiledSpeechModelManifestSource
import app.logdate.client.media.audio.models.LegacyModelMigration
import app.logdate.client.media.audio.models.SlotModelStore
import app.logdate.client.media.audio.models.SpeechModelManifestSource
import app.logdate.client.media.audio.models.SpeechModelSpec
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * Desktop counterpart of `SherpaOnnxModelManager`. Stores models under
 * `<root>/<slot>/<model-id>/` using [SlotModelStore] and resolves specs from
 * [SpeechModelManifestSource].
 */
internal class DesktopSherpaModelManager(
    private val rootDirectory: File = defaultRootDirectory(),
    private val parakeetDownloadUrl: String? = null,
    private val vadDownloadUrl: String? = null,
    private val streamingDownloadUrl: String? = null,
    private val availableBytes: (File) -> Long = { it.usableSpace },
    private val manifestSource: SpeechModelManifestSource = CompiledSpeechModelManifestSource,
) {
    private val slotStore = SlotModelStore(rootDirectory.toOkioPath(), FileSystem.SYSTEM)
    private var migrated = false

    fun streamingModelSpec(): SpeechModelSpec =
        checkNotNull(manifestSource.currentManifest().selectForSlot(SLOT_STREAMING)) {
            "No streaming model declared in speech manifest"
        }

    fun refinementModelSpec(): SpeechModelSpec =
        checkNotNull(
            manifestSource.currentManifest().selectForSlot(SLOT_REFINEMENT, deviceRamBytes = Long.MAX_VALUE),
        ) {
            "No refinement model declared in speech manifest"
        }

    fun vadModelSpec(): SpeechModelSpec =
        checkNotNull(manifestSource.currentManifest().selectForSlot(SLOT_VAD)) {
            "No VAD model declared in speech manifest"
        }

    fun taggingModelSpec(): SpeechModelSpec =
        checkNotNull(manifestSource.currentManifest().selectForSlot(SLOT_TAGGING)) {
            "No tagging model declared in speech manifest"
        }

    fun modelDirectoryFor(spec: SpeechModelSpec): File = slotStore.modelDirectory(spec.slot, spec.id).toFile()

    fun refinementDownloadRequest(): ModelDownloadRequest {
        ensureMigrated()
        return FileModelDownloadRequest(slotStore.downloadMarkerPath(SLOT_REFINEMENT).toString())
    }

    fun taggingDownloadRequest(): ModelDownloadRequest {
        ensureMigrated()
        return FileModelDownloadRequest(slotStore.downloadMarkerPath(SLOT_TAGGING).toString())
    }

    /** Migrates legacy top-level markers/directories, removes retired dirs, and prunes inactive slot entries. */
    fun cleanupRetiredModels() {
        migrated = false
        ensureMigrated()
    }

    fun getRefinementModelPath(): String? = if (isRefinementModelReady()) modelDirectoryFor(refinementModelSpec()).absolutePath else null

    fun checkRefinementModelReady(): Boolean = checkRefinementFilesReady() && getVadModelPath() != null

    fun isRefinementModelReady(): Boolean = modelReady { checkRefinementModelReady() }

    fun getStreamingModelPath(): String? = if (isStreamingModelReady()) modelDirectoryFor(streamingModelSpec()).absolutePath else null

    fun isStreamingModelReady(): Boolean =
        modelReady {
            ensureMigrated()
            val spec = streamingModelSpec()
            checkedModelPackageReady(modelDirectoryFor(spec).path, spec.requiredFiles)
        }

    fun getAudioTaggingModelPath(): String? = if (isAudioTaggingModelReady()) modelDirectoryFor(taggingModelSpec()).absolutePath else null

    fun checkAudioTaggingModelReady(): Boolean {
        ensureMigrated()
        val spec = taggingModelSpec()
        if (slotStore.quarantineIfPreviousLoadCrashed(spec.slot, spec.id)) return false
        return checkedModelPackageReady(modelDirectoryFor(spec).path, spec.requiredFiles)
    }

    suspend fun <T> guardRefinementModelLoad(
        spec: SpeechModelSpec,
        load: suspend () -> T,
    ): T? = slotStore.guardNativeModelLoad(spec.slot, spec.id, load)

    fun isAudioTaggingModelReady(): Boolean = modelReady { checkAudioTaggingModelReady() }

    private fun checkRefinementFilesReady(): Boolean {
        ensureMigrated()
        val spec = refinementModelSpec()
        if (slotStore.quarantineIfPreviousLoadCrashed(spec.slot, spec.id)) return false
        return checkedModelPackageReady(modelDirectoryFor(spec).path, spec.requiredFiles)
    }

    fun getVadModelPath(): String? {
        ensureMigrated()
        val spec = vadModelSpec()
        val dir = modelDirectoryFor(spec)
        if (!checkedModelPackageReady(dir.path, spec.requiredFiles)) return null
        return dir.resolve(spec.requiredFiles.first()).path
    }

    fun downloadRefinementModel(): Flow<ModelDownloadStatus> =
        flow {
            cleanupRetiredModels()
            val needsVad = getVadModelPath() == null
            val needsStreaming = !isStreamingModelReady()
            var completedBytes = 0L
            if (!checkRefinementFilesReady()) {
                val downloaded = emitRefinementDownload(hasMore = needsVad || needsStreaming) { emit(it) } ?: return@flow
                completedBytes = downloaded
            }
            if (needsVad) {
                val downloaded = emitVadDownload(completedBytes, hasMore = needsStreaming) { emit(it) } ?: return@flow
                completedBytes += downloaded
            }
            if (needsStreaming) {
                emitStreamingDownload(completedBytes) { emit(it) }
            } else if (!needsVad) {
                emit(ModelDownloadStatus.Completed)
            }
        }.flowOn(Dispatchers.IO)

    private suspend fun emitRefinementDownload(
        hasMore: Boolean,
        emitStatus: suspend (ModelDownloadStatus) -> Unit,
    ): Long? {
        val spec = refinementModelSpec()
        val url = parakeetDownloadUrl ?: spec.url
        val expectedSha = if (parakeetDownloadUrl == null) spec.sha256 else null
        var installed = false
        var bytes = 0L
        downloadSpec(spec, url, expectedSha, ::checkRefinementFilesReady)
            .collect { status ->
                when (status) {
                    is ModelDownloadStatus.Downloading -> {
                        bytes = status.bytesDownloaded
                        emitStatus(if (hasMore) status.copy(totalBytes = null) else status)
                    }

                    ModelDownloadStatus.Completed -> {
                        installed = true
                    }

                    else -> {
                        emitStatus(status)
                    }
                }
            }
        return if (installed) bytes else null
    }

    private suspend fun emitVadDownload(
        completedBytes: Long,
        hasMore: Boolean,
        emitStatus: suspend (ModelDownloadStatus) -> Unit,
    ): Long? {
        val spec = vadModelSpec()
        val url = vadDownloadUrl ?: spec.url
        val expectedSha = if (vadDownloadUrl == null) spec.sha256 else null
        val targetFileName = spec.requiredFiles.first()
        var installed = false
        downloadSpec(spec, url, expectedSha, { getVadModelPath() != null }, rawFileName = targetFileName)
            .collect { status ->
                when (status) {
                    is ModelDownloadStatus.Downloading -> {
                        emitStatus(
                            status.copy(
                                bytesDownloaded = completedBytes + status.bytesDownloaded,
                                totalBytes = if (hasMore) null else status.totalBytes?.plus(completedBytes),
                            ),
                        )
                    }

                    ModelDownloadStatus.Completed -> {
                        installed = true
                        if (!hasMore) emitStatus(ModelDownloadStatus.Completed)
                    }

                    else -> {
                        emitStatus(status)
                    }
                }
            }
        return if (installed) modelDirectoryFor(spec).resolve(targetFileName).takeIf(File::isFile)?.length() ?: 0L else null
    }

    private suspend fun emitStreamingDownload(
        completedBytes: Long,
        emitStatus: suspend (ModelDownloadStatus) -> Unit,
    ) {
        val spec = streamingModelSpec()
        val url = streamingDownloadUrl ?: spec.url
        val expectedSha = if (streamingDownloadUrl == null) spec.sha256 else null
        downloadSpec(spec, url, expectedSha, ::isStreamingModelReady)
            .collect { status ->
                when (status) {
                    is ModelDownloadStatus.Downloading -> {
                        emitStatus(
                            status.copy(
                                bytesDownloaded = completedBytes + status.bytesDownloaded,
                                totalBytes = status.totalBytes?.plus(completedBytes),
                            ),
                        )
                    }

                    is ModelDownloadStatus.Failure -> {
                        // Live streaming is an enhancement; refinement + VAD already enable full transcription.
                        Napier.w("Could not install optional desktop live streaming model: $status")
                        emitStatus(ModelDownloadStatus.Completed)
                    }

                    else -> {
                        emitStatus(status)
                    }
                }
            }
    }

    fun downloadAudioTaggingModel(): Flow<ModelDownloadStatus> {
        ensureMigrated()
        val spec = taggingModelSpec()
        return downloadSpec(spec, spec.url, spec.sha256, ::checkAudioTaggingModelReady)
    }

    private fun downloadSpec(
        spec: SpeechModelSpec,
        url: String,
        expectedSha256: String?,
        isReady: () -> Boolean,
        rawFileName: String? = null,
    ): Flow<ModelDownloadStatus> =
        downloadModelPackage(
            url,
            ModelPackageInstallation(
                destination = modelDirectoryFor(spec),
                requiredNames = spec.requiredFiles,
                isReady = isReady,
                unpackedBytes = { if (rawFileName == null) modelArchiveUnpackedBytes(it) else it.length() },
                extract = { archive, staging ->
                    if (rawFileName == null) {
                        extractModelArchive(archive, staging)
                    } else {
                        deleteModelDirectory(staging.path)
                        staging.mkdirs()
                        archive.copyTo(staging.resolve(rawFileName))
                    }
                },
                expectedSha256 = expectedSha256,
            ),
            availableBytes,
        )

    private fun ensureMigrated() {
        if (migrated) return
        migrated = true
        slotStore.migrateLegacyLayout(
            legacyMarkers = LEGACY_MARKERS,
            legacyModels = LEGACY_MODELS,
            retiredTopLevelDirs = RETIRED_MODEL_DIRS,
        )
        manifestSource.currentManifest().let { manifest ->
            manifest.selectForSlot(SLOT_STREAMING)?.let { slotStore.pruneInactiveModels(SLOT_STREAMING, it.id) }
            manifest
                .selectForSlot(SLOT_REFINEMENT, deviceRamBytes = Long.MAX_VALUE)
                ?.let { slotStore.pruneInactiveModels(SLOT_REFINEMENT, it.id) }
            manifest.selectForSlot(SLOT_VAD)?.let { slotStore.pruneInactiveModels(SLOT_VAD, it.id) }
            manifest.selectForSlot(SLOT_TAGGING)?.let { slotStore.pruneInactiveModels(SLOT_TAGGING, it.id) }
        }
    }

    private fun modelReady(check: () -> Boolean): Boolean =
        try {
            check()
        } catch (e: Exception) {
            Napier.e("Could not inspect installed model files", e)
            false
        }

    companion object {
        const val SLOT_STREAMING = "streaming"
        const val SLOT_REFINEMENT = "refinement"
        const val SLOT_VAD = "vad"
        const val SLOT_TAGGING = "tagging"
        const val VAD_MODEL_FILE_NAME = "silero_vad.onnx"

        private val LEGACY_MARKERS =
            mapOf(
                ".whisper-download-requested" to SLOT_REFINEMENT,
                ".parakeet-download-requested" to SLOT_REFINEMENT,
                ".tagging-download-requested" to SLOT_TAGGING,
            )

        private val LEGACY_MODELS =
            listOf(
                LegacyModelMigration("sherpa-onnx-parakeet-tdt-0.6b-v3-int8", SLOT_REFINEMENT, "sherpa-onnx-parakeet-tdt-0.6b-v3-int8"),
                LegacyModelMigration("sherpa-onnx-parakeet-tdt-110m-en-int8", SLOT_REFINEMENT, "sherpa-onnx-parakeet-tdt-110m-en-int8"),
                LegacyModelMigration("sherpa-onnx-stt-kroko", SLOT_STREAMING, "sherpa-onnx-stt-kroko"),
                LegacyModelMigration("sherpa-onnx-ced-small", SLOT_TAGGING, "sherpa-onnx-ced-small"),
                LegacyModelMigration("silero-vad", SLOT_VAD, "silero-vad"),
                LegacyModelMigration("silero_vad.onnx", SLOT_VAD, "silero-vad", targetFileName = VAD_MODEL_FILE_NAME),
            )

        private val RETIRED_MODEL_DIRS =
            listOf(
                "sherpa-onnx-stt",
                "sherpa-onnx-punct",
                "sherpa-onnx-whisper-small-en",
            )

        private fun defaultRootDirectory(): File {
            val home = System.getProperty("user.home") ?: "."
            val osName = System.getProperty("os.name")?.lowercase().orEmpty()
            val base =
                when {
                    "mac" in osName || "darwin" in osName -> {
                        File(home, "Library/Application Support/Logdate")
                    }

                    "win" in osName -> {
                        val appData = System.getenv("APPDATA")?.let(::File) ?: File(home, "AppData/Roaming")
                        File(appData, "Logdate")
                    }

                    else -> {
                        val xdg = System.getenv("XDG_DATA_HOME")?.let(::File) ?: File(home, ".local/share")
                        File(xdg, "logdate")
                    }
                }
            return File(base, "sherpa-onnx")
        }
    }
}
