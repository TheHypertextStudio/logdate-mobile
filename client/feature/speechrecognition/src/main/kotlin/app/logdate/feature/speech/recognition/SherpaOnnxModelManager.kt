package app.logdate.feature.speech.recognition

import android.app.ActivityManager
import android.content.Context
import app.logdate.client.media.audio.download.FileModelDownloadRequest
import app.logdate.client.media.audio.download.ModelDownloadRequest
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.audio.download.ModelPackageInstallation
import app.logdate.client.media.audio.download.checkedModelPackageReady
import app.logdate.client.media.audio.download.deleteModelDirectory
import app.logdate.client.media.audio.download.downloadModelPackage
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * Manages the bundled streaming Zipformer Kroko model, Silero VAD, and the
 * RAM-tiered on-demand Parakeet TDT refinement model on disk.
 */
class SherpaOnnxModelManager(
    private val context: Context,
    private val availableBytes: (File) -> Long = { it.usableSpace },
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val totalDeviceRamBytes: () -> Long = { queryTotalDeviceRamBytes(context) },
) {
    private val sttModelDir = File(context.filesDir, STT_MODEL_DIR_NAME)
    private val vadModelDir = File(context.filesDir, VAD_MODEL_DIR_NAME)
    private val taggingModelDir = File(context.filesDir, TAGGING_MODEL_DIR_NAME)

    private val isHighRamDevice: Boolean by lazy { totalDeviceRamBytes() >= HIGH_RAM_THRESHOLD_BYTES }

    val isMultilingualRefinementTier: Boolean
        get() = isHighRamDevice

    private val parakeetModelDirName: String
        get() = if (isHighRamDevice) PARAKEET_V3_MODEL_DIR_NAME else PARAKEET_110M_MODEL_DIR_NAME

    private val parakeetDownloadUrl: String
        get() = if (isHighRamDevice) PARAKEET_V3_DOWNLOAD_URL else PARAKEET_110M_DOWNLOAD_URL

    private val parakeetModelDir: File
        get() = File(context.filesDir, parakeetModelDirName)

    fun refinementDownloadRequest(): ModelDownloadRequest {
        migrateLegacyDownloadMarker()
        return FileModelDownloadRequest(File(context.filesDir, PARAKEET_DOWNLOAD_MARKER).path)
    }

    fun whisperDownloadRequest(): ModelDownloadRequest = refinementDownloadRequest()

    fun taggingDownloadRequest(): ModelDownloadRequest =
        FileModelDownloadRequest(File(context.filesDir, ".tagging-download-requested").path)

    /** Deletes retired 2023 Zipformer, standalone punctuation, and Whisper directories. */
    fun cleanupRetiredModels() {
        migrateLegacyDownloadMarker()
        for (legacyName in RETIRED_MODEL_DIRS) {
            try {
                val legacyDir = File(context.filesDir, legacyName)
                if (legacyDir.exists()) {
                    deleteModelDirectory(legacyDir.path)
                    Napier.d("Removed retired speech model directory: $legacyName")
                }
            } catch (e: Exception) {
                Napier.w("Could not remove retired speech model directory: $legacyName", e)
            }
        }
    }

    suspend fun getModelPath(): String? {
        cleanupRetiredModels()
        if (isSttModelReady()) {
            return sttModelDir.absolutePath
        }
        return try {
            extractModelFromAssets(STT_ASSET_NAME, sttModelDir)
            if (isSttModelReady()) sttModelDir.absolutePath else null
        } catch (e: Exception) {
            Napier.e("Failed to extract Sherpa-ONNX STT model from assets", e)
            null
        }
    }

    /**
     * Returns the absolute path to the Silero VAD model file, extracting it from
     * assets on first use. Returns null if extraction fails.
     */
    suspend fun getVadModelPath(): String? {
        val modelFile = vadModelDir.resolve(VAD_MODEL_FILE_NAME)
        if (BundledModelInstaller.isInstalled(vadModelDir) && modelFile.exists()) {
            return modelFile.absolutePath
        }
        return try {
            extractModelFromAssets(VAD_ASSET_NAME, vadModelDir)
            if (modelFile.exists()) modelFile.absolutePath else null
        } catch (e: Exception) {
            Napier.e("Failed to extract Silero VAD model from assets", e)
            null
        }
    }

    /** Returns the installed Parakeet TDT directory path, or null when not yet downloaded. */
    fun getRefinementModelPath(): String? = if (isRefinementModelReady()) parakeetModelDir.absolutePath else null

    fun checkRefinementModelReady(): Boolean = checkedModelPackageReady(parakeetModelDir.path, PARAKEET_REQUIRED_FILES)

    fun isRefinementModelReady(): Boolean = modelReady { checkRefinementModelReady() }

    /** Resolves encoder, decoder, joiner, and tokens files inside a transducer directory. */
    fun resolveTransducerFiles(dir: File): TransducerFiles? {
        val encoder =
            dir.resolve(PARAKEET_ENCODER_NAME).takeIf(File::isFile)
                ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.contains("encoder") && it.extension == "onnx" }
                ?: return null
        val decoder =
            dir.resolve(PARAKEET_DECODER_NAME).takeIf(File::isFile)
                ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.contains("decoder") && it.extension == "onnx" }
                ?: return null
        val joiner =
            dir.resolve(PARAKEET_JOINER_NAME).takeIf(File::isFile)
                ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.contains("joiner") && it.extension == "onnx" }
                ?: return null
        val tokens =
            dir.resolve(PARAKEET_TOKENS_NAME).takeIf(File::isFile)
                ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith("tokens.txt") }
                ?: return null
        return TransducerFiles(encoder.absolutePath, decoder.absolutePath, joiner.absolutePath, tokens.absolutePath)
    }

    fun getAudioTaggingModelPath(): String? = if (isAudioTaggingModelReady()) taggingModelDir.absolutePath else null

    fun checkAudioTaggingModelReady(): Boolean =
        checkedModelPackageReady(taggingModelDir.path, listOf(TAGGING_MODEL_FILE_NAME, TAGGING_LABELS_FILE_NAME))

    fun isAudioTaggingModelReady(): Boolean = modelReady { checkAudioTaggingModelReady() }

    fun downloadRefinementModel(): Flow<ModelDownloadStatus> =
        downloadAndExtractTarBz2(
            url = parakeetDownloadUrl,
            targetDir = parakeetModelDir,
            isReady = ::checkRefinementModelReady,
            requiredNames = PARAKEET_REQUIRED_FILES,
        )

    fun downloadAudioTaggingModel(): Flow<ModelDownloadStatus> =
        downloadAndExtractTarBz2(
            url = TAGGING_DOWNLOAD_URL,
            targetDir = taggingModelDir,
            isReady = ::checkAudioTaggingModelReady,
            requiredNames = listOf(TAGGING_MODEL_FILE_NAME, TAGGING_LABELS_FILE_NAME),
        )

    private fun migrateLegacyDownloadMarker() {
        val legacy = File(context.filesDir, LEGACY_WHISPER_DOWNLOAD_MARKER)
        val current = File(context.filesDir, PARAKEET_DOWNLOAD_MARKER)
        if (legacy.exists() && !current.exists()) {
            runCatching {
                legacy.renameTo(current)
            }.onFailure {
                Napier.w("Could not migrate legacy Whisper download marker", it)
            }
        }
    }

    private fun downloadAndExtractTarBz2(
        url: String,
        targetDir: File,
        isReady: () -> Boolean,
        requiredNames: List<String>,
    ): Flow<ModelDownloadStatus> =
        downloadModelPackage(
            url,
            ModelPackageInstallation(targetDir, requiredNames, isReady, ::modelArchiveUnpackedBytes, ::extractModelArchive),
            availableBytes,
        )

    private fun isSttModelReady(): Boolean =
        BundledModelInstaller.isInstalled(sttModelDir) &&
            resolveTransducerFiles(sttModelDir) != null

    private suspend fun extractModelFromAssets(
        assetName: String,
        targetDir: File,
    ) {
        Napier.d("Extracting model from assets/$assetName")
        BundledModelInstaller.ensureInstalled(targetDir, modelLoadDispatcher) { context.assets.open(assetName) }
        Napier.d("Model extracted to ${targetDir.absolutePath}")
    }

    private fun modelReady(check: () -> Boolean): Boolean =
        try {
            check()
        } catch (e: Exception) {
            Napier.e("Could not inspect installed model files", e)
            false
        }

    data class TransducerFiles(
        val encoder: String,
        val decoder: String,
        val joiner: String,
        val tokens: String,
    )

    companion object {
        private const val HIGH_RAM_THRESHOLD_BYTES = 6L * 1024 * 1024 * 1024
        private const val STT_MODEL_DIR_NAME = "sherpa-onnx-stt-kroko"
        private const val STT_ASSET_NAME = "sherpa-onnx-stt-en-kroko.zip"
        private const val VAD_MODEL_DIR_NAME = "sherpa-onnx-vad"
        private const val VAD_ASSET_NAME = "silero-vad.zip"
        private const val VAD_MODEL_FILE_NAME = "silero_vad.onnx"

        const val PARAKEET_V3_MODEL_DIR_NAME = "sherpa-onnx-parakeet-tdt-0.6b-v3-int8"
        const val PARAKEET_110M_MODEL_DIR_NAME = "sherpa-onnx-parakeet-tdt-110m-en-int8"
        const val PARAKEET_ENCODER_NAME = "encoder.int8.onnx"
        const val PARAKEET_DECODER_NAME = "decoder.int8.onnx"
        const val PARAKEET_JOINER_NAME = "joiner.int8.onnx"
        const val PARAKEET_TOKENS_NAME = "tokens.txt"

        private const val LEGACY_WHISPER_DOWNLOAD_MARKER = ".whisper-download-requested"
        private const val PARAKEET_DOWNLOAD_MARKER = ".parakeet-download-requested"

        private val RETIRED_MODEL_DIRS =
            listOf(
                "sherpa-onnx-stt",
                "sherpa-onnx-punct",
                "sherpa-onnx-whisper-small-en",
            )

        private val PARAKEET_REQUIRED_FILES =
            listOf(
                PARAKEET_ENCODER_NAME,
                PARAKEET_DECODER_NAME,
                PARAKEET_JOINER_NAME,
                PARAKEET_TOKENS_NAME,
            )

        const val TAGGING_MODEL_DIR_NAME = "sherpa-onnx-ced-small"
        const val TAGGING_MODEL_FILE_NAME = "model.onnx"
        const val TAGGING_LABELS_FILE_NAME = "class_labels_indices.csv"

        private const val PARAKEET_V3_DOWNLOAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2"
        private const val PARAKEET_110M_DOWNLOAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/" +
                "sherpa-onnx-nemo-parakeet_tdt_transducer_110m-en-36000-int8.tar.bz2"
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

        private fun queryTotalDeviceRamBytes(context: Context): Long {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
            val info = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(info)
            return info.totalMem
        }
    }
}
