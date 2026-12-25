package app.logdate.feature.library.ui.detail

import app.logdate.client.repository.journals.NoteLocation
import app.logdate.shared.model.stickers.Sticker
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

    /** A handwritten page, which has no file. Its ink is read by the entry's id. */
    data class HandwritingContent(
        val mediaId: Uuid,
        val createdAt: Instant,
        val location: NoteLocation?,
        val locationDisplayName: String? = null,
        val journals: List<JournalReference> = emptyList(),
    ) : MediaDetailUiState

    data class StickerContent(
        val sticker: Sticker,
        /** Where the photo it was cut from was taken. */
        val locationDisplayName: String? = null,
        /** The photo or video it was cut from, while that is still in the Library. */
        val source: StickerSourceItem? = null,
    ) : MediaDetailUiState
}

/** The photo or video in the Library that a sticker was cut from. */
data class StickerSourceItem(
    val id: Uuid,
    val isVideo: Boolean,
)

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
    /** The file it is kept in. Empty for handwriting and stickers. */
    val uri: String,
    val isVideo: Boolean,
    val isAudio: Boolean = false,
    /** The person's own words about it, drawn over the picture and read aloud by screen readers. */
    val caption: String = "",
    /** What the picture shows, for people who can't see it. Read aloud, never drawn. */
    val altText: String = "",
    val capturedAt: Instant? = null,
    /** Width over height as it is shown, or null when that is not known. */
    val shape: Float? = null,
    /** True for a handwritten page, which is drawn from its ink. */
    val isHandwriting: Boolean = false,
    /** What to draw for a sticker, or null for anything else. */
    val sticker: Sticker? = null,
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
