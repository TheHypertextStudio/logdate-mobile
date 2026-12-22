@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.book.BookDraft
import app.logdate.feature.print.book.BookItem
import app.logdate.feature.print.book.BookPage
import app.logdate.feature.print.book.BookPainter
import app.logdate.feature.print.card.loadCardPhoto
import app.logdate.feature.print.product.PrintProducts
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.PrintedColors
import coil3.compose.LocalPlatformContext
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * A book and what is needed to draw it.
 *
 * @property photos The pictures that have loaded, by uri.
 */
internal class BookOnStage(
    val book: BookDraft,
    val painter: BookPainter,
    val photos: Map<String, Painter>,
) {
    /** How often the book can be turned: closed, and then once for each of its spreads. */
    val lastPosition: Int get() = book.spreads.size

    fun photoOn(page: BookPage?): Painter? = (page?.item as? BookItem.Picture)?.let { photos[it.uri] }
}

/** The pictures called [uris], added as they load. Pictures that are no longer wanted are let go. */
@Composable
internal fun rememberBookPhotos(
    uris: Set<String>,
    longestSide: Int = PAGE_PX,
): Map<String, Painter> {
    val context = LocalPlatformContext.current
    val loaded = remember(longestSide) { mutableStateMapOf<String, Painter>() }
    LaunchedEffect(uris, longestSide) {
        loaded.keys.retainAll(uris)
        for (uri in uris - loaded.keys) loadCardPhoto(context, uri, isForFile = false, longestSide)?.let { loaded[uri] = it }
    }
    return loaded
}

/** The pictures seen at [position] and one turn to either side of it, closest first, and the cover. */
internal fun BookDraft.photosNear(position: Int): Set<String> {
    val near = listOf(0, 1, -1, 2).mapNotNull { spreads.getOrNull(position - 1 + it) }
    val inside = near.flatMap { listOf(it.left, it.right) }.mapNotNull { (it?.item as? BookItem.Picture)?.uri }
    return if (position <= 1) (listOfNotNull(cover.uri) + inside).toSet() else (inside + listOfNotNull(cover.uri)).toSet()
}

/** Turns to [target] one leaf at a time, or for a place further away by its last leaf only. */
@Composable
internal fun rememberBookPosition(target: Int): Animatable<Float, *> {
    val position = remember { Animatable(target.toFloat()) }
    LaunchedEffect(target) {
        val distance = target - position.value
        if (abs(distance) > 1f) position.snapTo(target - sign(distance))
        position.animateTo(target.toFloat(), PageTurn)
    }
    return position
}

/**
 * A hardcover that is closed, open, or being turned.
 *
 * With reduced motion one opening fades into the next.
 *
 * @param position 0 is closed with the cover up, 1 is open at the first page, and every whole number after that is
 *   the next spread. In between, a leaf is on its way over. Read while drawing.
 * @param pageSize the side of one page. An open book is twice as wide.
 */
@Composable
internal fun PrintedBook(
    stage: BookOnStage,
    position: () -> Float,
    pageSize: Dp,
    modifier: Modifier = Modifier,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val opening by remember(stage.lastPosition, position) {
        derivedStateOf { floor(position()).toInt().coerceIn(0, stage.lastPosition) }
    }
    Box(modifier.wrapContentWidth(unbounded = true).size(pageSize * 2, pageSize), contentAlignment = Alignment.Center) {
        // The shadow of the whole book, which gets wider as the cover opens.
        Spacer(
            Modifier
                .layout { measurable, _ ->
                    val side = pageSize.roundToPx()
                    val width = (side * (1 + position().coerceIn(0f, 1f))).roundToInt()
                    val placeable = measurable.measure(Constraints.fixed(width, side))
                    layout(width, side) { placeable.place(0, 0) }
                }.floating(),
        )
        Spacer(
            Modifier.size(pageSize * 2, pageSize).drawWithCache {
                val here = BookOpening(this, stage, opening)
                val next = if (opening < stage.lastPosition) BookOpening(this, stage, opening + 1) else null
                onDrawBehind {
                    val turn = (position() - opening).coerceIn(0f, 1f)
                    val open = position().coerceIn(0f, 1f)
                    // A closed book lies in the middle, and an open one has its spine there.
                    translate(left = -size.width / 4 * (1 - open)) {
                        when {
                            next == null || turn == 0f -> drawFlat(here, 1f)
                            reduceMotion -> drawFlat(here, 1f).also { drawFlat(next, turn) }
                            else -> drawTurning(here, next, turn, isCover = opening == 0)
                        }
                    }
                }
            },
        )
    }
}

