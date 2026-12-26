@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.ContentSwap
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.motion.PresenceAxis
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_caption
import logdate.client.feature.postcards.generated.resources.postcards_instagram_crops
import logdate.client.feature.postcards.generated.resources.postcards_mail
import logdate.client.feature.postcards.generated.resources.postcards_make_failed
import logdate.client.feature.postcards.generated.resources.postcards_making_image
import logdate.client.feature.postcards.generated.resources.postcards_save_images
import logdate.client.feature.postcards.generated.resources.postcards_save_images_failed
import logdate.client.feature.postcards.generated.resources.postcards_saved_images
import logdate.client.feature.postcards.generated.resources.postcards_share_caption_help
import logdate.client.ui.generated.resources.common_retry
import logdate.client.ui.generated.resources.common_share
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * What goes into the panel that shares a canvas. Each shape of panel places them differently.
 *
 * @param count how many images there are, in words
 * @param isCarousel whether there is more than one image, and so [grid] or [strip] to choose from
 * @param squeeze brings the slides together edge to edge
 * @param caption the words that go with the images
 * @param actions what can be done with the images, as a stack of buttons or side by side
 */
internal class ShareParts(
    val count: String,
    val isCarousel: Boolean,
    val grid: @Composable (Modifier) -> Unit,
    val strip: @Composable () -> Unit,
    val squeeze: @Composable () -> Unit,
    val caption: @Composable (modifier: Modifier, maxLines: Int) -> Unit,
    val actions: @Composable (isStacked: Boolean) -> Unit,
)

/** The panel is what the toolbar or the open tool turns into, and back. */
private fun shareChange(edge: SurfaceEdge) = SurfaceChange(edge, isMain = true, isOnTop = false)

/** Beside or under the slides with height to spare: every slide, the caption, and what to do with them at the bottom edge. */
@Composable
internal fun TallSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(shareChange(SurfaceEdge.END), modifier) {
    BoxWithConstraints {
        val most = maxHeight * FOOTER_SHARE
        Column(Modifier.fillMaxSize().padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            GridAndCaption(parts, Modifier.weight(1f))
            Box(Modifier.heightIn(max = most).verticalScroll(rememberScrollState())) { parts.actions(true) }
        }
    }
}

/**
 * Every slide with the caption under them. The slides take the height they need, up to what the caption leaves, and the
 * caption takes the rest, so there is more room to write the fewer slides there are.
 */
@Composable
private fun GridAndCaption(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) {
    val grid: @Composable () -> Unit = { Presence(visible = parts.isCarousel) { parts.grid(Modifier) } }
    val caption: @Composable () -> Unit = { parts.caption(Modifier, Int.MAX_VALUE) }
    Layout(contents = listOf(grid, caption), modifier = modifier) { (grids, captions), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val gap = Spacing.lg.roundToPx()
        val least = captions.sumOf { it.minIntrinsicHeight(width) }
        val gridRoom = Constraints.fixedWidth(width).copy(maxHeight = (height - least - gap).coerceAtLeast(0))
        val slides = grids.map { it.measure(gridRoom) }
        val captionTop = slides.sumOf { it.height + gap }
        val words = captions.map { it.measure(Constraints.fixed(width, (height - captionTop).coerceAtLeast(0))) }
        layout(width, height) {
            slides.forEach { it.place(0, 0) }
            words.forEach { it.place(0, captionTop) }
        }
    }
}

/**
 * Beside the slides in a low window, which has no top bar: how many images there are, the slides in a row, and the
 * buttons, spread evenly over the height. It scrolls when there is more than fits.
 */
@Composable
internal fun ShortSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(shareChange(SurfaceEdge.END), modifier) {
    BoxWithConstraints {
        val stripHeight = (maxHeight * STRIP_SHARE).coerceAtLeast(LeastStripHeight)
        Column(
            Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = Spacing.lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth().padding(start = Spacing.lg, end = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Text(parts.count, Modifier.weight(1f).headingText(), style = MaterialTheme.typography.titleMedium)
                parts.squeeze()
            }
            Presence(visible = parts.isCarousel, axis = PresenceAxis.None) {
                Box(Modifier.padding(vertical = Spacing.sm).height(stripHeight)) { parts.strip() }
            }
            Box(Modifier.padding(horizontal = Spacing.lg)) { parts.actions(true) }
        }
    }
}

