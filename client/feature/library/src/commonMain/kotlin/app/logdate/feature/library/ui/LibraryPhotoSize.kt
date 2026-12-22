package app.logdate.feature.library.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** How big the Library draws photos. The person's choice is kept on this device. */
enum class LibraryPhotoSize(
    private val phoneRowHeight: Dp,
) {
    Small(96.dp),
    Medium(140.dp),
    Large(260.dp),
    ;

    /** The next size up, or this one when it is already the biggest. */
    val bigger: LibraryPhotoSize get() = entries.getOrElse(ordinal + 1) { this }

    /** The next size down, or this one when it is already the smallest. */
    val smaller: LibraryPhotoSize get() = entries.getOrElse(ordinal - 1) { this }

    /**
     * How tall a row of photos is in a panel of [panelWidth] by [panelHeight].
     *
     * Large panels get slightly bigger photos and many more of them. A phone on its side is wide but
     * short, so its photos stay the size they are upright. A row always leaves part of the next one
     * in view.
     */
    internal fun rowHeight(
        panelWidth: Dp,
        panelHeight: Dp,
    ): Dp {
        val growth = sqrt(minOf(panelWidth, panelHeight) / PHONE_WIDTH).coerceIn(1f, MOST_GROWTH)
        return (phoneRowHeight * growth).coerceAtMost(panelHeight * MOST_OF_PANEL).coerceAtLeast(SHORTEST_ROW)
    }

    companion object {
        /** The size saved as [name], or the middle one when nothing readable is saved. */
        fun named(name: String?): LibraryPhotoSize = entries.firstOrNull { it.name == name } ?: Medium

        private val PHONE_WIDTH = 400.dp
        private val SHORTEST_ROW = 64.dp
        private const val MOST_GROWTH = 1.3f
        private const val MOST_OF_PANEL = 0.7f
    }
}
