package app.logdate.client.stickerkit

import app.logdate.shared.model.stickers.StickerArtwork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ArtworkIdentityTest {
    private val sha = "0123456789abcdef".repeat(4)

    @Test
    fun `artwork with a SHA-256 is identified by it`() {
        assertEquals(sha, StickerArtwork("file:///a.webp", sha, 10, 10).cacheIdentity())
        assertEquals(sha, StickerArtwork("file:///a.webp", sha.uppercase(), 10, 10).cacheIdentity())
    }

    @Test
    fun `migrated artwork without a SHA-256 is identified by its URI`() {
        val first = StickerArtwork("file:///photos/one.jpg", "", 0, 0).cacheIdentity()
        val again = StickerArtwork("file:///photos/one.jpg", "", 0, 0).cacheIdentity()
        val other = StickerArtwork("file:///photos/two.jpg", "", 0, 0).cacheIdentity()

        assertEquals(first, again)
        assertNotEquals(first, other)
        assertTrue(first.startsWith("u"))
        assertEquals(65, first.length)
        assertTrue(first.all { it in '0'..'9' || it in 'a'..'f' || it == 'u' })
    }

    @Test
    fun `a SHA-256 of the wrong length or alphabet falls back to the URI`() {
        val uri = "file:///photos/one.jpg"
        val expected = StickerArtwork(uri, "", 0, 0).cacheIdentity()
        val malformed =
            listOf(
                "g".repeat(64),
                sha.dropLast(1) + "z",
                sha.dropLast(1),
                sha + "0",
                sha.take(32),
            )

        for (candidate in malformed) {
            assertEquals(
                expected,
                StickerArtwork(uri, candidate, 4, 4).cacheIdentity(),
                "sha256 of ${candidate.length} characters: $candidate",
            )
        }
    }

    @Test
    fun `a SHA-256 identity never equals a URI identity`() {
        val bySha = StickerArtwork("file:///a.webp", sha, 10, 10).cacheIdentity()
        val byUri = StickerArtwork("file:///a.webp", "", 0, 0).cacheIdentity()
        val byUriSpelledAsSha = StickerArtwork(sha, "", 0, 0).cacheIdentity()

        assertNotEquals(bySha, byUri)
        assertNotEquals(bySha, byUriSpelledAsSha)
        assertEquals(64, bySha.length)
        assertEquals(65, byUri.length)
        assertEquals(65, byUriSpelledAsSha.length)
    }

    @Test
    fun `a malformed SHA-256 falls back to the URI`() {
        val identity = StickerArtwork("file:///x.png", "../../etc", 4, 4).cacheIdentity()

        assertTrue(identity.startsWith("u"))
        assertTrue('/' !in identity && '.' !in identity)
    }
}
