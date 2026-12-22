package app.logdate.feature.stickers.segmentation

import okio.ByteString.Companion.toByteString

/** Identifies artwork by its content, the way the media store names files. */
internal object ArtworkDigest {
    /** Lowercase hex SHA-256 of [bytes]. */
    fun sha256Hex(bytes: ByteArray): String = bytes.toByteString().sha256().hex()
}
