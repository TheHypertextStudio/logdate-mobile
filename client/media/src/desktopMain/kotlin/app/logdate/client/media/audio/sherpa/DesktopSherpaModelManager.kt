package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.download.FileModelDownloadRequest
import app.logdate.client.media.audio.download.ModelDownloadRequest
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.audio.download.ModelPackageInstallation
import app.logdate.client.media.audio.download.checkedModelFilesReady
import app.logdate.client.media.audio.download.checkedModelPackageReady
import app.logdate.client.media.audio.download.deleteModelDirectory
import app.logdate.client.media.audio.download.downloadModelPackage
import app.logdate.client.media.audio.download.reconcileCompletedModelPackage
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File

/**
 * Desktop counterpart of `SherpaOnnxModelManager`. Manages the on-demand
 * Parakeet TDT v3 multilingual refinement model, streaming Zipformer Kroko
 * model, Silero VAD, and CED audio tagging model under the user's app data
 * directory.
 */
internal class DesktopSherpaModelManager(
    private val rootDirectory: File = defaultRootDirectory(),
    private val parakeetDownloadUrl: String = PARAKEET_V3_DOWNLOAD_URL,
    private val vadDownloadUrl: String = VAD_DOWNLOAD_URL,
    private val streamingDownloadUrl: String = STREAMING_KROKO_DOWNLOAD_URL,
    private val availableBytes: (File) -> Long = { it.usableSpace },
) {
    private val parakeetModelDir = File(rootDirectory, PARAKEET_V3_MODEL_DIR_NAME)
    private val streamingModelDir = File(rootDirectory, STREAMING_KROKO_DIR_NAME)
    private val taggingModelDir = File(rootDirectory, TAGGING_MODEL_DIR_NAME)
    private val vadModelDir = File(rootDirectory, "silero-vad")

    fun refinementDownloadRequest(): ModelDownloadRequest {
        migrateLegacyDownloadMarker()
        return FileModelDownloadRequest(File(rootDirectory, PARAKEET_DOWNLOAD_MARKER).path)
    }

    fun taggingDownloadRequest(): ModelDownloadRequest = FileModelDownloadRequest(File(rootDirectory, ".tagging-download-requested").path)

    /** Removes obsolete Whisper downloads from previous builds. */
    fun cleanupRetiredModels() {
        migrateLegacyDownloadMarker()
        val legacyWhisper = File(rootDirectory, LEGACY_WHISPER_DIR_NAME)
        if (legacyWhisper.exists()) {
            runCatching { deleteModelDirectory(legacyWhisper.path) }
                .onFailure { Napier.w("Could not remove retired desktop Whisper directory", it) }
        }
    }

    fun getRefinementModelPath(): String? = if (isRefinementModelReady()) parakeetModelDir.absolutePath else null

    fun checkRefinementModelReady(): Boolean = checkParakeetFilesReady() && getVadModelPath() != null

    fun isRefinementModelReady(): Boolean = modelReady { checkRefinementModelReady() }

    fun getStreamingModelPath(): String? = if (isStreamingModelReady()) streamingModelDir.absolutePath else null

    fun isStreamingModelReady(): Boolean = modelReady { checkedModelPackageReady(streamingModelDir.path, STREAMING_REQUIRED_FILES) }

    fun getAudioTaggingModelPath(): String? = if (isAudioTaggingModelReady()) taggingModelDir.absolutePath else null

    fun checkAudioTaggingModelReady(): Boolean =
        checkedModelPackageReady(taggingModelDir.path, listOf(TAGGING_MODEL_FILE_NAME, TAGGING_LABELS_FILE_NAME))

    fun isAudioTaggingModelReady(): Boolean = modelReady { checkAudioTaggingModelReady() }

    private fun checkParakeetFilesReady(): Boolean = checkedModelPackageReady(parakeetModelDir.path, PARAKEET_REQUIRED_FILES)

    fun getVadModelPath(): String? =
        when {
            checkedModelFilesReady(rootDirectory.path, listOf(VAD_MODEL_FILE_NAME)) -> rootDirectory.resolve(VAD_MODEL_FILE_NAME).path
            checkedModelFilesReady(vadModelDir.path, listOf(VAD_MODEL_FILE_NAME)) -> vadModelDir.resolve(VAD_MODEL_FILE_NAME).path
            else -> null
        }.also { if (it != null) reconcileCompletedModelPackage(vadModelDir) }

    fun downloadRefinementModel(): Flow<ModelDownloadStatus> =
        flow {
            cleanupRetiredModels()
            val needsVad = getVadModelPath() == null
            val needsStreaming = !isStreamingModelReady()
            var completedBytes = 0L
            if (!checkParakeetFilesReady()) {
                val downloaded = emitParakeetDownload(hasMore = needsVad || needsStreaming) { emit(it) } ?: return@flow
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

    private suspend fun emitParakeetDownload(
        hasMore: Boolean,
        emitStatus: suspend (ModelDownloadStatus) -> Unit,
    ): Long? {
        var installed = false
        var bytes = 0L
        downloadAndExtractTarBz2(parakeetDownloadUrl, parakeetModelDir, ::checkParakeetFilesReady, PARAKEET_REQUIRED_FILES)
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
        var installed = false
        downloadAndExtractTarBz2(
            vadDownloadUrl,
            vadModelDir,
            { getVadModelPath() != null },
            listOf(VAD_MODEL_FILE_NAME),
            VAD_MODEL_FILE_NAME,
        ).collect { status ->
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
        return if (installed) vadModelDir.resolve(VAD_MODEL_FILE_NAME).takeIf(File::isFile)?.length() ?: 0L else null
    }

    private suspend fun emitStreamingDownload(
        completedBytes: Long,
        emitStatus: suspend (ModelDownloadStatus) -> Unit,
    ) {
        downloadAndExtractTarBz2(streamingDownloadUrl, streamingModelDir, ::isStreamingModelReady, STREAMING_REQUIRED_FILES)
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
                        // Live streaming is an enhancement; Parakeet + VAD already enable full transcription.
                        Napier.w("Could not install optional desktop live streaming model: $status")
                        emitStatus(ModelDownloadStatus.Completed)
                    }

                    else -> {
                        emitStatus(status)
                    }
                }
            }
    }

    fun downloadAudioTaggingModel(): Flow<ModelDownloadStatus> =
        downloadAndExtractTarBz2(
            url = TAGGING_DOWNLOAD_URL,
            targetDir = taggingModelDir,
            isReady = ::checkAudioTaggingModelReady,
            requiredNames = listOf(TAGGING_MODEL_FILE_NAME, TAGGING_LABELS_FILE_NAME),
        )

    private fun migrateLegacyDownloadMarker() {
        val legacy = File(rootDirectory, ".whisper-download-requested")
        val current = File(rootDirectory, PARAKEET_DOWNLOAD_MARKER)
        if (legacy.exists() && !current.exists()) {
            runCatching { legacy.renameTo(current) }
                .onFailure { Napier.w("Could not migrate legacy desktop download marker", it) }
        }
    }

    private fun downloadAndExtractTarBz2(
        url: String,
        targetDir: File,
        isReady: () -> Boolean,
        requiredNames: List<String>,
        rawFileName: String? = null,
    ): Flow<ModelDownloadStatus> =
        downloadModelPackage(
            url,
            ModelPackageInstallation(
                targetDir,
                requiredNames,
                isReady,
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
            ),
            availableBytes,
        )

    private fun modelReady(check: () -> Boolean): Boolean =
        try {
            check()
        } catch (e: Exception) {
            Napier.e("Could not inspect installed model files", e)
            false
        }

    companion object {
        const val VAD_MODEL_FILE_NAME = "silero_vad.onnx"
        private const val VAD_DOWNLOAD_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx"

        const val STREAMING_KROKO_DIR_NAME = "sherpa-onnx-stt-kroko"
        const val STREAMING_ENCODER_NAME = "encoder.onnx"
        const val STREAMING_DECODER_NAME = "decoder.onnx"
        const val STREAMING_JOINER_NAME = "joiner.onnx"
        const val STREAMING_TOKENS_NAME = "tokens.txt"
        val STREAMING_REQUIRED_FILES =
            listOf(STREAMING_ENCODER_NAME, STREAMING_DECODER_NAME, STREAMING_JOINER_NAME, STREAMING_TOKENS_NAME)

        const val PARAKEET_V3_MODEL_DIR_NAME = "sherpa-onnx-parakeet-tdt-0.6b-v3-int8"
        const val PARAKEET_ENCODER_NAME = "encoder.int8.onnx"
        const val PARAKEET_DECODER_NAME = "decoder.int8.onnx"
        const val PARAKEET_JOINER_NAME = "joiner.int8.onnx"
        const val PARAKEET_TOKENS_NAME = "tokens.txt"
        val PARAKEET_REQUIRED_FILES =
            listOf(PARAKEET_ENCODER_NAME, PARAKEET_DECODER_NAME, PARAKEET_JOINER_NAME, PARAKEET_TOKENS_NAME)

        private const val LEGACY_WHISPER_DIR_NAME = "sherpa-onnx-whisper-small-en"
        private const val PARAKEET_DOWNLOAD_MARKER = ".parakeet-download-requested"

        const val TAGGING_MODEL_DIR_NAME = "sherpa-onnx-ced-small"
        const val TAGGING_MODEL_FILE_NAME = "model.onnx"
        const val TAGGING_LABELS_FILE_NAME = "class_labels_indices.csv"

        private const val PARAKEET_V3_DOWNLOAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2"
        private const val STREAMING_KROKO_DOWNLOAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06.tar.bz2"
        private const val TAGGING_DOWNLOAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/audio-tagging-models/" +
                "sherpa-onnx-ced-small-audio-tagging-2024-04-19.tar.bz2"

        val PARAKEET_V3_SUPPORTED_LANGUAGES: List<String> =
            listOf(
                "en-US",
                "es-ES",
                "fr-FR",
                "de-DE",
                "it-IT",
                "pt-PT",
                "nl-NL",
                "pl-PL",
                "uk-UA",
                "ru-RU",
                "sv-SE",
                "da-DK",
                "fi-FI",
                "no-NO",
                "cs-CZ",
                "sk-SK",
                "hu-HU",
                "ro-RO",
                "bg-BG",
                "hr-HR",
                "sl-SI",
                "et-EE",
                "lv-LV",
                "lt-LT",
                "el-GR",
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
