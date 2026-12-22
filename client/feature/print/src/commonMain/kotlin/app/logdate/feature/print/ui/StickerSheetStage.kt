@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.product.PrintProducts
import app.logdate.feature.print.stickers.CutSticker
import app.logdate.feature.print.stickers.PlacedSticker
import app.logdate.feature.print.stickers.SheetSticker
import app.logdate.feature.print.stickers.StickerSheetDraft
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.rememberDeviceParallax
import app.logdate.ui.theme.PrintedColors
import app.logdate.ui.theme.Spacing
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_empty_sheet
import logdate.client.feature.print.generated.resources.print_next_sheet
import logdate.client.feature.print.generated.resources.print_previous_sheet
import logdate.client.feature.print.generated.resources.print_sheet_number
import logdate.client.feature.print.generated.resources.print_sticker
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * The sheets being filled or looked at: one, or two next to each other where there is room, with a way to the others.
 *
 * @param page the sheet that has to be in view
 * @param isCelebrated whether it shrinks onto a large, slowly turning shape, once it is ordered
 * @param selected the sticker with a ring around it
 * @param onSelect picks a sticker to change. Null when nothing can be changed.
 */
@Composable
internal fun StickerSheetStage(
    draft: StickerSheetDraft,
    cuts: Map<Uuid, CutSticker>,
    page: Int,
    onPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isCelebrated: Boolean = false,
    selected: Int? = null,
    onSelect: ((Int?) -> Unit)? = null,
) {
    val sheets = draft.sheets.ifEmpty { listOf(emptyList()) }
    val tilt = rememberDeviceParallax()
    CelebrationStage(isCelebrated, modifier) { shrunk ->
        val perView = if (maxWidth > maxHeight) minOf(2, sheets.size) else 1
        val first = page.coerceIn(0, sheets.size - perView)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(shrunk.weight(1f), contentAlignment = Alignment.Center) {
                val height = minOf(maxHeight, (maxWidth - Spacing.xl * (perView - 1)) / perView / SheetRatio, SheetMaxHeight)
                ContentSwap(first, contentAlignment = Alignment.Center) { shownFirst ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
                        for (index in shownFirst until minOf(shownFirst + perView, sheets.size)) {
                            StickerSheet(
                                sheet = sheets[index],
                                draft = draft,
                                cuts = cuts,
                                height = height,
                                modifier =
                                    Modifier.graphicsLayer {
                                        rotationY = tilt.value.x * LEAN_DEGREES
                                        rotationX = -tilt.value.y * LEAN_DEGREES
                                    },
                                selected = selected,
                                onSelect = onSelect,
                            )
                        }
                    }
                }
            }
            Presence(visible = sheets.size > perView && !isCelebrated) { SheetFlipper(first, sheets.size, perView, onPage) }
        }
    }
}

/** Goes from sheet to sheet, and says which one this is. */
@Composable
internal fun SheetFlipper(
    page: Int,
    count: Int,
    perView: Int,
    onPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPage(page - 1) }, enabled = page > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(Res.string.print_previous_sheet))
        }
        BarNote(stringResource(Res.string.print_sheet_number, page + 1, count))
        IconButton(onClick = { onPage(page + 1) }, enabled = page + perView < count) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(Res.string.print_next_sheet))
        }
    }
}

/** One sheet of paper with its stickers on it. */
@Composable
internal fun StickerSheet(
    sheet: List<PlacedSticker>,
    draft: StickerSheetDraft,
    cuts: Map<Uuid, CutSticker>,
    height: Dp,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    onSelect: ((Int?) -> Unit)? = null,
) {
    val inch = height / PrintProducts.stickerSheets(1).trim.height
    val emptyLabel = stringResource(Res.string.print_empty_sheet)
    Box(
        modifier
            .size(height * SheetRatio, height)
            .floating()
            .background(PrintedColors.paper, SheetCorner)
            .then(if (sheet.isEmpty()) Modifier.semantics { contentDescription = emptyLabel } else Modifier),
        // It is printed the same way in every language.
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        sheet.forEach { placed ->
            key(placed.item.id) {
                val sticker = draft.sticker(placed.item)
                SheetStickerImage(
                    placed = placed,
                    sticker = sticker,
                    cut = cuts[sticker.id],
                    inch = inch,
                    isSelected = placed.item.id == selected,
                    onSelect = onSelect,
                )
            }
        }
    }
}

@Composable
private fun SheetStickerImage(
    placed: PlacedSticker,
    sticker: SheetSticker,
    cut: CutSticker?,
    inch: Dp,
    isSelected: Boolean,
    onSelect: ((Int?) -> Unit)?,
) {
    // Stickers glide to where they go when one is resized or taken away.
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
    val left by animateDpAsState(inch * placed.area.left, spec, label = "Sticker left")
    val top by animateDpAsState(inch * placed.area.top, spec, label = "Sticker top")
    val width by animateDpAsState(inch * placed.area.width, spec, label = "Sticker width")
    val height by animateDpAsState(inch * placed.area.height, spec, label = "Sticker height")
    val shown by animateFloatAsState(if (cut == null) 0f else 1f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "Sticker")
    val ring by animateDpAsState(if (isSelected) RingWidth else 0.dp, MaterialTheme.motionScheme.fastEffectsSpec(), label = "Sticker ring")
    val ringColor = MaterialTheme.colorScheme.primary
    val name = sticker.name.ifBlank { stringResource(Res.string.print_sticker) }
    Canvas(
        Modifier
            .absoluteOffset(left, top)
            .size(width, height)
            .graphicsLayer { alpha = shown }
            .semantics { contentDescription = name }
            .then(
                if (onSelect == null) {
                    Modifier
                } else {
                    Modifier.selectable(selected = isSelected, interactionSource = null, indication = null) {
                        onSelect(placed.item.id.takeUnless { isSelected })
                    }
                },
            ),
    ) {
        if (cut != null) {
            drawLyingSticker(cut)
            if (ring > 0.dp) drawPath(cut.path(size), ringColor, style = Stroke(ring.toPx()))
        }
    }
}

/** A sticker flat on its sheet, with the fine edge of its cut. */
internal fun DrawScope.drawLyingSticker(cut: CutSticker) {
    val edge = cut.path(size)
    translate(top = EdgeDrop.toPx()) { drawPath(edge, PrintedColors.cutEdge, style = Stroke(EdgeWidth.toPx())) }
    drawPath(edge, PrintedColors.cutEdge, style = Stroke(EdgeWidth.toPx()))
    drawFitted(cut.image)
}

internal fun DrawScope.drawFitted(image: ImageBitmap) =
    drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)

/** Where the sticker is cut, drawn at [size]. */
internal fun CutSticker.path(size: Size): Path =
    Path().apply {
        for (index in cut.indices step 2) {
            val point = Offset(cut[index] * size.width, cut[index + 1] * size.height)
            if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
        }
        close()
    }

internal val SheetRatio = PrintProducts.stickerSheets(1).trim.ratio
private val SheetMaxHeight = 760.dp
private val SheetCorner = RoundedCornerShape(3.dp)
private val RingWidth = 2.5.dp
private val EdgeWidth = 1.dp
private val EdgeDrop = 0.75.dp
private const val LEAN_DEGREES = 4f
