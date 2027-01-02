package app.logdate.client.media.audio.models

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.buffer
import okio.fakefilesystem.FakeFileSystem
import okio.use
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SlotModelStoreTest {
    @Test
    fun migratesLegacyMarkersAndAdoptsExistingModelDirectoriesWithoutRedownload() {
        val fs = FakeFileSystem()
        val root = "/models".toPath()
        val store = SlotModelStore(root, fs)

        writeText(fs, root / ".whisper-download-requested", "1")
        writeText(fs, root / ".tagging-download-requested", "1")
        writeText(fs, root / "sherpa-onnx-parakeet-tdt-0.6b-v3-int8" / "encoder.int8.onnx", "weights")
        writeText(fs, root / "sherpa-onnx-stt-kroko" / "encoder.onnx", "kroko")
        writeText(fs, root / "sherpa-onnx-ced-small" / "model.onnx", "ced")
        writeText(fs, root / "silero_vad.onnx", "vad")
        writeText(fs, root / "sherpa-onnx-stt" / "old.onnx", "retired")
        writeText(fs, root / "sherpa-onnx-punct" / "old.onnx", "retired")
        writeText(fs, root / "sherpa-onnx-whisper-small-en" / "old.onnx", "retired")

        store.migrateLegacyLayout(
            legacyMarkers =
                mapOf(
                    ".whisper-download-requested" to "refinement",
                    ".parakeet-download-requested" to "refinement",
                    ".tagging-download-requested" to "tagging",
                ),
            legacyModels =
                listOf(
                    LegacyModelMigration("sherpa-onnx-parakeet-tdt-0.6b-v3-int8", "refinement", "sherpa-onnx-parakeet-tdt-0.6b-v3-int8"),
                    LegacyModelMigration("sherpa-onnx-stt-kroko", "streaming", "sherpa-onnx-stt-kroko"),
                    LegacyModelMigration("sherpa-onnx-ced-small", "tagging", "sherpa-onnx-ced-small"),
                    LegacyModelMigration("silero_vad.onnx", "vad", "silero-vad", targetFileName = "silero_vad.onnx"),
                ),
            retiredTopLevelDirs =
                listOf("sherpa-onnx-stt", "sherpa-onnx-punct", "sherpa-onnx-whisper-small-en"),
        )

        assertTrue(fs.exists(store.downloadMarkerPath("refinement")))
        assertTrue(fs.exists(store.downloadMarkerPath("tagging")))
        assertFalse(fs.exists(root / ".whisper-download-requested"))
        assertFalse(fs.exists(root / ".tagging-download-requested"))

        assertEquals(
            "weights",
            readText(fs, store.modelDirectory("refinement", "sherpa-onnx-parakeet-tdt-0.6b-v3-int8") / "encoder.int8.onnx"),
        )
        assertEquals(
            "kroko",
            readText(fs, store.modelDirectory("streaming", "sherpa-onnx-stt-kroko") / "encoder.onnx"),
        )
        assertEquals(
            "ced",
            readText(fs, store.modelDirectory("tagging", "sherpa-onnx-ced-small") / "model.onnx"),
        )
        assertEquals(
            "vad",
            readText(fs, store.modelDirectory("vad", "silero-vad") / "silero_vad.onnx"),
        )
        assertFalse(fs.exists(root / "sherpa-onnx-stt"))
        assertFalse(fs.exists(root / "sherpa-onnx-punct"))
        assertFalse(fs.exists(root / "sherpa-onnx-whisper-small-en"))
    }

    @Test
    fun prunesInactiveDirectoriesWhilePreservingMarkerAndActiveArtifacts() {
        val fs = FakeFileSystem()
        val root = "/models".toPath()
        val store = SlotModelStore(root, fs)
        val slotDir = store.slotDirectory("refinement")

        writeText(fs, store.downloadMarkerPath("refinement"), "1")
        writeText(fs, store.modelDirectory("refinement", "active-model") / "model.onnx", "active")
        writeText(fs, slotDir / "active-model.downloaded", "in-flight")
        writeText(fs, store.modelDirectory("refinement", "old-model") / "model.onnx", "old")

        store.pruneInactiveModels("refinement", "active-model")

        assertTrue(fs.exists(store.downloadMarkerPath("refinement")))
        assertTrue(fs.exists(store.modelDirectory("refinement", "active-model")))
        assertTrue(fs.exists(slotDir / "active-model.downloaded"))
        assertFalse(fs.exists(store.modelDirectory("refinement", "old-model")))
    }

    @Test
    fun neverMovesOrDeletesSymlinkedDirectories() {
        val fs = FakeFileSystem().apply { allowSymlinks = true }
        val root = "/models".toPath()
        val external = "/external".toPath()
        val store = SlotModelStore(root, fs)

        writeText(fs, external / "keep.txt", "keep")
        fs.createDirectories(store.slotDirectory("refinement"))
        fs.createSymlink(store.modelDirectory("refinement", "linked-old"), external)

        store.pruneInactiveModels("refinement", "active-model")

        assertTrue(fs.exists(external / "keep.txt"))
        assertTrue(fs.metadataOrNull(store.modelDirectory("refinement", "linked-old"))?.symlinkTarget != null)
    }

    @Test
    fun migratingMissingRootDoesNotCreateAppStorage() {
        val fs = FakeFileSystem()
        val root = "/does-not-exist".toPath()
        val store = SlotModelStore(root, fs)

        store.migrateLegacyLayout(
            legacyMarkers = mapOf(".whisper-download-requested" to "refinement"),
            legacyModels = emptyList(),
            retiredTopLevelDirs = listOf("sherpa-onnx-whisper-small-en"),
        )

        assertFalse(fs.exists(root))
    }

    @Test
    fun guardNativeModelLoadClearsSentinelAndKeepsModelOnSuccess() =
        runTest {
            val fs = FakeFileSystem()
            val root = "/models".toPath()
            val store = SlotModelStore(root, fs)
            val modelDir = store.modelDirectory("refinement", "parakeet")
            writeText(fs, store.downloadMarkerPath("refinement"), "1")
            writeText(fs, modelDir / "encoder.int8.onnx", "weights")

            val result = store.guardNativeModelLoad("refinement", "parakeet") { "loaded" }

            assertEquals("loaded", result)
            assertFalse(fs.exists(modelDir / SlotModelStore.NATIVE_LOAD_SENTINEL))
            assertTrue(fs.exists(modelDir / "encoder.int8.onnx"))
            assertTrue(fs.exists(store.downloadMarkerPath("refinement")))
        }

    @Test
    fun guardNativeModelLoadClearsSentinelAndKeepsModelOnCancellation() =
        runTest {
            val fs = FakeFileSystem()
            val root = "/models".toPath()
            val store = SlotModelStore(root, fs)
            val modelDir = store.modelDirectory("refinement", "parakeet")
            writeText(fs, store.downloadMarkerPath("refinement"), "1")
            writeText(fs, modelDir / "encoder.int8.onnx", "weights")

            assertFailsWith<CancellationException> {
                store.guardNativeModelLoad("refinement", "parakeet") { throw CancellationException("stopped") }
            }

            assertFalse(fs.exists(modelDir / SlotModelStore.NATIVE_LOAD_SENTINEL))
            assertTrue(fs.exists(modelDir / "encoder.int8.onnx"))
            assertTrue(fs.exists(store.downloadMarkerPath("refinement")))
        }

    @Test
    fun guardNativeModelLoadPreservesWeightsOnRuntimeError() =
        runTest {
            val fs = FakeFileSystem()
            val root = "/models".toPath()
            val store = SlotModelStore(root, fs)
            val modelDir = store.modelDirectory("refinement", "parakeet")
            writeText(fs, store.downloadMarkerPath("refinement"), "1")
            writeText(fs, modelDir / "encoder.int8.onnx", "weights")

            val result = store.guardNativeModelLoad<String>("refinement", "parakeet") { throw AssertionError("oom") }

            assertNull(result)
            assertFalse(fs.exists(modelDir / SlotModelStore.NATIVE_LOAD_SENTINEL))
            assertTrue(fs.exists(modelDir / "encoder.int8.onnx"))
            assertTrue(fs.exists(store.downloadMarkerPath("refinement")))
        }

    @Test
    fun guardNativeModelLoadQuarantinesModelOnException() =
        runTest {
            val fs = FakeFileSystem()
            val root = "/models".toPath()
            val store = SlotModelStore(root, fs)
            val modelDir = store.modelDirectory("refinement", "parakeet")
            writeText(fs, store.downloadMarkerPath("refinement"), "1")
            writeText(fs, modelDir / "encoder.int8.onnx", "corrupt")

            val result = store.guardNativeModelLoad<String>("refinement", "parakeet") { error("invalid onnx") }

            assertNull(result)
            assertFalse(fs.exists(modelDir))
            assertFalse(fs.exists(store.downloadMarkerPath("refinement")))
        }

    @Test
    fun leftoverNativeLoadSentinelQuarantinesPoisonedModelWithoutInvokingLoad() =
        runTest {
            val fs = FakeFileSystem()
            val root = "/models".toPath()
            val store = SlotModelStore(root, fs)
            val modelDir = store.modelDirectory("refinement", "parakeet")
            writeText(fs, store.downloadMarkerPath("refinement"), "1")
            writeText(fs, modelDir / "encoder.int8.onnx", "weights")
            writeText(fs, modelDir / SlotModelStore.NATIVE_LOAD_SENTINEL, "loading\n")

            var invoked = false
            val result =
                store.guardNativeModelLoad("refinement", "parakeet") {
                    invoked = true
                    "should not run"
                }

            assertFalse(invoked)
            assertNull(result)
            assertFalse(fs.exists(modelDir))
            assertFalse(fs.exists(store.downloadMarkerPath("refinement")))
        }

    private fun writeText(
        fs: FakeFileSystem,
        path: okio.Path,
        content: String,
    ) {
        fs.createDirectories(path.parent!!)
        fs.sink(path).buffer().use { it.writeUtf8(content) }
    }

    private fun readText(
        fs: FakeFileSystem,
        path: okio.Path,
    ): String = fs.source(path).buffer().use { it.readUtf8() }
}
