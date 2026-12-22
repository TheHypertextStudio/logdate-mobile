package app.logdate.feature.library.ui.detail

import app.logdate.client.repository.journals.NoteLocation
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * UI state for the media detail screen.
 */
sealed interface MediaDetailUiState {
    data object Loading : MediaDetailUiState

    data class Error(
        val message: StringResource,
    ) : MediaDetailUiState

    data class ImageContent(
        val mediaId: Uuid,
        val mediaRef: String,
        val createdAt: Instant,
        val location: NoteLocation?,
        val locationDisplayName: String? = null,
        val journals: List<JournalReference> = emptyList(),
        val exif: ExifDisplayData? = null,
        /** The note this photo belongs to, so a sticker made from it can open that moment. */
        val sourceNoteId: Uuid? = null,
    ) : MediaDetailUiState

    data class VideoContent(
        val mediaId: Uuid,
        val mediaRef: String,
        val createdAt: Instant,
        val location: NoteLocation?,
        val locationDisplayName: String? = null,
        val journals: List<JournalReference> = emptyList(),
    ) : MediaDetailUiState

    data class AudioContent(
        val mediaId: Uuid,
        val mediaRef: String,
        val durationMs: Long,
        /** What was said, once the recording has been transcribed. */
        val transcript: String? = null,
        val createdAt: Instant,
        val location: NoteLocation?,
        val locationDisplayName: String? = null,
        val journals: List<JournalReference> = emptyList(),
    ) : MediaDetailUiState
}

/**
 * A journal that contains this media item, used for "Appears in" cross-references.
 */
data class JournalReference(
    val id: Uuid,
    val title: String,
)

/**
 * Camera metadata extracted from EXIF for display in the detail view.
 */
data class ExifDisplayData(
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val aperture: Double? = null,
    val iso: Int? = null,
    val focalLength: Double? = null,
    val shutterSpeed: String? = null,
)

/**
 * State for presenter mode — showing media on an external display.
 */
data class PresenterState(
    val isExternalDisplayAvailable: Boolean = false,
    val isPresenting: Boolean = false,
    val currentIndex: Int = 0,
    val totalItems: Int = 0,
    val mediaItems: List<MediaViewerItem> = emptyList(),
)

/**
 * A media item available to the mobile viewer and presenter strip.
 */
data class MediaViewerItem(
    val uid: Uuid,
    val uri: String,
    val isVideo: Boolean,
    val isAudio: Boolean = false,
    /** The person's own words about the media, read aloud by screen readers. */
    val caption: String = "",
    /** What the picture shows, for people who can't see it. Read aloud, never drawn. */
    val altText: String = "",
    val capturedAt: Instant? = null,
)

/**
 * Viewer state for paging across visible Library media.
 */
data class MediaViewerState(
    val currentIndex: Int = 0,
    val totalItems: Int = 0,
    val mediaItems: List<MediaViewerItem> = emptyList(),
)

/**
 * A media item in the presenter navigation strip.
 *
 * Kept as a typealias so the existing presenter concept stays readable while viewer and presenter
 * share the same underlying item model.
 */
typealias PresenterMediaItem =
    MediaViewerItem
