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
        val look =
            when {
                crowded -> SlideLook.PAIR
                photo.isPanorama && slidesLeft - 2 >= photosLeft - 1 && previous != SlideLook.ACROSS -> SlideLook.ACROSS
                photo.isWide && previous == SlideLook.FRAMED && photosLeft >= PAIR_NEEDS -> SlideLook.PAIR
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

/** Scatters framed photos down a free postcard, two to a row once there are more than three. */
fun arrangePostcard(
    photos: List<LayoutPhoto>,
    newId: () -> Uuid = Uuid::random,
): PhotoArrangement {
    val frame = CanvasFrame()
    val placer = PhotoPlacer(frame, newId)
    val columns = if (photos.size > SINGLE_COLUMN_MAX) 2 else 1
    var top = 0f
    photos.chunked(columns).forEachIndexed { row, rowPhotos ->
        val heights =
            rowPhotos.mapIndexed { column, photo ->
                val left = if (columns == 1) (row % 2) * POSTCARD_STAGGER else column * POSTCARD_COLUMN
                placer.scattered(photo, left, top + column * POSTCARD_STAGGER, tilt = if ((row + column) % 2 == 0) -TILT else TILT)
            }
        top += heights.max() - POSTCARD_OVERLAP
    }
    return PhotoArrangement(frame, placer.elements)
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
        val (width, height) = fit(photo.usableRatio, frame.width * FRAMED_SHARE, frame.height * FRAMED_SHARE)
        centered(photo, slide, frame.width / 2, frame.height / 2, width, height, tilt = if (slide % 2 == 0) -TILT else TILT)
    }

    fun pair(
        first: LayoutPhoto,
        second: LayoutPhoto,
        slide: Int,
    ) {
        val maxWidth = frame.width * PAIR_WIDTH_SHARE
        val maxHeight = frame.height * PAIR_HEIGHT_SHARE
        val (firstWidth, firstHeight) = fit(first.usableRatio, maxWidth, maxHeight)
        val (secondWidth, secondHeight) = fit(second.usableRatio, maxWidth, maxHeight)
        centered(first, slide, frame.width * 0.4f, frame.height * 0.28f, firstWidth, firstHeight, -TILT)
        centered(second, slide, frame.width * 0.6f, frame.height * 0.72f, secondWidth, secondHeight, TILT)
    }

    /** Places a framed photo by its top left corner and returns the height it takes. */
    fun scattered(
        photo: LayoutPhoto,
        left: Float,
        top: Float,
        tilt: Float,
    ): Float {
        val (width, height) = fit(photo.usableRatio, POSTCARD_PHOTO, POSTCARD_PHOTO)
        add(photo, left, top, width, height, PhotoPresentation.Framed, tilt)
        return height + PhotoPaper.around(width).let { it.border + it.caption }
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
private const val FRAMED_SHARE = 0.72f
private const val PAIR_WIDTH_SHARE = 0.6f
private const val PAIR_HEIGHT_SHARE = 0.34f
private const val TILT = 3f
private const val SINGLE_COLUMN_MAX = 3
private const val POSTCARD_PHOTO = 220f
private const val POSTCARD_COLUMN = 240f
private const val POSTCARD_STAGGER = 48f
private const val POSTCARD_OVERLAP = 12f
