package app.logdate.client.media

import kotlin.time.Duration
import kotlin.time.Instant

/** What a file holds. */
enum class MediaKind {
    Photo,
    Video,
    Recording,
}

/**
 * What a file says about itself.
 *
 * @property takenAt when it was taken or recorded. Null when the file does not say, or says
 *   something that can't be true.
 * @property duration how long a video or recording plays, or zero when that is not known.
 */
data class MediaDetails(
    val kind: MediaKind,
    val takenAt: Instant?,
    val duration: Duration = Duration.ZERO,
)

/** Reads what a file from outside LogDate is, before it is copied in. */
interface MediaDetailsReader {
    /** The details of the file at [uri], or null when it is not a photo, video or recording. */
    suspend fun read(uri: String): MediaDetails?
}

/** Reads details from what [mediaManager] knows of a file. Recordings are not recognised. */
internal class MediaManagerDetailsReader(
    private val mediaManager: MediaManager,
) : MediaDetailsReader {
    override suspend fun read(uri: String): MediaDetails? =
        when (val media = mediaManager.getMedia(uri)) {
            is MediaObject.Image -> MediaDetails(MediaKind.Photo, media.timestamp)
            is MediaObject.Video -> MediaDetails(MediaKind.Video, media.timestamp, media.duration)
        }
}

/**
 * The phone gallery's own number for the photo or video [uri] names, or null when it is not one.
 *
 * The same photo arrives under a different address from the gallery, the photo picker and the file
 * browser. The number in it stays the same, so it tells whether two addresses are one photo.
 */
fun phoneGalleryId(uri: String): Long? =
    galleryAddresses.firstNotNullOfOrNull { address ->
        address
            .matchEntire(uri)
            ?.groupValues
            ?.last()
            ?.toLongOrNull()
    }

private val galleryAddresses =
    listOf(
        Regex("content://media/external[^/]*/(?:images|video)/media/(\\d+)"),
        // Photos the picker gets from a cloud provider have numbers of their own, so only the phone's count.
        Regex("content://media/picker[^/]*/\\d+/com\\.android\\.providers\\.media\\.photopicker/media/(\\d+)"),
        Regex("content://com\\.android\\.providers\\.media\\.documents/document/(?:image|video)(?:%3A|:)(\\d+)", RegexOption.IGNORE_CASE),
    )
