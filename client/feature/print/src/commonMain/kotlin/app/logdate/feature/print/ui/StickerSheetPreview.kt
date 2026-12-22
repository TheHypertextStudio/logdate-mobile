@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.logdate.feature.print.product.PrintProducts
import app.logdate.feature.print.stickers.CutSticker
import app.logdate.feature.print.stickers.StickerSheetDraft
import app.logdate.ui.adaptive.HingeAwareOverlay
import app.logdate.ui.media.ImmersivePreview
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.rememberDeviceParallax
import app.logdate.ui.theme.PrintedColors
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/**
 * The sheets by themselves, to tilt and to peel stickers off.
 *
 * Dragging the paper sideways tilts it, and it settles flat again. Dragging a sticker peels it. Pinching brings
 * the sheet closer.
 */
@Composable
internal fun StickerSheetPreview(
    draft: StickerSheetDraft,
    cuts: Map<Uuid, CutSticker>,
    startPage: Int,
    onClose: () -> Unit,
) {
    val count = draft.sheets.size.coerceAtLeast(1)
    var page by rememberSaveable { mutableIntStateOf(startPage.coerceIn(0, count - 1)) }

    fun go(by: Int) = (page + by in 0 until count).also { if (it) page += by }
    ImmersivePreview(
        onClose = onClose,
        onKey = { event ->
            when (event.key) {
                Key.DirectionLeft -> go(-1)
                Key.DirectionRight, Key.Spacebar -> go(1)
                else -> false
            }
        },
        overlay = {
            HingeAwareOverlay(Modifier.windowInsetsPadding(WindowInsets.safeDrawing), Alignment.BottomCenter) {
                Presence(visible = count > 1) {
                    Surface(
                        Modifier.padding(bottom = Spacing.xl),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) { SheetFlipper(page, count, perView = 1, onPage = { page = it }) }
                }
            }
        },
    ) { controls ->
        HingeAwareOverlay(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            ContentSwap(page, Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { shown ->
                HeldSheet(draft, shown, cuts, onTouch = controls::keepVisible)
            }
        }
    }
}

@Composable
private fun HeldSheet(
    draft: StickerSheetDraft,
    page: Int,
    cuts: Map<Uuid, CutSticker>,
    onTouch: () -> Unit,
) {
    val lean = remember { Animatable(0f) }
    val zoom = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val tilt = rememberDeviceParallax()
    val pinch =
        rememberTransformableState { _, zoomChange, _, _ ->
            onTouch()
            scope.launch { zoom.snapTo((zoom.value * zoomChange).coerceIn(1f, MAX_ZOOM)) }
        }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val width = constraints.maxWidth.toFloat()
        val height = minOf(maxHeight - PreviewMargin * 2, (maxWidth - Spacing.lg * 2) / SheetRatio)
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    state =
                        rememberDraggableState { by ->
                            onTouch()
                            scope.launch { lean.snapTo((lean.value + by / width).coerceIn(-1f, 1f)) }
                        },
                    orientation = Orientation.Horizontal,
                    onDragStopped = { lean.animateTo(0f, settle) },
                ).transformable(pinch),
            contentAlignment = Alignment.Center,
        ) {
            val inch = height / PrintProducts.stickerSheets(1).trim.height
            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = zoom.value
                        scaleY = zoom.value
                        rotationY = lean.value * MOST_LEAN_DEGREES + tilt.value.x * TILT_DEGREES
                        rotationX = -tilt.value.y * TILT_DEGREES
                        cameraDistance = CAMERA_DISTANCE
                    }.size(height * SheetRatio, height)
                    .floating()
                    .background(PrintedColors.paper, RoundedCornerShape(3.dp)),
                contentAlignment = AbsoluteAlignment.TopLeft,
            ) {
                // The one being peeled has to pass over the others.
                var onTop by remember { mutableStateOf<Int?>(null) }
                draft.sheets.getOrNull(page).orEmpty().forEach { placed ->
                    key(placed.item.id) {
                        val sticker = draft.sticker(placed.item)
                        Presence(value = cuts[sticker.id], modifier = Modifier.zIndex(if (onTop == placed.item.id) 1f else 0f)) { cut ->
                            PeelingSticker(
                                cut = cut,
                                name = sticker.name,
                                onTouch = {
                                    onTop = placed.item.id
                                    onTouch()
                                },
                                modifier =
                                    Modifier
                                        .absoluteOffset(inch * placed.area.left, inch * placed.area.top)
                                        .size(inch * placed.area.width, inch * placed.area.height),
                            )
                        }
                    }
                }
            }
        }
    }
}

private val PreviewMargin = 80.dp
private const val MAX_ZOOM = 3f
private const val MOST_LEAN_DEGREES = 40f
private const val TILT_DEGREES = 5f
private const val CAMERA_DISTANCE = 14f
