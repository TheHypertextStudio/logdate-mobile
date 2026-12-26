package app.logdate.feature.postcards.ui

import androidx.compose.runtime.Immutable
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.withPresentation
import app.logdate.feature.postcards.model.withTransform
import app.logdate.shared.model.PhotoPresentation
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.uuid.Uuid

/**
 * One item of a [CanvasScene].
 *
 * @param opacity how much of it has faded in, from 0 to 1
 * @param paper how much of a photo's paper frame shows, from 0 to 1. Null while it isn't changing.
 * @param isGhost true for what is only drawn: an item on its way out, or the old look of one that is changing
 */
@Immutable
internal data class SceneElement(
    val element: CanvasElement,
    val opacity: Float = 1f,
    val paper: Float? = null,
    val isGhost: Boolean = false,
)

/** A background, and how much of it has faded in over the ones before it. */
@Immutable
internal data class SceneBackground(
    val background: CanvasBackground,
    val opacity: Float = 1f,
)

/**
 * What a canvas looks like at one moment. At rest it is a document as it is. While a change settles it lies between
 * two documents, so every item and every edge moves to its new place instead of jumping there.
 *
 * @param slides where each slide lies. The last one can still be opening, and is then only visible inside [whole].
 * @param whole the area of all slides together
 * @param elements what lies on the canvas, from the lowest to the highest
 * @param drawing what is drawn on the background
 */
@Immutable
internal class CanvasScene(
    val slides: List<CanvasArea>,
    val whole: CanvasArea,
    val elements: List<SceneElement>,
    val drawing: List<SceneElement>,
    val backgrounds: List<SceneBackground>,
) {
    val background: CanvasBackground get() = backgrounds.last().background

    /** The item [id] where it is right now. */
    fun find(id: Uuid?): CanvasElement? = elements.lastOrNull { it.element.id == id }?.element

    /** Where the slide at [index] lies, or null when it has closed. */
    fun slide(index: Int): CanvasArea? = slides.getOrNull(index)

    companion object {
        /** [document] at rest. */
        fun of(
            document: PostcardDocument,
            painter: CanvasPainter,
            slides: List<CanvasArea> = document.slideAreas(if (document.frame.isFree) painter.contentArea(document) else null),
        ) = CanvasScene(
            slides = slides,
            whole = slides.reduce(CanvasArea::union),
            elements = document.elements.sortedBy { it.zIndex }.map { SceneElement(it) },
            drawing = document.backgroundDrawing.map { SceneElement(it) },
            backgrounds = listOf(SceneBackground(document.background)),
        )
    }
}

/**
 * The scene between this one and [target].
 *
 * @param progress how far along it is. A spring can take it a little past 1, which moves things but never fades them.
 */
internal fun CanvasScene.toward(
    target: CanvasScene,
    progress: Float,
): CanvasScene {
    val whole = between(this.whole, target.whole, progress)
    val slideWidth = between(slides.first().width, target.slides.first().width, progress).coerceAtLeast(1f)
    val count = ceil(whole.width / slideWidth - CLOSED_SLIDE).toInt().coerceIn(1, maxOf(slides.size, target.slides.size))
    val shown = progress.coerceIn(0f, 1f)
    val isSameBackground = background == target.background
    return CanvasScene(
        slides =
            List(count) { index ->
                val left = whole.left + index * slideWidth
                CanvasArea(left, whole.top, left + slideWidth, whole.bottom)
            },
        whole = whole,
        elements = elements.toward(target.elements, progress),
        drawing = drawing.toward(target.drawing, progress),
        backgrounds = if (isSameBackground) target.backgrounds else backgrounds + SceneBackground(target.background, shown),
    )
}

private fun List<SceneElement>.toward(
    target: List<SceneElement>,
    progress: Float,
): List<SceneElement> {
    val before = filterNot { it.isGhost }.associateBy { it.element.id }
    val staying = target.mapTo(mutableSetOf()) { it.element.id }
    val passed = passedBy(target)
    val ghosts = mutableMapOf<Uuid, MutableList<SceneElement>>()
    val arriving =
        target.map { next ->
            val id = next.element.id
            val last = before[id] ?: return@map next.arriving(progress)
            val moving = last.toward(next, progress)
            val under = passed[id]
            if (last.element.hasLookOf(next.element) && under == null) return@map moving
            // The old look stays under the new one while that fades in, so there is never a gap to see through.
            val old = last.element.placedLike(moving.element)
            val oldOpacity = if (old is CanvasElement.Photo || under != null) last.opacity else last.opacity * (1f - shown(progress))
            ghosts.getOrPut(under ?: id, ::mutableListOf) += SceneElement(old, oldOpacity, isGhost = true)
            moving.copy(opacity = shown(progress))
        }
    val leaving = filter { it.isGhost || it.element.id !in staying }.map { it.leaving(progress) }
    val settled = arriving.flatMap { ghosts[it.element.id].orEmpty() + it }
    // Whatever leaves keeps its place among the rest while it fades.
    return if (leaving.isEmpty()) settled else (settled + leaving).sortedBy { it.element.zIndex }
}

