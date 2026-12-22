@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.feature.print.book.BookItem
import app.logdate.feature.print.book.BookPage
import app.logdate.feature.print.book.BookSpread
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.motion.rememberDeviceParallax
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_book_closed
import logdate.client.feature.print.generated.resources.print_next_pages
import logdate.client.feature.print.generated.resources.print_page_blank
import logdate.client.feature.print.generated.resources.print_page_number
import logdate.client.feature.print.generated.resources.print_page_photo
import logdate.client.feature.print.generated.resources.print_page_showing
import logdate.client.feature.print.generated.resources.print_pages_numbers
import logdate.client.feature.print.generated.resources.print_previous_pages
import org.jetbrains.compose.resources.stringResource

/**
 * The book being made or looked at: closed, or open with a way to turn its pages.
 *
 * @param spread which pages it is open at, or null while it is closed
 * @param selected the item with a ring around its page
 * @param onSelect picks the item on a page to change. Null when nothing can be changed.
 * @param isCelebrated whether it shrinks onto a large, slowly turning shape, once it is ordered
 * @param liesOnFold whether its spine is on the fold of the screen, where no button can be pressed well
 */
@Composable
internal fun BookStage(
    stage: BookOnStage,
    spread: Int?,
    onSpread: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    onSelect: ((Int?) -> Unit)? = null,
    isCelebrated: Boolean = false,
    liesOnFold: Boolean = false,
) {
    val position = rememberBookPosition(if (spread == null) 0 else spread + 1)
    val tilt = rememberDeviceParallax()
    CelebrationStage(isCelebrated, modifier) { shrunk ->
        val pagesWidth = maxWidth
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            BoxWithConstraints(shrunk.weight(1f, fill = false), contentAlignment = Alignment.Center) {
                // A closed book leaves room around it for its shadow.
                val room = if (spread == null) minOf(maxWidth, maxHeight * CLOSED_SHARE) else maxWidth / 2
                val pageSize by animateDpAsState(
                    minOf(room, maxHeight, BookMaxPageSize),
                    MaterialTheme.motionScheme.slowEffectsSpec(),
                    label = "Page size",
                )
                Box(
                    Modifier.graphicsLayer {
                        rotationY = tilt.value.x * LEAN_DEGREES
                        rotationX = -tilt.value.y * LEAN_DEGREES
                        cameraDistance = CAMERA_DISTANCE
                    },
                ) {
                    val closed = stringResource(Res.string.print_book_closed, stage.book.title)
                    PrintedBook(
                        stage,
                        { position.value },
                        pageSize,
                        if (spread == null) Modifier.semantics { contentDescription = closed } else Modifier,
                    )
                    Presence(value = spread?.takeIf { it in stage.book.spreads.indices }, axis = PresenceAxis.Fade) { open ->
                        val shown = stage.book.spreads[open.coerceAtMost(stage.book.spreads.lastIndex)]
                        PagesToTap(shown, open, selected, onSelect, Modifier.requiredSize(pageSize * 2, pageSize))
                    }
                }
            }
            Presence(value = spread) { open ->
                PageFlipper(
                    open,
                    stage.book.pages.size,
                    onSpread,
                    // To the right of the fold, over the buttons that go on.
                    if (liesOnFold) Modifier.fillMaxWidth().absolutePadding(left = pagesWidth / 2) else Modifier,
                )
            }
        }
    }
}

/** Lies over the open pages, so each can be picked and is read out. */
@Composable
private fun PagesToTap(
    spread: BookSpread,
    index: Int,
    selected: Int?,
    onSelect: ((Int?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    // A picture across both pages is one thing to tap.
    val isShared = spread.left?.half != null
    val pages = if (isShared) listOf(spread.left) else listOf(spread.left, spread.right)
    // A book opens the same way in every language, like the one that is printed.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier) {
            pages.forEachIndexed { side, page -> PageToTap(page, index * 2 + side, selected, onSelect, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun PageToTap(
    page: BookPage?,
    number: Int,
    selected: Int?,
    onSelect: ((Int?) -> Unit)?,
    modifier: Modifier,
) {
    val item = page?.item
    val isSelected = item != null && item.id == selected
    val ring by animateDpAsState(if (isSelected) RingWidth else 0.dp, MaterialTheme.motionScheme.fastEffectsSpec(), label = "Page ring")
    val color = MaterialTheme.colorScheme.primary
    val description = if (page == null) null else describePage(page, number)
    Box(
        modifier
            .fillMaxHeight()
            .then(if (description == null) Modifier else Modifier.semantics { contentDescription = description })
            .then(if (ring > 0.dp) Modifier.border(ring, color) else Modifier)
            .then(
                if (onSelect == null || item == null) {
                    Modifier
                } else {
                    Modifier.selectable(selected = isSelected, interactionSource = null, indication = null) {
                        onSelect(item.id.takeUnless { isSelected })
                    }
                },
            ),
    )
}

@Composable
private fun describePage(
    page: BookPage,
    number: Int,
): String {
    val shows =
        when (val item = page.item) {
            is BookItem.Picture -> item.altText.ifBlank { item.caption }.ifBlank { stringResource(Res.string.print_page_photo) }
            is BookItem.Words -> listOf(item.heading, item.text).filter { it.isNotBlank() }.joinToString(". ")
            null -> ""
        }
    return stringResource(Res.string.print_page_showing, number, shows.ifBlank { stringResource(Res.string.print_page_blank) })
}

/** Turns the pages, and says which ones are open. */
@Composable
internal fun PageFlipper(
    spread: Int,
    pageCount: Int,
    onSpread: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val last = pageCount / 2
    Row(modifier, Arrangement.Center, Alignment.CenterVertically) {
        IconButton(onClick = { onSpread(spread - 1) }, enabled = spread > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(Res.string.print_previous_pages))
        }
        BarNote(pageNumbers(spread, pageCount))
        IconButton(onClick = { onSpread(spread + 1) }, enabled = spread < last) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(Res.string.print_next_pages))
        }
    }
}

@Composable
internal fun pageNumbers(
    spread: Int,
    pageCount: Int,
): String =
    when (spread) {
        0 -> stringResource(Res.string.print_page_number, 1)
        pageCount / 2 -> stringResource(Res.string.print_page_number, pageCount)
        else -> stringResource(Res.string.print_pages_numbers, spread * 2, spread * 2 + 1)
    }

private val RingWidth = 3.dp
private const val CLOSED_SHARE = 0.86f
private const val LEAN_DEGREES = 4f
private const val CAMERA_DISTANCE = 14f
