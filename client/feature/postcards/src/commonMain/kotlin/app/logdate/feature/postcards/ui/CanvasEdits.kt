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