/** The left and the right side of a book at one position, drawn once and used for every frame. */
private class BookOpening(
    scope: CacheDrawScope,
    stage: BookOnStage,
    position: Int,
) {
    private val side = scope.size.height
    val isClosed = position == 0

    /** Null when the book is closed, because then nothing lies to the left of the spine. */
    val left: GraphicsLayer?
    val right: GraphicsLayer

    init {
        val spread = stage.book.spreads.getOrNull(position - 1)
        val trim = PrintProducts.photoBook(PrintProducts.BOOK_MIN_PAGES).trim
        val scale = side / trim.width

        fun side(draw: DrawScope.() -> Unit) =
            scope.obtainGraphicsLayer().apply {
                with(scope) {
                    record(size = IntSize(side.roundToInt(), side.roundToInt())) {
                        clipRect { translate(-trim.left * scale, -trim.top * scale) { draw() } }
                    }
                }
            }
        left =
            if (isClosed) {
                null
            } else {
                side { with(stage.painter) { drawPage(spread?.left, stage.photoOn(spread?.left), scale) } }
            }
        right =
            side {
                with(stage.painter) {
                    if (isClosed) {
                        drawCover(
                            stage.book,
                            stage.book.cover.uri
                                ?.let { stage.photos[it] },
                            scale,
                        )
                    } else {
                        drawPage(spread?.right, stage.photoOn(spread?.right), scale)
                    }
                }
            }
    }
}

private fun DrawScope.drawFlat(
    opening: BookOpening,
    alpha: Float,
) {
    opening.left?.let { left ->
        left.alpha = alpha
        drawLayer(left)
        drawGutter(isLeft = true, alpha)
    }
    opening.right.alpha = alpha
    translate(left = size.width / 2) { drawLayer(opening.right) }
    if (opening.isClosed) drawCoverCrease(alpha) else drawGutter(isLeft = false, alpha)
}

private fun DrawScope.drawTurning(
    here: BookOpening,
    next: BookOpening,
    turn: Float,
    isCover: Boolean,
) {
    val side = size.height
    // What lies still: the left side of now, and the right side of what comes.
    here.left?.let {
        it.alpha = 1f
        drawLayer(it)
        drawGutter(isLeft = true, 1f)
    }
    next.right.alpha = 1f
    translate(left = side) { drawLayer(next.right) }
    drawGutter(isLeft = false, 1f)
    val back = next.left ?: return
    here.right.alpha = 1f
    back.alpha = 1f
    turningLeaf(turn, isStiff = isCover).forEach { strip -> drawStrip(strip, if (strip.showsFront) here.right else back) }
}

/** One strip of the leaf on its way over: narrower the steeper it stands, and a little larger the closer it is. */
private fun DrawScope.drawStrip(
    strip: LeafStrip,
    face: GraphicsLayer,
) {
    val side = size.height
    // On whole pixels, so no line shows where two strips meet.
    val left = side + round(minOf(strip.x, strip.endX) * side)
    val width = side + round(maxOf(strip.x, strip.endX) * side) - left
    if (width < 1f) return
    // The back of a leaf starts at its outer edge.
    val sourceLeft = (if (strip.showsFront) strip.from else 1 - strip.to) * side
    val across = width / ((strip.to - strip.from) * side)
    val closer = 1 + strip.height * CLOSER
    withTransform({
        translate(left, side / 2)
        scale(across, closer, Offset.Zero)
        translate(-sourceLeft, -side / 2)
        clipRect(sourceLeft, 0f, sourceLeft + (strip.to - strip.from) * side, side)
    }) {
        drawLayer(face)
        drawRect(PrintedColors.shade.copy(alpha = strip.slope * LEAF_SHADE), size = Size(side, side))
    }
}

/** The shade where the pages go into the spine. */
private fun DrawScope.drawGutter(
    isLeft: Boolean,
    alpha: Float,
) {
    val spine = size.width / 2
    val reach = size.height * GUTTER_SHARE
    val shades =
        arrayOf(
            0f to PrintedColors.shade.copy(alpha = 0.2f * alpha),
            0.4f to PrintedColors.shade.copy(alpha = 0.05f * alpha),
            1f to Color.Transparent,
        )
    drawRect(
        Brush.horizontalGradient(*shades, startX = spine, endX = if (isLeft) spine - reach else spine + reach),
        topLeft = Offset(if (isLeft) spine - reach else spine, 0f),
        size = Size(reach, size.height),
    )
}

/** The groove a cover folds along. */
private fun DrawScope.drawCoverCrease(alpha: Float) {
    val spine = size.width / 2
    val width = size.height * CREASE_SHARE
    val shades =
        arrayOf(
            0f to PrintedColors.shade.copy(alpha = 0.18f * alpha),
            0.55f to PrintedColors.shade.copy(alpha = 0.02f * alpha),
            0.8f to PrintedColors.shade.copy(alpha = 0.16f * alpha),
            1f to Color.Transparent,
        )
    drawRect(Brush.horizontalGradient(*shades, startX = spine, endX = spine + width), Offset(spine, 0f), Size(width, size.height))
}

/** Doesn't swing past its end, because the next page would lift for a moment. */
internal val PageTurn = spring<Float>(Spring.DampingRatioNoBouncy, stiffness = 70f)

/** Sharp enough for a page on any screen. */
private const val PAGE_PX = 1200
private const val CLOSER = 0.1f
private const val LEAF_SHADE = 0.3f
private const val GUTTER_SHARE = 0.14f
private const val CREASE_SHARE = 0.05f
internal val BookMaxPageSize = 560.dp
