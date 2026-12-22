package app.logdate.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** The paper around a framed photo or video, like the border of a print. */
val ColorScheme.mediaPaper: Color get() = surfaceContainerLowest

/** Caption text on [mediaPaper]. */
val ColorScheme.onMediaPaper: Color get() = onSurface

/** The shade under a caption laid over a photo or video. */
val ColorScheme.mediaScrim: Color get() = scrim.copy(alpha = 0.6f)

/**
 * Caption text laid over a photo or video. The shade under it is always dark, so this is the
 * scheme's light text tone in both light and dark themes.
 */
val ColorScheme.onMediaScrim: Color get() = if (surface.luminance() > 0.5f) inverseOnSurface else onSurface

/**
 * The colors of something printed on paper. They are the same in every theme, because paper and ink
 * don't follow the screen: a preview in dark theme has to show the card that comes out of the printer.
 */
object PrintedColors {
    /** Bare card. A printer leaves these parts without ink. */
    val paper: Color = Color.White

    /** Words on [paper]. */
    val ink: Color = Color.Black

    /** Marks the printer adds itself, such as postage, shown in a preview only. */
    val faintInk: Color = Color.Black.copy(alpha = 0.38f)

    /** The shade under words printed over a picture, and what stands in for a picture that is loading. */
    val shade: Color = Color.Black.copy(alpha = 0.6f)

    /** Words printed over [shade]. */
    val onShade: Color = Color.White

    /** The fine line where a sticker is cut out of its sheet. */
    val cutEdge: Color = Color.Black.copy(alpha = 0.16f)

    /** Where a sticker was before it was peeled off. */
    val peeledPaper: Color = Color.Black.copy(alpha = 0.06f)

    /** The back of a sticker as it is peeled off. */
    val stickerBack: Color = Color(0xFFEBEBEB)

    /** Under a sticker that has come loose. */
    val peelShadow: Color = Color.Black.copy(alpha = 0.18f)
}
