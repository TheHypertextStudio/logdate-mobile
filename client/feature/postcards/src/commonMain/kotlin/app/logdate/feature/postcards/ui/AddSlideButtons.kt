package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import app.logdate.feature.postcards.model.CanvasElement
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.feature.postcards.model.withTransform
import app.logdate.ui.common.IconTooltip
import app.logdate.ui.common.buttonRole
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_add_slide_after
import logdate.client.feature.postcards.generated.resources.postcards_add_slide_before
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * A small plus where every slide begins and where the last one ends, which adds a slide there.
 *
 * They sit on the bottom edge of the slides, half under it, where they cover the least of a picture.
 *
 * @param onAdd gets the position the new slide takes
 */
@Composable
internal fun AddSlideButtons(
    document: PostcardDocument,
    painter: CanvasPainter,
    viewport: CanvasViewportState,
    onAdd: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val areas = document.slideAreas(painter.contentArea(document))
    val edges = areas.map { Offset(it.left, it.bottom) } + areas.last().let { Offset(it.left + it.width, it.bottom) }
    Box(modifier.fillMaxSize()) {
        edges.forEachIndexed { index, edge ->
            val name =
                if (index < areas.size) {
                    stringResource(Res.string.postcards_add_slide_before, index + 1)
                } else {
                    stringResource(Res.string.postcards_add_slide_after, areas.size)
                }
            Box(
                Modifier
                    .offset { (viewport.toScreen(edge) - Offset(TouchSize.toPx(), TouchSize.toPx()) / 2f).round() }
                    .size(TouchSize),
                contentAlignment = Alignment.Center,
            ) {
                IconTooltip(name) {
                    Surface(
                        onClick = { onAdd(index) },
                        modifier = Modifier.buttonRole().size(ButtonSize),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = PanelElevation,
                    ) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, name, Modifier.size(IconSize)) }
                    }
                }
            }
        }
    }
}

/**
 * [document] as it is drawn while slides come, go or change places: what sits on them glides to its new slide.
 */
@Composable
internal fun rememberMakingRoom(document: PostcardDocument): PostcardDocument {
    val last = remember { LastDocument(document) }
    val shifts = remember(document) { last.shiftsTo(document) }
    val progress = remember(document) { Animatable(if (shifts.isEmpty()) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(progress) { progress.animateTo(1f, spec) }
    if (shifts.isEmpty() || (!progress.isRunning && progress.value == 1f)) return document
    val left = 1f - progress.value

    fun CanvasElement.onItsWay() = shifts[id]?.let { withTransform(transform.copy(x = transform.x - it * left)) } ?: this
    return document.copy(
        elements = document.elements.map { it.onItsWay() },
        backgroundDrawing = document.backgroundDrawing.map { it.onItsWay() },
    )
}

/** Remembers the document drawn before, to tell which items a change moved to another slide. */
private class LastDocument(
    private var document: PostcardDocument,
) {
    /** How far each item moved, for those that moved by whole slides. Dragging never does that in one step. */
    fun shiftsTo(next: PostcardDocument): Map<Uuid, Float> {
        val before = document
        document = next
        if (before.id != next.id || before.frame.width != next.frame.width) return emptyMap()
        val places = (before.elements + before.backgroundDrawing).associate { it.id to it.transform }
        return (next.elements + next.backgroundDrawing)
            .mapNotNull { element ->
                val from = places[element.id]?.takeIf { it.y == element.transform.y } ?: return@mapNotNull null
                val distance = element.transform.x - from.x
                val slides = distance / next.frame.width
                (element.id to distance).takeIf { slides.roundToInt() != 0 && abs(slides - slides.roundToInt()) < WHOLE_SLIDE }
            }.toMap()
    }
}

private val TouchSize = 48.dp
private val ButtonSize = 28.dp
private val IconSize = 18.dp
private const val WHOLE_SLIDE = 0.001f
