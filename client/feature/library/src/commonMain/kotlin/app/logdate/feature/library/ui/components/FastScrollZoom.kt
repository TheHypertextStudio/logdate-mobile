@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.library.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.feature.library.ui.LibraryGridGroup
import app.logdate.feature.library.ui.LibraryGroupTitle
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.platform.PlatformIcons
import app.logdate.ui.platform.rememberScreenReaderActive
import app.logdate.ui.platform.rememberSystemReduceMotion
import app.logdate.ui.theme.Spacing
import app.logdate.ui.theme.WorkspaceSurface
import app.logdate.ui.theme.workspaceContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import logdate.client.feature.library.generated.resources.Res
import logdate.client.feature.library.generated.resources.library_no_place
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * Draws the grid smaller while someone scrolls through it fast, so more of the Library goes by.
 *
 * A hard flick shrinks photos until whole months fit on screen, and a harder one until years do. The
 * scroll carries on at that size, so it also gets further. Once it rests, the photos in the middle
 * grow back where they are. A tap grows the photo under the finger back.
 *
 * It stays out of the way when it would not help: with reduced motion or a screen reader on, and
 * while everything nearly fits on one screen already.
 *
 * @param photoHeight About how tall the grid's rows are.
 * @param gridState The scroll state of [grid], which holds each group's title and then its items.
 * @param tileHeight How tall an item is in the grid, in pixels.
 * @param enabled Whether the person wants this. It can be turned off in Settings.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FastScrollZoom(
    groups: List<LibraryGridGroup>,
    photoHeight: Dp,
    gridState: LazyGridState,
    tileHeight: (Uuid) -> Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    grid: @Composable () -> Unit,
) {
    val reduceMotion by rememberSystemReduceMotion()
    val screenReader by rememberScreenReaderActive()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val allowed = enabled && !reduceMotion && !screenReader
        val width = constraints.maxWidth
        // Read here rather than in the side effect, which would not run again when a new layout is ready.
        val layouts =
            produceState<ZoomedOutLayouts?>(null, groups, photoHeight, width, allowed, density) {
                value = if (allowed) withContext(Dispatchers.Default) { density.layOutZoomedOut(groups, photoHeight, width) } else null
            }.value
        val latestTileHeight by rememberUpdatedState(tileHeight)
        val zoom = remember(gridState) { FastScrollZoomState(gridState) { latestTileHeight(it) } }
        val height = constraints.maxHeight
        SideEffect { zoom.update(layouts, height, width, dpPerPx = 1 / density.density) }
        LaunchedEffect(zoom) { zoom.followSpeed() }

        val drawn =
            animateFloatAsState(zoom.level.ordinal.toFloat(), MaterialTheme.motionScheme.defaultEffectsSpec(), label = "FastScrollZoom")
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Box(
            Modifier
                .fillMaxSize()
                .nestedScroll(zoom.connection)
                .growOnTap(zoom, isRtl)
                .zoomLayer(ZoomLevel.Photos, drawn),
        ) { grid() }
        val pictures = rememberOverviewPictures(isActive = { zoom.level != ZoomLevel.Photos }, wanted = zoom::tilesOnScreen)
        ZoomLevel.entries.drop(1).forEach { level ->
            Overview(
                zoom = zoom,
                level = level,
                pictures = pictures,
                isDrawn = { abs(drawn.value - level.ordinal) < 1 },
                modifier = Modifier.fillMaxSize().zoomLayer(level, drawn),
            )
        }
        val place by remember(zoom) { derivedStateOf { zoom.placeOnScreen() } }
        Presence(value = place, modifier = Modifier.align(Alignment.TopCenter), axis = PresenceAxis.Fade) { title ->
            // A Surface would keep taps and flicks that land on it from the photos underneath.
            Text(
                title.words(MaterialTheme.colorScheme.onSurfaceVariant, stringResource(Res.string.library_no_place)),
                Modifier
                    .padding(Spacing.sm)
                    .testTag(FastScrollZoomTags.PLACE)
                    .background(MaterialTheme.colorScheme.workspaceContainer(WorkspaceSurface.Raised), MaterialTheme.shapes.large)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** The Library at each level that is smaller than the grid. */
internal class ZoomedOutLayouts(
    val months: OverviewLayout,
    val years: OverviewLayout,
) {
    operator fun get(level: ZoomLevel): OverviewLayout? =
        when (level) {
            ZoomLevel.Photos -> null
            ZoomLevel.Months -> months
            ZoomLevel.Years -> years
        }
}

private fun Density.layOutZoomedOut(
    groups: List<LibraryGridGroup>,
    photoHeight: Dp,
    width: Int,
): ZoomedOutLayouts {
    fun layOut(level: ZoomLevel) =
        layOutOverview(
            groups = groups,
            byYear = level == ZoomLevel.Years,
            rowWidth = width,
            rowHeight = level.rowHeight(photoHeight).roundToPx(),
            titleHeight = (TitleRoom * fontScale).roundToPx(),
            gap = TileGap.roundToPx().coerceAtLeast(1),
        )
    return ZoomedOutLayouts(layOut(ZoomLevel.Months), layOut(ZoomLevel.Years))
}

/** Which level is on screen and how far each one is scrolled. */
internal class FastScrollZoomState(
    private val gridState: LazyGridState,
    private val tileHeight: (Uuid) -> Int,
) {
    var level by mutableStateOf(ZoomLevel.Photos)
        private set

    private val scrolled = ZoomLevel.entries.map { mutableFloatStateOf(0f) }
    private var layouts by mutableStateOf<ZoomedOutLayouts?>(null)
    private var height = 0
    private var width = 0
    private var dpPerPx = 1f

    /** How far content has moved since the last frame, in pixels. */
    private var moved = 0f
    private val moves = Channel<Unit>(Channel.CONFLATED)
    var isTouched = false

    fun update(
        layouts: ZoomedOutLayouts?,
        height: Int,
        width: Int,
        dpPerPx: Float,
    ) {
        this.height = height
        this.width = width
        this.dpPerPx = dpPerPx
        if (this.layouts === layouts) return
        // What is in the middle stays there when the Library changes or the window is resized.
        val middle = middleItem()
        this.layouts = layouts
        if (layouts == null) {
            level = ZoomLevel.Photos
        } else if (middle != null) {
            hold(middle, height / 2f)
        }
    }

    fun layoutOf(level: ZoomLevel): OverviewLayout? = layouts?.get(level)

    fun scrollOf(level: ZoomLevel): Float = scrolled[level.ordinal].floatValue

    /** Takes over the scroll while zoomed out. The gesture goes on, and only what it moves is different. */
    val connection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (level == ZoomLevel.Photos) return Offset.Zero
                scrollBy(-available.y)
                return Offset(0f, available.y)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (level == ZoomLevel.Photos) record(consumed.y)
                return Offset.Zero
            }
        }

    private fun record(pixels: Float) {
        moved += pixels
        moves.trySend(Unit)
    }

    private fun scrollBy(pixels: Float) {
        val before = scrollOf(level)
        scrollTo(level, before + pixels)
        record(scrollOf(level) - before)
    }

    private fun scrollTo(
        level: ZoomLevel,
        offset: Float,
    ) {
        val end = (layoutOf(level)?.height ?: 0) - height
        scrolled[level.ordinal].floatValue = offset.coerceIn(0f, end.coerceAtLeast(0).toFloat())
    }

    /** Changes level as content speeds up and slows down, and goes back to the grid once it rests. */
    suspend fun followSpeed() {
        while (true) {
            moves.receive()
            var speed = 0f
            var restedFor = 0f
            var last = withFrameNanos { it }
            do {
                val now = withFrameNanos { it }
                val seconds = ((now - last) / NANOS_PER_SECOND).coerceAtLeast(SHORTEST_FRAME)
                last = now
                val latest = abs(moved) * dpPerPx / seconds
                moved = 0f
                speed += (latest - speed) * (1 - exp(-seconds / SMOOTHING))
                restedFor = if (speed < ZoomLevel.RESTING && !isTouched) restedFor + seconds else 0f
                val next = level.at(speed)
                when {
                    next != level && canShow(next) -> show(next)
                    restedFor >= REST_BEFORE_GROWING -> grow()
                }
            } while (level != ZoomLevel.Photos || speed > ZoomLevel.RESTING)
        }
    }

    /** A level that shows nearly everything at once has nothing to scroll through. */
    private fun canShow(level: ZoomLevel): Boolean =
        level == ZoomLevel.Photos || (layoutOf(level)?.height ?: 0) > height * WORTH_ZOOMING_OUT

    /** A finger that stops and lifts moves nothing, so resting is counted from here. */
    fun onReleased() {
        if (level != ZoomLevel.Photos) moves.trySend(Unit)
    }

    private fun show(next: ZoomLevel) {
        middleItem()?.let { hold(it, height / 2f) }
        level = next
    }

    /** Goes back to the grid with [item] at [y], or with what is in the middle where it is. */
    fun grow(
        item: Uuid? = middleItem(),
        y: Float = height / 2f,
    ) {
        if (level == ZoomLevel.Photos) return
        val index = item?.let(::gridIndexOf)
        if (item != null && index != null) {
            hold(item, y)
            gridState.requestScrollToItem(index, (tileHeight(item) / 2f - y).roundToInt())
        }
        level = ZoomLevel.Photos
    }

    /** Grows the photo at this point back, under the finger. [start] counts from the side reading starts at. */
    fun growAt(
        start: Float,
        y: Float,
    ) {
        val tile = layoutOf(level)?.nearest(start, y + scrollOf(level)) ?: return
        grow(tile.item.uid, y)
    }

    /** Scrolls every zoomed out level so that [item] is at [y]. */
    private fun hold(
        item: Uuid,
        y: Float,
    ) {
        ZoomLevel.entries.forEach { other -> layoutOf(other)?.tileOf(item)?.let { scrollTo(other, it.centerY - y) } }
    }

    private fun middleItem(): Uuid? =
        when (level) {
            ZoomLevel.Photos -> {
                gridState.layoutInfo.visibleItemsInfo
                    .filter { it.key is Uuid }
                    .minByOrNull { abs(it.offset.y + it.size.height / 2f - height / 2f) }
                    ?.key as? Uuid
            }

            else -> {
                layoutOf(level)?.nearest(width / 2f, scrollOf(level) + height / 2f)?.item?.uid
            }
        }

    /** The grid holds a title before each group's items. */
    private fun gridIndexOf(item: Uuid): Int? {
        val layout = layouts?.months ?: return null
        val position = layout.positionOf(item) ?: return null
        val top = layout.tiles[position].top
        return position + layout.titles.count { it.top < top }
    }

    /** What is on screen at this level, for reading its pictures. The middle comes first. */
    fun tilesOnScreen(): List<OverviewTile> {
        val layout = layoutOf(level) ?: return emptyList()
        val middle = scrollOf(level) + height / 2f
        return layout.tilesIn(scrollOf(level), scrollOf(level) + height).sortedBy { abs(it.centerY - middle) }
    }

    /** The month or place at the top of the screen, or null while the grid itself is there. */
    fun placeOnScreen(): LibraryGroupTitle? = layoutOf(level)?.tilesIn(scrollOf(level), scrollOf(level) + height)?.firstOrNull()?.group

    private companion object {
        const val NANOS_PER_SECOND = 1_000_000_000f
        const val SHORTEST_FRAME = 0.001f

        /** How many seconds a change in speed takes to count, so one uneven frame does not. */
        const val SMOOTHING = 0.05f

        /** Seconds of rest, long enough to flick again and stay zoomed out. */
        const val REST_BEFORE_GROWING = 0.6f
        const val WORTH_ZOOMING_OUT = 1.5f
    }
}

/** While zoomed out, a tap grows the photo under it back instead of opening what the hidden grid has there. */
private fun Modifier.growOnTap(
    zoom: FastScrollZoomState,
    isRtl: Boolean,
): Modifier =
    pointerInput(zoom, isRtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            zoom.isTouched = true
            val isTaken = zoom.level != ZoomLevel.Photos
            // Taking the press leaves the grid free to scroll, but not to open or pick.
            if (isTaken) down.consume()
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val isTap = !change.pressed && (change.position - down.position).getDistance() < viewConfiguration.touchSlop
                    if (isTaken && isTap) {
                        change.consume()
                        zoom.growAt(if (isRtl) size.width - down.position.x else down.position.x, down.position.y)
                    }
                } while (event.changes.any { it.pressed })
            } finally {
                zoom.isTouched = false
                zoom.onReleased()
            }
        }
    }

