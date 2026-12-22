@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cached
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.card.BackLayout
import app.logdate.feature.print.card.PhotoPlacement
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.card.PostcardPainter
import app.logdate.feature.print.card.aspectRatio
import app.logdate.ui.motion.StaticBranch
import app.logdate.ui.motion.StaticBranchReason
import app.logdate.ui.motion.rememberDeviceParallax
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_move_down
import logdate.client.feature.print.generated.resources.print_move_left
import logdate.client.feature.print.generated.resources.print_move_right
import logdate.client.feature.print.generated.resources.print_move_up
import logdate.client.feature.print.generated.resources.print_turn_over
import logdate.client.feature.print.generated.resources.print_zoom_in
import logdate.client.feature.print.generated.resources.print_zoom_out
import org.jetbrains.compose.resources.stringResource

/**
 * A card and what is needed to draw it.
 *
 * @property photo The picture on the front, or null until it has loaded.
 * @property addressLines The name and address the printer puts on the back.
 */
internal class CardOnStage(
    val draft: PostcardDraft,
    val photo: Painter?,
    val painter: PostcardPainter,
    val addressLines: List<String>,
    val photoDescription: String = "",
) {
    val frontRatio: Float get() = draft.frontLayout(photo).trim.ratio
    val backRatio: Float get() = BackLayout.of().trim.ratio
}

/**
 * The card being made or looked at: one side with a button to turn it over, or both sides where there is room.
 *
 * @param isBackFirst which side is up when only one shows. Changing it turns the card.
 * @param isCelebrated whether the card shrinks onto a large, slowly turning shape, once it is ordered
 * @param onPlace moves the picture on the front while it is dragged or pinched. Null when it stays put.
 */
@Composable
internal fun PostcardStage(
    card: CardOnStage,
    room: StageRoom,
    modifier: Modifier = Modifier,
    isBackFirst: Boolean = false,
    isCelebrated: Boolean = false,
    onPlace: ((change: (PhotoPlacement) -> PhotoPlacement) -> Unit)? = null,
) {
    var isBackUp by rememberSaveable(isBackFirst, isCelebrated) { mutableStateOf(isBackFirst && !isCelebrated) }
    val turn by animateFloatAsState(if (isBackUp) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "Card turn")
    val shrink by animateFloatAsState(if (isCelebrated) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "Card on shape")
    val tilt = rememberDeviceParallax()
    val front: @Composable (
        Modifier,
    ) -> Unit = { CardFront(card.draft, card.photo, card.painter, it.placing(card, onPlace), card.photoDescription) }
    val back: @Composable (Modifier) -> Unit = { CardBack(card.draft, card.addressLines, card.painter, it) }

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        CelebrationShape({ shrink }, isTurning = isCelebrated, Modifier.size(minOf(maxWidth, maxHeight, ShapeMaxSize)))
        val shrunk =
            Modifier.graphicsLayer {
                scaleX = 1f - shrink * SHRINK
                scaleY = 1f - shrink * SHRINK
            }
        @StaticBranch(StaticBranchReason.LayoutStructure)
        if (room == StageRoom.One) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                TurningCard({ turn }, card.frontRatio, card.backRatio, shrunk.weight(1f).fillMaxWidth(), { tilt.value }, front, back)
                TurnOver(isShown = !isCelebrated) { isBackUp = !isBackUp }
            }
        } else {
            BothSides(card, isInRow = room == StageRoom.Beside, maxWidth, maxHeight, shrunk, { tilt.value }, front, back)
        }
    }
}

/** Keeps its place while hidden, so the card doesn't move when it is ordered. */
@Composable
private fun TurnOver(
    isShown: Boolean,
    onClick: () -> Unit,
) {
    val alpha by animateFloatAsState(if (isShown) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "Turn over")
    QuietAction(
        label = stringResource(Res.string.print_turn_over),
        onClick = onClick,
        enabled = isShown,
        icon = Icons.Outlined.Cached,
        modifier = Modifier.padding(top = Spacing.xs).graphicsLayer { this.alpha = alpha },
    )
}

