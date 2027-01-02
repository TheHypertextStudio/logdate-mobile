package app.logdate.client.media.audio.sherpa

import app.logdate.client.media.audio.models.SlotModelStore
import com.k2fsa.sherpa.onnx.FeatureConfig
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopSherpaJniRegressionTest {
    @Test
    fun configUsesManifestFeatureDimAndOrtConfigForExternalWeights() {
        val root = Files.createTempDirectory("sherpa-config-regression").toFile()
        try {
            val manager = DesktopSherpaModelManager(root)
            val spec = manager.refinementModelSpec()
            val modelDir = manager.modelDirectoryFor(spec).apply { mkdirs() }
            val files = populateDummyFiles(modelDir, spec.requiredFiles)
            assertTrue(files.all(File::isFile))

            val provider = DesktopSherpaOfflineRecognizerProvider(manager)
            val config = provider.buildRecognizerConfig(spec, modelDir)
            val ortConfig = modelDir.resolve("ort.config")

            val featConfigField = config.javaClass.getDeclaredField("featConfig").apply { isAccessible = true }
            val featConfig = featConfigField.get(config) as FeatureConfig

            assertEquals(128, featConfig.featureDim)
            assertTrue(ortConfig.isFile)
            assertTrue(ortConfig.readText().contains("SessionConfig.session.disable_prepacking=1"))
            assertEquals("cpu:${ortConfig.absolutePath}", config.modelConfig.provider)
            assertFalse(config.modelConfig.debug)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun corruptOnnxFailsAsCatchableExceptionAndQuarantinesModelWithoutCrashingJvm() =
        runBlocking {
            val root = Files.createTempDirectory("sherpa-jni-corrupt").toFile()
            try {
                val manager = DesktopSherpaModelManager(root)
                val spec = manager.refinementModelSpec()
                val vadSpec = manager.vadModelSpec()
                val modelDir = manager.modelDirectoryFor(spec).apply { mkdirs() }
                val vadDir = manager.modelDirectoryFor(vadSpec).apply { mkdirs() }
                populateDummyFiles(modelDir, spec.requiredFiles)
                populateDummyFiles(vadDir, vadSpec.requiredFiles)
                File(root, "${spec.slot}/${SlotModelStore.DOWNLOAD_ENABLED_MARKER}").apply {
                    parentFile.mkdirs()
                    writeText("1")
                }

                val provider = DesktopSherpaOfflineRecognizerProvider(manager)
                val initialized = provider.ensureInitialized()

                assertFalse(initialized)
                assertFalse(modelDir.exists(), "Corrupt model directory must be quarantined after failed JNI load")
                assertFalse(File(root, "${spec.slot}/${SlotModelStore.DOWNLOAD_ENABLED_MARKER}").exists())
                assertFalse(manager.isRefinementModelReady())
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun leftoverNativeLoadSentinelQuarantinesModelBeforeInvokingJni() =
        runBlocking {
            val root = Files.createTempDirectory("sherpa-jni-sentinel").toFile()
            try {
                val manager = DesktopSherpaModelManager(root)
                val spec = manager.refinementModelSpec()
                val vadSpec = manager.vadModelSpec()
                val modelDir = manager.modelDirectoryFor(spec).apply { mkdirs() }
                val vadDir = manager.modelDirectoryFor(vadSpec).apply { mkdirs() }
                populateDummyFiles(modelDir, spec.requiredFiles)
                populateDummyFiles(vadDir, vadSpec.requiredFiles)
                File(root, "${spec.slot}/${SlotModelStore.DOWNLOAD_ENABLED_MARKER}").apply {
                    parentFile.mkdirs()
                    writeText("1")
                }
                modelDir.resolve(SlotModelStore.NATIVE_LOAD_SENTINEL).writeText("loading\n")

                val provider = DesktopSherpaOfflineRecognizerProvider(manager)
                assertFalse(provider.ensureInitialized())
                assertFalse(modelDir.exists())
                assertFalse(File(root, "${spec.slot}/${SlotModelStore.DOWNLOAD_ENABLED_MARKER}").exists())
            } finally {
                root.deleteRecursively()
            }
        }

    private fun populateDummyFiles(
        dir: File,
        names: List<String>,
    ): List<File> =
        names.map { name ->
            dir.resolve(name).apply { writeBytes("not-a-valid-onnx-model".toByteArray()) }
        }
}