/** Fades and scales one level so that photos seem to shrink or grow straight into the next one. */
private fun Modifier.zoomLayer(
    level: ZoomLevel,
    drawn: State<Float>,
): Modifier =
    graphicsLayer {
        val at = drawn.value
        alpha = (1 - abs(at - level.ordinal)).coerceIn(0f, 1f)
        val from = ZoomLevel.entries[at.toInt().coerceIn(ZoomLevel.entries.indices)]
        val to = ZoomLevel.entries[(from.ordinal + 1).coerceAtMost(ZoomLevel.entries.lastIndex)]
        val scaleNow = from.scale * (to.scale / from.scale).pow((at - from.ordinal).coerceIn(0f, 1f))
        scaleX = scaleNow / level.scale
        scaleY = scaleNow / level.scale
    }

/** Draws the part of [level] that is on screen. Hundreds of tiles go by in a frame, so none is a composable. */
@Composable
private fun Overview(
    zoom: FastScrollZoomState,
    level: ZoomLevel,
    pictures: OverviewPictures,
    isDrawn: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val look =
        OverviewLook(
            waiting = colors.surfaceContainerHighest,
            outline = colors.outlineVariant,
            ink = colors.onSurfaceVariant,
            recording = PlatformIcons.audioFile(),
        )
    val titleStyle = MaterialTheme.typography.titleSmall.copy(color = colors.onSurface)
    val noPlace = stringResource(Res.string.library_no_place)
    val measurer = rememberTextMeasurer()
    val layout = zoom.layoutOf(level)
    val words = remember(layout, titleStyle, noPlace, colors.onSurfaceVariant) { mutableMapOf<OverviewTitle, TextLayoutResult>() }
    Canvas(modifier.clearAndSetSemantics {}) {
        if (layout == null || !isDrawn()) return@Canvas
        val top = zoom.scrollOf(level)
        val isRtl = layoutDirection == LayoutDirection.Rtl
        translate(top = -top) {
            layout.titles.forEach { title ->
                if (title.top + TitleRoom.toPx() * fontScale < top || title.top > top + size.height) return@forEach
                val text =
                    words.getOrPut(title) {
                        measurer.measure(
                            title.title?.words(colors.onSurfaceVariant, noPlace) ?: AnnotatedString("${title.year}"),
                            titleStyle,
                        )
                    }
                val start = Spacing.lg.toPx()
                val left = if (isRtl) size.width - start - text.size.width else start
                drawText(text, topLeft = Offset(left, title.top + (TitleRoom.toPx() * fontScale - text.size.height) / 2))
            }
            layout.tilesIn(top, top + size.height).forEach { tile ->
                val left = if (isRtl) size.width - tile.start - tile.width else tile.start.toFloat()
                translate(left, tile.top.toFloat()) {
                    drawTile(tile, pictures[tile.item.uid], look)
                }
            }
        }
    }
}

