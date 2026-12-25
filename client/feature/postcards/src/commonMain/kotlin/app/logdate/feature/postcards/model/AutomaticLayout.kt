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
 * A panorama runs across two slides. Ordinary photos never do, because the seam would cut through whatever is
 * in the middle of them. Upright photos fill a slide, and wide ones are framed on the background, alone or in
 * pairs, so a long carousel does not repeat one look. Photos share slides once there are more of them than
 * slides left.
 */
fun arrangeCarousel(
    photos: List<LayoutPhoto>,
    size: CanvasSize = CanvasSize.PORTRAIT,
    newId: () -> Uuid = Uuid::random,
): PhotoArrangement {
    val blank = CanvasFrame.carousel(size)
    val placer = PhotoPlacer(blank, newId)
    var slide = 0
    var next = 0
    var previous: SlideLook? = null

    while (next < photos.size && slide < CanvasFrame.MAX_SLIDES) {
        val photo = photos[next]
        val photosLeft = photos.size - next
        val slidesLeft = CanvasFrame.MAX_SLIDES - slide
        val crowded = photosLeft > slidesLeft
        // Two photos alone get a slide each, because a carousel needs two slides.
        val canPairWide = photosLeft >= 2 && photos[next + 1].isWide && (slide > 0 || photosLeft > 2)
        val look =
            when {
                crowded -> SlideLook.PAIR

                photo.isPanorama && slidesLeft - 2 >= photosLeft - 1 && previous != SlideLook.ACROSS -> SlideLook.ACROSS

                // Two wide photos fill an upright slide, where one leaves half of it bare.
                photo.isWide && previous != SlideLook.PAIR && canPairWide -> SlideLook.PAIR

                photo.isWide -> SlideLook.FRAMED

                previous == SlideLook.FULL && photosLeft >= PAIR_NEEDS -> SlideLook.PAIR

                previous == SlideLook.FULL -> SlideLook.FRAMED

                else -> SlideLook.FULL
            }
        when (look) {
            SlideLook.ACROSS -> placer.fill(photo, slide, slides = 2)
            SlideLook.FULL -> placer.fill(photo, slide, slides = 1)
            SlideLook.FRAMED -> placer.framed(photo, slide)
            SlideLook.PAIR -> placer.pair(photo, photos[next + 1], slide)
        }
        slide += look.slides
        next += look.photos
        previous = look
    }

    return PhotoArrangement(
        frame = blank.copy(slideCount = slide.coerceIn(CanvasFrame.MIN_SLIDES, CanvasFrame.MAX_SLIDES)),
        elements = placer.elements,
        leftOut = photos.drop(next),
    )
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

private enum class SlideLook(
    val slides: Int,
    val photos: Int,
) {
    ACROSS(slides = 2, photos = 1),
    FULL(slides = 1, photos = 1),
    FRAMED(slides = 1, photos = 1),
    PAIR(slides = 1, photos = 2),
}

private val LayoutPhoto.isPanorama: Boolean get() = aspectRatio >= PANORAMA_RATIO

private val LayoutPhoto.isWide: Boolean get() = aspectRatio >= WIDE_RATIO

private val LayoutPhoto.usableRatio: Float
    get() = aspectRatio.takeIf { it.isFinite() && it > 0f }?.coerceIn(NARROWEST, WIDEST) ?: 1f

private val LayoutPhoto.isUpright: Boolean get() = aspectRatio < 1f

/**
 * Where two framed photos sit on a slide, and the most of it each picture takes. [first] and [second] are the
 * middles of the photos, as shares of the slide's width and height.
 */
private enum class PairSpots(
    val first: Pair<Float, Float>,
    val second: Pair<Float, Float>,
    val widthShare: Float,
    val heightShare: Float,
) {
    /** One above the other, which suits wide photos. */
    Stacked(first = 0.43f to 0.27f, second = 0.57f to 0.73f, widthShare = 0.66f, heightShare = 0.35f),

    /** Side by side, the second one lower, which suits upright photos. */
    Beside(first = 0.28f to 0.36f, second = 0.72f to 0.64f, widthShare = 0.42f, heightShare = 0.52f),
}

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

    fun framed(
        photo: LayoutPhoto,
        slide: Int,
    ) {
        val (width, height) = fit(photo.usableRatio, frame.width * FRAMED_WIDTH_SHARE, frame.height * FRAMED_HEIGHT_SHARE)
        centered(photo, slide, frame.width / 2, frame.height / 2, width, height, tilt = if (slide % 2 == 0) -TILT else TILT)
    }

    fun pair(
        first: LayoutPhoto,
        second: LayoutPhoto,
        slide: Int,
    ) {
        val spots = if (first.isUpright && second.isUpright) PairSpots.Beside else PairSpots.Stacked
        listOf(first to spots.first, second to spots.second).forEachIndexed { index, (photo, spot) ->
            val (width, height) = fit(photo.usableRatio, frame.width * spots.widthShare, frame.height * spots.heightShare)
            centered(photo, slide, frame.width * spot.first, frame.height * spot.second, width, height, if (index == 0) -TILT else TILT)
        }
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

    private fun centered(
        photo: LayoutPhoto,
        slide: Int,
        centerX: Float,
        centerY: Float,
        width: Float,
        height: Float,
        tilt: Float,
    ) {
        val paper = PhotoPaper.around(width)
        add(
            photo = photo,
            left = frame.slideLeft(slide) + centerX - width / 2 - paper.border,
            top = frame.top + centerY - (height + paper.border + paper.caption) / 2,
            width = width,
            height = height,
            presentation = PhotoPresentation.Framed,
            tilt = tilt,
        )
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
private const val PAIR_NEEDS = 3
private const val FRAMED_WIDTH_SHARE = 0.8f
private const val FRAMED_HEIGHT_SHARE = 0.72f
private const val TILT = 3f
private const val POSTCARD_WIDTH = 480f

/** The picture's share of its column. The paper around it takes the rest. */
private const val POSTCARD_PHOTO_SHARE = 0.92f
private const val POSTCARD_STAGGER = 48f
private const val POSTCARD_OVERLAP = 12f
