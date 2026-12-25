package app.logdate.feature.postcards.ui

import app.logdate.feature.postcards.memories.CanvasMemories
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasSize
import app.logdate.feature.postcards.model.LayoutPhoto
import app.logdate.feature.postcards.model.PhotoArrangement
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.arrangeCarousel
import app.logdate.feature.postcards.model.arrangeOnePerSlide
import app.logdate.feature.postcards.model.arrangePostcard
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import logdate.client.ui.generated.resources.date_formatting_april
import logdate.client.ui.generated.resources.date_formatting_august
import logdate.client.ui.generated.resources.date_formatting_december
import logdate.client.ui.generated.resources.date_formatting_february
import logdate.client.ui.generated.resources.date_formatting_january
import logdate.client.ui.generated.resources.date_formatting_july
import logdate.client.ui.generated.resources.date_formatting_june
import logdate.client.ui.generated.resources.date_formatting_march
import logdate.client.ui.generated.resources.date_formatting_may
import logdate.client.ui.generated.resources.date_formatting_november
import logdate.client.ui.generated.resources.date_formatting_october
import logdate.client.ui.generated.resources.date_formatting_september
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid
import logdate.client.ui.generated.resources.Res as UiRes

/** Gathers photos from memories and lays them out on a canvas. */
class CanvasArranger(
    private val memories: CanvasMemories,
) {
    /** Photos laid out for [start], or null when it begins with nothing. */
    suspend fun begin(start: CanvasStart): PhotoArrangement? =
        when (start) {
            CanvasStart.Blank -> {
                null
            }

            is CanvasStart.Photos -> {
                arrange(memories.photos(start.mediaIds.map(Uuid::parse)), start.format)
            }

            is CanvasStart.Day -> {
                arrange(memories.observeDay(start.day).first().photos, start.format)
            }

            is CanvasStart.Year -> {
                val months = memories.photoOfEachMonth(start.year)
                val photos = memories.withShapes(months.map { it.second })
                arrangeOnePerSlide(photos.mapIndexed { index, photo -> photo.toLayoutPhoto(caption = monthName(months[index].first)) })
            }
        }

    private suspend fun arrange(
        photos: List<MemoryPhoto>,
        format: CanvasFormat,
    ): PhotoArrangement {
        val laidOut = memories.withShapes(photos).map { it.toLayoutPhoto() }
        return when (format) {
            CanvasFormat.CAROUSEL -> arrangeCarousel(laidOut)
            CanvasFormat.POSTCARD -> arrangePostcard(laidOut)
        }
    }

    /** The photos of [document] laid out from scratch, keeping their captions. */
    suspend fun again(document: PostcardDocument): PhotoArrangement {
        val placed = document.elements.filterIsInstance<CanvasElement.Photo>()
        // The order they are read in: along the slides, or down a postcard.
        val photos =
            when (document.frame.format) {
                CanvasFormat.CAROUSEL -> placed.sortedBy { it.transform.x }
                CanvasFormat.POSTCARD -> placed.sortedBy { it.transform.y }
            }
        val shaped =
            memories
                .withShapes(photos.map { MemoryPhoto(it.mediaUri, it.momentRef, it.takenAt, it.caption, altText = it.altText) })
                .map { it.toLayoutPhoto(it.caption) }
        return when (document.frame.format) {
            CanvasFormat.CAROUSEL -> arrangeCarousel(shaped, document.frame.size ?: CanvasSize.PORTRAIT)
            CanvasFormat.POSTCARD -> arrangePostcard(shaped)
        }
    }
}

/** What to tell someone about picked items that are not on the canvas, or null when everything is. */
internal fun CanvasStart.noticeAbout(arrangement: PhotoArrangement): EditorNotice? {
    val picked = (this as? CanvasStart.Photos)?.mediaIds?.size ?: 0
    val notPhotos = picked - arrangement.elements.size - arrangement.leftOut.size
    return when {
        notPhotos > 0 -> EditorNotice.NotPhotos(notPhotos)
        arrangement.leftOut.isNotEmpty() -> EditorNotice.PhotosLeftOut(arrangement.leftOut.size)
        else -> null
    }
}

/** The day every photo was taken on, when it is the same one. */
internal fun PhotoArrangement.onlyDay(): LocalDate? = elements.map { it.takenAt?.dayTaken() }.distinct().singleOrNull()

/** Photos are laid out without the captions written in entries. Private words only go on a canvas when someone puts them there. */
private fun MemoryPhoto.toLayoutPhoto(caption: String = "") = LayoutPhoto(mediaUri, momentRef, takenAt, aspectRatio ?: 1f, caption, altText)

/** The name of [month], counted from 1, in the person's language. */
private suspend fun monthName(month: Int): String =
    getString(
        when (Month(month)) {
            Month.JANUARY -> UiRes.string.date_formatting_january
            Month.FEBRUARY -> UiRes.string.date_formatting_february
            Month.MARCH -> UiRes.string.date_formatting_march
            Month.APRIL -> UiRes.string.date_formatting_april
            Month.MAY -> UiRes.string.date_formatting_may
            Month.JUNE -> UiRes.string.date_formatting_june
            Month.JULY -> UiRes.string.date_formatting_july
            Month.AUGUST -> UiRes.string.date_formatting_august
            Month.SEPTEMBER -> UiRes.string.date_formatting_september
            Month.OCTOBER -> UiRes.string.date_formatting_october
            Month.NOVEMBER -> UiRes.string.date_formatting_november
            Month.DECEMBER -> UiRes.string.date_formatting_december
        },
    )
