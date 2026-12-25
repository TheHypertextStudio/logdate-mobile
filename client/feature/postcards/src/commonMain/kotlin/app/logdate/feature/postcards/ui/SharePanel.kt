@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.buttonRole
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_caption
import logdate.client.feature.postcards.generated.resources.postcards_fits_instagram
import logdate.client.feature.postcards.generated.resources.postcards_instagram_crops
import logdate.client.feature.postcards.generated.resources.postcards_mail
import logdate.client.feature.postcards.generated.resources.postcards_mail_detail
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
 * @param isCarousel whether there is more than one image, and so [grid] or [strip] to choose from
 * @param caption the words that go with the images
 * @param actions what can be done with the images, each saying what comes of it
 */
internal class ShareParts(
    val isCarousel: Boolean,
    val grid: @Composable (Modifier) -> Unit,
    val strip: @Composable () -> Unit,
    val caption: @Composable (modifier: Modifier, maxLines: Int) -> Unit,
    val actions: @Composable () -> Unit,
)

/** Beside or under the slides with height to spare: every slide, the caption, and what to do with them at the bottom edge. */
@Composable
internal fun TallSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(modifier) {
    BoxWithConstraints {
        val most = maxHeight * FOOTER_SHARE
        Column(Modifier.fillMaxSize().padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            GridAndCaption(parts, Modifier.weight(1f))
            Box(Modifier.heightIn(max = most).verticalScroll(rememberScrollState())) { parts.actions() }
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

/** Beside the slides in a low window: the slides in one row. It scrolls when there is more than fits. */
@Composable
internal fun ShortSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(modifier) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(vertical = Spacing.lg),
        verticalArrangement = PresenceArrangement.spacedBy(Spacing.md),
    ) {
        Presence(visible = parts.isCarousel) { Box(Modifier.height(ShortStripHeight)) { parts.strip() } }
        Box(Modifier.padding(horizontal = Spacing.lg)) { parts.actions() }
        parts.caption(Modifier.padding(horizontal = Spacing.lg), CAPTION_LINES)
    }
}

/** The lower half of a device folded like a laptop: every slide and the caption, with what to do with them beside them. */
@Composable
internal fun WideSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(modifier) {
    Row(Modifier.fillMaxSize().padding(Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
        GridAndCaption(parts, Modifier.weight(1f).fillMaxHeight())
        Box(Modifier.width(ActionsWidth).verticalScroll(rememberScrollState())) { parts.actions() }
    }
}

/** Under the slides on an upright phone, as wide as the slides. */
@Composable
internal fun ShareCard(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(modifier.widthIn(max = CardMaxWidth)) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        parts.caption(Modifier, CAPTION_LINES)
        parts.actions()
    }
}

@Composable
private fun PanelSurface(
    modifier: Modifier,
    content: @Composable () -> Unit,
) = Surface(
    modifier,
    shape = MaterialTheme.shapes.extraLarge,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shadowElevation = PanelElevation,
    content = content,
)

/** Every slide at once, in the order they are swiped through. Tapping one shows it. */
@Composable
internal fun SlideGrid(
    document: PostcardDocument,
    areas: List<CanvasArea>,
    slide: Int,
    painter: CanvasPainter,
    images: CanvasImages,
    onSlide: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val grid = rememberLazyGridState()
    LaunchedEffect(slide) { grid.animateScrollToItem(slide) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (areas.size <= FEW_SLIDES) LargeSlide else SmallSlide),
        modifier = modifier,
        state = grid,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        items(areas.size) { index ->
            SlideThumbnail(document, areas, index, index == slide, painter, images, { onSlide(index) }) {
                fillMaxWidth().aspectRatio(areas.thumbnailShape)
            }
        }
    }
}

