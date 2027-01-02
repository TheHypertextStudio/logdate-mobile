package app.logdate.client.media.audio.models

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SpeechModelManifestTest {
    @Test
    fun compiledManifestContainsExpectedModelsAndRamTierSelection() {
        val manifest = CompiledSpeechModelManifestSource.currentManifest()
        assertEquals(1, manifest.schemaVersion)
        assertEquals(5, manifest.models.size)

        val lowRam = manifest.selectForSlot("refinement", deviceRamBytes = 4L * 1024 * 1024 * 1024)
        assertEquals("sherpa-onnx-parakeet-tdt-110m-en-int8", lowRam?.id)
        assertEquals(SpeechModelArchitecture.NemoTransducer, lowRam?.architecture)
        assertEquals(80, lowRam?.featureDim)

        val highRam = manifest.selectForSlot("refinement", deviceRamBytes = 8L * 1024 * 1024 * 1024)
        assertEquals("sherpa-onnx-parakeet-tdt-0.6b-v3-int8", highRam?.id)
        assertEquals(25, highRam?.languages?.size)
        assertEquals(128, highRam?.featureDim)
        assertEquals(
            listOf("encoder.int8.onnx", "encoder.int8.weights", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"),
            highRam?.requiredFiles,
        )

        val kroko = assertNotNull(manifest.findById("sherpa-onnx-stt-kroko"))
        assertEquals("c8676e5ff9ac2a85296e53ee0fd4d5fb1db6770e7a7647166eeafe349ade6834", kroko.sha256)
        assertEquals(SpeechModelArchitecture.OnlineTransducer, kroko.architecture)
        assertEquals(80, kroko.featureDim)

        val ced = assertNotNull(manifest.findById("sherpa-onnx-ced-small"))
        assertNull(ced.sha256)
        assertEquals(SpeechModelArchitecture.AudioTagging, ced.architecture)
    }

    @Test
    fun jsonManifestSourceParsesAllArchitecturesAndOverridesCompiledFallback() =
        runTest {
            val payload =
                """
                {
                  "schemaVersion": 2,
                  "models": [
                    {
                      "id": "whisper-tiny",
                      "slot": "refinement",
                      "bundledOnAndroid": false,
                      "assetName": null,
                      "url": "https://example.com/whisper.tar.bz2",
                      "sha256": null,
                      "minRamBytes": 0,
                      "requiredFiles": ["encoder.onnx", "decoder.onnx", "tokens.txt"],
                      "excludePatterns": [],
                      "languages": ["en-US"],
                      "runtime": "sherpa-onnx",
                      "architecture": { "type": "whisper" }
                    },
                    {
                      "id": "sense-small",
                      "slot": "alt",
                      "bundledOnAndroid": false,
                      "assetName": null,
                      "url": "https://example.com/sense.tar.bz2",
                      "sha256": null,
                      "minRamBytes": 0,
                      "requiredFiles": ["model.onnx", "tokens.txt"],
                      "excludePatterns": [],
                      "languages": [],
                      "runtime": "sherpa-onnx",
                      "architecture": { "type": "sense-voice" }
                    },
                    {
                      "id": "moonshine-base",
                      "slot": "fast",
                      "bundledOnAndroid": false,
                      "assetName": null,
                      "url": "https://example.com/moonshine.tar.bz2",
                      "sha256": null,
                      "minRamBytes": 0,
                      "requiredFiles": ["preprocess.onnx", "encode.onnx", "uncached_decode.onnx", "cached_decode.onnx", "tokens.txt"],
                      "excludePatterns": [],
                      "languages": [],
                      "runtime": "sherpa-onnx",
                      "architecture": { "type": "moonshine" }
                    },
                    {
                      "id": "custom-engine",
                      "slot": "custom",
                      "bundledOnAndroid": false,
                      "assetName": null,
                      "url": "https://example.com/custom.bin",
                      "sha256": null,
                      "minRamBytes": 0,
                      "requiredFiles": ["custom.bin"],
                      "excludePatterns": [],
                      "languages": [],
                      "runtime": "custom",
                      "architecture": { "type": "custom", "name": "coreml-realtime" }
                    }
                  ]
                }
                """.trimIndent()
            val source = JsonSpeechModelManifestSource(fetchJson = { payload })
            assertEquals(1, source.currentManifest().schemaVersion)

            val loaded = source.loadManifest()
            assertEquals(2, loaded.schemaVersion)
            assertEquals(2, source.currentManifest().schemaVersion)
            assertEquals(SpeechModelArchitecture.Whisper, loaded.findById("whisper-tiny")?.architecture)
            assertEquals(SpeechModelArchitecture.SenseVoice, loaded.findById("sense-small")?.architecture)
            assertEquals(SpeechModelArchitecture.Moonshine, loaded.findById("moonshine-base")?.architecture)
            assertEquals(
                SpeechModelArchitecture.Custom("coreml-realtime"),
                loaded.findById("custom-engine")?.architecture,
            )
        }

    @Test
    fun rejectsUnknownArchitectureAndDuplicateIds() {
        val unknown =
            """
            {
              "schemaVersion": 1,
              "models": [
                {
                  "id": "bad",
                  "slot": "s",
                  "bundledOnAndroid": false,
                  "assetName": null,
                  "url": "https://example.com/bad",
                  "sha256": null,
                  "minRamBytes": 0,
                  "requiredFiles": [],
                  "excludePatterns": [],
                  "languages": [],
                  "runtime": "sherpa-onnx",
                  "architecture": { "type": "unknown-arch" }
                }
              ]
            }
            """.trimIndent()
        assertFailsWith<IllegalArgumentException> { parseSpeechModelManifest(unknown) }
    }
}
