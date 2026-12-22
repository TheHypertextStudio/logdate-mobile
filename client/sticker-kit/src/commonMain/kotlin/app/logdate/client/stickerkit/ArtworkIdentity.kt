package app.logdate.client.stickerkit

import app.logdate.shared.model.stickers.StickerArtwork
import okio.ByteString.Companion.encodeUtf8

private const val SHA256_HEX_LENGTH = 64
private const val URI_IDENTITY_PREFIX = "u"

/**
 * The key every sticker-kit cache uses for this artwork. Artwork made by the sticker maker has
 * a SHA-256 and is identified by it. Stickers migrated from the old table have an empty one
 * (and zero sizes), so they are identified by a SHA-256 of their URI, prefixed so the two
 * kinds can never collide. The result is lowercase hex, safe in file names.
 */
internal fun StickerArtwork.cacheIdentity(): String {
    val normalized = sha256.lowercase()
    val isSha256 = normalized.length == SHA256_HEX_LENGTH && normalized.all { it in '0'..'9' || it in 'a'..'f' }
    if (isSha256) return normalized
    return URI_IDENTITY_PREFIX + uri.encodeUtf8().sha256().hex()
}