/** The lower half of a device folded like a laptop: every slide, with the caption and the buttons beside them. */
@Composable
internal fun WideSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(shareChange(SurfaceEdge.END), modifier) {
    BoxWithConstraints {
        val most = maxHeight * FOOTER_SHARE
        Row(Modifier.fillMaxSize().padding(Spacing.lg), horizontalArrangement = PresenceArrangement.spacedBy(Spacing.lg)) {
            Presence(visible = parts.isCarousel, modifier = Modifier.weight(GRID_SHARE)) { parts.grid(Modifier) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                parts.caption(Modifier.weight(1f), Int.MAX_VALUE)
                Box(Modifier.heightIn(max = most).verticalScroll(rememberScrollState())) { parts.actions(true) }
            }
        }
    }
}

/** Under the slides on an upright phone, as wide as the slides. */
@Composable
internal fun ShareCard(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(shareChange(SurfaceEdge.BOTTOM), modifier.widthIn(max = CardMaxWidth)) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        parts.caption(Modifier, CAPTION_LINES)
        parts.actions(false)
    }
}

/** Every slide at once, in the order they are swiped through. Tapping one shows it. */
@Composable
internal fun SlideGrid(
    scene: CanvasScene,
    slide: Int,
    painter: CanvasPainter,
    images: CanvasImages,
    onSlide: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val grid = rememberLazyGridState()
    LaunchedEffect(slide) { grid.animateScrollToItem(slide) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (scene.slides.size <= FEW_SLIDES) LargeSlide else SmallSlide),
        modifier = modifier,
        state = grid,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        items(scene.slides.size) { index ->
            SlideThumbnail(scene, index, scene.slides.size, index == slide, painter, images, { onSlide(index) }) {
                fillMaxWidth().aspectRatio(scene.thumbnailShape)
            }
        }
    }
}

/** The caption being written, which [onCaption] keeps after each pause and when the screen closes. */
@Composable
internal fun rememberCaption(
    document: PostcardDocument,
    onCaption: (String) -> Unit,
): TextFieldState {
    val caption = rememberTextFieldState(document.caption)
    val keep by rememberUpdatedState(onCaption)
    LaunchedEffect(caption) {
        snapshotFlow { caption.text.toString() }.drop(1).collectLatest {
            delay(TYPING_PAUSE)
            keep(it)
        }
    }
    DisposableEffect(caption) { onDispose { keep(caption.text.toString()) } }
    return caption
}

@Composable
internal fun CaptionField(
    caption: TextFieldState,
    modifier: Modifier,
    maxLines: Int,
) = TextField(
    state = caption,
    modifier = modifier.fillMaxWidth(),
    label = { Text(stringResource(Res.string.postcards_caption)) },
    placeholder = { Text(stringResource(Res.string.postcards_share_caption_help)) },
    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines),
    inputTransformation = InputTransformation.maxLengthTrim(LONGEST_CAPTION),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    shape = MaterialTheme.shapes.large,
    colors = captionColors(),
)

/** A filled field without the line under it, which its round corners would cut off. */
@Composable
private fun captionColors(): TextFieldColors {
    val ground = MaterialTheme.colorScheme.surfaceContainerHigh
    return TextFieldDefaults.colors(
        focusedContainerColor = ground,
        unfocusedContainerColor = ground,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    )
}

/**
 * What can be done with the finished images.
 *
 * @param isStacked one button under the other instead of side by side
 * @param isCropped whether Instagram cuts the slides, which is worth knowing before posting them
 */
