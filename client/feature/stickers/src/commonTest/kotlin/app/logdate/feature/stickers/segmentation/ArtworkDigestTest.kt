package app.logdate.feature.stickers.segmentation

import kotlin.test.Test
import kotlin.test.assertEquals

class ArtworkDigestTest {
    @Test
    fun `hashes artwork as lowercase hex sha256`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            ArtworkDigest.sha256Hex("abc".encodeToByteArray()),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            ArtworkDigest.sha256Hex(ByteArray(0)),
        )
    }
}
