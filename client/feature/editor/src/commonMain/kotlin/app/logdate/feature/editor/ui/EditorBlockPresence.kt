package app.logdate.feature.editor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalGraphicsContext
import app.logdate.ui.platform.rememberSystemReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * Gives the editor's hand-placed document the same presence motion as the rest of the app.
 *
 * The document places every block itself, so blocks cannot sit inside `Presence`. Instead this:
 * - fades a new block in where it lands,
 * - glides every block and the dock to a new position instead of jumping when a block above them is added,
 *   removed, or changes size,
 * - keeps a picture of a removed block (including an empty focused block dismissed with Back) and fades it out
 *   where it was, so nothing vanishes on a single frame.
 *
 * Specs come from the theme's motion scheme: effects springs, which never overshoot, for movement and fades.
 * With reduced motion, positions settle at once and only the fades remain.
 */
@Stable
internal class EditorBlockPresence(
    private val scope: CoroutineScope,
    private val graphics: GraphicsContext,
) {
    internal var reduceMotion = false
    internal lateinit var moveSpec: FiniteAnimationSpec<Float>
    internal lateinit var fadeInSpec: FiniteAnimationSpec<Float>
    internal lateinit var fadeOutSpec: FiniteAnimationSpec<Float>

    private val positions = mutableMapOf<Any, Animatable<Float, AnimationVector1D>>()
    private val appearing = mutableMapOf<Uuid, Animatable<Float, AnimationVector1D>>()
    private val layers = mutableMapOf<Uuid, GraphicsLayer>()
    private val placements = mutableMapOf<Uuid, Placement>()
    private val leaving = mutableStateListOf<Leaving>()
    private var known: Set<Uuid>? = null

    private class Placement(
        val x: Int,
        val y: Int,
        val alpha: Float,
    )

    private class Leaving(
        val layer: GraphicsLayer,
        val x: Int,
        val y: Int,
        val alpha: Animatable<Float, AnimationVector1D>,
    )

    /**
     * The y at which to place [key] this frame. When [animate] is false (lookahead, or while a block moves into or
     * out of focus, which has its own continuity motion) the target is used as is.
     */
    fun y(
        key: Any,
        target: Int,
        animate: Boolean,
    ): Int {
        val position = positions.getOrPut(key) { Animatable(target.toFloat()) }
        if (!animate || reduceMotion) {
            if (position.targetValue != target.toFloat() ||
                position.isRunning
            ) {
                scope.launch { position.snapTo(target.toFloat()) }
            }
            return target
        }
        if (position.targetValue != target.toFloat()) scope.launch { position.animateTo(target.toFloat(), moveSpec) }
        return position.value.roundToInt()
    }

    /** The extra alpha of a block that is still fading in. */
    fun alpha(id: Uuid): Float = appearing[id]?.value ?: 1f

    /** Remembers where [id] was last drawn, so its exit can fade out there. */
    fun placed(
        id: Uuid,
        x: Int,
        y: Int,
        alpha: Float,
    ) {
        placements[id] = Placement(x, y, alpha)
    }

    /** Records each frame of [id]'s content, so the last frame can stay on screen after the block is gone. */
    fun record(id: Uuid): Modifier =
        Modifier.drawWithContent {
            val layer = layers.getOrPut(id) { graphics.createGraphicsLayer() }
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        }

    /** Starts entrances for new blocks and exits for removed ones. Call after every composition. */
    fun sync(ids: List<Uuid>) {
        val current = ids.toSet()
        val previous = known
        known = current
        if (previous == null) return
        (current - previous).forEach { id ->
            val fade = Animatable(0f)
            appearing[id] = fade
            scope.launch {
                fade.animateTo(1f, fadeInSpec)
                appearing.remove(id)
            }
        }
        (previous - current).forEach { id ->
            appearing.remove(id)
            positions.remove(id)
            val layer = layers.remove(id)
            val placement = placements.remove(id)
            if (layer == null || placement == null || placement.alpha <= 0f) {
                layer?.let(graphics::releaseGraphicsLayer)
                return@forEach
            }
            val exit = Leaving(layer, placement.x, placement.y, Animatable(placement.alpha))
            leaving += exit
            scope.launch {
                exit.alpha.animateTo(0f, fadeOutSpec)
                leaving -= exit
                graphics.releaseGraphicsLayer(layer)
            }
        }
    }

    /** Draws the blocks that are fading out, over the document. */
    fun drawLeaving(scope: DrawScope) {
        leaving.forEach { exit ->
            val alpha = exit.alpha.value
            if (alpha <= 0f) return@forEach
            scope.translate(exit.x.toFloat(), exit.y.toFloat()) {
                exit.layer.alpha = alpha
                drawLayer(exit.layer)
            }
        }
    }

    fun release() {
        (layers.values + leaving.map { it.layer }).forEach(graphics::releaseGraphicsLayer)
        layers.clear()
        leaving.clear()
    }
}

@Composable
internal fun rememberEditorBlockPresence(): EditorBlockPresence {
    val scope = rememberCoroutineScope()
    val graphics = LocalGraphicsContext.current
    val presence = remember(scope, graphics) { EditorBlockPresence(scope, graphics) }
    val reduceMotion by rememberSystemReduceMotion()
    val motion = MaterialTheme.motionScheme
    presence.reduceMotion = reduceMotion
    presence.moveSpec = motion.defaultEffectsSpec()
    presence.fadeInSpec = motion.defaultEffectsSpec()
    presence.fadeOutSpec = motion.fastEffectsSpec()
    DisposableEffect(presence) { onDispose { presence.release() } }
    return presence
}