/** Whether Instagram shows the images whole, in words. */
@Composable
internal fun instagramFit(
    document: PostcardDocument,
    painter: CanvasPainter,
): String {
    val fits = document.frame.fitsInstagram(painter.contentArea(document))
    return stringResource(if (fits) Res.string.postcards_fits_instagram else Res.string.postcards_instagram_crops)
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
) = OutlinedTextField(
    state = caption,
    modifier = modifier.fillMaxWidth(),
    label = { Text(stringResource(Res.string.postcards_caption)) },
    supportingText = { Text(stringResource(Res.string.postcards_share_caption_help)) },
    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines),
    inputTransformation = InputTransformation.maxLengthTrim(LONGEST_CAPTION),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    shape = MaterialTheme.shapes.large,
)

/**
 * What can be done with the finished images.
 *
 * @param shareDetail what the images are like once shared
 * @param saveDetail what is saved
 */
@Composable
internal fun ShareActions(
    state: CanvasShareState,
    count: Int,
    shareDetail: String,
    saveDetail: String,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onPrint: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isReady = state.imageUris != null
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
        Column(verticalArrangement = PresenceArrangement.spacedBy(ChoiceGap)) {
            ShareChoice(
                icon = Icons.Outlined.Share,
                name = stringResource(UiRes.string.common_share),
                detail = shareDetail,
                isEnabled = isReady,
                isMain = true,
                shape = choiceShape(isFirst = true, isLast = false),
                onClick = onShare,
            )
            ShareChoice(
                icon = if (state.isSaved) Icons.Outlined.Check else Icons.Outlined.SaveAlt,
                name = stringResource(if (state.isSaved) Res.string.postcards_saved_images else Res.string.postcards_save_images),
                detail = saveDetail,
                isEnabled = isReady && !state.isSaving && !state.isSaved,
                shape = choiceShape(isFirst = false, isLast = onPrint == null),
                onClick = onSave,
            )
            Presence(value = onPrint) { print ->
                ShareChoice(
                    icon = Icons.Outlined.MailOutline,
                    name = stringResource(Res.string.postcards_mail),
                    detail = stringResource(Res.string.postcards_mail_detail),
                    isEnabled = isReady,
                    shape = choiceShape(isFirst = false, isLast = true),
                    onClick = print,
                )
            }
        }
    }
}

/** One thing to do with the images, as a wide button that says what comes of it. */
@Composable
private fun ShareChoice(
    icon: ImageVector,
    name: String,
    detail: String,
    isEnabled: Boolean,
    shape: Shape,
    onClick: () -> Unit,
    isMain: Boolean = false,
) {
    val palette = MaterialTheme.colorScheme
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val ground by animateColorAsState(
        when {
            !isEnabled -> palette.surfaceContainerHighest
            isMain -> palette.primary
            else -> palette.secondaryContainer
        },
        spec,
    )
    val ink by animateColorAsState(
        when {
            !isEnabled -> palette.onSurfaceVariant
            isMain -> palette.onPrimary
            else -> palette.onSecondaryContainer
        },
        spec,
    )
    Surface(onClick, Modifier.buttonRole().fillMaxWidth(), isEnabled, shape, color = ground, contentColor = ink) {
        Row(
            Modifier.heightIn(min = ChoiceHeight).padding(horizontal = Spacing.lg, vertical = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Round where the group of choices ends and nearly square where two of them meet. */
@Composable
private fun choiceShape(
    isFirst: Boolean,
    isLast: Boolean,
): Shape {
    val outer = MaterialTheme.shapes.large
    val inner = MaterialTheme.shapes.extraSmall
    val top = if (isFirst) outer.topStart else inner.topStart
    val bottom = if (isLast) outer.bottomStart else inner.bottomStart
    return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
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
private val ActionsWidth = 308.dp
private val ChoiceHeight = 64.dp
private val ChoiceGap = 2.dp
private val ShortStripHeight = 96.dp
private val SmallSlide = 90.dp
private val LargeSlide = 130.dp

/** Up to this many slides fit a panel at the larger size. */
private const val FEW_SLIDES = 4

/** The most of a panel's height the buttons take before they scroll. */
private const val FOOTER_SHARE = 0.6f
private const val NOTICEABLE_WAIT = 400L

private const val TYPING_PAUSE = 500L
private const val CAPTION_LINES = 4

/** The most Instagram takes. */
private const val LONGEST_CAPTION = 2200