@Composable
internal fun ShareActions(
    state: CanvasShareState,
    count: Int,
    isStacked: Boolean,
    isCropped: Boolean,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onPrint: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isReady = state.imageUris != null
    val isLargeText = LocalDensity.current.fontScale > LARGE_TEXT
    Column(modifier.fillMaxWidth(), verticalArrangement = PresenceArrangement.spacedBy(Spacing.md)) {
        MakingProgress(state, count)
        Presence(value = state.problem) { problem ->
            Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(
                        if (problem == ShareProblem.NOT_MADE) {
                            Res.string.postcards_make_failed
                        } else {
                            Res.string.postcards_save_images_failed
                        },
                    ),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick =
                        if (problem == ShareProblem.NOT_MADE) {
                            onRetry
                        } else {
                            onSave
                        },
                ) { Text(stringResource(UiRes.string.common_retry)) }
            }
        }
        Presence(visible = isCropped) {
            Text(
                stringResource(Res.string.postcards_instagram_crops),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(
            horizontalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            verticalArrangement = PresenceArrangement.spacedBy(Spacing.sm),
            maxItemsInEachRow = if (isStacked || isLargeText) 1 else 2,
        ) {
            Button(
                onClick = onShare,
                modifier = Modifier.weight(1f).heightIn(min = ButtonHeight),
                enabled = isReady,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonPadding,
            ) {
                ButtonLabel(Icons.Outlined.Share, stringResource(UiRes.string.common_share))
            }
            FilledTonalButton(
                onClick = onSave,
                modifier = Modifier.weight(LONGER_NAME).heightIn(min = ButtonHeight),
                enabled = isReady && !state.isSaving && !state.isSaved,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonPadding,
            ) {
                ContentSwap(state.isSaved, contentAlignment = Alignment.Center) { isSaved ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ButtonLabel(
                            if (isSaved) Icons.Outlined.Check else Icons.Outlined.SaveAlt,
                            stringResource(if (isSaved) Res.string.postcards_saved_images else Res.string.postcards_save_images),
                        )
                    }
                }
            }
            Presence(value = onPrint, modifier = Modifier.weight(1f)) { print ->
                FilledTonalButton(
                    onClick = print,
                    modifier = Modifier.fillMaxWidth().heightIn(min = ButtonHeight),
                    enabled = isReady,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonPadding,
                ) { ButtonLabel(Icons.Outlined.MailOutline, stringResource(Res.string.postcards_mail)) }
            }
        }
    }
}

@Composable
private fun ButtonLabel(
    icon: ImageVector,
    name: String,
) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(name, textAlign = TextAlign.Center)
}

/** Which image is being made, once that takes long enough to notice. */
@Composable
private fun MakingProgress(
    state: CanvasShareState,
    count: Int,
) {
    val isMaking = state.imageUris == null && state.problem == null
    val isSlow by produceState(false, isMaking) {
        value = false
        if (isMaking) {
            delay(NOTICEABLE_WAIT)
            value = true
        }
    }
    Presence(visible = isSlow) {
        val made by animateFloatAsState(state.made.toFloat() / count, MaterialTheme.motionScheme.defaultEffectsSpec())
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                stringResource(Res.string.postcards_making_image, (state.made + 1).coerceAtMost(count), count),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            LinearWavyProgressIndicator(progress = { made }, modifier = Modifier.fillMaxWidth())
        }
    }
}

private val CardMaxWidth = 480.dp
private val ButtonHeight = 48.dp

/** Narrow at the sides, so two buttons fit next to each other on a small phone. */
private val ButtonPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm)
private val LeastStripHeight = 72.dp
private val SmallSlide = 90.dp
private val LargeSlide = 130.dp

/** Up to this many slides fit a panel at the larger size. */
private const val FEW_SLIDES = 4

/** The most of a panel's height the buttons take before they scroll. */
private const val FOOTER_SHARE = 0.6f

/** How much of a low panel's height the row of slides takes. */
private const val STRIP_SHARE = 0.32f

/** How much wider "Save to photos" is than "Share" next to it. */
private const val LONGER_NAME = 1.4f

/** From this text size on, no two buttons fit next to each other. */
private const val LARGE_TEXT = 1.15f

/** How much wider the slides are than the buttons where they stand side by side, enough for four in a row. */
private const val GRID_SHARE = 1.35f
private const val NOTICEABLE_WAIT = 400L

private const val TYPING_PAUSE = 500L
private const val CAPTION_LINES = 4

/** The most Instagram takes. */
private const val LONGEST_CAPTION = 2200
