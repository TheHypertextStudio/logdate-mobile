@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.BookPainter
import app.logdate.ui.adaptive.HingeAwareOverlay
import app.logdate.ui.media.ImmersivePreview
import app.logdate.ui.motion.rememberDeviceParallax
import app.logdate.ui.platform.rememberLogDateHaptics
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_book_closed
import logdate.client.feature.print.generated.resources.print_next_pages
import logdate.client.feature.print.generated.resources.print_previous_pages
import org.jetbrains.compose.resources.stringResource
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The book by itself, to open and leaf through.
 *
 * A leaf follows the finger across, and falls to the nearer side when it is let go. Pinching brings the book closer.
 * A light tick marks each leaf that stands on its edge.
 *
 * @param startPosition where it is open at first, as [PrintedBook] counts
 */
@Composable
internal fun BookPreview(
    book: BookDraft,
    painter: BookPainter,
    startPosition: Int,
    onClose: () -> Unit,
) {
    val last = book.spreads.size
    var rest by rememberSaveable { mutableIntStateOf(startPosition.coerceIn(0, last)) }
    val position = remember { Animatable(rest.toFloat()) }
    val scope = rememberCoroutineScope()
    val haptics = rememberLogDateHaptics()
    val here by remember { derivedStateOf { position.value.roundToInt() } }
    val stage = BookOnStage(book, painter, rememberBookPhotos(book.photosNear(here)))

    fun turn(by: Int): Boolean {
        val target = (rest + by).coerceIn(0, last)
        if (target == rest) return false
        rest = target
        scope.launch { position.animateTo(target.toFloat(), PageTurn) }
        return true
    }
    LaunchedEffect(position, haptics) {
        snapshotFlow { floor(position.value + 0.5f) }.distinctUntilChanged().drop(1).collect { haptics.detentTick() }
    }
    ImmersivePreview(
        onClose = onClose,
        onKey = { event ->
            when (event.key) {
                Key.DirectionLeft -> turn(-1)
                Key.DirectionRight, Key.Spacebar -> turn(1)
                else -> false
            }
        },
        overlay = {
            HingeAwareOverlay(Modifier.windowInsetsPadding(WindowInsets.safeDrawing), Alignment.BottomCenter) {
                Row(Modifier.padding(bottom = Spacing.xl), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    TurnButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(Res.string.print_previous_pages), rest > 0) {
                        turn(-1)
                    }
                    TurnButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(Res.string.print_next_pages), rest < last) {
                        turn(1)
                    }
                }
            }
        },
    ) { controls ->
        HeldBook(
            stage,
            position,
            onTouch = controls::keepVisible,
            onRest = { rest = it },
            startsAt = { rest },
        )
    }
}

@Composable
private fun TurnButton(
    icon: ImageVector,
    label: String,
    isEnabled: Boolean,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = isEnabled,
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.padding(Spacing.xs),
    ) {
        Icon(icon, label)
    }
}

/**
 * @param startsAt where the book lay before a drag began
 * @param onRest called with where it will lie once it is let go
 */
@Composable
private fun HeldBook(
    stage: BookOnStage,
    position: Animatable<Float, *>,
    onTouch: () -> Unit,
    onRest: (Int) -> Unit,
    startsAt: () -> Int,
) {
    val zoom = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val tilt = rememberDeviceParallax()
    val last = stage.lastPosition
    val pinch =
        rememberTransformableState { _, zoomChange, _, _ ->
            onTouch()
            scope.launch { zoom.snapTo((zoom.value * zoomChange).coerceIn(1f, MAX_ZOOM)) }
        }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val high = maxHeight - PreviewMargin * 2
        val closedSize = minOf(high, maxWidth - Spacing.xl * 2, BookMaxPageSize)
        val openSize = minOf(high, (maxWidth - Spacing.md * 2) / 2, BookMaxPageSize)
        // Drawn at its open size and scaled, so opening it doesn't lay out every frame.
        val closedScale = closedSize / openSize
        val across = with(LocalDensity.current) { openSize.toPx() } * DRAG_SHARE
        val description = stringResource(Res.string.print_book_closed, stage.book.title)
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    state =
                        rememberDraggableState { by ->
                            onTouch()
                            // One drag turns one leaf, like a hand does.
                            val from = startsAt()
                            val range = (from - 1f).coerceAtLeast(0f)..(from + 1f).coerceAtMost(last.toFloat())
                            scope.launch { position.snapTo((position.value - by / across).coerceIn(range)) }
                        },
                    orientation = Orientation.Horizontal,
                    onDragStopped = { speed ->
                        val target =
                            (
                                position.value -
                                    (speed / across * COAST_SECONDS).coerceIn(
                                        -0.5f,
                                        0.5f,
                                    )
                            ).roundToInt().coerceIn(0, last)
                        onRest(target)
                        position.animateTo(target.toFloat(), PageTurn)
                    },
                ).transformable(pinch, canPan = { false })
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            PrintedBook(
                stage,
                { position.value },
                openSize,
                Modifier.graphicsLayer {
                    val open = position.value.coerceIn(0f, 1f)
                    val scale = zoom.value * (closedScale + (1 - closedScale) * open)
                    scaleX = scale
                    scaleY = scale
                    rotationX = -tilt.value.y * TILT_DEGREES
                    rotationY = tilt.value.x * TILT_DEGREES
                    cameraDistance = CAMERA_DISTANCE
                },
            )
        }
    }
}

private val PreviewMargin = 80.dp
private const val MAX_ZOOM = 3f
private const val TILT_DEGREES = 5f
private const val CAMERA_DISTANCE = 14f

/** How much of a page's width, on both sides of the spine, a finger crosses to turn a leaf. */
private const val DRAG_SHARE = 1.7f

/** How long a leaf keeps going after a flick, before it falls to one side. */
private const val COAST_SECONDS = 0.2f
