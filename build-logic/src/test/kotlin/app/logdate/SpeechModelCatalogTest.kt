package app.logdate

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpeechModelCatalogTest {
    @Test
    fun `loads repository speech model catalog and exposes bundled Android assets`() {
        val catalog = SpeechModelCatalogLoader.loadFromProject(File("."))

        assertEquals(1, catalog.schemaVersion)
        assertEquals(5, catalog.models.size)

        val bundled = catalog.bundledAndroidModels()
        assertEquals(listOf("sherpa-onnx-stt-en-kroko.zip", "silero-vad.zip"), bundled.map { it.assetName })
        assertEquals("c8676e5ff9ac2a85296e53ee0fd4d5fb1db6770e7a7647166eeafe349ade6834", bundled[0].sha256)
        assertEquals("9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6", bundled[1].sha256)

        val ced = catalog.models.single { it.id == "sherpa-onnx-ced-small" }
        assertNull(ced.sha256)
        assertEquals("tagging", ced.slot)
        assertTrue(catalog.models.any { it.id == "sherpa-onnx-parakeet-tdt-0.6b-v3-int8" && it.minRamBytes > 0L })
        assertTrue(catalog.models.any { it.id == "sherpa-onnx-parakeet-tdt-110m-en-int8" && it.minRamBytes == 0L })
    }

    @Test
    fun `rejects duplicate model ids`() {
        val json =
            """
            {
              "schemaVersion": 1,
              "models": [
                {
                  "id": "dup",
                  "slot": "streaming",
                  "bundledOnAndroid": false,
                  "assetName": null,
                  "url": "https://example.com/a.tar.bz2",
                  "sha256": null,
                  "minRamBytes": 0,
                  "requiredFiles": ["model.onnx"],
                  "excludePatterns": [],
                  "languages": [],
                  "runtime": "sherpa-onnx",
                  "architecture": { "type": "online-transducer" }
                },
                {
                  "id": "dup",
                  "slot": "vad",
                  "bundledOnAndroid": false,
                  "assetName": null,
                  "url": "https://example.com/b.onnx",
                  "sha256": null,
                  "minRamBytes": 0,
                  "requiredFiles": ["b.onnx"],
                  "excludePatterns": [],
                  "languages": [],
                  "runtime": "sherpa-onnx",
                  "architecture": { "type": "silero-vad" }
                }
              ]
            }
            """.trimIndent()

        assertFailsWith<IllegalStateException> { SpeechModelCatalogLoader.parse(json) }
    }

    @Test
    fun `rejects bundled model without sha256`() {
        val json =
            """
            {
              "schemaVersion": 1,
              "models": [
                {
                  "id": "no-hash",
                  "slot": "streaming",
                  "bundledOnAndroid": true,
                  "assetName": "no-hash.zip",
                  "url": "https://example.com/no-hash.tar.bz2",
                  "sha256": null,
                  "minRamBytes": 0,
                  "requiredFiles": ["model.onnx"],
                  "excludePatterns": [],
                  "languages": [],
                  "runtime": "sherpa-onnx",
                  "architecture": { "type": "online-transducer" }
                }
              ]
            }
            """.trimIndent()

        val catalog = SpeechModelCatalogLoader.parse(json)
        assertFailsWith<IllegalStateException> { catalog.bundledAndroidModels() }
    }
}