@Composable
private fun BothSides(
    card: CardOnStage,
    isInRow: Boolean,
    maxWidth: Dp,
    maxHeight: Dp,
    modifier: Modifier,
    tilt: () -> Offset,
    front: @Composable (Modifier) -> Unit,
    back: @Composable (Modifier) -> Unit,
) {
    // Both sides are drawn at one scale, so an upright front is as tall as its back is wide.
    val isUpright = card.frontRatio < 1f
    val short = 1f / card.backRatio
    val frontWidth = if (isUpright) short else 1f
    val frontHeight = if (isUpright) 1f else short
    val across = if (isInRow) frontWidth + 1f else 1f
    val down = if (isInRow) maxOf(frontHeight, short) else frontHeight + short
    val gap = Spacing.xl
    val unit =
        minOf(
            (maxWidth - if (isInRow) gap else 0.dp) / across,
            (maxHeight - if (isInRow) 0.dp else gap) / down,
            CardMaxWidth,
        )

    fun Modifier.leaning() =
        graphicsLayer {
            val lean = tilt()
            rotationY = lean.x * LEAN_DEGREES
            rotationX = -lean.y * LEAN_DEGREES
        }
    Box(modifier.size(unit * across + if (isInRow) gap else 0.dp, unit * down + if (isInRow) 0.dp else gap)) {
        val frontAt = if (isInRow) Alignment.CenterStart else Alignment.TopCenter
        val backAt = if (isInRow) Alignment.CenterEnd else Alignment.BottomCenter
        front(
            Modifier
                .align(frontAt)
                .leaning()
                .width(unit * frontWidth)
                .height(unit * frontHeight)
                .floating(),
        )
        back(
            Modifier
                .align(backAt)
                .leaning()
                .width(unit)
                .height(unit * short)
                .floating(),
        )
    }
}

/** The one big moment: a shape in the picture's own color that grows behind an ordered card and turns slowly. */
@Composable
private fun CelebrationShape(
    size: () -> Float,
    isTurning: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val angle = remember { Animatable(0f) }
    LaunchedEffect(isTurning, reduceMotion) {
        if (isTurning && !reduceMotion) angle.animateTo(FULL_TURN, infiniteRepeatable(tween(TURN_MILLIS, easing = LinearEasing)))
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = size()
                scaleY = size()
                rotationZ = angle.value
            }.background(MaterialTheme.colorScheme.primary, MaterialShapes.Cookie9Sided.toShape()),
    )
}

/** Moves and enlarges the picture under a finger, with the same as actions for a screen reader or a switch. */
@Composable
private fun Modifier.placing(
    card: CardOnStage,
    onPlace: ((change: (PhotoPlacement) -> PhotoPlacement) -> Unit)?,
): Modifier {
    val photo = card.photo ?: return this
    val place by rememberUpdatedState(onPlace)
    val layout = card.draft.frontLayout(photo)

    fun move(
        dx: Float,
        dy: Float,
        zoom: Float = 1f,
    ) = place?.invoke { it.moved(dx, dy, zoom, layout.photo, photo.aspectRatio) }

    fun nudge(
        dx: Float,
        dy: Float,
        zoom: Float = 1f,
    ): Boolean = move(dx, dy, zoom) != null
    val actions =
        listOf(
            CustomAccessibilityAction(stringResource(Res.string.print_move_left)) { nudge(-NUDGE_INCHES, 0f) },
            CustomAccessibilityAction(stringResource(Res.string.print_move_right)) { nudge(NUDGE_INCHES, 0f) },
            CustomAccessibilityAction(stringResource(Res.string.print_move_up)) { nudge(0f, -NUDGE_INCHES) },
            CustomAccessibilityAction(stringResource(Res.string.print_move_down)) { nudge(0f, NUDGE_INCHES) },
            CustomAccessibilityAction(stringResource(Res.string.print_zoom_in)) { nudge(0f, 0f, ZOOM_STEP) },
            CustomAccessibilityAction(stringResource(Res.string.print_zoom_out)) { nudge(0f, 0f, 1 / ZOOM_STEP) },
        )
    if (onPlace == null) return this
    return semantics { customActions = actions }
        .pointerInput(layout, photo) {
            detectTransformGestures { _, pan, zoom, _ ->
                val inches = layout.trim.width / size.width
                move(pan.x * inches, pan.y * inches, zoom)
            }
        }
}

private val CardMaxWidth = 600.dp
private val ShapeMaxSize = 560.dp
private const val SHRINK = 0.34f
private const val LEAN_DEGREES = 4f
private const val FULL_TURN = 360f
private const val TURN_MILLIS = 48_000
private const val NUDGE_INCHES = 0.25f
private const val ZOOM_STEP = 1.15f
