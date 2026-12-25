package app.logdate.feature.library.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.ui.media.grid.PhotoGridDefaults
import app.logdate.ui.media.grid.photoRowHeight

/** How big the Library draws photos. The person's choice is kept on this device. */
enum class LibraryPhotoSize(
    private val phoneRowHeight: Dp,
) {
    Small(PhotoGridDefaults.SmallPhotos),
    Medium(PhotoGridDefaults.Photos),
    Large(260.dp),
    ;

    /** The next size up, or this one when it is already the biggest. */
    val bigger: LibraryPhotoSize get() = entries.getOrElse(ordinal + 1) { this }

    /** The next size down, or this one when it is already the smallest. */
    val smaller: LibraryPhotoSize get() = entries.getOrElse(ordinal - 1) { this }

    /** How tall a row of photos is in a panel of [panelWidth] by [panelHeight]. */
    internal fun rowHeight(
        panelWidth: Dp,
        panelHeight: Dp,
    ): Dp = photoRowHeight(phoneRowHeight, panelWidth, panelHeight)

    companion object {
        /** The size saved as [name], or the middle one when nothing readable is saved. */
        fun named(name: String?): LibraryPhotoSize = entries.firstOrNull { it.name == name } ?: Medium
    }
}
