package app.logdate.feature.rewind.ui.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.min

/**
 * Interactive drag, bounded-momentum settle, and promotion state for the Rewind card stack.
 */
@Stable
internal class RewindStackGestureState {
    var draggingId: String? by mutableStateOf(null)
        private set

    var departureDirection: Float by mutableFloatStateOf(-1f)
        private set

    private val _placements = mutableStateMapOf<String, Offset>()
    val placements: Map<String, Offset>
        get() = _placements

    private var translation: Offset by mutableStateOf(Offset.Zero)

    fun offset(id: String): Offset {
        val placed = _placements[id] ?: Offset.Zero
        if (id != draggingId) return placed
        return placed + translation
    }

    fun drag(
        id: String,
        translation: Offset,
    ) {
        if (!translation.x.isFinite() || !translation.y.isFinite()) return
        if (draggingId != null && draggingId != id) return
        draggingId = id
        this.translation = translation
    }

    fun progress(
        cardWidth: Float,
        isFront: Boolean,
    ): Float {
        val activeId = draggingId ?: return 0f
        if (!isFront || cardWidth <= 0f) return 0f
        val distance = offset(activeId)
        if (abs(distance.x) <= abs(distance.y)) return 0f
        return min(1f, abs(distance.x) / (cardWidth * DISMISS_THRESHOLD_FRACTION))
    }

    fun finish(
        id: String,
        predicted: Offset,
        cardWidth: Float,
        isFront: Boolean,
        reducedMotion: Boolean,
    ): Boolean {
        if (id != draggingId) return false
        val dismiss = cardWidth > 0f && progress(cardWidth = cardWidth, isFront = isFront) >= 1f
        var placed = offset(id)
        if (dismiss) {
            departureDirection = if (placed.x < 0f) -1f else 1f
        } else if (!reducedMotion && predicted.x.isFinite() && predicted.y.isFinite()) {
            val momentumX = ((predicted.x - translation.x) * MOMENTUM_MULTIPLIER).coerceIn(-MAX_MOMENTUM_OFFSET, MAX_MOMENTUM_OFFSET)
            val momentumY = ((predicted.y - translation.y) * MOMENTUM_MULTIPLIER).coerceIn(-MAX_MOMENTUM_OFFSET, MAX_MOMENTUM_OFFSET)
            placed = Offset(x = placed.x + momentumX, y = placed.y + momentumY)
        }
        _placements[id] = placed
        translation = Offset.Zero
        draggingId = null
        return dismiss
    }

    fun activate(id: String?) {
        val activeId = draggingId
        if (activeId != null) {
            _placements[activeId] = offset(activeId)
        }
        draggingId = null
        translation = Offset.Zero
        if (id != null) {
            _placements.remove(id)
        }
    }

    fun reset() {
        draggingId = null
        translation = Offset.Zero
        _placements.clear()
        departureDirection = -1f
    }

    private companion object {
        const val DISMISS_THRESHOLD_FRACTION = 0.25f
        const val MOMENTUM_MULTIPLIER = 0.22f
        const val MAX_MOMENTUM_OFFSET = 48f
    }
}

@Composable
internal fun rememberRewindStackGestureState(): RewindStackGestureState = remember { RewindStackGestureState() }