internal class OverviewLook(
    val waiting: Color,
    val outline: Color,
    val ink: Color,
    val recording: Painter,
)

/** Draws [tile] at the top left of this scope, no larger than the tile is. */
internal fun DrawScope.drawTile(
    tile: OverviewTile,
    picture: Painter?,
    look: OverviewLook,
) {
    val room = Size(tile.width.toFloat(), tile.height.toFloat())
    when {
        tile.item.isHandwriting -> {
            // Paper is white in every theme. Its ink is too small to read here.
            drawRect(Color.White, size = room)
            drawRect(look.outline, size = room, style = Stroke(1.dp.toPx()))
        }

        tile.item.isAudio -> {
            drawRect(look.waiting, size = room)
            val icon = room.minDimension / 2
            translate((room.width - icon) / 2, (room.height - icon) / 2) {
                with(look.recording) { draw(Size(icon, icon), colorFilter = ColorFilter.tint(look.ink)) }
            }
        }

        picture == null || tile.item.sticker != null -> {
            drawRect(look.waiting, size = room)
            // A sticker is shown whole on the tile's own color, as it is in the grid.
            val margin = StickerMargin.toPx().coerceAtMost(room.minDimension / 8)
            val inside = Size(room.width - 2 * margin, room.height - 2 * margin)
            picture?.let { translate(margin, margin) { with(it) { draw(inside) } } }
        }

        else -> {
            drawCropped(picture, room)
        }
    }
}

/** Fills [room] with [picture], cut where their shapes differ. */
private fun DrawScope.drawCropped(
    picture: Painter,
    room: Size,
) {
    val whole = picture.intrinsicSize
    val scale = maxOf(room.width / whole.width, room.height / whole.height)
    // A painter without a size of its own takes any.
    val drawn = if (scale.isFinite() && scale > 0) Size(whole.width * scale, whole.height * scale) else room
    clipRect(right = room.width, bottom = room.height) {
        translate((room.width - drawn.width) / 2, (room.height - drawn.height) / 2) { with(picture) { draw(drawn) } }
    }
}

internal object FastScrollZoomTags {
    const val PLACE = "library_fast_scroll_place"
}

/** The room for a name above its photos, before the person's text size. */
private val TitleRoom = 40.dp
private val TileGap = 2.dp
