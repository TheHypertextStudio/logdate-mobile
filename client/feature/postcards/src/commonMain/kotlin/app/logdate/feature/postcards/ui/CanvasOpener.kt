package app.logdate.feature.postcards.ui

import app.logdate.client.repository.postcards.PostcardRepository
import app.logdate.feature.postcards.memories.readDocument
import app.logdate.feature.postcards.model.CanvasBackground
import app.logdate.feature.postcards.model.CanvasFrame
import app.logdate.feature.postcards.model.PostcardDocument
import io.github.aakira.napier.Napier
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * What an editor starts with.
 *
 * @param document null when what was saved can't be read
 */
internal class OpenedCanvas(
    val document: PostcardDocument?,
    val isSaved: Boolean = false,
    val notice: EditorNotice? = null,
)

/** Finds the canvas saved for [target], or lays out a new one. */
internal class CanvasOpener(
    private val target: PostcardEditorTarget,
    private val postcardRepository: PostcardRepository,
    private val arranger: CanvasArranger,
) {
    /** An empty canvas for the target, shaped like what it is about to become. */
    fun newDocument(): PostcardDocument {
        val now = Clock.System.now()
        return PostcardDocument(
            id = target.postcardId ?: Uuid.random(),
            title = "",
            createdAt = now,
            modifiedAt = now,
            sourceMomentRef = target.sourceMomentRef,
            day = (target.start as? CanvasStart.Day)?.day,
            year = (target.start as? CanvasStart.Year)?.year,
            frame = if (target.start.isCarousel) CanvasFrame.carousel() else CanvasFrame(),
            background = CanvasBackground.SolidColor(CanvasPalette.paper.first()),
        )
    }

    /** Reads the saved canvas, or puts the target's photos on [blank]. */
    suspend fun open(blank: PostcardDocument): OpenedCanvas {
        val stored = target.postcardId?.let { postcardRepository.getPostcard(it) }
        if (stored != null) return stored.readDocument().let { OpenedCanvas(it, isSaved = it != null) }
        val arrangement =
            try {
                arranger.begin(target.start)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Could not lay out photos on a new canvas", e)
                null
            } ?: return OpenedCanvas(blank)
        val document =
            blank.copy(
                frame = arrangement.frame,
                elements = arrangement.elements,
                day = blank.day ?: arrangement.onlyDay(),
            )
        return OpenedCanvas(document, notice = target.start.noticeAbout(arrangement))
    }
}
