package app.logdate.feature.postcards.model

/**
 * Where a framed photo goes among the slides it shares with others.
 *
 * @param center its middle, in slide widths from the first of those slides
 * @param down how far down it sits: 0 at the top of the slide, 1 at the bottom
 * @param widthShare the most of a slide's width its picture takes
 * @param heightShare the most of the height
 */
internal data class PhotoSpot(
    val center: Float,
    val down: Float,
    val widthShare: Float,
    val heightShare: Float,
)

/** One way to use the next few slides. */
internal enum class SlideLook(
    val slides: Int,
    val photos: Int,
) {
    /** A panorama across two slides. */
    ACROSS(slides = 2, photos = 1),

    /** One photo that fills its slide. */
    FULL(slides = 1, photos = 1),

    /** One framed photo. */
    FRAMED(slides = 1, photos = 1),

    /** Two framed photos on one slide. */
    PAIR(slides = 1, photos = 2),

    /** Two, three or four framed photos over two slides, with some of them on the seam. */
    DUO(slides = 2, photos = 2),
    TRIO(slides = 2, photos = 3),
    QUAD(slides = 2, photos = 4),
    ;

    val fillsSlides: Boolean get() = this == ACROSS || this == FULL
}

/** The next [photos] in one [look], starting at [slide]. [spots] is empty for a look that fills its slides. */
internal class CarouselStep(
    val look: SlideLook,
    val photos: List<LayoutPhoto>,
    val slide: Int,
    val spots: List<PhotoSpot>,
)

/**
 * Chooses a look for every photo, in order, until the photos or the slides run out.
 *
 * Every look is only used while the photos after it still fit, two to a slide.
 */
internal fun planCarousel(photos: List<LayoutPhoto>): List<CarouselStep> {
    val steps = mutableListOf<CarouselStep>()
    var slide = 0
    var next = 0
    while (next < photos.size && slide < CanvasFrame.MAX_SLIDES) {
        val left = photos.drop(next)
        val look = nextLook(left, slidesLeft = CanvasFrame.MAX_SLIDES - slide, previous = steps.lastOrNull()?.look)
        val chosen = left.take(look.photos)
        // Every other spread is turned upside down, so the photos don't climb the same way each time.
        val isFlipped = steps.count { !it.look.fillsSlides } % 2 == 1
        val spots = look.spots(chosen).map { if (isFlipped) it.copy(down = 1 - it.down) else it }
        steps += CarouselStep(look, chosen, slide, spots)
        slide += look.slides
        next += look.photos
    }
    return steps
}

private fun nextLook(
    photos: List<LayoutPhoto>,
    slidesLeft: Int,
    previous: SlideLook?,
): SlideLook {
    val first = photos.first()
    // A panorama further on gets slides of its own.
    val framed = photos.drop(1).takeWhile { !it.isPanorama }.size + 1

    fun fits(look: SlideLook) =
        slidesLeft >= look.slides &&
            (look.photos == 1 || framed >= look.photos) &&
            photos.size - look.photos <= PHOTOS_PER_SLIDE * (slidesLeft - look.slides)

    val nextFour = photos.take(SlideLook.QUAD.photos)
    // Four of the same kind fit together over two slides.
    val canQuad = fits(SlideLook.QUAD) && (nextFour.all { it.isWide } || nextFour.none { it.isWide })
    return when {
        first.isPanorama && previous != SlideLook.ACROSS && fits(SlideLook.ACROSS) -> SlideLook.ACROSS

        !first.isWide && previous?.fillsSlides != true && photos.size != SlideLook.TRIO.photos && fits(SlideLook.FULL) -> SlideLook.FULL

        // Five make a three and a two, instead of a four and one left alone.
        first.isWide && canQuad && framed != SlideLook.QUAD.photos + 1 -> SlideLook.QUAD

        fits(SlideLook.TRIO) -> SlideLook.TRIO

        first.isWide && fits(SlideLook.DUO) -> SlideLook.DUO

        canQuad -> SlideLook.QUAD

        framed == 1 && fits(SlideLook.FRAMED) -> SlideLook.FRAMED

        photos.size >= SlideLook.PAIR.photos -> SlideLook.PAIR

        else -> SlideLook.FRAMED
    }
}

/** Where the photos of a look go. The seam between two slides crosses a photo about a third in, clear of its middle. */
private fun SlideLook.spots(photos: List<LayoutPhoto>): List<PhotoSpot> =
    when (this) {
        SlideLook.ACROSS, SlideLook.FULL -> {
            emptyList()
        }

        SlideLook.FRAMED -> {
            listOf(PhotoSpot(0.5f, down = 0.5f, widthShare = 0.8f, heightShare = 0.72f))
        }

        SlideLook.PAIR -> {
            if (photos.none { it.isWide }) {
                spotsOf(widthShare = 0.42f, heightShare = 0.52f, 0.28f to 0.25f, 0.72f to 0.75f)
            } else {
                spotsOf(widthShare = 0.66f, heightShare = 0.35f, 0.43f to HIGH, 0.57f to LOW)
            }
        }

        SlideLook.DUO -> {
            listOf(
                PhotoSpot(0.66f, down = 0.3f, widthShare = 1.08f, heightShare = 0.72f),
                PhotoSpot(1.58f, down = LOW, widthShare = 0.7f, heightShare = 0.72f),
            )
        }

        SlideLook.TRIO -> {
            spotsOf(widthShare = 0.7f, heightShare = 0.62f, 0.45f to HIGH, 1.14f to LOW, 1.6f to HIGH)
        }

        SlideLook.QUAD -> {
            if (photos.none { it.isWide }) {
                spotsOf(widthShare = 0.5f, heightShare = 0.5f, 0.3f to HIGH, 0.72f to LOW, 1.12f to HIGH, 1.66f to LOW)
            } else {
                spotsOf(widthShare = 0.69f, heightShare = 0.42f, 0.415f to HIGH, 0.79f to LOW, 1.21f to HIGH, 1.585f to LOW)
            }
        }
    }

private fun spotsOf(
    widthShare: Float,
    heightShare: Float,
    vararg places: Pair<Float, Float>,
): List<PhotoSpot> = places.map { (center, down) -> PhotoSpot(center, down, widthShare, heightShare) }

private const val PHOTOS_PER_SLIDE = 2
private const val HIGH = 0.12f
private const val LOW = 0.88f
