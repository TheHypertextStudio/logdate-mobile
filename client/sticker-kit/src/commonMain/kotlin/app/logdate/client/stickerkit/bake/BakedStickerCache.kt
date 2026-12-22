package app.logdate.client.stickerkit.bake

import app.logdate.client.stickerkit.BakeFormat
import app.logdate.client.stickerkit.StickerContour
import app.logdate.client.stickerkit.cacheIdentity
import app.logdate.client.stickerkit.render.StickerGeometry
import app.logdate.shared.model.stickers.StickerArtwork
import app.logdate.shared.model.stickers.StickerStyle
import io.github.aakira.napier.Napier
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * Baked sticker images under `<platform cache>/stickers/baked`. A file is named
 * `<artwork identity>-<style hash>-<size>-r<renderer version>c<contour version>.<png|webp>`,
 * where the style hash is the first 16 hex digits of the SHA-256 of the style's canonical
 * JSON (`StickerStyle.json`, every field encoded). Changing any input changes the name; old
 * files age out once the directory passes [maxBytes]. The cache can always be rebuilt and is
 * never exported.
 *
 * The hash covers the style values drawing uses: an outline width that is not a number is 0, one
 * outside the supported range is clamped, and a tilt that is not finite is 0. Negative zero is
 * positive zero (adding 0f turns one into the other), because the two draw the same. Styles that
 * draw the same therefore share a file, and none of them fails to encode.
 *
 * Every write goes to its own uniquely named `.partial` file and is then moved into place, so a
 * reader never sees half an image and two bakes of the same sticker at once cannot mix their
 * bytes. A read checks the file's PNG or WebP header; a file without one is deleted and counts as
 * a miss, so the sticker is baked again. Trimming leaves `.partial` files alone for
 * [IN_FLIGHT_WINDOW_MILLIS] because a write may still be filling them, and removes older ones as
 * abandoned.
 */
internal class BakedStickerCache(
    private val fileSystem: FileSystem,
    private val directory: Path,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val clock: Clock = Clock.System,
) {
    fun key(
        artwork: StickerArtwork,
        style: StickerStyle,
        sizePx: Int,
        format: BakeFormat,
    ): String {
        val drawn =
            style.copy(
                outlineWidth = StickerGeometry.outlineFractionOf(style) + 0f,
                tilt = StickerGeometry.tiltOf(style) + 0f,
            )
        val styleJson = StickerStyle.json.encodeToString(StickerStyle.serializer(), drawn)
        val styleHash =
            styleJson
                .encodeUtf8()
                .sha256()
                .hex()
                .take(STYLE_HASH_DIGITS)
        val extension =
            when (format) {
                BakeFormat.PNG -> "png"
                BakeFormat.WEBP -> "webp"
            }
        val versions = "r${StickerRenderer.VERSION}c${StickerContour.ALGORITHM_VERSION}"
        return "${artwork.cacheIdentity()}-$styleHash-$sizePx-$versions.$extension"
    }

    fun read(key: String): ByteArray? {
        val path = directory / key
        val bytes = readFile(path) ?: return null
        if (bytes.hasImageHeader()) return bytes
        Napier.w("Baked sticker cache removed $path: it is not a PNG or WebP image")
        delete(path)
        return null
    }

    fun write(
        key: String,
        bytes: ByteArray,
    ) {
        val path = directory / key
        val staging = directory / "$key.${Uuid.random()}.$STAGING_SUFFIX"
        try {
            fileSystem.createDirectories(directory)
            fileSystem.write(staging) { write(bytes) }
            fileSystem.atomicMove(staging, path)
        } catch (e: IOException) {
            Napier.w("Baked sticker cache could not write $path", e)
            delete(staging)
            return
        }
        trim(keep = path)
    }

    private fun readFile(path: Path): ByteArray? =
        try {
            if (fileSystem.exists(path)) fileSystem.read(path) { readByteArray() } else null
        } catch (e: IOException) {
            Napier.w("Baked sticker cache could not read $path", e)
            null
        }

    private fun delete(path: Path) {
        try {
            fileSystem.delete(path)
        } catch (e: IOException) {
            Napier.w("Baked sticker cache could not remove $path", e)
        }
    }

    /** Deletes the oldest files, never [keep] or a recent `.partial` file, until the directory fits in [maxBytes]. */
    private fun trim(keep: Path) {
        try {
            val now = clock.now().toEpochMilliseconds()
            val others =
                fileSystem
                    .list(directory)
                    .filter { it != keep }
                    .mapNotNull { path -> fileSystem.metadataOrNull(path)?.takeIf { it.isRegularFile }?.let { path to it } }
                    .filterNot { (path, metadata) ->
                        path.isStaging() &&
                            now - (metadata.lastModifiedAtMillis ?: 0L) < IN_FLIGHT_WINDOW_MILLIS
                    }
            var total = (fileSystem.metadataOrNull(keep)?.size ?: 0L) + others.sumOf { it.second.size ?: 0L }
            val oldestFirst = others.sortedWith(compareBy({ it.second.lastModifiedAtMillis ?: 0L }, { it.first.name }))
            for ((path, metadata) in oldestFirst) {
                if (total <= maxBytes) return
                fileSystem.delete(path)
                total -= metadata.size ?: 0L
            }
        } catch (e: IOException) {
            Napier.w("Baked sticker cache could not trim $directory", e)
        }
    }

    private fun Path.isStaging(): Boolean = name.endsWith(".$STAGING_SUFFIX")

    private fun ByteArray.hasImageHeader(): Boolean = isPng() || isWebp()

    private fun ByteArray.isPng(): Boolean = size >= PNG_SIGNATURE.size && PNG_SIGNATURE.indices.all { this[it] == PNG_SIGNATURE[it] }

    private fun ByteArray.isWebp(): Boolean =
        size >= WEBP_HEADER_BYTES &&
            decodeToString(0, RIFF_TAG_BYTES) == "RIFF" &&
            decodeToString(WEBP_TAG_OFFSET, WEBP_HEADER_BYTES) == "WEBP"

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 64L * 1024 * 1024

        /** A `.partial` file younger than this belongs to a write that may still be running. */
        const val IN_FLIGHT_WINDOW_MILLIS: Long = 60_000L
        private const val STYLE_HASH_DIGITS = 16
        private const val STAGING_SUFFIX = "partial"
        private const val RIFF_TAG_BYTES = 4
        private const val WEBP_TAG_OFFSET = 8
        private const val WEBP_HEADER_BYTES = 12
        private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    }
}
