package app.logdate.feature.postcards.model

// Slides are positions on the canvas, so adding, removing or reordering one moves the items that sit on it.

/** The slide [element] belongs to, which is the one its center is on. Items left or right of every slide belong to the nearest one. */
fun PostcardDocument.slideOf(
    element: CanvasElement,
    size: (CanvasElement) -> ElementSize,
): Int {
    val centerX = element.transform.x + size(element).width / 2
    return kotlin.math
        .floor((centerX - frame.left) / frame.width)
        .toInt()
        .coerceIn(0, frame.slideCount - 1)
}

/** Adds an empty slide after [index]. Items on later slides move along with them. */
fun PostcardDocument.withSlideAfter(
    index: Int,
    size: (CanvasElement) -> ElementSize,
): PostcardDocument {
    if (frame.slideCount >= CanvasFrame.MAX_SLIDES) return this
    return copy(frame = frame.copy(slideCount = frame.slideCount + 1)).withItems {
        if (slideOf(it, size) >
            index
        ) {
            it.shiftedBySlides(1, frame)
        } else {
            it
        }
    }
}

/** Removes the slide at [index] and what is on it. A carousel keeps at least [CanvasFrame.MIN_SLIDES]. */
fun PostcardDocument.withoutSlide(
    index: Int,
    size: (CanvasElement) -> ElementSize,
): PostcardDocument {
    if (index !in 0 until frame.slideCount || frame.slideCount <= CanvasFrame.MIN_SLIDES) return this
    return copy(frame = frame.copy(slideCount = frame.slideCount - 1)).withItems { element ->
        val slide = slideOf(element, size)
        when {
            slide == index -> null
            slide > index -> element.shiftedBySlides(-1, frame)
            else -> element
        }
    }
}

/** Moves the slide at [from] to position [to] with everything on it. */
fun PostcardDocument.withSlideMoved(
    from: Int,
    to: Int,
    size: (CanvasElement) -> ElementSize,
): PostcardDocument {
    val slides = 0 until frame.slideCount
    if (from == to || from !in slides || to !in slides) return this
    return withItems { element ->
        val slide = slideOf(element, size)
        val target =
            when {
                slide == from -> to
                slide in (from + 1)..to -> slide - 1
                slide in to until from -> slide + 1
                else -> slide
            }
        element.shiftedBySlides(target - slide, frame)
    }
}

/** Changes everything on the canvas and everything drawn on its background, leaving out what becomes null. */
private fun PostcardDocument.withItems(change: (CanvasElement) -> CanvasElement?): PostcardDocument =
    copy(elements = elements.mapNotNull(change), backgroundDrawing = backgroundDrawing.mapNotNull(change))

private fun CanvasElement.shiftedBySlides(
    count: Int,
    frame: CanvasFrame,
): CanvasElement = if (count == 0) this else withTransform(transform.copy(x = transform.x + count * frame.width))

/** An element's size before its transform, in canvas units. */
data class ElementSize(
    val width: Float,
    val height: Float,
)
