package app.logdate.feature.postcards.model

import app.logdate.shared.model.PhotoPresentation
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A photo to lay out, with its real proportions. */
data class LayoutPhoto(
    val mediaUri: String,
    val momentRef: Uuid,
    val takenAt: Instant? = null,
    /** Width divided by height. */
    val aspectRatio: Float = 1f,
    val caption: String = "",
    val altText: String = "",
)

/**
 * Photos placed on a canvas.
 *
 * @param leftOut photos that did not fit in [CanvasFrame.MAX_SLIDES] slides
 */
data class PhotoArrangement(
    val frame: CanvasFrame,
    val elements: List<CanvasElement.Photo>,
    val leftOut: List<LayoutPhoto> = emptyList(),
)

/**
 * Lays photos across slides in the order given.
 *
 * Framed photos lie over the seams, off their middle, so swiping carries a photo from one slide to the next.
 * Between them an upright photo fills a slide now and then, and a panorama runs across two, so a long carousel
 * does not repeat one look. See [planCarousel] for how the looks are chosen.
 */
fun arrangeCarousel(
    photos: List<LayoutPhoto>,
    size: CanvasSize = CanvasSize.PORTRAIT,
    newId: () -> Uuid = Uuid::random,
): PhotoArrangement {
    val blank = CanvasFrame.carousel(size)
    val placer = PhotoPlacer(blank, newId)
    val plan = planCarousel(photos)
    plan.forEachIndexed { index, step ->
        if (step.look.fillsSlides) {
            placer.fill(step.photos.single(), step.slide, step.look.slides)
        } else {
            placer.spread(
                step,
                lapsBack = plan.getOrNull(index - 1)?.look?.fillsSlides == true,
                lapsOn = plan.getOrNull(index + 1)?.look?.fillsSlides == true,
            )
        }
    }
    return PhotoArrangement(
        frame =
            blank.copy(
                slideCount = plan.sumOf { it.look.slides }.coerceIn(CanvasFrame.MIN_SLIDES, CanvasFrame.MAX_SLIDES),
            ),
        elements = placer.elements.withPrintsOnTop(),
        leftOut = photos.drop(plan.sumOf { it.photos.size }),
    )
}

/** Photos that fill slides lie under the framed ones, which reach over their edges. */
private fun List<CanvasElement.Photo>.withPrintsOnTop(): List<CanvasElement.Photo> {
    val order = sortedBy { it.presentation == PhotoPresentation.Framed }.withIndex().associate { (index, photo) -> photo.id to index }
    return map { it.copy(zIndex = order.getValue(it.id)) }
}

/** Lays one photo on each slide, filling it. Used where every slide stands for the same thing, such as a month. */
fun arrangeOnePerSlide(
    photos: List<LayoutPhoto>,
    size: CanvasSize = CanvasSize.PORTRAIT,
    newId: () -> Uuid = Uuid::random,
): PhotoArrangement {
    val placed = photos.take(CanvasFrame.MAX_SLIDES)
    val frame = CanvasFrame.carousel(size, placed.size)
    val placer = PhotoPlacer(frame, newId)
    placed.forEachIndexed { index, photo -> placer.fill(photo, index, slides = 1) }
    return PhotoArrangement(frame, placer.elements, photos.drop(placed.size))
}

/**
 * Scatters framed photos down a free postcard. The rows make it taller than wide, like the phone it is mostly
 * made on: usually two to a row, with one large photo first when they don't divide evenly.
 */
fun arrangePostcard(
    photos: List<LayoutPhoto>,
    newId: () -> Uuid = Uuid::random,
): PhotoArrangement {
    val frame = CanvasFrame()
    val placer = PhotoPlacer(frame, newId)
    var top = 0f
    var next = 0
    postcardRows(photos.size).forEachIndexed { row, columns ->
        val cell = POSTCARD_WIDTH / columns
        val stagger = if (columns == 1) 0f else POSTCARD_STAGGER / (columns - 1)
        val heights =
            photos.subList(next, next + columns).mapIndexed { column, photo ->
                placer.scattered(
                    photo = photo,
                    cellLeft = column * cell,
                    cell = cell,
                    top = top + column * stagger,
                    tilt = if ((row + column) % 2 == 0) -TILT else TILT,
                )
            }
        top += heights.max() - POSTCARD_OVERLAP
        next += columns
    }
    return PhotoArrangement(frame, placer.elements)
}

/** How many photos go in each row of a free postcard. */
private fun postcardRows(count: Int): List<Int> =
    when {
        count == 2 -> listOf(1, 1)
        count == 4 -> listOf(1, 3)
        count % 2 == 1 -> listOf(1) + List(count / 2) { 2 }
        else -> List(count / 2) { 2 }
    }

internal val LayoutPhoto.isPanorama: Boolean get() = aspectRatio >= PANORAMA_RATIO

