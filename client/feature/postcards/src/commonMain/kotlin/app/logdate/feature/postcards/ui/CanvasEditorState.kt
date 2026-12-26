package app.logdate.feature.postcards.ui

import app.logdate.feature.postcards.memories.DayMaterial
import app.logdate.feature.postcards.memories.MemoryPhoto
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.CanvasFormat
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.CanvasGuide
import app.logdate.feature.postcards.model.ElementSize
import app.logdate.feature.postcards.model.InkTool
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.ShapeKind
import app.logdate.feature.postcards.model.StrokeSize
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What a touch on the canvas does. */
enum class CanvasTool {
    SELECT,
    INK,
    SHAPE,
}

/** Where drawing goes. */
enum class DrawingLayer {
    /** Over everything, as an item that can be moved like any other. */
    FRONT,

    /** On the background itself, under everything. */
    BACKGROUND,
}

/** What an empty canvas starts with. */
@Serializable
sealed interface CanvasStart {
    /** Whether this becomes a carousel, so its slides can show before their photos are known. */
    val isCarousel: Boolean
        get() =
            when (this) {
                Blank -> false
                is Photos -> format == CanvasFormat.CAROUSEL
                is Day -> format == CanvasFormat.CAROUSEL
                is Year -> true
            }

    /** Nothing. */
    @Serializable
    data object Blank : CanvasStart

    /** The photos behind [mediaIds], laid out in that order. */
    @Serializable
    data class Photos(
        val mediaIds: List<String>,
        val format: CanvasFormat = CanvasFormat.CAROUSEL,
    ) : CanvasStart

    /** The photos of one day. */
    @Serializable
    data class Day(
        val day: LocalDate,
        val format: CanvasFormat = CanvasFormat.CAROUSEL,
    ) : CanvasStart

    /** One photo for each month of [year]. */
    @Serializable
    data class Year(
        val year: Int,
    ) : CanvasStart
}

/**
 * What the editor opens: the canvas saved as [postcardId], or a new one that begins with [start].
 *
 * A new canvas is saved under [postcardId] when that is set, so reopening the same target after the app
 * was stopped finds the work instead of starting over.
 */
data class PostcardEditorTarget(
    val postcardId: Uuid? = null,
    val start: CanvasStart = CanvasStart.Blank,
    val sourceMomentRef: Uuid? = null,
)

data class StickerShelfItem(
    val id: Uuid,
    val imageUri: String,
    val label: String?,
)

/** Words being written in the text editor. */
sealed interface TextEditing {
    data object New : TextEditing

    data class Existing(
        val elementId: Uuid,
    ) : TextEditing

    data class Caption(
        val photoId: Uuid,
    ) : TextEditing
}

/** Whether the canvas can be worked on yet. */
sealed interface CanvasLoad {
    /** Reading a saved canvas or laying out its photos. */
    data object Preparing : CanvasLoad

    data object Ready : CanvasLoad

    /** The saved canvas can't be read. It stays stored as it was, and nothing is written over it. */
    data object Unreadable : CanvasLoad
}

/** Something to tell the person once. */
sealed interface EditorNotice {
    data object SaveFailed : EditorNotice

    data class PhotosLeftOut(
        val count: Int,
    ) : EditorNotice

    /** [count] picked items are not photos LogDate can put on a canvas, such as videos. */
    data class NotPhotos(
        val count: Int,
    ) : EditorNotice
}

data class CanvasEditorState(
    val document: PostcardDocument,
    /** How many times [document] changed in one step, such as by Undo. The canvas glides to those changes. */
    val steps: Int = 0,
    val load: CanvasLoad = CanvasLoad.Ready,
    val selectedElementId: Uuid? = null,
    val activeTool: CanvasTool = CanvasTool.SELECT,
    val inkTool: InkTool = InkTool.PEN,
    val shapeKind: ShapeKind = ShapeKind.RECTANGLE,
    val strokeColor: String = CanvasPalette.DARK_INK,
    val strokeSize: StrokeSize = StrokeSize.THIN,
    val drawingLayer: DrawingLayer = DrawingLayer.FRONT,
    /** The help with laying things out that is turned on. */
    val guides: Set<CanvasGuide> = CanvasGuide.default,
    /** The slide being worked on. */
    val slide: Int = 0,
    val textEditing: TextEditing? = null,
    val day: DayMaterial? = null,
    val allPhotos: List<MemoryPhoto> = emptyList(),
    val shelfStickers: List<StickerShelfItem> = emptyList(),
    val stickerUriMap: Map<Uuid, String> = emptyMap(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isSaved: Boolean = false,
    val notice: EditorNotice? = null,
) {
    val selectedElement: CanvasElement? get() = document.elements.find { it.id == selectedElementId }

    /** Whether the canvas can be worked on. */
    val isReady: Boolean get() = load == CanvasLoad.Ready

    /** Whether to offer new slides on the canvas itself. They stay out of the way of drawing and of a selected item. */
    val canAddSlides: Boolean
        get() =
            isReady && document.frame.format == CanvasFormat.CAROUSEL && document.frame.slideCount < CanvasFrame.MAX_SLIDES &&
                drawingTool == null && selectedElement == null

    val isDrawingOnBackground: Boolean get() = drawingTool != null && drawingLayer == DrawingLayer.BACKGROUND

    /** What dragging draws, or null when dragging arranges things instead. */
    val drawingTool: DrawingTool?
        get() =
            when (activeTool) {
                CanvasTool.INK -> if (inkTool == InkTool.ERASER) DrawingTool.Eraser else DrawingTool.Stroke(inkTool)
                CanvasTool.SHAPE -> DrawingTool.Shape(shapeKind)
                else -> null
            }

    /** This state with [document] on screen, dropping a selection or slide that is no longer in it. */
    fun withDocument(document: PostcardDocument): CanvasEditorState =
        copy(
            document = document,
            selectedElementId = selectedElementId?.takeIf { id -> document.elements.any { it.id == id } },
            slide = slide.coerceIn(0, document.frame.imageCount - 1),
        )
}

/** Measures an element before its transform. The editor's [CanvasPainter] provides it. */
typealias ElementMeasure = (CanvasElement) -> ElementSize

internal fun Instant.dayTaken(): LocalDate = toLocalDateTime(TimeZone.currentSystemDefault()).date

internal fun CanvasEditorState.dayInView(): LocalDate? {
    val photos = document.elements.filterIsInstance<CanvasElement.Photo>()
    val onSlide = photos.filter { document.frame.slideAt(it.transform.x + it.width / 2) == slide }
    return ((selectedElement as? CanvasElement.Photo) ?: onSlide.firstOrNull { it.takenAt != null })?.takenAt?.dayTaken()
        ?: document.day
        ?: photos.firstNotNullOfOrNull { it.takenAt }?.dayTaken()
}
