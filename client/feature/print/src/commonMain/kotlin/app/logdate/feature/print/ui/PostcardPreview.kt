@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cached
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp
import app.logdate.ui.adaptive.HingeAwareOverlay
import app.logdate.ui.media.ImmersivePreview
import app.logdate.ui.motion.rememberDeviceParallax
import app.logdate.ui.platform.rememberLogDateHaptics
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_turn_over
import org.jetbrains.compose.resources.stringResource
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The card by itself, to pick up and turn.
 *
 * Dragging sideways turns it around its middle, and letting go lays it on the nearer side. Pinching brings it
 * closer. A light tick marks each time it passes its edge.
 *
 * @param startsOnBack which side is up at first, so it matches the screen it was opened from
 */
@Composable
internal fun PostcardPreview(
    card: CardOnStage,
    startsOnBack: Boolean,
    onClose: () -> Unit,
) {
    val turn = remember { Animatable(if (startsOnBack) 1f else 0f) }
    val zoom = remember { Animatable(1f) }
    val pan = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val scope = rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val haptics = rememberLogDateHaptics()
    val tilt = rememberDeviceParallax()

    fun turnBy(sides: Int) = scope.launch { turn.animateTo(turn.targetValue.roundToInt() + sides.toFloat(), settle) }
    LaunchedEffect(turn, haptics) {
        snapshotFlow { floor(turn.value + 0.5f) }.distinctUntilChanged().drop(1).collect { haptics.detentTick() }
    }

    ImmersivePreview(
        onClose = onClose,
        onKey = { event ->
            when (event.key) {
                Key.DirectionLeft -> turnBy(-1).let { true }
                Key.DirectionRight, Key.Spacebar -> turnBy(1).let { true }
                else -> false
            }
        },
        overlay = {
            HingeAwareOverlay(Modifier.windowInsetsPadding(WindowInsets.safeDrawing), Alignment.BottomCenter) {
                TonalAction(
                    stringResource(Res.string.print_turn_over),
                    onClick = { turnBy(1) },
                    icon = Icons.Outlined.Cached,
                    modifier = Modifier.padding(bottom = Spacing.xl),
                )
            }
        },
    ) { controls ->
        val pinch =
            rememberTransformableState { _, zoomChange, panChange, _ ->
                controls.keepVisible()
                scope.launch {
                    zoom.snapTo((zoom.value * zoomChange).coerceIn(1f, MAX_ZOOM))
                    pan.snapTo(if (zoom.value > 1f) pan.value + panChange else Offset.Zero)
                }
            }
        HingeAwareOverlay(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val turnWidth = constraints.maxWidth * TURN_SHARE
                Box(
                    Modifier
                        .fillMaxSize()
                        .draggable(
                            state =
                                rememberDraggableState { by ->
                                    controls.keepVisible()
                                    scope.launch { turn.snapTo(turn.value + by / turnWidth) }
                                },
                            orientation = Orientation.Horizontal,
                            onDragStopped = { speed ->
                                val rest = turn.value + (speed / turnWidth * COAST_SECONDS).coerceIn(-1f, 1f)
                                turn.animateTo(rest.roundToInt().toFloat(), settle, speed / turnWidth)
                            },
                        ).transformable(pinch, canPan = { zoom.value > 1f }),
                    contentAlignment = Alignment.Center,
                ) {
                    TurningCard(
                        turn = { turn.value },
                        frontRatio = card.frontRatio,
                        backRatio = card.backRatio,
                        tilt = { tilt.value },
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = Spacing.lg, vertical = PreviewMargin)
                                .graphicsLayer {
                                    scaleX = zoom.value
                                    scaleY = zoom.value
                                    translationX = pan.value.x
                                    translationY = pan.value.y
                                },
                        front = { CardFront(card.draft, card.photo, card.painter, it, card.photoDescription) },
                        back = { CardBack(card.draft, card.addressLines, card.painter, it) },
                    )
                }
            }
        }
    }
}

private val PreviewMargin = 80.dp
private const val MAX_ZOOM = 3f

/** How much of the width a finger crosses to turn the card over. */
private const val TURN_SHARE = 0.7f

/** How long the card keeps going after a flick, before it settles on a side. */
private const val COAST_SECONDS = 0.15f
