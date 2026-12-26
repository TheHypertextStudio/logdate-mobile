package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.ln

/**
 * Whether finished slides lie apart, or together as they do in a carousel, where one slides in against the next.
 *
 * Pinching moves them together and apart with the fingers. Letting go halfway finishes the way they were heading.
 */
@Stable
internal class SlideSqueeze(
    isTogether: Boolean = false,
) {
    var isTogether by mutableStateOf(isTogether)

    /** How far apart the fingers hold the slides, from 0 to 1, or null while nobody pinches. */
    private var pinched by mutableStateOf<Float?>(null)

    /** How far apart the slides lie or are heading for, from 0 for together to 1. */
    val spread: Float get() = pinched ?: if (isTogether) 0f else 1f

    /**
     * Moves the slides with the fingers.
     *
     * @param zoom how much further apart the fingers are than a moment ago
     * @return whether letting go would now do something else than before
     */
    fun pinch(zoom: Float): Boolean {
        val next = (spread + ln(zoom) * PINCH_SPEED).coerceIn(0f, 1f)
        val wasTogether = isTogether
        pinched = next
        isTogether = next < HALFWAY
        return isTogether != wasTogether
    }

    fun release() {
        pinched = null
    }
}

@Composable
internal fun rememberSlideSqueeze(): SlideSqueeze =
    rememberSaveable(saver = Saver(save = { it.isTogether }, restore = ::SlideSqueeze)) { SlideSqueeze() }

/** Moves the slides together or apart with the fingers, with a tick where letting go starts to mean the other. */
internal fun SurfaceGestures.squeezeSlides(
    squeeze: SlideSqueeze,
    zoom: Float,
) {
    if (squeeze.pinch(zoom)) haptics.detentTick()
    viewport.slides.current = rest
}

/** Moving the fingers to about half their distance brings the slides all the way together. */
private const val PINCH_SPEED = 1.4f
private const val HALFWAY = 0.5f
