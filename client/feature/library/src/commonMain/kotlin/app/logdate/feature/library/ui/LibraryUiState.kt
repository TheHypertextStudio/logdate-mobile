package app.logdate.feature.library.ui

import kotlinx.datetime.YearMonth
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * UI state for the Library screen.
 */
sealed interface LibraryUiState {
    data object Loading : LibraryUiState

    data object PermissionRequired : LibraryUiState

    data object Empty : LibraryUiState

    data object Error : LibraryUiState

    data class Content(
        val groups: List<LibraryGridGroup>,
        val totalCount: Int,
        val isRefreshing: Boolean = false,
    ) : LibraryUiState
}

/**
 * A group of media items sharing the same month, displayed under a date header in the grid.
 */
data class LibraryGridGroup(
    val month: YearMonth,
    val items: List<LibraryMediaItem>,
)

/**
 * A single media item in the library grid.
 */
data class LibraryMediaItem(
    val uid: Uuid,
    val uri: String,
    val isVideo: Boolean,
    val timestamp: Instant,
    /** True for voice/audio entries, which do not have an image thumbnail. */
    val isAudio: Boolean = false,
    val durationMs: Long = 0L,
    /** The entries that hold this item, newest first. Empty when it is only a link to the phone's gallery. */
    val noteIds: List<Uuid> = emptyList(),
    /** Width over height as it is shown, or null when that is not known. */
    val shape: Float? = null,
)
