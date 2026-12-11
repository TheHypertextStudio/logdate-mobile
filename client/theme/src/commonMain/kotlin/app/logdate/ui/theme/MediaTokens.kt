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
