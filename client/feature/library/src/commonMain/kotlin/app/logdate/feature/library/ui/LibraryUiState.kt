package app.logdate.feature.library.ui

import app.logdate.feature.library.ui.arrange.LibraryMenuState
import app.logdate.feature.postcards.memories.CanvasCover
import app.logdate.shared.model.stickers.Sticker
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
        val menus: LibraryMenuState = LibraryMenuState(),
    ) : LibraryUiState
}

/** Items in the grid under one title, such as a month or a place. */
data class LibraryGridGroup(
    val title: LibraryGroupTitle,
    val items: List<LibraryMediaItem>,
) {
    constructor(month: YearMonth, items: List<LibraryMediaItem>) : this(LibraryGroupTitle.Month(month), items)
}

/** What a group in the grid has in common. */
sealed interface LibraryGroupTitle {
    data class Month(
        val month: YearMonth,
    ) : LibraryGroupTitle

    /** A place by name, or whatever has no name for its place when [name] is null. */
    data class Place(
        val name: String?,
    ) : LibraryGroupTitle
}

/**
 * A single media item in the library grid.
 */
data class LibraryMediaItem(
    val uid: Uuid,
    /** The file it is kept in. Empty for handwriting, postcards, carousels and stickers. */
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
    /** True for a handwritten page, which is drawn from its ink. */
    val isHandwriting: Boolean = false,
    /** What to draw for a postcard or carousel, or null for anything else. */
    val canvas: CanvasCover? = null,
    /** What to draw for a sticker, or null for anything else. */
    val sticker: Sticker? = null,
) {
    /** Postcards, carousels and stickers are opened, not picked: nothing in the pick bar works on them. */
    val canBePicked: Boolean get() = canvas == null && sticker == null
}
