package app.logdate.feature.speech.recognition

import android.app.ActivityManager
import android.content.Context
import app.logdate.client.media.audio.download.FileModelDownloadRequest
import app.logdate.client.media.audio.download.ModelDownloadRequest
import app.logdate.client.media.audio.download.ModelDownloadStatus
import app.logdate.client.media.audio.download.ModelPackageInstallation
import app.logdate.client.media.audio.download.checkedModelPackageReady
import app.logdate.client.media.audio.download.downloadModelPackage
import app.logdate.client.media.audio.models.CompiledSpeechModelManifestSource
import app.logdate.client.media.audio.models.LegacyModelMigration
import app.logdate.client.media.audio.models.SlotModelStore
import app.logdate.client.media.audio.models.SpeechModelManifestSource
import app.logdate.client.media.audio.models.SpeechModelSpec
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * Manages bundled and on-demand Sherpa-ONNX speech models on Android using
 * [SlotModelStore] (`<filesDir>/<slot>/<model-id>/`) and [SpeechModelManifestSource].
 */
class SherpaOnnxModelManager(
    private val context: Context,
    private val availableBytes: (File) -> Long = { it.usableSpace },
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val totalDeviceRamBytes: () -> Long = { queryTotalDeviceRamBytes(context) },
    private val manifestSource: SpeechModelManifestSource = CompiledSpeechModelManifestSource,
) {
    private val slotStore = SlotModelStore(context.filesDir.toOkioPath(), FileSystem.SYSTEM)
    private var migrated = false
    private val deviceRamBytes: Long by lazy { totalDeviceRamBytes() }

    val isMultilingualRefinementTier: Boolean
        get() = refinementModelSpec().languages.size > 1

    fun streamingModelSpec(): SpeechModelSpec =
        checkNotNull(manifestSource.currentManifest().selectForSlot(SLOT_STREAMING, deviceRamBytes)) {
            "No streaming model declared in speech manifest"
        }

    fun refinementModelSpec(): SpeechModelSpec =
        checkNotNull(manifestSource.currentManifest().selectForSlot(SLOT_REFINEMENT, deviceRamBytes)) {
            "No refinement model declared in speech manifest"
        }

    fun vadModelSpec(): SpeechModelSpec =
        checkNotNull(manifestSource.currentManifest().selectForSlot(SLOT_VAD, deviceRamBytes)) {
            "No VAD model declared in speech manifest"
        }

    fun taggingModelSpec(): SpeechModelSpec =
        checkNotNull(manifestSource.currentManifest().selectForSlot(SLOT_TAGGING, deviceRamBytes)) {
            "No tagging model declared in speech manifest"
        }

    fun modelDirectoryFor(spec: SpeechModelSpec): File = slotStore.modelDirectory(spec.slot, spec.id).toFile()

    fun refinementDownloadRequest(): ModelDownloadRequest {
        ensureMigrated()
        return FileModelDownloadRequest(slotStore.downloadMarkerPath(SLOT_REFINEMENT).toString())
    }

    fun whisperDownloadRequest(): ModelDownloadRequest = refinementDownloadRequest()

    fun taggingDownloadRequest(): ModelDownloadRequest {
        ensureMigrated()
        return FileModelDownloadRequest(slotStore.downloadMarkerPath(SLOT_TAGGING).toString())
    }

    /** Migrates legacy top-level markers/directories, removes retired dirs, and prunes inactive slot entries. */
    fun cleanupRetiredModels() {
        migrated = false
        ensureMigrated()
    }

    suspend fun getModelPath(): String? {
        cleanupRetiredModels()
        val spec = streamingModelSpec()
        val targetDir = modelDirectoryFor(spec)
        if (isBundledModelReady(targetDir, spec)) {
            return targetDir.absolutePath
        }
        val assetName = spec.assetName ?: return null
        return try {
            extractModelFromAssets(assetName, targetDir)
            if (isBundledModelReady(targetDir, spec)) targetDir.absolutePath else null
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
        ensureMigrated()
        val spec = vadModelSpec()
        val targetDir = modelDirectoryFor(spec)
        val modelFileName = spec.requiredFiles.first()
        val modelFile = targetDir.resolve(modelFileName)
        if (modelFile.isFile) {
            return modelFile.absolutePath
        }
        val assetName = spec.assetName ?: return null
        return try {
            extractModelFromAssets(assetName, targetDir)
            if (modelFile.isFile) modelFile.absolutePath else null
        } catch (e: Exception) {
            Napier.e("Failed to extract Silero VAD model from assets", e)
            null
        }
    }

    /** Returns the installed refinement model directory path, or null when not yet downloaded. */
    fun getRefinementModelPath(): String? = if (isRefinementModelReady()) modelDirectoryFor(refinementModelSpec()).absolutePath else null

    fun checkRefinementModelReady(): Boolean {
        ensureMigrated()
        val spec = refinementModelSpec()
        if (slotStore.quarantineIfPreviousLoadCrashed(spec.slot, spec.id)) return false
        return checkedModelPackageReady(modelDirectoryFor(spec).path, spec.requiredFiles)
    }

    internal suspend fun <T> guardRefinementModelLoad(
        spec: SpeechModelSpec,
        load: suspend () -> T,
    ): T? = slotStore.guardNativeModelLoad(spec.slot, spec.id, load)

    fun isRefinementModelReady(): Boolean = modelReady { checkRefinementModelReady() }

    /** Resolves encoder, decoder, joiner, and tokens files inside a transducer directory. */
    fun resolveTransducerFiles(dir: File): TransducerFiles? {
        val encoder = findOnnxFile(dir, "encoder") ?: return null
        val decoder = findOnnxFile(dir, "decoder") ?: return null
        val joiner = findOnnxFile(dir, "joiner") ?: return null
        val tokens = findTokensFile(dir) ?: return null
        return TransducerFiles(encoder, decoder, joiner, tokens)
    }

    fun getAudioTaggingModelPath(): String? = if (isAudioTaggingModelReady()) modelDirectoryFor(taggingModelSpec()).absolutePath else null

    fun checkAudioTaggingModelReady(): Boolean {
        ensureMigrated()
        val spec = taggingModelSpec()
        if (slotStore.quarantineIfPreviousLoadCrashed(spec.slot, spec.id)) return false
        return checkedModelPackageReady(modelDirectoryFor(spec).path, spec.requiredFiles)
    }

    fun isAudioTaggingModelReady(): Boolean = modelReady { checkAudioTaggingModelReady() }

    fun downloadRefinementModel(): Flow<ModelDownloadStatus> {
        ensureMigrated()
        val spec = refinementModelSpec()
        return downloadModelSpec(spec, ::checkRefinementModelReady)
    }

    fun downloadAudioTaggingModel(): Flow<ModelDownloadStatus> {
        ensureMigrated()
        val spec = taggingModelSpec()
        return downloadModelSpec(spec, ::checkAudioTaggingModelReady)
    }

    private fun downloadModelSpec(
        spec: SpeechModelSpec,
        isReady: () -> Boolean,
    ): Flow<ModelDownloadStatus> =
        downloadModelPackage(
            spec.url,
            ModelPackageInstallation(
                destination = modelDirectoryFor(spec),
                requiredNames = spec.requiredFiles,
                isReady = isReady,
                unpackedBytes = ::modelArchiveUnpackedBytes,
                extract = ::extractModelArchive,
                expectedSha256 = spec.sha256,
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
            manifest.selectForSlot(SLOT_STREAMING, deviceRamBytes)?.let { slotStore.pruneInactiveModels(SLOT_STREAMING, it.id) }
            manifest.selectForSlot(SLOT_REFINEMENT, deviceRamBytes)?.let { slotStore.pruneInactiveModels(SLOT_REFINEMENT, it.id) }
            manifest.selectForSlot(SLOT_VAD, deviceRamBytes)?.let { slotStore.pruneInactiveModels(SLOT_VAD, it.id) }
            manifest.selectForSlot(SLOT_TAGGING, deviceRamBytes)?.let { slotStore.pruneInactiveModels(SLOT_TAGGING, it.id) }
        }
    }

    private fun isBundledModelReady(
        dir: File,
        spec: SpeechModelSpec,
    ): Boolean {
        val hasFiles = checkedModelPackageReady(dir.path, spec.requiredFiles)
        if (!hasFiles) return false
        // Adopt pre-existing legacy directories moved by SlotModelStore without re-extracting.
        return BundledModelInstaller.isInstalled(dir) || hasFiles
    }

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
        const val SLOT_STREAMING = "streaming"
        const val SLOT_REFINEMENT = "refinement"
        const val SLOT_VAD = "vad"
        const val SLOT_TAGGING = "tagging"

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
                LegacyModelMigration("sherpa-onnx-vad", SLOT_VAD, "silero-vad"),
                LegacyModelMigration("silero-vad", SLOT_VAD, "silero-vad"),
            )

        private val RETIRED_MODEL_DIRS =
            listOf(
                "sherpa-onnx-stt",
                "sherpa-onnx-punct",
                "sherpa-onnx-whisper-small-en",
            )

        internal fun findOnnxFile(
            dir: File,
            token: String,
            preferred: List<String> = emptyList(),
        ): String? =
            preferred
                .firstOrNull { it.contains(token) && it.endsWith(".onnx") }
                ?.let(dir::resolve)
                ?.takeIf(File::isFile)
                ?.absolutePath
                ?: dir
                    .listFiles()
                    ?.firstOrNull { it.isFile && it.name.contains(token) && it.extension == "onnx" }
                    ?.absolutePath

        internal fun findTokensFile(
            dir: File,
            preferred: List<String> = emptyList(),
        ): String? =
            preferred
                .firstOrNull { it.endsWith("tokens.txt") }
                ?.let(dir::resolve)
                ?.takeIf(File::isFile)
                ?.absolutePath
                ?: dir
                    .listFiles()
                    ?.firstOrNull { it.isFile && it.name.endsWith("tokens.txt") }
                    ?.absolutePath

        private fun queryTotalDeviceRamBytes(context: Context): Long {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
            val info = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(info)
            return info.totalMem
        }
    }
}