/** For every item that now lies over one it used to lie under: the lowest of those, which its old look stays beneath. */
private fun List<SceneElement>.passedBy(target: List<SceneElement>): Map<Uuid, Uuid> {
    val places = filterNot { it.isGhost }.withIndex().associate { (index, it) -> it.element.id to index }
    val order = target.map { it.element.id }.filter { it in places }
    return buildMap {
        order.forEachIndexed { index, id ->
            val old = places.getValue(id)
            order.take(index).firstOrNull { places.getValue(it) > old }?.let { put(id, it) }
        }
    }
}

private fun shown(progress: Float): Float = progress.coerceIn(0f, 1f)

private fun SceneElement.arriving(progress: Float): SceneElement =
    copy(element = element.scaledBy(between(SMALL, 1f, progress)), opacity = shown(progress))

private fun SceneElement.leaving(progress: Float): SceneElement = copy(opacity = opacity * (1f - shown(progress)), isGhost = true)

private fun CanvasElement.scaledBy(share: Float): CanvasElement =
    withTransform(transform.copy(scaleX = transform.scaleX * share, scaleY = transform.scaleY * share))

private fun SceneElement.toward(
    target: SceneElement,
    progress: Float,
): SceneElement {
    if (element == target.element && opacity == 1f && paper == null) return target
    val next = target.element
    val start = if (element is CanvasElement.Photo && next is CanvasElement.Photo) element.withPresentation(next.presentation) else element
    val moved = next.withTransform(between(start.transform, next.transform, progress))
    val opacity = between(opacity, 1f, shown(progress))
    if (start !is CanvasElement.Photo || moved !is CanvasElement.Photo) return SceneElement(moved, opacity)
    val photo = moved.copy(width = between(start.width, moved.width, progress), height = between(start.height, moved.height, progress))
    val paperNow = between(paper ?: element.paperShare, next.paperShare, shown(progress))
    return SceneElement(photo, opacity, paper = paperNow.takeIf { it != next.paperShare })
}

private val CanvasElement.paperShare: Float
    get() = if (this is CanvasElement.Photo && presentation == PhotoPresentation.Framed) 1f else 0f

/** Whether only the place, size or frame differs, so one can turn into the other by moving. */
private fun CanvasElement.hasLookOf(other: CanvasElement): Boolean = placedLike(other) == other

/** This item with its own look, where [other] is and as big as it. */
private fun CanvasElement.placedLike(other: CanvasElement): CanvasElement =
    when (this) {
        is CanvasElement.Photo -> {
            if (other !is CanvasElement.Photo) return this
            copy(
                transform = other.transform,
                zIndex = other.zIndex,
                width = other.width,
                height = other.height,
                presentation = other.presentation,
            )
        }

        is CanvasElement.Text -> {
            copy(transform = other.transform, zIndex = other.zIndex)
        }

        is CanvasElement.Ink -> {
            copy(transform = other.transform, zIndex = other.zIndex)
        }

        is CanvasElement.Shape -> {
            copy(transform = other.transform, zIndex = other.zIndex)
        }

        is CanvasElement.Sticker -> {
            copy(transform = other.transform, zIndex = other.zIndex)
        }
    }

private fun between(
    from: Float,
    to: Float,
    progress: Float,
): Float = if (progress == 1f) to else from + (to - from) * progress

private fun between(
    from: CanvasArea,
    to: CanvasArea,
    progress: Float,
) = CanvasArea(
    between(from.left, to.left, progress),
    between(from.top, to.top, progress),
    between(from.right, to.right, progress),
    between(from.bottom, to.bottom, progress),
)

private fun between(
    from: ElementTransform,
    to: ElementTransform,
    progress: Float,
) = ElementTransform(
    x = between(from.x, to.x, progress),
    y = between(from.y, to.y, progress),
    rotation = between(from.rotation, from.rotation + shortestTurn(from.rotation, to.rotation), progress),
    scaleX = between(from.scaleX, to.scaleX, progress),
    scaleY = between(from.scaleY, to.scaleY, progress),
)

/** How far to turn from one angle to another, never the long way round. */
private fun shortestTurn(
    from: Float,
    to: Float,
): Float {
    val turn = (to - from) % FULL_TURN
    return if (abs(turn) <= FULL_TURN / 2) turn else turn - FULL_TURN * if (turn > 0) 1 else -1
}

/** Whether nobody can see a difference between a slide of this shape and one of [other]'s. */
internal fun CanvasScene.hasSlidesLike(other: CanvasScene): Boolean {
    val mine = slides.first()
    val theirs = other.slides.first()
    return abs(mine.width / mine.height - theirs.width / theirs.height) < SAME_SHAPE
}

private const val SMALL = 0.92f
private const val FULL_TURN = 360f
private const val CLOSED_SLIDE = 0.002f
private const val SAME_SHAPE = 0.001f
