package app.logdate.feature.library.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How small the Library is drawn while someone scrolls through it fast. */
internal enum class ZoomLevel(
    /** The part of a photo's usual height that is left. */
    val scale: Float,
    private val smallest: Dp,
    private val largest: Dp,
) {
    Photos(1f, 0.dp, Dp.Infinity),

    /** Many photos on screen, under the names of their months. */
    Months(0.4f, 40.dp, 64.dp),

    /** Tiny photos, under the names of their years. */
    Years(0.2f, 24.dp, 32.dp),
    ;

    /** How tall a row is here when it is [photoHeight] at the usual size. */
    fun rowHeight(photoHeight: Dp): Dp = (photoHeight * scale).coerceIn(smallest, largest)

    /**
     * The level to draw while content moves at [speed], in dp a second.
     *
     * It takes more speed to zoom out than to stay there, so it never flickers between two. Moving
     * slowly is not enough to go back to [Photos], because a finger may be about to scroll again.
     */
    fun at(speed: Float): ZoomLevel =
        when (this) {
            Photos -> if (speed >= SHOW_MONTHS) Months else this
            Months -> if (speed >= SHOW_YEARS) Years else this
            Years -> if (speed < LEAVE_YEARS) Months else this
        }

    companion object {
        /** A hard flick. An ordinary one stays under this. */
        private const val SHOW_MONTHS = 4_500f

        /** Close to the fastest flick a phone lets through, which is 8,000. */
        private const val SHOW_YEARS = 6_500f
        private const val LEAVE_YEARS = 3_000f

        /** Below this, in dp a second, someone can look at what is on screen. */
        const val RESTING = 500f
    }
}
