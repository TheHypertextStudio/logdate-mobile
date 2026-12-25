package app.logdate.feature.postcards.ui

import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.ElementTransform
import app.logdate.feature.postcards.model.PhotoPaper
import app.logdate.feature.postcards.model.PostcardDocument
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

internal fun PostcardDocument.changePhoto(
    id: Uuid,
    transform: (CanvasElement.Photo) -> CanvasElement.Photo,
): PostcardDocument = copy(elements = elements.map { if (it.id == id && it is CanvasElement.Photo) transform(it) else it })

internal fun CanvasElement.withZIndex(zIndex: Int): CanvasElement =
    when (this) {
        is CanvasElement.Photo -> copy(zIndex = zIndex)
        is CanvasElement.Text -> copy(zIndex = zIndex)
        is CanvasElement.Ink -> copy(zIndex = zIndex)
        is CanvasElement.Shape -> copy(zIndex = zIndex)
        is CanvasElement.Sticker -> copy(zIndex = zIndex)
    }

/** This photo with another picture in it. Its place, size and presentation stay. */
internal fun CanvasElement.Photo.showing(photo: MemoryPhoto): CanvasElement.Photo =
    copy(mediaUri = photo.mediaUri, momentRef = photo.momentRef, altText = photo.altText, takenAt = photo.takenAt)

/** Whether this was drawn by hand, so the eraser can take it away. */
internal val CanvasElement.isDrawn: Boolean get() = this is CanvasElement.Ink || this is CanvasElement.Shape

internal fun PostcardDocument.changeText(
    id: Uuid,
    transform: (CanvasElement.Text) -> CanvasElement.Text,
): PostcardDocument = copy(elements = elements.map { if (it.id == id && it is CanvasElement.Text) transform(it) else it })

/** Draws the element [id] over everything else. */
internal fun PostcardDocument.withOnTop(id: Uuid): PostcardDocument {
    val (top, rest) = elements.sortedBy { it.zIndex }.partition { it.id == id }
    return copy(elements = (rest + top).mapIndexed { index, element -> element.withZIndex(index) })
}

/** This photo framed and centered on a point of the canvas, with its longer side [edge] long. */
internal fun MemoryPhoto.toElement(
    ratio: Float,
    edge: Float,
    centerX: Float,
    centerY: Float,
    zIndex: Int,
): CanvasElement.Photo {
    val width = if (ratio >= 1f) edge else edge * ratio
    val height = width / ratio
    val paper = PhotoPaper.around(width)
    val left = centerX - width / 2 - paper.border
    val top = centerY - (height + paper.border + paper.caption) / 2
    return CanvasElement.Photo(
        id = Uuid.random(),
        momentRef = momentRef,
        mediaUri = mediaUri,
        width = width,
        height = height,
        altText = altText,
        takenAt = takenAt,
        transform = ElementTransform(x = left, y = top),
        zIndex = zIndex,
    )
}

/** The place over everything else. */
internal val PostcardDocument.nextZIndex: Int get() = (elements.maxOfOrNull { it.zIndex } ?: -1) + 1

/** New words centered on a spot. */
internal fun wordsElement(
    content: String,
    fontFamily: String,
    color: String,
    fontSize: Float,
    centerX: Float,
    centerY: Float,
    zIndex: Int,
) = CanvasElement.Text(
    id = Uuid.random(),
    content = content,
    fontFamily = fontFamily,
    color = color,
    fontSize = fontSize,
    transform = ElementTransform(x = centerX - CanvasElement.Text.DEFAULT_WIDTH / 2, y = centerY - fontSize),
    zIndex = zIndex,
)

/** A new sticker centered on a spot. */
internal fun stickerElement(
    stickerRef: Uuid,
    centerX: Float,
    centerY: Float,
    zIndex: Int,
) = CanvasElement.Sticker(
    id = Uuid.random(),
    stickerRef = stickerRef,
    transform = ElementTransform(x = centerX - STICKER_SIZE / 2, y = centerY - STICKER_SIZE / 2),
    zIndex = zIndex,
)

internal const val DEFAULT_TEXT_SIZE = 28f

/** How much of a slide's width a newly added photo takes. */
internal const val NEW_PHOTO_SHARE = 0.6f

/** How small and how large an item can be made. */
internal val ELEMENT_SCALE = 0.1f..10f