internal val LayoutPhoto.isWide: Boolean get() = aspectRatio >= WIDE_RATIO

private val LayoutPhoto.usableRatio: Float
    get() = aspectRatio.takeIf { it.isFinite() && it > 0f }?.coerceIn(NARROWEST, WIDEST) ?: 1f

private class PhotoPlacer(
    private val frame: CanvasFrame,
    private val newId: () -> Uuid,
) {
    val elements = mutableListOf<CanvasElement.Photo>()

    fun fill(
        photo: LayoutPhoto,
        slide: Int,
        slides: Int,
    ) = add(
        photo = photo,
        left = frame.slideLeft(slide),
        top = frame.top,
        width = frame.width * slides,
        height = frame.height,
        presentation = PhotoPresentation.EdgeToEdge,
    )

    /**
     * Places the framed photos of [step].
     *
     * @param lapsBack lays the first one over the edge of the slide before, which a photo fills
     * @param lapsOn the same for the last one and the slide after
     */
    fun spread(
        step: CarouselStep,
        lapsBack: Boolean,
        lapsOn: Boolean,
    ) = step.photos.zip(step.spots).forEachIndexed { index, (photo, spot) ->
        val isLappingBack = lapsBack && index == 0
        val isLappingOn = lapsOn && index == step.photos.lastIndex && !isLappingBack
        val widthShare = if (isLappingBack || isLappingOn) spot.widthShare * LAP_GROWTH else spot.widthShare
        val (width, height) = fit(photo.usableRatio, frame.width * widthShare, frame.height * spot.heightShare)
        val paper = PhotoPaper.around(width)
        val paperWidth = width + 2 * paper.border
        val left =
            when {
                isLappingBack -> -paperWidth * LAP_SHARE
                isLappingOn -> step.look.slides * frame.width - paperWidth * (1 - LAP_SHARE)
                else -> spot.center * frame.width - paperWidth / 2
            }
        add(
            photo = photo,
            left = frame.slideLeft(step.slide) + left,
            top = frame.top + (frame.height - height - paper.border - paper.caption) * spot.down,
            width = width,
            height = height,
            presentation = PhotoPresentation.Framed,
            tilt = if (elements.size % 2 == 0) -TILT else TILT,
        )
    }

    /** Places a framed photo in the middle of a [cell] wide column and returns the height it takes. */
    fun scattered(
        photo: LayoutPhoto,
        cellLeft: Float,
        cell: Float,
        top: Float,
        tilt: Float,
    ): Float {
        val (width, height) = fit(photo.usableRatio, cell * POSTCARD_PHOTO_SHARE, cell * POSTCARD_PHOTO_SHARE)
        val paper = PhotoPaper.around(width)
        add(photo, cellLeft + (cell - width) / 2 - paper.border, top, width, height, PhotoPresentation.Framed, tilt)
        return height + paper.border + paper.caption
    }

    private fun add(
        photo: LayoutPhoto,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        presentation: PhotoPresentation,
        tilt: Float = 0f,
    ) {
        elements +=
            CanvasElement.Photo(
                id = newId(),
                momentRef = photo.momentRef,
                mediaUri = photo.mediaUri,
                width = width,
                height = height,
                presentation = presentation,
                caption = photo.caption,
                altText = photo.altText,
                takenAt = photo.takenAt,
                transform = ElementTransform(x = left, y = top, rotation = tilt),
                zIndex = elements.size,
            )
    }

    private fun fit(
        ratio: Float,
        maxWidth: Float,
        maxHeight: Float,
    ): Pair<Float, Float> = if (maxWidth / ratio <= maxHeight) maxWidth to maxWidth / ratio else maxHeight * ratio to maxHeight
}

/**
 * The paper around a framed photo, in proportion to the picture: an even [border] on three sides and
 * [caption] room below.
 */
data class PhotoPaper(
    val border: Float,
    val caption: Float,
) {
    companion object {
        fun around(pictureWidth: Float): PhotoPaper = PhotoPaper(border = pictureWidth * 0.045f, caption = pictureWidth * 0.17f)
    }
}

private const val WIDE_RATIO = 1.2f

/** Two portrait slides side by side are 1.6 wide, so anything narrower would also lose its top and bottom. */
private const val PANORAMA_RATIO = 1.6f
private const val NARROWEST = 0.5f
private const val WIDEST = 2f

/** How much of a print lies over the slide next to its own, and how much larger it gets to do so. */
private const val LAP_SHARE = 0.2f
private const val LAP_GROWTH = 1.25f

private const val TILT = 3f
private const val POSTCARD_WIDTH = 480f

/** The picture's share of its column. The paper around it takes the rest. */
private const val POSTCARD_PHOTO_SHARE = 0.92f
private const val POSTCARD_STAGGER = 48f
private const val POSTCARD_OVERLAP = 12f
