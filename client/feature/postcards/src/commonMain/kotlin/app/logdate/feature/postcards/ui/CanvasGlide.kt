package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.logdate.feature.postcards.model.PostcardDocument
import kotlin.uuid.Uuid

/**
 * Moves the canvas from one document to the next.
 *
 * A change made in one step, such as Undo, another size or a new photo, glides from what is on screen at that moment.
 * A change made by hand, such as a drag, shows as it happens. The canvas and the small slides share one glide, so they
 * always show the same thing.
 */
@Stable
internal class CanvasGlide(
    first: CanvasScene,
    private var steps: Int,
) {
    /** Where the canvas comes to rest. */
    var settled by mutableStateOf(first)
        private set

    private var run by mutableStateOf<Run?>(null)

    /** The canvas as it is drawn right now. */
    val scene: CanvasScene by derivedStateOf { run?.let { it.from.toward(settled, it.progress.value) } ?: settled }

    /** Whether the slides are on their way to another shape. */
    val isReshaping: Boolean by derivedStateOf { !scene.hasSlidesLike(settled) }

    /**
     * Shows [next].
     *
     * @param steps how many changes were made in one step so far
     */
    fun show(
        next: CanvasScene,
        steps: Int,
    ) {
        if (next === settled && steps == this.steps) return
        val isStep = steps != this.steps
        this.steps = steps
        // Something wiped away by hand still fades out.
        if (isStep || settled.ids.any { it !in next.ids }) run = Run(scene)
        settled = next
    }

    @Composable
    fun Animate() {
        val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        val current = run
        LaunchedEffect(current) {
            current?.progress?.animateTo(1f, spec)
            if (run === current) run = null
        }
    }

    private class Run(
        val from: CanvasScene,
    ) {
        val progress = Animatable(0f)
    }
}

/** Everything on this canvas, on the background or over it. */
private val CanvasScene.ids: Set<Uuid> get() = (elements + drawing).mapTo(mutableSetOf()) { it.element.id }

/** The glide of [document], which was changed in one step [steps] times. */
@Composable
internal fun rememberCanvasGlide(
    document: PostcardDocument,
    steps: Int,
    painter: CanvasPainter,
): CanvasGlide {
    val scene = remember(document, painter) { CanvasScene.of(document, painter) }
    val glide = remember { CanvasGlide(scene, steps) }
    glide.show(scene, steps)
    glide.Animate()
    return glide
}
