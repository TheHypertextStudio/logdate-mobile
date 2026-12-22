package app.logdate.feature.stickers.segmentation

import app.logdate.client.media.storage.LocalMediaRef

/** Where a stored photo reference can be read from on this device. */
internal sealed interface ImageLocation {
    /** A file on this device: a `logdate-media://` reference, a `file:` URI or a path, already resolved. */
    data class LocalFile(
        val path: String,
    ) : ImageLocation

    /** A reference only the platform can open: a content provider on Android, a Photos asset on iOS. */
    data class External(
        val uri: String,
    ) : ImageLocation

    /**
     * A `logdate-media:` reference that names no file in this install, such as an unknown collection or a
     * path with `..`, an empty segment, a query or a fragment. LogDate owns the scheme, so no platform API
     * can open it and it must not be handed to one.
     */
    data class Unresolvable(
        val reference: String,
    ) : ImageLocation
}

/**
 * Resolves [imageUri] the way every reader of stored media does: [mediaFilePath] is
 * `MediaFileResolver::filePath`, and only what it cannot place on disk is left to the platform. A string in
 * LogDate's own scheme that the resolver cannot place is [ImageLocation.Unresolvable], never external.
 *
 * [mediaFilePath] checks the disk, so call this off the main thread.
 */
internal fun imageLocation(
    imageUri: String,
    mediaFilePath: (String) -> String?,
): ImageLocation {
    mediaFilePath(imageUri)?.let { return ImageLocation.LocalFile(it) }
    if (!imageUri.hasMediaScheme()) return ImageLocation.External(imageUri)
    return ImageLocation.Unresolvable(imageUri)
}

private fun String.hasMediaScheme(): Boolean =
    substringBefore(':', missingDelimiterValue = "").equals(LocalMediaRef.SCHEME, ignoreCase = true)
