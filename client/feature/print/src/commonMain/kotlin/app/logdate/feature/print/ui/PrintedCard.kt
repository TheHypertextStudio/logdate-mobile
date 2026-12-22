@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.print.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.logdate.feature.print.card.BackLayout
import app.logdate.feature.print.card.FrontLayout
import app.logdate.feature.print.card.PostcardDraft
import app.logdate.feature.print.card.PostcardPainter
import app.logdate.feature.print.card.PrinterMarks
import app.logdate.feature.print.card.aspectRatio
import app.logdate.feature.print.product.PrintArea
import app.logdate.ui.platform.rememberSystemReduceMotion
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_back_empty
import logdate.client.feature.print.generated.resources.print_back_of_card
import logdate.client.feature.print.generated.resources.print_front_of_card
import logdate.client.feature.print.generated.resources.print_front_showing
import logdate.client.feature.print.generated.resources.print_postage
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos

/** Where things go on the front of this card, which stands upright when its picture does. */
internal fun PostcardDraft.frontLayout(photo: Painter?): FrontLayout =
    FrontLayout.of(style, caption.isNotBlank() && !isFinished, isUpright = (photo?.aspectRatio ?: 1f) < 1f)

internal val PrintArea.ratio: Float get() = width / height

/** The front of a card as it looks after cutting. */
@Composable
internal fun CardFront(
    draft: PostcardDraft,
    photo: Painter?,
    painter: PostcardPainter,
    modifier: Modifier = Modifier,
    photoDescription: String = "",
) {
    val layout = remember(draft.style, draft.caption, draft.isFinished, photo) { draft.frontLayout(photo) }
    val shows = listOf(photoDescription, draft.caption).filter { it.isNotBlank() }.joinToString(". ")
    val description =
        if (shows.isEmpty()) stringResource(Res.string.print_front_of_card) else stringResource(Res.string.print_front_showing, shows)
    Canvas(modifier.aspectRatio(layout.trim.ratio).semantics { contentDescription = description }) {
        val scale = size.width / layout.trim.width
        clipRect {
            translate(-layout.trim.left * scale, -layout.trim.top * scale) {
                with(painter) { drawFront(draft, photo, layout, scale) }
            }
        }
    }
}

/** The back of a card as it looks after cutting, with the address and postage the printer adds. */
@Composable
internal fun CardBack(
    draft: PostcardDraft,
    addressLines: List<String>,
    painter: PostcardPainter,
    modifier: Modifier = Modifier,
) {
    val layout = remember { BackLayout.of() }
    val marks = PrinterMarks(addressLines, stringResource(Res.string.print_postage))
    val description =
        if (draft.message.isBlank()) {
            stringResource(Res.string.print_back_empty)
        } else {
            stringResource(Res.string.print_back_of_card, draft.message)
        }
    Canvas(modifier.aspectRatio(layout.trim.ratio).semantics { contentDescription = description }) {
        val scale = size.width / layout.trim.width
        clipRect {
            translate(-layout.trim.left * scale, -layout.trim.top * scale) {
                with(painter) { drawBack(draft.message, draft.messageStyle, marks, layout, scale) }
            }
        }
    }
}

/** The soft shadow of a card held a little above the page. */
@Composable
internal fun Modifier.floating(): Modifier =
    dropShadow(
        CardCorner,
        Shadow(
            radius = 28.dp,
            color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.26f),
            spread = (-4).dp,
            offset = DpOffset(0.dp, 14.dp),
        ),
    ).dropShadow(
        CardCorner,
        Shadow(radius = 4.dp, color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.16f), offset = DpOffset(0.dp, 1.dp)),
    )

/**
 * Two sides of one card, turned like the real thing.
 *
 * It lies flat until it is turned. A card with an upright front also rolls a quarter as it turns, because
 * its back is printed sideways. With reduced motion the sides fade into each other instead.
 *
 * @param turn how far it is turned, in half turns: 0 shows the front, 1 the back, and so on. Read while drawing.
 * @param tilt a slight lean, between -1 and 1 on each axis. Read while drawing.
 */
@Composable
internal fun TurningCard(
    turn: () -> Float,
    frontRatio: Float,
    backRatio: Float,
    modifier: Modifier = Modifier,
    tilt: () -> Offset = { Offset.Zero },
    front: @Composable (Modifier) -> Unit,
    back: @Composable (Modifier) -> Unit,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val isBackUp by remember { derivedStateOf { backShare(turn()) > 0.5f } }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val frontWidth = minOf(maxWidth, maxHeight * frontRatio)
        val backWidth = minOf(maxWidth, maxHeight * backRatio)
        val frontLong = maxOf(frontWidth, frontWidth / frontRatio)
        val backLong = maxOf(backWidth, backWidth / backRatio)
        val roll = if (frontRatio < 1f) QUARTER else 0f

        @Composable
        fun Side(
            isBack: Boolean,
            content: @Composable (Modifier) -> Unit,
        ) {
            val width = if (isBack) backWidth else frontWidth
            val ratio = if (isBack) backRatio else frontRatio
            val otherSize = if (isBack) frontLong / backLong else backLong / frontLong
            Box(
                Modifier
                    .zIndex(if (isBack == isBackUp) 1f else 0f)
                    .width(width)
                    .height(width / ratio)
                    .graphicsLayer {
                        // How much of the turn away from this side is done, from 0 to 1.
                        val away = backShare(turn()).let { if (isBack) 1f - it else it }
                        val lean = tilt()
                        if (reduceMotion) {
                            alpha = 1f - away
                        } else {
                            alpha = if (away <= 0.5f) 1f else 0f
                            rotationY = (turn() - if (isBack) 1f else 0f) * HALF_TURN + lean.x * TILT_DEGREES
                            rotationX = -lean.y * TILT_DEGREES
                            cameraDistance = CAMERA_DISTANCE
                            val scale = 1f + (otherSize - 1f) * away
                            scaleX = scale
                            scaleY = scale
                        }
                    }.graphicsLayer {
                        val away = backShare(turn()).let { if (isBack) 1f - it else it }
                        if (!reduceMotion) rotationZ = if (isBack) -roll * away else roll * away
                    }.then(if (isBack == isBackUp) Modifier else Modifier.clearAndSetSemantics {}),
            ) { content(Modifier.fillMaxSize().floating()) }
        }
        Side(isBack = false, front)
        Side(isBack = true, back)
    }
}

/** How much the back faces up at [turn]: 0 when the front lies flat, 1 when the back does, half when it stands on its edge. */
internal fun backShare(turn: Float): Float = (1f - cos(turn * PI.toFloat())) / 2f

private val CardCorner = RoundedCornerShape(2.dp)
private const val HALF_TURN = 180f
private const val QUARTER = 90f
private const val TILT_DEGREES = 5f
private const val CAMERA_DISTANCE = 14f
