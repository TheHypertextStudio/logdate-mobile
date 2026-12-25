@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.logdate.feature.postcards.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.LocationOff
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.logdate.feature.postcards.model.CanvasArea
import app.logdate.feature.postcards.model.PostcardDocument
import app.logdate.ui.common.headingText
import app.logdate.ui.motion.Presence
import app.logdate.ui.motion.PresenceArrangement
import app.logdate.ui.theme.Spacing
import kotlinx.coroutines.delay
import logdate.client.feature.postcards.generated.resources.Res
import logdate.client.feature.postcards.generated.resources.postcards_fits_instagram
import logdate.client.feature.postcards.generated.resources.postcards_instagram_crops
import logdate.client.feature.postcards.generated.resources.postcards_make_failed
import logdate.client.feature.postcards.generated.resources.postcards_making_image
import logdate.client.feature.postcards.generated.resources.postcards_no_locations
import logdate.client.feature.postcards.generated.resources.postcards_print_and_mail
import logdate.client.feature.postcards.generated.resources.postcards_save_images
import logdate.client.feature.postcards.generated.resources.postcards_save_images_failed
import logdate.client.feature.postcards.generated.resources.postcards_saved_images
import logdate.client.ui.generated.resources.common_retry
import logdate.client.ui.generated.resources.common_share
import org.jetbrains.compose.resources.stringResource
import logdate.client.ui.generated.resources.Res as UiRes

/**
 * What goes into the panel that shares a canvas. Each shape of panel places them differently.
 *
 * @param title how many images there are
 * @param isCarousel whether there is more than one image, and so [grid] or [strip] to choose from
 */
internal class ShareParts(
    val title: String,
    val isCarousel: Boolean,
    val grid: @Composable (Modifier) -> Unit,
    val strip: @Composable () -> Unit,
    val notes: @Composable () -> Unit,
    val actions: @Composable () -> Unit,
)

/** Beside or under the slides with height to spare: every slide, with the buttons at the bottom edge. */
@Composable
internal fun TallSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(modifier) {
    BoxWithConstraints {
        val most = maxHeight * FOOTER_SHARE
        Column(Modifier.fillMaxSize().padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            PanelTitle(parts.title)
            parts.notes()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Presence(visible = parts.isCarousel) { parts.grid(Modifier.fillMaxSize()) }
            }
            Box(Modifier.heightIn(max = most).verticalScroll(rememberScrollState())) { parts.actions() }
        }
    }
}

/** Beside the slides in a low window: the slides in one row. It scrolls when large text needs more height. */
@Composable
internal fun ShortSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(modifier) {
    BoxWithConstraints {
        Column(
            Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = Spacing.lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            val inset = Modifier.padding(horizontal = Spacing.lg)
            Box(inset) { PanelTitle(parts.title) }
            Presence(visible = parts.isCarousel) { Box(Modifier.height(ShortStripHeight)) { parts.strip() } }
            Box(inset) { parts.notes() }
            Box(inset) { parts.actions() }
        }
    }
}

/** The lower half of a device folded like a laptop: every slide, with the rest beside them. */
@Composable
internal fun WideSharePanel(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(modifier) {
    Row(Modifier.fillMaxSize().padding(Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
        parts.grid(Modifier.weight(1f).fillMaxHeight())
        BoxWithConstraints(Modifier.width(ActionsWidth).fillMaxHeight()) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    PanelTitle(parts.title)
                    parts.notes()
                }
                parts.actions()
            }
        }
    }
}

/** Under the slides on an upright phone, as wide as the slides. */
@Composable
internal fun ShareCard(
    parts: ShareParts,
    modifier: Modifier = Modifier,
) = PanelSurface(modifier.widthIn(max = CardMaxWidth)) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        parts.notes()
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

@Composable
private fun PanelTitle(title: String) = Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.headingText())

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

@Composable
internal fun ShareNotes(
    document: PostcardDocument,
    painter: CanvasPainter,
    modifier: Modifier = Modifier,
) {
    val fits = document.frame.fitsInstagram(painter.contentArea(document))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        ShareNote(
            if (fits) Icons.Outlined.CheckCircle else Icons.Outlined.Crop,
            stringResource(if (fits) Res.string.postcards_fits_instagram else Res.string.postcards_instagram_crops),
        )
        ShareNote(Icons.Outlined.LocationOff, stringResource(Res.string.postcards_no_locations))
    }
}

@Composable
internal fun ShareActions(
    state: CanvasShareState,
    count: Int,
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
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilledTonalButton(
                onClick = onSave,
                enabled = isReady && !state.isSaving && !state.isSaved,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonPadding,
                modifier = Modifier.weight(1.3f).heightIn(min = ButtonHeight),
            ) {
                ButtonLabel(
                    if (state.isSaved) Icons.Outlined.Check else Icons.Outlined.SaveAlt,
                    stringResource(if (state.isSaved) Res.string.postcards_saved_images else Res.string.postcards_save_images),
                )
            }
            Button(
                onClick = onShare,
                enabled = isReady,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonPadding,
                modifier = Modifier.weight(1f).heightIn(min = ButtonHeight),
            ) { ButtonLabel(Icons.Outlined.Share, stringResource(UiRes.string.common_share)) }
        }
        Presence(value = onPrint) { print ->
            FilledTonalButton(
                onClick = print,
                enabled = isReady,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = ButtonHeight),
            ) { ButtonLabel(Icons.Outlined.MailOutline, stringResource(Res.string.postcards_print_and_mail)) }
        }
    }
}

@Composable
private fun ButtonLabel(
    icon: ImageVector,
    text: String,
) {
    Icon(icon, contentDescription = null, Modifier.padding(end = Spacing.sm).size(ButtonDefaults.IconSize))
    Text(text, textAlign = TextAlign.Center)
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

@Composable
private fun ShareNote(
    icon: ImageVector,
    text: String,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val CardMaxWidth = 480.dp
private val ActionsWidth = 308.dp
private val ButtonHeight = 48.dp
private val ButtonPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
private val ShortStripHeight = 96.dp
private val SmallSlide = 90.dp
private val LargeSlide = 130.dp

/** Up to this many slides fit a panel at the larger size. */
private const val FEW_SLIDES = 4

/** The most of a panel's height the buttons take before they scroll. */
private const val FOOTER_SHARE = 0.6f
private const val NOTICEABLE_WAIT = 400L
